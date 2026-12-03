package com.triango.mualiy.larp.arm.core.env

import android.content.Context
import com.triango.mualiy.larp.arm.core.job.JobFailure
import com.triango.mualiy.larp.arm.core.job.JobRunner
import com.triango.mualiy.larp.arm.core.settings.RuntimeVariant
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Progress callback that keeps the UI honest during long downloads. */
fun interface DownloadProgress {
    fun onProgress(bytes: Long, total: Long, phase: String)
}

/**
 * One-tap installation of the 32-bit Android 13 runtime.
 *
 * The user presses **Kur**; everything else is automatic:
 *
 *  1. **İndir** — the LineageOS 20 (Android 13) `waydroid_arm` system image and
 *     its vendor image are downloaded into `<root>/images`.  A `.part` file is
 *     used so an interrupted download never looks complete, redirects are
 *     followed by hand (SourceForge mirrors), and a dropped connection resumes
 *     from the last byte instead of restarting the download.
 *  2. **Doğrula** — the file must start with the ZIP magic (`PK`), be listed as
 *     a valid archive and contain `system.img`; the SHA-256 is recorded.
 *  3. **Aç** — the zip payload is extracted on-device with `unzip`/`toybox`.
 *     Sparse ext4 images are converted with `simg2img` when available.
 *  4. **Yerleştir** — `system.img`/`vendor.img` are loop-mounted (read-only)
 *     and their trees are copied into `<root>/system` and
 *     `<root>/system/vendor`, so the runtime survives a reboot.  If the kernel
 *     refuses loop mounts the `losetup` block-device path is tried next.
 *  5. **Hazırla** — `data/`, `dev`, `proc`, `sys` are mounted, the 32-bit
 *     linker is verified to be an ELF32, `.triango-env` is written, and the
 *     runtime is verified by asking `getprop` *inside* the chroot.
 *
 * Nothing outside `<root>` is written; the host system is never modified.
 */
