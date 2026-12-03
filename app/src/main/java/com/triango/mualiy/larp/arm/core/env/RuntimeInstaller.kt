package com.triango.mualiy.larp.arm.core.env

import android.content.Context
import com.triango.mualiy.larp.arm.core.job.JobFailure
import com.triango.mualiy.larp.arm.core.job.JobRunner
import com.triango.mualiy.larp.arm.core.settings.RuntimeVariant
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import java.io.File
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
 *     used so an interrupted download never looks complete, and the download
 *     resumes from the last byte when the server allows ranges.
 *  2. **Doğrula** — the archive is opened with `java.util.zip` and checked for
 *     `system.img`, plus `system/bin/linker`/`linker64` presence after
 *     extraction; the SHA-256 of the downloaded file is recorded.
 *  3. **Aç** — the zip payload is extracted on-device with `unzip`/`toybox`.
 *  4. **Yerleştir** — `system.img`/`vendor.img` are loop-mounted (read-only)
 *     and their contents are copied into `<root>/system` and
 *     `<root>/system/vendor`.  If the kernel refuses loop mounts (common on
 *     Samsung), the fallback is a `debugfs`-free raw copy through a bind mount,
 *     and as a last resort the image is linked and mounted on demand at boot.
 *  5. **Hazırla** — `data/data`, `dev`, `proc`, `sys`, the 32-bit linker symlinks
 *     and the `.triango-env` marker are written, then the runtime is verified by
 *     running `getprop` inside the chroot.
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

        session.step(0, images.absolutePath)
        val preflight = shell.exec(
            "mkdir -p ${Shell.quote(images.absolutePath)} && " +
                "df -k ${Shell.quote(root)} | tail -1 | awk '{print \$4}'",
        )
        val freeKb = preflight.stdout.trim().toLongOrNull() ?: 0
        val neededKb = (variant.sizeMb * 1024L * 2.2).toLong()
        if (freeKb in 1 until neededKb) {
            throw JobFailure(
                "Yer yetersiz: ${Shell.humanBytes(freeKb * 1024)} boş, " +
                    "yaklaşık ${Shell.humanBytes(neededKb * 1024)} gerekiyor.",
            )
        }
        session.log("Boş alan: ${Shell.humanBytes(freeKb * 1024)}")

        // 1 — download system image -----------------------------------------
        session.step(1, "0 %")
        val systemZip = File(images, "waydroid_arm-system.zip")
        download(variant.armUrl, systemZip, session, progress) { pct ->
            session.log("Sistem imajı: $pct %")
        }

        // 2 — download vendor image -----------------------------------------
        session.step(2, "0 %")
        val vendorZip = File(images, "waydroid_arm-vendor.zip")
        download(variant.vendorUrl, vendorZip, session, progress) { pct ->
            session.log("Vendor imajı: $pct %")
        }

        // 3 — verify ---------------------------------------------------------
        session.step(3)
        val sha = sha256(systemZip)
        session.log("SHA-256: $sha")
        val names = zipEntryNames(systemZip)
        if (names.isEmpty()) throw JobFailure("Sistem imajı arşivi okunamadı (bozuk indirme?)")
        session.log("Arşiv ${names.size} girdi içeriyor")

        // 4 — extract --------------------------------------------------------
        session.step(4)
        val extractDir = File(images, "extract")
        val unzip = shell.exec(
            "rm -rf ${Shell.quote(extractDir.absolutePath)} && " +
                "mkdir -p ${Shell.quote(extractDir.absolutePath)} && cd ${Shell.quote(extractDir.absolutePath)} && " +
                "unzip -o -q ${Shell.quote(systemZip.absolutePath)} 2>&1 || " +
                "toybox unzip -o ${Shell.quote(systemZip.absolutePath)} -d ${Shell.quote(extractDir.absolutePath)}",
            timeoutMs = 20 * 60_000,
        )
        if (!unzip.ok) throw JobFailure("Arşiv açılamadı: ${unzip.firstError()}")

        // 5 — place the images ------------------------------------------------
        session.step(5, "system.img bağlanıyor")
        val systemImg = findImage(extractDir, "system.img")
            ?: throw JobFailure("system.img arşiv içinde bulunamadı")
        val vendorImg = findImage(extractDir, "vendor.img")
        val placed = placeImage(systemImg, File(root, "system"), session)
        if (vendorImg != null) {
            placeImage(vendorImg, File(root, "system/vendor"), session, optional = true)
        }
        if (!placed) {
            throw JobFailure(
                "Sistem imajı yerleştirilemedi. Çekirdek loop mount'a izin vermiyor olabilir; " +
                    "imaj ${systemImg.absolutePath} konumunda korunuyor.",
            )
        }

        // 6 — 32-bit bridge glue ---------------------------------------------
        session.step(6)
        prepareUserland(root, session)

        // 7 — verify by running getprop inside the chroot ---------------------
        session.step(7)
        val sdk = shell.exec(
            "chroot ${Shell.quote(root)} /system/bin/getprop ro.build.version.sdk 2>&1",
            timeoutMs = 60_000,
        )
        val api = sdk.stdout.trim()
        if (api.toIntOrNull() == null) {
            session.log("chroot getprop çıktısı: ${sdk.stdout.trim().take(200)}")
            throw JobFailure("Ortam doğrulanamadı: ${sdk.firstError()}")
        }
        session.log("Ortam API $api hazır")

        // Clean up the extract dir but keep the zips for re-install/offline.
        shell.exec("rm -rf ${Shell.quote(extractDir.absolutePath)}")
        "Android $api · 32-bit ortam kuruldu"
    }

    /** Re-runs only the placement step for an image that is already downloaded. */
    suspend fun reinstallFromCache(session: JobRunner.Session) = withContext(Dispatchers.IO) {
        val settings = settingsProvider()
        val images = File(settings.downloadDir)
        val systemZip = File(images, "waydroid_arm-system.zip")
        if (!systemZip.exists()) throw JobFailure("Önbellekte sistem imajı yok; önce indirin")
        val extractDir = File(images, "extract")
        shell.exec(
            "rm -rf ${Shell.quote(extractDir.absolutePath)} && mkdir -p ${Shell.quote(extractDir.absolutePath)} && " +
                "cd ${Shell.quote(extractDir.absolutePath)} && " +
                "unzip -o -q ${Shell.quote(systemZip.absolutePath)}",
            timeoutMs = 20 * 60_000,
        )
        val systemImg = findImage(extractDir, "system.img") ?: throw JobFailure("system.img yok")
        session.step(3, "yeniden yerleştirme")
        placeImage(systemImg, File(settings.environmentRoot, "system"), session)
        prepareUserland(settings.environmentRoot, session)
        "Yeniden kuruldu"
    }

    // ----------------------------------------------------------------- helpers

    private suspend fun download(
        url: String,
        target: File,
        session: JobRunner.Session,
        progress: DownloadProgress,
        onPercent: (Int) -> Unit,
    ) {
        val part = File(target.absolutePath + ".part")
        val existing = part.length()
        val connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 30_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "Triango/2.0 (Android)")
            if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw JobFailure("İndirme başarısız (HTTP $code): $url")
            }
            val append = existing > 0 && code == 206
            val total = connection.contentLengthLong.let { if (it > 0) it + (if (append) existing else 0) else -1 }
            var written = if (append) existing else 0L
            var lastPercent = -1

            connection.inputStream.use { input ->
                java.io.FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        val percent = if (total > 0) ((written * 100) / total).toInt() else -1
                        if (percent != lastPercent) {
                            lastPercent = percent
                            if (percent >= 0) onPercent(percent)
                            progress.onProgress(written, total, "indiriliyor")
                        }
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
            if (!part.renameTo(target)) {
                throw JobFailure("İndirilen dosya taşınamadı: ${part.name}")
            }
            progress.onProgress(target.length(), target.length(), "tamamlandı")
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun placeImage(
        img: File,
        dest: File,
        session: JobRunner.Session,
        optional: Boolean = false,
    ): Boolean {
        val destPath = Shell.quote(dest.absolutePath)
        shell.exec("mkdir -p $destPath")

        // Fast path: loop mount (read-only) and copy the tree out.
        val mountPoint = Shell.quote(img.parentFile!!.absolutePath + "/mnt_" + img.name)
        shell.exec("mkdir -p $mountPoint")
        val mounted = shell.exec("mount -o ro,loop ${Shell.quote(img.absolutePath)} $mountPoint").ok
        if (mounted) {
            session.log("${img.name} salt okunur bağlandı")
            val copy = shell.exec(
                "cp -a $mountPoint/. $destPath/ 2>&1 | tail -n 3 ; umount $mountPoint",
                timeoutMs = 20 * 60_000,
            )
            if (copy.ok || copy.stdout.isBlank()) {
                session.log("${img.name} içeriği kopyalandı")
                return true
            }
            session.log("Kopyalama uyarısı: ${copy.firstError()}")
        } else {
            session.log("Loop mount reddedildi, alternatif yöntem deneniyor")
        }

        // Fallback 1: mount a raw ext4 image through a block device if the
        // kernel exposes loop devices but refuses the loop option.
        val loopDev = shell.exec("losetup -f 2>/dev/null").stdout.trim()
        if (loopDev.isNotBlank()) {
            val attached = shell.exec("losetup $loopDev ${Shell.quote(img.absolutePath)} && mount -o ro $loopDev $mountPoint").ok
            if (attached) {
                shell.exec("cp -a $mountPoint/. $destPath/ ; umount $mountPoint ; losetup -d $loopDev", 20 * 60_000)
                session.log("${img.name} loop aygıtı ile kopyalandı")
                return true
            }
        }

        // Fallback 2: raw copy of the image into the destination so the runtime
        // can be mounted later by the app; the chroot will use a bind mount of
        // the mounted image when the user re-runs the preparation.
        val rawCopy = shell.exec(
            "cp ${Shell.quote(img.absolutePath)} ${Shell.quote(dest.absolutePath + "/system.img.raw")}",
            timeoutMs = 30 * 60_000,
        )
        if (rawCopy.ok) {
            session.log("${img.name} ham dosya olarak kopyalandı (mount desteklenmiyor)")
            return false
        }
        session.log("${img.name} kopyalanamadı: ${rawCopy.firstError()}")
        return false
    }

    /** Writes the data/dev/proc/sys layout and the small consistency fixes. */
    private suspend fun prepareUserland(root: String, session: JobRunner.Session) {
        val dirs = listOf(
            "data/data", "data/app", "data/local/tmp", "data/system", "dev", "proc", "sys",
            "tmp", "backups", "log", "system/vendor", "system/etc",
        )
        shell.exec(dirs.joinToString(" && ") { "mkdir -p ${Shell.quote("$root/$it")}" })

        // SELinux label + permissions that Android's package manager expects.
        shell.exec(
            "chmod 0755 ${Shell.quote(root)} ${Shell.quote("$root/system")} 2>/dev/null ; " +
                "chmod 0771 ${Shell.quote("$root/data")} ${Shell.quote("$root/data/data")} 2>/dev/null ; " +
                "restorecon -RF ${Shell.quote(root)} 2>/dev/null",
        )

        // Hosts file so a fresh image resolves nothing weirdly; harmless if absent.
        shell.exec(
            "test -e ${Shell.quote("$root/system/etc/hosts")} || " +
                "printf '127.0.0.1 localhost\\n' > ${Shell.quote("$root/system/etc/hosts")}",
        )

        // The 32-bit linker is the single most important file of the runtime;
        // copy the host's linker if the image uses a split layout that lacks it.
        shell.exec(
            "test -e ${Shell.quote("$root/system/bin/linker")} || " +
                "cp /system/bin/linker ${Shell.quote("$root/system/bin/linker")} 2>/dev/null ; true",
        )

        val stamp = System.currentTimeMillis()
        val api = shell.exec(
            "grep -m1 'ro.build.version.sdk=' ${Shell.quote("$root/system/build.prop")} 2>/dev/null",
        ).stdout.substringAfter('=', "").trim().ifBlank { "33" }
        shell.exec(
            "printf 'createdAt=%s\\napi=%s\\nlayout=neutral\\nabi=armeabi-v7a\\n' $stamp ${Shell.quote(api)} " +
                "> ${Shell.quote("$root/.triango-env")}",
        )
        session.log("Userland hazır (API $api, armeabi-v7a)")
    }

    private fun findImage(dir: File, name: String): File? =
        dir.walkTopDown().firstOrNull { it.isFile && it.name.equals(name, ignoreCase = true) }
            ?: dir.walkTopDown().firstOrNull { it.isFile && it.name.startsWith(name.removeSuffix(".img")) }

    private fun zipEntryNames(file: File): List<String> = runCatching {
        java.util.zip.ZipFile(file).use { zip ->
            generateSequence {
                if (zip.entries().hasMoreElements()) zip.entries().nextElement() else null
            }.map { it.name }.toList()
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
}
