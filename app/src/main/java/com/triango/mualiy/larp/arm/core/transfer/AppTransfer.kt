package com.triango.mualiy.larp.arm.core.transfer

import android.content.Context
import com.triango.mualiy.larp.arm.core.env.envCommand
import com.triango.mualiy.larp.arm.core.env.envPath
import com.triango.mualiy.larp.arm.core.job.JobFailure
import com.triango.mualiy.larp.arm.core.job.JobRunner
import com.triango.mualiy.larp.arm.core.model.PackageInfo
import com.triango.mualiy.larp.arm.core.model.TransferMethod
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Moves an application from the host system into the 32-bit Triango world.
 *
 * Two clearly separated methods:
 *
 *  1. [TransferMethod.Apk] — the installed APK (plus every split) is copied into
 *     the Triango staging directory and re-installed with `pm install`.  No app
 *     data is touched, which makes it the safe default.
 *  2. [TransferMethod.MainSystem] — same as (1) plus the host `/data/data/<pkg>`
 *     directory, copied over the Triango data directory afterwards
 *     (`cp -a` + `restorecon`), keeping logins, databases and preferences.
 *
 * Before either method runs the ABI is checked: an app that only ships 64-bit
 * native libraries cannot run inside a 32-bit Android 13, so the transfer is
 * refused with a precise explanation instead of failing later at launch.
 */