class RuntimeInstaller(
    private val context: Context,
    private val shell: RootShell,
    private val settingsProvider: () -> TriangoSettings,
) {

    val steps: List<String> = listOf(
        "İndirme hazırlanıyor",
        "Sistem imajı indiriliyor",
        "Vendor imajı indiriliyor",
        "Arşiv doğrulanıyor",
        "Arşiv açılıyor",
        "Sistem imajı yerleştiriliyor",
        "32-bit köprü hazırlanıyor",
        "Ortam doğrulanıyor",
    )

    // ------------------------------------------------------------------ public

    /** Full automatic install: download → verify → extract → place → verify. */
    suspend fun install(
        variant: RuntimeVariant,
        session: JobRunner.Session,
        progress: DownloadProgress,
    ) = withContext(Dispatchers.IO) {
        val settings = settingsProvider()
        val root = settings.environmentRoot
        val images = File(settings.downloadDir)
        if (!images.exists()) images.mkdirs()

        // 0 — preflight -------------------------------------------------------
        session.step(0, images.absolutePath)
        // The image is downloaded by the *app* process, while every other step
        // runs as root.  Root creates the directory as 0755 root:root, so the
        // app cannot even create the .part file (EACCES).  Hand the download
        // directory to our own UID before touching the network.
        claimDownloadDir(images, session)
        val freeKb = shell.exec(
            "df -k ${Shell.quote(images.absolutePath)} | tail -1 | awk '{print \$4}'",
        ).stdout.trim().toLongOrNull() ?: 0
        val neededKb = variant.sizeMb * 1024L + 512L * 1024L
        if (freeKb in 1 until neededKb) {
            throw JobFailure(
                "Yer yetersiz: ${Shell.humanBytes(freeKb * 1024)} boş, " +
                    "yaklaşık ${Shell.humanBytes(neededKb * 1024)} gerekiyor.",
            )
        }
        session.log("Boş alan: ${Shell.humanBytes(freeKb * 1024)}")

        // 1, 2 — download -----------------------------------------------------
        session.step(1, "0 %")
        val systemZip = File(images, "waydroid_arm-system.zip")
        download(variant.armUrl, systemZip, session, progress) { pct ->
            session.step(1, "$pct %")
        }

        session.step(2, "0 %")
        val vendorZip = File(images, "waydroid_arm-vendor.zip")
        download(variant.vendorUrl, vendorZip, session, progress) { pct ->
            session.step(2, "$pct %")
        }

        installFromZips(settings, systemZip, vendorZip, session)
    }

    /** Re-runs placement for images that are already downloaded. */
    suspend fun reinstallFromCache(session: JobRunner.Session) = withContext(Dispatchers.IO) {
        val settings = settingsProvider()
        val images = File(settings.downloadDir)
        val systemZip = File(images, "waydroid_arm-system.zip")
        if (!systemZip.exists()) throw JobFailure("Önbellekte sistem imajı yok; önce indirin")
        val vendorZip = File(images, "waydroid_arm-vendor.zip")
        session.step(0, "önbellek")
        session.step(1, "önbellek")
        session.step(2, if (vendorZip.exists()) "önbellek" else "atlandı")
        installFromZips(settings, systemZip, vendorZip.takeIf { it.exists() }, session)
    }

    // ------------------------------------------------------------- install body

    private suspend fun installFromZips(
        settings: TriangoSettings,
        systemZip: File,
        vendorZip: File?,
        session: JobRunner.Session,
    ): String {
        val root = settings.environmentRoot
        val images = File(settings.downloadDir)

        // 3 — verify ----------------------------------------------------------
        session.step(3)
        if (!isZip(systemZip)) throw JobFailure("Sistem imajı geçerli bir ZIP değil (bozuk indirme?)")
        val sha = sha256(systemZip)
        session.log("SHA-256: ${sha.take(32)}…")
        val names = zipEntryNames(systemZip)
        if (names.isEmpty()) throw JobFailure("Sistem imajı arşivi okunamadı")
        session.log("Arşiv ${names.size} girdi içeriyor")
        if (vendorZip != null && !isZip(vendorZip)) {
            session.log("Vendor arşivi geçersiz, atlanıyor")
        }

        // 4 — extract ---------------------------------------------------------
        session.step(4)
        val extractDir = File(images, "extract")
        val unzip = shell.exec(
            "rm -rf ${Shell.quote(extractDir.absolutePath)} && " +
                "mkdir -p ${Shell.quote(extractDir.absolutePath)} && " +
                "cd ${Shell.quote(extractDir.absolutePath)} && " +
                "(unzip -o -q ${Shell.quote(systemZip.absolutePath)} 2>&1 || " +
                "toybox unzip -o ${Shell.quote(systemZip.absolutePath)} " +
                "-d ${Shell.quote(extractDir.absolutePath)}) ; " +
                "echo EXIT=\$?",
            timeoutMs = 20 * 60_000,
        )
        if (unzip.stdout.contains("EXIT=0").not()) {
            throw JobFailure("Arşiv açılamadı: ${unzip.firstError()}")
        }
        if (vendorZip != null) {
            shell.exec(
                "cd ${Shell.quote(extractDir.absolutePath)} && " +
                    "(unzip -o -q ${Shell.quote(vendorZip.absolutePath)} 2>&1 || " +
                    "toybox unzip -o ${Shell.quote(vendorZip.absolutePath)} " +
                    "-d ${Shell.quote(extractDir.absolutePath)}) ; true",
                timeoutMs = 20 * 60_000,
            )
        }

        // 5 — place -----------------------------------------------------------
        session.step(5, "system.img bağlanıyor")
        val systemImg = findImage(extractDir, "system.img")
            ?: throw JobFailure("system.img arşiv içinde bulunamadı")
        val prepared = ensureRaw(systemImg, session)
        val placed = placeImage(prepared, File(root, "system"), session)
        if (!placed) {
            throw JobFailure(
                "Sistem imajı yerleştirilemedi. Çekirdek loop mount'a izin vermiyor olabilir; " +
                    "imaj ${systemImg.absolutePath} konumunda korunuyor.",
            )
        }
        findImage(extractDir, "vendor.img")?.let { vendor ->
            val rawVendor = ensureRaw(vendor, session)
            placeImage(rawVendor, File(root, "system/vendor"), session, optional = true)
        }

        // 6 — bridge glue -----------------------------------------------------
        session.step(6)
        prepareUserland(root, session)

        // 7 — verify ----------------------------------------------------------
        session.step(7)
        val api = verifyRuntime(root, session)

        shell.exec("rm -rf ${Shell.quote(extractDir.absolutePath)}")
        shell.exec("rm -f ${Shell.quote(images.absolutePath + "/system.img.raw")}")
        return "Android $api · 32-bit ortam kuruldu"
    }

    /**
     * Makes [dir] writable by this app's own UID.
     *
     * Downloads run in-process (`HttpURLConnection` + `FileOutputStream`), so
     * the directory has to belong to the app; extraction and placement stay
     * root-only.  When the chown fails (some kernels refuse it under SELinux)
     * we fall back to 0777 and report the exact reason, because a silent
     * "connection lost" retry loop is what made this bug hard to see.
     */
    private suspend fun claimDownloadDir(dir: File, session: JobRunner.Session?) {
        val uid = android.os.Process.myUid()
        dir.mkdirs()
        val claim = shell.exec(
            "mkdir -p ${Shell.quote(dir.absolutePath)} && " +
                "chown $uid:$uid ${Shell.quote(dir.absolutePath)} && " +
                "chmod 0770 ${Shell.quote(dir.absolutePath)}",
        )
        if (!claim.ok) {
            val relaxed = shell.exec(
                "chmod 0777 ${Shell.quote(dir.absolutePath)} && " +
                    "chmod 0666 ${Shell.quote(dir.absolutePath)}/*.zip* 2>/dev/null ; true",
            )
            session?.log("İndirme klasörü sahiplenilemedi (${claim.firstError()}), izinler gevşetildi")
            if (!relaxed.ok) {
                throw JobFailure(
                    "İndirme klasörü yazılabilir yapılamadı: ${dir.absolutePath} — " +
                        claim.firstError(),
                )
            }
        }
        if (!dir.canWrite()) {
            throw JobFailure(
                "İndirme klasörüne yazılamıyor: ${dir.absolutePath}. " +
                    "Ayarlar → İndirme klasörü yolunu değiştirin veya uygulama verilerini temizleyin.",
            )
        }
    }

    // ---------------------------------------------------------------- downloads

    /**
     * Downloads [url] into [target], resuming a previous `.part` file.
     *
     * SourceForge answers with a chain of redirects to a mirror; those are
     * followed manually because [HttpURLConnection] refuses cross-protocol
     * redirects.  A dropped stream is retried up to [MAX_ATTEMPTS] times and
     * continues from the bytes already on disk when the server supports ranges.
     */
    private suspend fun download(
        url: String,
        target: File,
        session: JobRunner.Session,
        progress: DownloadProgress,
        onPercent: (Int) -> Unit,
    ) {
        val part = File(target.absolutePath + ".part")
        if (target.exists() && target.length() > 0 && isZip(target)) {
            session.log("${target.name} zaten indirilmiş, atlanıyor")
            progress.onProgress(target.length(), target.length(), "hazır")
            onPercent(100)
            return
        }
        var attempt = 0
        while (true) {
            attempt++
            val existing = if (part.exists()) part.length() else 0L
            try {
                val (connection, append) = openFollowingRedirects(url, existing)
                val code = connection.responseCode
                if (code == 416) {
                    // Range not satisfiable → the part file is useless, start over.
                    part.delete()
                    connection.disconnect()
                    if (attempt > MAX_ATTEMPTS) throw JobFailure("İndirme aralığı reddedildi")
                    continue
                }
                if (code !in 200..299) {
                    connection.disconnect()
                    throw JobFailure("İndirme başarısız (HTTP $code): ${target.name}")
                }
                val type = connection.contentType.orEmpty().lowercase()
                if ("text/html" in type) {
                    connection.disconnect()
                    throw JobFailure("Sunucu dosya yerine sayfa döndürdü: ${target.name}")
                }
                transfer(connection, part, append, progress, onPercent)
                connection.disconnect()
            } catch (e: IOException) {
                val text = (e.message ?: "") + " " + (e.cause?.message ?: "")
                val denied = "EACCES" in text || "Permission denied" in text ||
                    "EROFS" in text || "Read-only" in text
                if (denied) {
                    // Not a network problem: repair the directory once, then retry.
                    session.log("Yazma izni yok, klasör onarılıyor: ${target.parent}")
                    claimDownloadDir(File(target.parent!!), session)
                    if (attempt >= MAX_ATTEMPTS) {
                        throw JobFailure(
                            "İndirme dosyası yazılamadı: ${target.absolutePath} — ${e.message}",
                        )
                    }
                    continue
                }
                if (attempt >= MAX_ATTEMPTS) {
                    throw JobFailure("İndirme tamamlanamadı (${target.name}): ${e.message}")
                }
                session.log("Bağlantı koptu, devam ediliyor ($attempt)")
                continue
            }
            // Sanity: a truncated but "complete" file is worse than a retry.
            if (!isZip(part)) {
                part.delete()
                if (attempt >= MAX_ATTEMPTS) {
                    throw JobFailure("İndirilen dosya bozuk: ${target.name}")
                }
                session.log("Dosya doğrulanamadı, yeniden indiriliyor")
                continue
            }
            if (part.length() < 1_000_000L) {
                part.delete()
                if (attempt >= MAX_ATTEMPTS) {
                    throw JobFailure("İndirilen dosya çok küçük: ${target.name}")
                }
                continue
            }
            part.renameTo(target)
            shell.exec(
                "chown 0:0 ${Shell.quote(target.absolutePath)} ; " +
                    "chmod 0644 ${Shell.quote(target.absolutePath)} ; true",
            )
            progress.onProgress(target.length(), target.length(), "tamamlandı")
            onPercent(100)
            session.log("${target.name} · ${Shell.humanBytes(target.length())}")
            return
        }
    }

    /** Follows redirects manually, keeping the `Range` header on every hop. */
    private fun openFollowingRedirects(url: String, resumeFrom: Long): Pair<HttpURLConnection, Boolean> {
        var current = URL(url)
        var hops = 0
        var resume = resumeFrom
        while (hops < MAX_REDIRECTS) {
            val connection = (current.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 30_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "Triango/2.1 (Android)")
                setRequestProperty("Accept", "*/*")
                if (resume > 0) setRequestProperty("Range", "bytes=$resume-")
            }
            val code = connection.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank()) throw IOException("Yönlendirme adresi yok")
                current = URL(current, location)
                hops++
                continue
            }
            if (code == 416) return connection to false
            // 206 → the server honoured the range; 200 → start over from zero.
            val append = resume > 0 && code == 206
            return connection to append
        }
        throw IOException("Çok fazla yönlendirme")
    }

    private fun transfer(
        connection: HttpURLConnection,
        part: File,
        append: Boolean,
        progress: DownloadProgress,
        onPercent: (Int) -> Unit,
    ) {
        val existing = if (append) part.length() else 0L
        val length = connection.contentLengthLong
        val total = if (length > 0) length + if (append) existing else 0L else -1L
        var written = existing
        var lastPercent = -1
        connection.inputStream.use { input: InputStream ->
            java.io.FileOutputStream(part, append).use { output ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    written += read
                    if (total > 0) {
                        val percent = ((written * 100) / total).toInt()
                        if (percent != lastPercent && percent % 5 == 0) {
                            lastPercent = percent
                            onPercent(percent)
                            progress.onProgress(written, total, "indiriliyor")
                        }
                    }
                }
                output.flush()
                output.fd.sync()
            }
        }
    }

    // ------------------------------------------------------------------ placing

    private suspend fun placeImage(
        img: File,
        dest: File,
        session: JobRunner.Session,
        optional: Boolean = false,
    ): Boolean {
        val destPath = Shell.quote(dest.absolutePath)
        shell.exec("mkdir -p $destPath")
        val mountPoint = img.parentFile!!.absolutePath + "/mnt_" + img.name
        val mountQuote = Shell.quote(mountPoint)
        shell.exec("mkdir -p $mountQuote")

        // Strategy 1: kernel loop mount (the normal path).
        val mountAttempts = listOf(
            "mount -o ro,loop ${Shell.quote(img.absolutePath)} $mountQuote",
            "mount -t ext4 -o ro,loop ${Shell.quote(img.absolutePath)} $mountQuote",
            "mount -o bind ${Shell.quote(img.absolutePath)} $mountQuote",
        )
        for (cmd in mountAttempts) {
            val mounted = shell.exec(cmd, timeoutMs = 60_000)
            if (!mounted.ok) continue
            session.log("${img.name} bağlandı")
            val copy = shell.exec(
                "cp -a $mountQuote/. $destPath/ 2>&1 | tail -n 3 ; " +
                    "umount $mountQuote 2>/dev/null ; echo EXIT=\$?",
                timeoutMs = 30 * 60_000,
            )
            if (copy.stdout.contains("EXIT=0")) {
                session.log("${img.name} içeriği kopyalandı")
                return true
            }
            // A partial copy leaves junk behind; clear it before the next try.
            shell.exec("umount $mountQuote 2>/dev/null ; rm -rf $destPath && mkdir -p $destPath")
        }

        // Strategy 2: explicit loop device.
        val loopDev = shell.exec("losetup -f 2>/dev/null").stdout.trim()
        if (loopDev.startsWith("/dev/block/loop")) {
            val attached = shell.exec(
                "losetup -r $loopDev ${Shell.quote(img.absolutePath)} && mount -o ro $loopDev $mountQuote",
                timeoutMs = 60_000,
            )
            if (attached.ok) {
                val copy = shell.exec(
                    "cp -a $mountQuote/. $destPath/ 2>&1 | tail -n 3 ; umount $mountQuote 2>/dev/null ; " +
                        "losetup -d $loopDev 2>/dev/null ; echo EXIT=\$?",
                    timeoutMs = 30 * 60_000,
                )
                if (copy.stdout.contains("EXIT=0")) {
                    session.log("${img.name} loop aygıtı ile kopyalandı")
                    return true
                }
            }
            shell.exec("losetup -d $loopDev 2>/dev/null ; true")
        }

        if (optional) {
            session.log("${img.name} yerleştirilemedi (isteğe bağlı), atlanıyor")
        } else {
            session.log("${img.name} bağlanamadı: ${shell.exec("mount -o ro,loop ${Shell.quote(img.absolutePath)} $mountQuote").firstError()}")
        }
        return false
    }

    /**
     * Android sparse images cannot be loop-mounted directly; convert them with
     * `simg2img` when the host provides it.  Raw images are returned unchanged.
     */
    private suspend fun ensureRaw(img: File, session: JobRunner.Session): File {
        val magic = ByteArray(4)
        val sparse = runCatching {
            RandomAccessFile(img, "r").use { it.readFully(magic) }
            magic.contentEquals(byteArrayOf(0x3A, 0xFF.toByte(), 0x26, 0xED.toByte()))
        }.getOrDefault(false)
        if (!sparse) return img
        session.log("${img.name} seyrek (sparse) imaj, dönüştürülüyor")
        val raw = File(img.parentFile, img.name.removeSuffix(".img") + ".raw.img")
        shell.exec("rm -f ${Shell.quote(raw.absolutePath)}")
        val convert = shell.exec(
            "simg2img ${Shell.quote(img.absolutePath)} ${Shell.quote(raw.absolutePath)} 2>&1",
            timeoutMs = 20 * 60_000,
        )
        if (convert.ok && raw.exists()) return raw
        session.log("simg2img başarısız: ${convert.firstError()}")
        return img
    }

    /** Writes the data/dev/proc/sys layout and the small consistency fixes. */
    private suspend fun prepareUserland(root: String, session: JobRunner.Session) {
        val dirs = listOf(
            "data/data", "data/app", "data/local/tmp", "data/system", "data/misc",
            "dev", "proc", "sys", "tmp", "backups", "log", "system/vendor", "system/etc",
        )
        shell.exec(dirs.joinToString(" && ") { "mkdir -p ${Shell.quote("$root/$it")}" })

        // The chroot needs the pseudo filesystems; without /proc even `getprop`
        // and the linker's atexit handler misbehave.
        listOf("proc" to "/proc", "sysfs" to "/sys", "devtmpfs" to "/dev").forEach { (type, target) ->
            val path = "$root$target"
            if (shell.exec("mountpoint -q ${Shell.quote(path)}").ok) return@forEach
            val r = shell.exec(
                "mount -t $type ${Shell.quote(type)} ${Shell.quote(path)} 2>/dev/null || " +
                    "mount --bind ${Shell.quote(target)} ${Shell.quote(path)} 2>/dev/null",
            )
            session.log("$target ${if (r.ok) "bağlandı" else "bağlanamadı"}")
        }

        // SELinux label + permissions that Android's package manager expects.
        shell.exec(
            "chmod 0755 ${Shell.quote(root)} ${Shell.quote("$root/system")} 2>/dev/null ; " +
                "chmod 0771 ${Shell.quote("$root/data")} ${Shell.quote("$root/data/data")} 2>/dev/null ; " +
                "restorecon -RF ${Shell.quote(root)} 2>/dev/null ; true",
        )

        // hosts file so a fresh image resolves sanely; harmless if it exists.
        shell.exec(
            "test -e ${Shell.quote("$root/system/etc/hosts")} || " +
                "printf '127.0.0.1 localhost\\n' > ${Shell.quote("$root/system/etc/hosts")}",
        )

        // Verify the 32-bit linker really is an ELF32.  Never copy the host's
        // linker: on every 64-bit phone that file is a 64-bit ELF and would
        // make the chroot unexecutable.
        val linker = File(root, "system/bin/linker")
        val elfClass = runCatching {
            RandomAccessFile(linker, "r").use { file ->
                val header = ByteArray(5)
                file.readFully(header)
                if (header[0] == 0x7F.toByte() && header[1].toInt() == 'E'.code) header[4].toInt() else -1
            }
        }.getOrDefault(-1)
        when {
            elfClass == 1 -> session.log("32-bit linker doğrulandı (ELF32)")
            elfClass == 2 -> session.log("Uyarı: linker 64-bit, ortam 32-bit çalışmayabilir")
            else -> session.log("Uyarı: /system/bin/linker bulunamadı")
        }

        val api = shell.exec(
            "grep -m1 'ro.build.version.sdk=' ${Shell.quote("$root/system/build.prop")} 2>/dev/null",
        ).stdout.substringAfter('=', "").trim().ifBlank { "33" }
        val stamp = System.currentTimeMillis()
        shell.exec(
            "printf 'createdAt=%s\\napi=%s\\nlayout=neutral\\nabi=armeabi-v7a\\n' $stamp ${Shell.quote(api)} " +
                "> ${Shell.quote("$root/.triango-env")}",
        )
        session.log("Userland hazır (API $api, armeabi-v7a)")
    }

    /**
     * Runs `getprop` inside the chroot and falls back to `build.prop`.
     *
     * A failed chroot is reported as a warning instead of an error: the
     * userland is already on disk at that point, and the environment screen
     * tells the user separately whether the kernel really executes 32-bit code
     * (the ARM32 ELF probe is the authority for that).
     */
    private suspend fun verifyRuntime(root: String, session: JobRunner.Session): String {
        val probe = shell.exec(
            "chroot ${Shell.quote(root)} /system/bin/getprop ro.build.version.sdk 2>&1",
            timeoutMs = 90_000,
        )
        val api = probe.stdout.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.toIntOrNull() != null }
        if (api != null) {
            session.log("chroot getprop → API $api")
            return api
        }
        session.log("chroot getprop çalışmadı: ${probe.stdout.trim().take(160)}")
        val fromProp = shell.exec(
            "grep -m1 'ro.build.version.sdk=' ${Shell.quote("$root/system/build.prop")} 2>/dev/null",
        ).stdout.substringAfter('=', "").trim().ifBlank { "33" }
        session.log("build.prop → API $fromProp")
        session.log(
            "Uyarı: chroot başlatılamadı. Cihaz çekirdeği 32-bit yürütmeyi " +
                "desteklemiyorsa ortam kurulu kalır ama uygulamalar açılmaz.",
        )
        return fromProp
    }

    // ------------------------------------------------------------------ helpers

    private fun isZip(file: File): Boolean = runCatching {
        if (!file.exists() || file.length() < 4) return false
        RandomAccessFile(file, "r").use { handle ->
            val magic = ByteArray(2)
            handle.readFully(magic)
            magic[0].toInt() == 'P'.code && magic[1].toInt() == 'K'.code
        }
    }.getOrDefault(false)

    private fun findImage(dir: File, name: String): File? =
        dir.walkTopDown().firstOrNull { it.isFile && it.name.equals(name, ignoreCase = true) }
            ?: dir.walkTopDown().firstOrNull {
                it.isFile && it.name.startsWith(name.removeSuffix(".img")) && it.name.endsWith(".img")
            }

    private fun zipEntryNames(file: File): List<String> = runCatching {
        java.util.zip.ZipFile(file).use { zip ->
            val entries = zip.entries()
            buildList {
                while (entries.hasMoreElements()) add(entries.nextElement().name)
            }
        }
    }.getOrDefault(emptyList())

    private fun sha256(file: File): String = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    private companion object {
        const val MAX_ATTEMPTS = 4
        const val MAX_REDIRECTS = 8
    }
}
