package com.triango.mualiy.larp.arm.core.pkg

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import com.triango.mualiy.larp.arm.core.env.envCommand
import com.triango.mualiy.larp.arm.core.job.JobFailure
import com.triango.mualiy.larp.arm.core.job.JobRunner
import com.triango.mualiy.larp.arm.core.model.PackageInfo
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the user picked from the system file picker. */
data class PickedApk(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    /** Package name read from the APK itself, when it could be parsed. */
    val packageName: String? = null,
    val label: String? = null,
    val versionName: String? = null,
) {
    val sizeLabel: String get() = Shell.humanBytes(sizeBytes)
}

/**
 * Installs an APK that the user selected with the system file picker into the
 * Triango environment.
 *
 * The picked `content://` URI is streamed into the app cache first (the root
 * shell cannot read SAF URIs), then copied into the Triango staging directory
 * and installed with `pm install`.  Split-APK sets picked as a folder are
 * handled by letting the user pick several files at once.
 */
class ApkInstaller(
    private val context: Context,
    private val shell: RootShell,
    private val settingsProvider: () -> TriangoSettings,
) {

    val steps: List<String> = listOf(
        "APK kopyalanıyor",
        "Paket bilgisi okunuyor",
        "Triango ortamına aktarılıyor",
        "Kuruluyor",
        "Doğrulanıyor",
    )

    /** Reads name/size/package of a picked document without copying it. */
    fun describe(uri: Uri): PickedApk {
        var name = "seçilen.apk"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        val parsed = parsePackage(uri)
        return PickedApk(
            uri = uri,
            displayName = name,
            sizeBytes = if (size > 0) size else 0L,
            packageName = parsed?.first,
            label = parsed?.second ?: name.substringBeforeLast('.'),
            versionName = parsed?.third,
        )
    }

    /** Installs [uris] (one base APK, optionally with its splits). */
    suspend fun install(
        picked: List<PickedApk>,
        session: JobRunner.Session,
    ) = withContext(Dispatchers.IO) {
        if (picked.isEmpty()) throw JobFailure("APK seçilmedi")
        val settings = settingsProvider()
        val staging = File(settings.environmentRoot, "tmp/apk-install")
        val cache = File(context.cacheDir, "apk-install")

        session.step(0, "${picked.size} dosya")
        cache.deleteRecursively()
        cache.mkdirs()
        val localFiles = picked.mapIndexed { index, apk ->
            val target = File(cache, if (index == 0) "base.apk" else "split_$index.apk")
            context.contentResolver.openInputStream(apk.uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: throw JobFailure("${apk.displayName} okunamadı")
            session.log("${apk.displayName} → ${Shell.humanBytes(target.length())}")
            target
        }

        session.step(1)
        val basePkg = picked.firstOrNull()?.packageName ?: parseFile(localFiles.first())?.first
        if (basePkg.isNullOrBlank()) {
            session.log("Paket adı okunamadı, pm install'a bırakılıyor")
        } else {
            session.log("Paket: $basePkg")
        }
        val abi = runCatching {
            context.packageManager.getPackageArchiveInfo(
                localFiles.first().absolutePath,
                PackageManager.GET_META_DATA,
            )?.applicationInfo?.nativeLibraryDir
        }.getOrNull()
        if (abi != null) session.log("ABI ipucu: $abi")

        session.step(2, staging.absolutePath)
        val push = shell.exec(
            "rm -rf ${Shell.quote(staging.absolutePath)} && mkdir -p ${Shell.quote(staging.absolutePath)} && " +
                localFiles.mapIndexed { index, file ->
                    val name = if (index == 0) "base.apk" else "split_$index.apk"
                    "cp ${Shell.quote(file.absolutePath)} ${Shell.quote(File(staging, name).absolutePath)}"
                }.joinToString(" && ") + " && " +
                "chmod -R 0644 ${Shell.quote(staging.absolutePath)} && chown -R 0:0 ${Shell.quote(staging.absolutePath)}",
        )
        if (!push.ok) throw JobFailure("APK ortama kopyalanamadı: ${push.firstError()}")

        session.step(3)
        val install = if (localFiles.size == 1) {
            shell.exec(
                settings.envCommand("pm install -r -d ${Shell.quote(File(staging, "base.apk").absolutePath)}"),
                timeoutMs = 10 * 60_000,
            )
        } else {
            installSplit(settings, staging, session)
        }
        session.log(install.stdout.trim().take(400))
        if (!install.ok || install.stdout.contains("Failure")) {
            shell.exec("rm -rf ${Shell.quote(staging.absolutePath)}")
            throw JobFailure("Kurulum başarısız: ${install.firstError()}")
        }

        session.step(4)
        if (!basePkg.isNullOrBlank()) {
            val path = shell.exec(settings.envCommand("pm path ${Shell.quote(basePkg)}"))
            if (!path.stdout.contains("package:")) throw JobFailure("Kurulum doğrulanamadı")
            session.log("Kuruldu: $basePkg")
        }
        shell.exec("rm -rf ${Shell.quote(staging.absolutePath)}")
        cache.deleteRecursively()
        "APK kuruldu"
    }

    private suspend fun installSplit(
        settings: TriangoSettings,
        staging: File,
        session: JobRunner.Session,
    ): com.triango.mualiy.larp.arm.core.shell.ShellResult {
        val files = staging.listFiles { f -> f.extension == "apk" }?.sortedBy { it.name }.orEmpty()
        val total = files.sumOf { it.length() }
        val create = shell.exec(settings.envCommand("pm install-create -r -d -S $total"), 5 * 60_000)
        val sessionId = Regex("\\[(\\d+)]").find(create.stdout)?.groupValues?.get(1)
            ?: throw JobFailure("Kurulum oturumu açılamadı: ${create.firstError()}")
        files.forEach { file ->
            shell.exec(
                settings.envCommand(
                    "pm install-write -S ${file.length()} $sessionId ${Shell.quote(file.name)} ${Shell.quote(file.absolutePath)}",
                ),
                5 * 60_000,
            )
        }
        return shell.exec(settings.envCommand("pm install-commit $sessionId"), 10 * 60_000)
    }

    /**
     * Best-effort APK parsing with the platform's own archive parser; returns
     * (packageName, label, versionName) or null when the APK is unreadable.
     */
    private fun parsePackage(uri: Uri): Triple<String, String?, String?>? = runCatching {
        val info = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        info.use {
            val archive = context.packageManager.getPackageArchiveInfo(
                uri.path ?: return null,
                PackageManager.GET_META_DATA,
            )
            archive?.let { a ->
                a.applicationInfo?.sourceDir = uri.path
                val label = a.applicationInfo?.let { ai ->
                    runCatching { context.packageManager.getApplicationLabel(ai).toString() }.getOrNull()
                }
                Triple(a.packageName, label, a.versionName)
            }
        }
    }.getOrNull()

    private fun parseFile(file: File): Triple<String, String?, String?>? = runCatching {
        val archive = context.packageManager.getPackageArchiveInfo(
            file.absolutePath,
            PackageManager.GET_META_DATA,
        ) ?: return null
        val ai = archive.applicationInfo
        ai?.sourceDir = file.absolutePath
        val label = ai?.let { runCatching { context.packageManager.getApplicationLabel(it).toString() }.getOrNull() }
        Triple(archive.packageName, label, archive.versionName)
    }.getOrNull()
}

/** Package info helper used by the picker previews. */
fun PackageInfo.installTargetLabel(): String = label.ifBlank { packageName.substringAfterLast('.') }
