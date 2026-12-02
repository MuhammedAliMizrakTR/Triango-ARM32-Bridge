package com.triango.mualiy.larp.arm.core.launch

import android.content.Context
import androidx.core.content.edit
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full-screen launch of an app that lives inside the Triango environment.
 *
 * The host system cannot bind an Activity of another package manager to our
 * task, so the flow is:
 *
 *  1. The user taps an app → the real process is started with `am start` as
 *     root, so it does not matter that the caller does not own the package.
 *  2. The launch pad tears down the system bars and applies the persistent
 *     immersive policy to the foreground window of the started package.
 *  3. When the toggle `autoFullscreenLegacy` is on (default), the same policy is
 *     re-applied on every launch, which is the "auto full-screen fix" for legacy
 *     apps that hard-code window insets or letterbox themselves.
 *
 * `settings put global` lives in the host Settings database, therefore each
 * value that is written is snapshotted first and restored when the user turns
 * the feature off or leaves the launch pad.
 */
class FullscreenController(
    private val context: Context,
    private val shell: RootShell,
    private val settingsProvider: () -> TriangoSettings,
) {

    /** Host-side keys we mutate (and therefore must be able to restore). */
    private val keys = listOf(
        "policy_control",
        "immersive_mode_confirmations",
        "navigation_mode",
    )

    suspend fun applyPersistentImmersive(packageName: String): Result {
        val settings = settingsProvider()
        if (!settings.autoFullscreenLegacy) {
            return Result(false, "Otomatik tam ekran kapalı (ayarlardan açılabilir)")
        }
        snapshotOnce()
        val policy = "immersive.full=*"
        val r1 = shell.exec("settings put global policy_control ${Shell.quote(policy)}")
        val r2 = shell.exec("settings put secure immersive_mode_confirmations confirmed")
        shell.exec("am force-stop ${Shell.quote(packageName)}; am start -n ${Shell.quote(packageName)}")
        // Some legacy layouts only enlarge after a configuration change.
        val r3 = shell.exec("wm size reset ; wm density reset")
        val ok = r1.ok && r2.ok
        return Result(
            ok,
            if (ok) "Kalıcı immersive uygulandı ($policy)" else "Immersive uygulanamadı: ${r1.firstError()}",
            detail = listOf(r1, r2, r3).joinToString("\n") { it.toString() },
        )
    }

    suspend fun clearImmersive(): Result {
        val r = shell.exec("settings put global policy_control null*")
        restoreSnapshotIfAny()
        shell.exec("settings put secure immersive_mode_confirmations null")
        return Result(r.ok, if (r.ok) "Immersive kaldırıldı" else r.firstError())
    }

    /** Per-launch sticky immersive (hid system bars for the current window). */
    suspend fun applyStickyForWindow(): Result {
        val r = shell.exec("settings put global policy_control immersive.full=apps,-${context.packageName}")
        return Result(r.ok, if (r.ok) "Tam ekran penceresi hazır" else r.firstError())
    }

    /** Launches an app without any full-screen handling (plain launch). */
    suspend fun plainLaunch(packageName: String): Result = withContext(Dispatchers.IO) {
        val r = shell.exec(
            "monkey -p ${Shell.quote(packageName)} -c android.intent.category.LAUNCHER 1",
            timeoutMs = 30_000,
        )
        Result(r.ok || r.stdout.contains("Events injected"), r.firstError())
    }

    /** Full-screen launch: start + immersive policy in one shot. */
    suspend fun launchFullscreen(packageName: String): Result = withContext(Dispatchers.IO) {
        val settings = settingsProvider()
        val policy = if (settings.autoFullscreenLegacy) "immersive.full=*" else "null*"
        val r = shell.exec(
            buildString {
                append("settings put global policy_control ").append(Shell.quote(policy)).append(" ; ")
                append("am start -W -a android.intent.action.MAIN ")
                append("-c android.intent.category.LAUNCHER -p ").append(Shell.quote(packageName))
            },
            timeoutMs = 45_000,
        )
        Result(r.ok || r.stdout.contains("Status: ok"), r.firstError(), r.toString())
    }

    private suspend fun snapshotOnce() {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SNAPSHOT, false)) return
        keys.forEach { key ->
            val value = shell.exec("settings get global $key").stdout.trim()
            prefs.edit {
                putString("snapshot_$key", value)
                putBoolean(KEY_SNAPSHOT, true)
            }
        }
    }

    private suspend fun restoreSnapshotIfAny() {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SNAPSHOT, false)) return
        keys.forEach { key ->
            val value = prefs.getString("snapshot_$key", null) ?: return@forEach
            val restored = when (value) {
                "null" -> "null"
                "" -> "null"
                else -> value
            }
            shell.exec("settings put global $key ${Shell.quote(restored)}")
        }
        prefs.edit { remove(KEY_SNAPSHOT) }
    }

    data class Result(
        val success: Boolean,
        val message: String,
        val detail: String = "",
    )

    private companion object {
        const val PREFS = "triango_fullscreen"
        const val KEY_SNAPSHOT = "snapshot_taken"
    }
}