class AppTransfer(
    private val context: Context,
    private val shell: RootShell,
    private val settingsProvider: () -> TriangoSettings,
) {

    fun steps(method: TransferMethod): List<String> = when (method) {
        TransferMethod.Apk -> listOf(
            "ABI denetimi",
            "APK kopyalanıyor",
            "Triango paket yöneticisine devrediliyor",
            "Kurulum doğrulanıyor",
        )

        TransferMethod.MainSystem -> listOf(
            "ABI denetimi",
            "APK kopyalanıyor",
            "Triango paket yöneticisine devrediliyor",
            "Uygulama durduruluyor",
            "Ana sistem verisi kopyalanıyor",
            "Sahiplik ve etiket onarımı",
            "Kurulum doğrulanıyor",
        )
    }

    suspend fun transfer(
        pkg: PackageInfo,
        method: TransferMethod,
        session: JobRunner.Session,
    ): Unit = withContext(Dispatchers.IO) {
        val settings = settingsProvider()
        val staging = File(settings.environmentRoot, "tmp/transfer/${pkg.packageName}")
        val apkCount = pkg.apkPaths.size

        // 1 — ABI check -------------------------------------------------------
        session.step(0, pkg.abi.ifBlank { "bilinmiyor" })
        if (apkCount == 0) throw JobFailure("APK yolu bulunamadı")
        if (is64BitOnly(pkg)) {
            throw JobFailure(
                "Bu uygulama yalnızca 64-bit yerel kütüphane içeriyor (${pkg.abi}). " +
                    "Triango ortamı 32-bit olduğu için çalıştırılamaz.",
            )
        }

        // 2 — stage the APK(s) ------------------------------------------------
        session.step(1, "$apkCount dosya")
        val prep = shell.exec(
            buildString {
                append("rm -rf ").append(Shell.quote(staging.absolutePath)).append(" && ")
                append("mkdir -p ").append(Shell.quote(staging.absolutePath)).append(" && ")
                append(
                    pkg.apkPaths.mapIndexed { index, path ->
                        val name = if (index == 0) "base.apk" else "split_$index.apk"
                        "cp ${Shell.quote(path)} ${Shell.quote(File(staging, name).absolutePath)}"
                    }.joinToString(" && "),
                )
            },
            timeoutMs = 5 * 60_000,
        )
        if (!prep.ok) throw JobFailure("APK kopyalanamadı: ${prep.firstError()}")
        shell.exec("chown -R 0:0 ${Shell.quote(staging.absolutePath)} ; chmod -R 0644 ${Shell.quote(staging.absolutePath)}")

        // 3 — install ---------------------------------------------------------
        session.step(2)
        val install = if (apkCount == 1) {
            shell.exec(
                settings.envCommand("pm install -r -d ${Shell.quote(File(staging, "base.apk").absolutePath)}"),
                timeoutMs = 10 * 60_000,
            )
        } else {
            installSplits(settings, staging, session)
        }
        session.log(install.stdout.trim().take(500))
        if (!install.ok || install.stdout.contains("Failure")) {
            cleanup(staging, session)
            throw JobFailure("Kurulum başarısız: ${install.firstError()}")
        }

        if (method == TransferMethod.Apk) {
            session.step(3)
            cleanup(staging, session)
            session.log("APK aktarımı tamamlandı")
            return@withContext
        }

        // 4 — stop the fresh install before the data swap ----------------------
        session.step(3, "veri taşınıyor")
        val stop = shell.exec(settings.envCommand("am force-stop ${Shell.quote(pkg.packageName)}"))
        session.log(if (stop.ok) "Uygulama durduruldu" else "Durdurma uyarısı: ${stop.firstError()}")

        // 5 — copy /data/data -------------------------------------------------
        session.step(4)
        val hostData = "/data/data/${pkg.packageName}"
        val envData = settings.envPath(hostData)
        val copy = shell.exec(
            "rm -rf ${Shell.quote(envData)} && cp -a ${Shell.quote(hostData)} ${Shell.quote(settings.envPath("/data/data/"))}",
            timeoutMs = 20 * 60_000,
        )
        if (!copy.ok) {
            cleanup(staging, session)
            throw JobFailure("Veri kopyalanamadı: ${copy.firstError()}")
        }
        val du = shell.exec("du -sh ${Shell.quote(envData)}").stdout.trim()
        session.log("Kopyalanan veri: ${du.ifBlank { "?" }}")

        // 6 — ownership / SELinux label repair ---------------------------------
        session.step(5)
        val fix = shell.exec(
            buildString {
                append("chown -R $(stat -c %u:%g ").append(Shell.quote(envData)).append(") ")
                append(Shell.quote(envData)).append(" ; ")
                append("chmod 0771 ").append(Shell.quote(envData)).append(" ; ")
                append("restorecon -RF ").append(Shell.quote(envData))
            },
            timeoutMs = 10 * 60_000,
        )
        if (!fix.ok) session.log("Onarım uyarısı: ${fix.firstError()}")

        // 7 — verify ----------------------------------------------------------
        session.step(6)
        val verify = shell.exec(settings.envCommand("pm path ${Shell.quote(pkg.packageName)}"))
        cleanup(staging, session)
        if (!verify.stdout.contains("package:")) throw JobFailure("Kurulum doğrulanamadı")
        session.log("Ana sistem aktarımı tamamlandı")
    }

    /**
     * Split-aware install: `pm install-create` → `install-write` per file →
     * `install-commit`.  The session id is parsed from the create output rather
     * than assumed, because `pm` prints it as `Success: created install session
     * [1234567]`.
     */
    private suspend fun installSplits(
        settings: TriangoSettings,
        staging: File,
        session: JobRunner.Session,
    ): com.triango.mualiy.larp.arm.core.shell.ShellResult {
        val files = staging.listFiles { f -> f.extension == "apk" }?.sortedBy { it.name }.orEmpty()
        val total = files.sumOf { it.length() }
        val create = shell.exec(
            settings.envCommand("pm install-create -r -d -S $total"),
            timeoutMs = 5 * 60_000,
        )
        val sessionId = Regex("\\[(\\d+)]").find(create.stdout)?.groupValues?.get(1)
            ?: throw JobFailure("Kurulum oturumu açılamadı: ${create.firstError()}")
        session.log("Oturum: $sessionId")
        files.forEach { file ->
            val write = shell.exec(
                settings.envCommand(
                    "pm install-write -S ${file.length()} $sessionId ${Shell.quote(file.name)} ${Shell.quote(file.absolutePath)}",
                ),
                timeoutMs = 5 * 60_000,
            )
            session.log("${file.name}: ${write.stdout.trim().ifBlank { write.firstError() }}")
        }
        return shell.exec(settings.envCommand("pm install-commit $sessionId"), timeoutMs = 10 * 60_000)
    }

    private suspend fun cleanup(staging: File, session: JobRunner.Session) {
        shell.exec("rm -rf ${Shell.quote(staging.absolutePath)}")
        session.log("Geçici dosyalar temizlendi")
    }

    /** True when the APK carries native code for 64-bit only. */
    private fun is64BitOnly(pkg: PackageInfo): Boolean {
        val abi = pkg.abi.lowercase()
        if (abi.isBlank()) return false
        return abi in setOf("arm64-v8a", "x86_64", "arm64") && !pkg.apkPaths.any { "armeabi" in it }
    }
}
