package com.triango.mualiy.larp.arm.core.settings

import com.triango.mualiy.larp.arm.ui.theme.TriangoAccent

enum class ThemeMode { System, Light, Dark }

enum class SortOrder { Name, Updated, BackupSize }

/**
 * User-tunable configuration.  Deliberately tiny and side-effect free: the app
 * can be reinstalled at any time without losing the actual app data because
 * every artefact lives under [environmentRoot] on the device.
 */
data class TriangoSettings(
    val environmentRoot: String = DEFAULT_ROOT,
    val backupRoot: String = DEFAULT_ROOT + "/backups",
    val useChroot: Boolean = true,
    val autoFullscreenLegacy: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val accent: TriangoAccent = TriangoAccent.Mint,
    val sortOrder: SortOrder = SortOrder.Name,
    val showSystemApps: Boolean = false,
) {
    companion object {
        /**
         * `/data/local/triango` is used instead of `/data/adb/...` so that the
         * app is independent of the root manager: Magisk, KernelSU and APatch
         * all keep `/data/local` writable for root and nothing here is
         * auto-loaded by them, which is what keeps the approach non-destructive.
         */
        const val DEFAULT_ROOT = "/data/local/triango"
        val Default = TriangoSettings()
    }
}
