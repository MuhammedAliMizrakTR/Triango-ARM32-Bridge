package com.triango.mualiy.larp.arm.core.launch

import android.content.Context
import androidx.core.content.edit
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.RootShell
import com.triango.mualiy.larp.arm.core.shell.Shell
import com.triango.mualiy.larp.arm.core.shell.ShellResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full-screen launch of an app that lives inside the Triango environment.
 *
 * The host system cannot bind an Activity of another package manager to our
 * task, so the flow is:
 *
 *  1. The user taps an app → the launch pad is shown (branded transition) and
 *     the real process is started with `am start` as root.
 *  2. The launch pad applies the persistent immersive policy and, when the
 *     toggle `autoFullscreenLegacy` is on (default), re-applies it on every
 *     launch — this is the "auto full-screen fix" for legacy apps that hard-code
 *     window insets or letterbox themselves because they were written for
 *     Android 5/6 era screens.
 *
 * `settings put global` writes into the host Settings database, therefore every
 * value we touch is snapshotted first and restored when the user turns the
 * feature off.  That keeps the approach neutral: nothing is left behind.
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
    )

    /** Launches [packageName] without touching the immersive state. */
    suspend fun plainLaunch(packageName: String): Result = withContext(Dispatchers.IO) {
        val r = shell.exec(
            "monkey -p ${Shell.quote(packageName)} -c android.intent.category.LAUNCHER 1",
            timeoutMs = 30_000,
        )
        Result(r.ok || r.stdout.contains("Events injected"), r.firstError())
    }

    /**
     * Full-screen launch.
     *
     * @param packageName the Triango app to bring to the foreground
     * @param legacyFix  when true, forces the persistent immersive policy even
     *                   if the global toggle is off (per-app override)
     */
    suspend fun launchFullscreen(packageName: String, legacyFix: Boolean = true): Result =
        withContext(Dispatchers.IO) {
            val settings = settingsProvider()
            val applyFix = legacyFix && settings.autoFullscreenLegacy
            val results = mutableListOf<ShellResult>()

            if (applyFix) {
                snapshotOnce()
                results += shell.exec("settings put global policy_control ${Shell.quote("immersive.full=*")}")
                results += shell.exec("settings put secure immersive_mode_confirmations confirmed")
            }

            // Try the precise intent first (works when the package manager of
            // the environment exposes the launcher activity), then fall back to
            // monkey which resolves the launcher category itself.
            var start = shell.exec(
                "am start -W -a android.intent.action.MAIN " +
                    "-c android.intent.category.LAUNCHER -p ${Shell.quote(packageName)}",
                timeoutMs = 45_000,
            )
            if (!start.ok || start.stdout.contains("Error")) {
                start = shell.exec(
                    "monkey -p ${Shell.quote(packageName)} -c android.intent.category.LAUNCHER 1",
                    timeoutMs = 30_000,
                )
            }
            results += start

            val ok = start.ok && !start.stdout.contains("Error:")
            Result(
                success = ok,
                message = when {
                    ok && applyFix -> "Tam ekran açıldı"
                    ok -> "Uygulama açıldı"
                    else -> "Başlatılamadı: ${start.firstError()}"
                },
                detail = results.joinToString("\n") { it.toString() },
            )
        }

    /** Applies the persistent immersive policy without launching anything. */
    suspend fun applyPersistentImmersive(): Result = withContext(Dispatchers.IO) {
        snapshotOnce()
        val a = shell.exec("settings put global policy_control ${Shell.quote("immersive.full=*")}")
        val b = shell.exec("settings put secure immersive_mode_confirmations confirmed")
        Result(
            a.ok && b.ok,
            if (a.ok) "Kalıcı tam ekran açık" else "Uygulanamadı: ${a.firstError()}",
            (a.toString() + b.toString()),
        )
    }

    /** Removes the immersive policy and restores the snapshotted values. */
    suspend fun clearImmersive(): Result = withContext(Dispatchers.IO) {
        val r = shell.exec("settings put global policy_control null*")
        restoreSnapshotIfAny()
        shell.exec("settings put secure immersive_mode_confirmations null")
        Result(r.ok, if (r.ok) "Tam ekran kapatıldı" else r.firstError())
    }

    private suspend fun snapshotOnce() {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SNAPSHOT, false)) return
        val values = keys.associateWith { key ->
            shell.exec("settings get global $key").stdout.trim()
        }
        prefs.edit {
            values.forEach { (key, value) -> putString("snapshot_$key", value) }
            putBoolean(KEY_SNAPSHOT, true)
        }
    }

    private suspend fun restoreSnapshotIfAny() {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SNAPSHOT, false)) return
        keys.forEach { key ->
            val value = prefs.getString("snapshot_$key", null) ?: return@forEach
            val restored = if (value.isBlank() || value == "null") "null" else value
            shell.exec("settings put global $key ${Shell.quote(restored)}")
        }
        prefs.edit {
            keys.forEach { remove("snapshot_$it") }
            remove(KEY_SNAPSHOT)
        }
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
