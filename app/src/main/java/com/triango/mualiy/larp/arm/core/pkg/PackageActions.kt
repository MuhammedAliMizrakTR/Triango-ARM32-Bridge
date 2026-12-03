package com.triango.mualiy.larp.arm.core.pkg

import android.content.Context
import com.triango.mualiy.larp.arm.core.env.envCommand
import com.triango.mualiy.larp.arm.core.env.envPath
import com.triango.mualiy.larp.arm.core.model.ActionResult
import com.triango.mualiy.larp.arm.core.model.PackageInfo
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Destructive and semi-destructive package operations, all performed inside the
 * Triango environment only.  Nothing here can touch the host system: every
 * command is wrapped by [envCommand] and every package name is validated first
 * and quoted afterwards.
 */
class PackageActions(
    private val context: Context,
    private val shell: RootShell,
    private val settingsProvider: () -> TriangoSettings,
    private val isProtected: (String) -> Boolean,
) {

    suspend fun forceStop(pkg: PackageInfo): ActionResult {
        val r = shell.exec(settingsProvider().envCommand("am force-stop ${Shell.quote(pkg.packageName)}"))
        return if (r.ok) ActionResult(true, "${pkg.label} durduruldu")
        else ActionResult(false, "${pkg.label} durdurulamadı", r.firstError())
    }

    suspend fun clearCache(pkg: PackageInfo): ActionResult {
        val settings = settingsProvider()
        // `pm clear --cache-only` exists since Android 11 and is the only
        // supported way to drop caches without losing data.
        val pm = shell.exec(settings.envCommand("pm clear --cache-only ${Shell.quote(pkg.packageName)}"))
        if (pm.ok && pm.stdout.contains("Success", ignoreCase = true)) {
            return ActionResult(true, "${pkg.label} önbelleği silindi", "pm clear --cache-only")
        }
        val dirs = listOf("/data/data", "/data/user/0").map { "$it/${pkg.packageName}/cache" }
        val rm = shell.exec(
            dirs.joinToString(" ; ") { "rm -rf ${Shell.quote(settings.envPath(it))}/*" },
            timeoutMs = 90_000,
        )
        return if (rm.ok) {
            ActionResult(true, "${pkg.label} önbelleği silindi", "cache dizini temizlendi")
        } else {
            ActionResult(false, "${pkg.label} önbelleği silinemedi", pm.firstError() + " / " + rm.firstError())
        }
    }

    suspend fun clearData(pkg: PackageInfo): ActionResult {
        if (pkg.isProtected || isProtected(pkg.packageName)) {
            return ActionResult(false, "Korunan sistem paketi", "${pkg.packageName} verisi silinemez")
        }
        val r = shell.exec(settingsProvider().envCommand("pm clear ${Shell.quote(pkg.packageName)}"))
        return if (r.stdout.contains("Success", ignoreCase = true)) {
            ActionResult(true, "${pkg.label} verileri silindi")
        } else {
            ActionResult(false, "${pkg.label} verileri silinemedi", r.firstError())
        }
    }

    suspend fun uninstall(pkg: PackageInfo): ActionResult {
        if (pkg.isProtected || isProtected(pkg.packageName)) {
            return ActionResult(false, "Korunan sistem paketi", "${pkg.packageName} kaldırılamaz")
        }
        val r = shell.exec(
            settingsProvider().envCommand("pm uninstall --user 0 ${Shell.quote(pkg.packageName)}"),
            timeoutMs = 120_000,
        )
        return if (r.stdout.contains("Success", ignoreCase = true)) {
            ActionResult(true, "${pkg.label} kaldırıldı")
        } else {
            ActionResult(false, "${pkg.label} kaldırılamadı", r.firstError())
        }
    }

    /** Starts an app inside the environment; used by the launch pad preview. */
    suspend fun start(pkg: PackageInfo): ActionResult {
        val settings = settingsProvider()
        val direct = shell.exec(
            settings.envCommand(
                "am start -W -n ${Shell.quote(pkg.packageName)} 2>/dev/null ; " +
                    "monkey -p ${Shell.quote(pkg.packageName)} -c android.intent.category.LAUNCHER 1",
            ),
            timeoutMs = 30_000,
        )
        return if (direct.ok || direct.stdout.contains("Events injected")) {
            ActionResult(true, "${pkg.label} başlatıldı")
        } else {
            ActionResult(false, "${pkg.label} başlatılamadı", direct.firstError())
        }
    }

    /** Copies the installed APK(s) to a shareable folder. */
    suspend fun exportApk(pkg: PackageInfo): ActionResult = withContext(Dispatchers.IO) {
        if (pkg.apkPaths.isEmpty()) return@withContext ActionResult(false, "APK yolu bulunamadı")
        val out = File(context.getExternalFilesDir("exports"), pkg.packageName)
        out.mkdirs()
        val settings = settingsProvider()
        val commands = pkg.apkPaths.mapIndexed { index, path ->
            val name = if (index == 0) "${pkg.packageName}.apk" else "split_$index.apk"
            "cp ${Shell.quote(path)} ${Shell.quote(File(out, name).absolutePath)}"
        }
        val r = shell.exec(settings.envCommand(commands.joinToString(" ; ")), timeoutMs = 120_000)
        if (r.ok) ActionResult(true, "${pkg.label} APK dışa aktarıldı", out.absolutePath)
        else ActionResult(false, "APK dışa aktarılamadı", r.firstError())
    }
}
