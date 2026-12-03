package com.triango.mualiy.larp.arm.core.backup

import android.content.Context
import com.triango.mualiy.larp.arm.core.env.envCommand
import com.triango.mualiy.larp.arm.core.env.envPath
import com.triango.mualiy.larp.arm.core.model.ArchiveFormat
import com.triango.mualiy.larp.arm.core.model.BackupEntry
import com.triango.mualiy.larp.arm.core.model.PackageInfo
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import com.triango.mualiy.larp.arm.core.job.JobRunner
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Backs up and restores the private data of an application inside the Triango
 * environment.
 *
 * Layout of the backup folder (all plain files owned by root, nothing outside
 * the app's own data):
 *
 * ```
 * <backupRoot>/<package>/<timestamp>-<format>/
 *     data.tar.gz     ← /data/data/<package> (owner/uid preserved)
 *     meta.properties  ← label, version, abi, timestamp, size
 *     app.apk          ← optional copy of the installed APK
 * ```
 *
 * UID/GID are preserved by tar, which matters because Android enforces the
 * per-app uid on the data directory; restoring as root keeps SELinux labels
 * through `restorecon` on the destination paths.
 */
class BackupRepository(
    private val context: Context,
    private val shell: RootShell,
    private val settingsProvider: () -> TriangoSettings,
) {

    fun backupDir(settings: TriangoSettings = settingsProvider()): File =
        File(settings.backupRoot)

    suspend fun list(): List<BackupEntry> = withContext(Dispatchers.IO) {
        val root = backupDir()
        if (!root.exists()) return@withContext emptyList()
        root.listFiles().orEmpty().flatMap { pkgDir ->
            pkgDir.listFiles().orEmpty().mapNotNull { run ->
                val meta = File(run, META)
                if (!meta.exists()) return@mapNotNull null
                val props = readMeta(meta)
                val data = File(run, "data.tar.gz").takeIf { it.exists() }
                    ?: File(run, "data.tar").takeIf { it.exists() }
                BackupEntry(
                    id = run.name,
                    packageName = props["packageName"] ?: pkgDir.name,
                    label = props["label"] ?: pkgDir.name.substringAfterLast('.'),
                    createdAt = props["createdAt"]?.toLongOrNull() ?: run.lastModified(),
                    sizeBytes = props["sizeBytes"]?.toLongOrNull() ?: data?.length() ?: 0L,
                    archivePath = (data ?: meta).absolutePath,
                    includedApk = File(run, "app.apk").exists(),
                    abi = props["abi"].orEmpty(),
                    versionName = props["versionName"],
                    format = props["format"] ?: ArchiveFormat.TAR_GZ,
                    notes = props["notes"].orEmpty(),
                )
            }
        }.sortedByDescending { it.createdAt }
    }

    /**
     * Creates a backup.  Runs inside a [JobRunner.Session] so the UI can show
     * the steps; throws [com.triango.mualiy.larp.arm.core.job.JobFailure] on
     * error.
     */
    suspend fun backup(
        pkg: PackageInfo,
        includeApk: Boolean,
        session: JobRunner.Session,
    ): BackupEntry = withContext(Dispatchers.IO) {
        val settings = settingsProvider()
        val stamp = System.currentTimeMillis()
        val dir = File(File(settings.backupRoot, pkg.packageName), stamp.toString())

        session.step(0, pkg.packageName)
        val mkdir = shell.exec(
            "mkdir -p ${Shell.quote(dir.absolutePath)} && chmod 0700 ${Shell.quote(dir.absolutePath)}",
        )
        if (!mkdir.ok) session.fail("Yedek klasörü oluşturulamadı: ${mkdir.firstError()}")
        session.log("Hedef: ${dir.absolutePath}")

        session.step(1, "veri okunuyor")
        val dataDir = settings.envPath("/data/data/${pkg.packageName}")
        val dataParent = dataDir.substringBeforeLast('/')
        val archive = File(dir, "data.tar.gz")
        val tarCmd = buildString {
            append("cd ${Shell.quote(dataParent)} && ")
            append("tar -czf ${Shell.quote(archive.absolutePath)} ${Shell.quote(pkg.packageName)}")
        }
        val tar = shell.exec(settings.envCommand(tarCmd), timeoutMs = 20 * 60_000)
        if (!tar.ok) session.fail("Veri arşivlenemedi: ${tar.firstError()}")
        session.log("Veri arşivi: ${Shell.humanBytes(archive.length())}")

        session.step(2)
        if (includeApk && pkg.apkPaths.isNotEmpty()) {
            val target = File(dir, "apk")
            shell.exec("mkdir -p ${Shell.quote(target.absolutePath)}")
            val copy = shell.exec(
                pkg.apkPaths.mapIndexed { index, path ->
                    val name = if (index == 0) "base.apk" else "split_$index.apk"
                    "cp ${Shell.quote(path)} ${Shell.quote(File(target, name).absolutePath)}"
                }.joinToString(" ; "),
                timeoutMs = 5 * 60_000,
            )
            if (!copy.ok) session.log("APK kopyalanamadı: ${copy.firstError()}")
        } else {
            session.log("APK arşive eklenmedi")
        }

        session.step(3)
        val total = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val meta = """
            packageName=${pkg.packageName}
            label=${pkg.label}
            versionName=${pkg.versionName.orEmpty()}
            createdAt=$stamp
            sizeBytes=$total
            abi=${pkg.abi}
            format=${ArchiveFormat.TAR_GZ}
            notes=Triango neutral backup
        """.trimIndent()
        val metaFile = File(dir, META)
        metaFile.writeText(meta)
        shell.exec("chmod 0600 ${Shell.quote(metaFile.absolutePath)}")
        session.step(4, Shell.humanBytes(total))
        session.log("Yedek hazır: ${Shell.humanBytes(total)}")

        BackupEntry(
            id = dir.name,
            packageName = pkg.packageName,
            label = pkg.label,
            createdAt = stamp,
            sizeBytes = total,
            archivePath = archive.absolutePath,
            includedApk = File(dir, "apk").exists(),
            abi = pkg.abi,
            versionName = pkg.versionName,
            format = ArchiveFormat.TAR_GZ,
        )
    }

    /** Restores [entry] over the live data of [pkg]. */
    suspend fun restore(
        entry: BackupEntry,
        pkg: PackageInfo,
        session: JobRunner.Session,
    ) = withContext(Dispatchers.IO) {
        val settings = settingsProvider()
        session.step(0, pkg.packageName)
        val stop = shell.exec(settings.envCommand("am force-stop ${Shell.quote(pkg.packageName)}"))
        session.log(if (stop.ok) "Uygulama durduruldu" else "Durdurma uyarısı: ${stop.firstError()}")

        session.step(1)
        val dataRoot = settings.envPath("/data/data")
        val target = "$dataRoot/${pkg.packageName}"
        val root = shell.exec("ls -Z ${Shell.quote(target)} | head -1")
        session.log("Hedef: $target (${root.stdout.trim().ifBlank { "yok" }})")

        session.step(2, "arşiv açılıyor")
        val extract = shell.exec(
            "cd ${Shell.quote(dataRoot)} && tar -xzf ${Shell.quote(entry.archivePath)}",
            timeoutMs = 30 * 60_000,
        )
        if (!extract.ok) session.fail("Yedek açılamadı: ${extract.firstError()}")

        session.step(3, "sahiplik onarılıyor")
        val fix = shell.exec(
            buildString {
                append("chown -R $(stat -c %u:%g ${Shell.quote(target)}) ${Shell.quote(target)} ; ")
                append("chmod 0771 ${Shell.quote(target)} ; ")
                append("restorecon -RF ${Shell.quote(target)}")
            },
            timeoutMs = 10 * 60_000,
        )
        if (!fix.ok) session.log("Sahiplik/etiket onarımı uyarısı: ${fix.firstError()}")

        session.step(4)
        val ok = shell.exec("test -d ${Shell.quote(target)} && echo ok")
        if (!ok.stdout.contains("ok")) session.fail("Geri yükleme doğrulanamadı")
        session.log("Geri yükleme tamamlandı")
    }

    suspend fun delete(entry: BackupEntry): Boolean = withContext(Dispatchers.IO) {
        val dir = entry.file.parentFile ?: return@withContext false
        val r = shell.exec("rm -rf ${Shell.quote(dir.absolutePath)}")
        r.ok
    }

    /** Copies an existing archive into a user-visible folder for sharing. */
    suspend fun exportArchive(entry: BackupEntry): File? = withContext(Dispatchers.IO) {
        val out = File(context.getExternalFilesDir("backups"), entry.file.name)
        out.parentFile?.mkdirs()
        runCatching { entry.file.copyTo(out, overwrite = true) }.getOrNull()
    }

    private fun readMeta(file: File): Map<String, String> =
        runCatching {
            file.readLines().mapNotNull { line ->
                if ('=' !in line) return@mapNotNull null
                line.substringBefore('=') to line.substringAfter('=')
            }.toMap()
        }.getOrDefault(emptyMap())

    private companion object {
        const val META = "meta.properties"
    }
}
