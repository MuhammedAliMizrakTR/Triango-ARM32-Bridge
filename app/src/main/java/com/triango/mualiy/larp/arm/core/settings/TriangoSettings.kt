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
    // --- runtime installer -------------------------------------------------
    val runtimeVariant: RuntimeVariant = RuntimeVariant.Vanilla,
    val runtimeImageUrl: String = RuntimeVariant.Vanilla.armUrl,
    /** Where the downloaded image zip is kept before/after installation. */
    val downloadDir: String = DEFAULT_ROOT + "/images",
    /** Run `post-install` automatically right after a successful download. */
    val autoInstall: Boolean = true,
    /**
     * Continue a half-finished setup automatically (on app start or when the
     * user comes back to the home screen): download → extract → place → verify
     * without pressing anything again.  Only ever `true` once the user has
     * pressed **Kur** at least once.
     */
    val autoResume: Boolean = false,
    /** Finish any pending setup from an already downloaded image on start. */
    val autoFinishFromCache: Boolean = true,
    /** Keep the CPU awake while the (long) download and extraction run. */
    val keepAwake: Boolean = true,
    /** Last successful runtime install (millis); 0 = never. */
    val runtimeInstalledAt: Long = 0L,
    /** SHA-256 of the installed image zip, for integrity re-check. */
    val runtimeSha256: String = "",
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

/**
 * Which 32-bit Android 13 payload the one-tap installer fetches.
 *
 * The images are WayDroid's LineageOS 20 (Android 13) builds, which are the
 * only public Android 13 system images that ship a complete 32-bit Android
 * userland (`system/bin/linker`, bionic libs, `framework.jar`, `app_process`,
 * `pm`/`am`) instead of only a 64-bit one.  Two flavours:
 *
 *  - [Vanilla]: no Google apps, smaller, faster to boot.
 *  - [Gapps]:   adds the Play services stack (needed for Play-dependent apps).
 *
 * `armUrl` is the 32-bit (`waydroid_arm`) system image, `vendorUrl` the
 * matching vendor image.  Both are downloaded, verified and extracted into the
 * Triango root; nothing is flashed.  The `/download` suffix is mandatory:
 * without it SourceForge answers with an HTML landing page instead of the zip.
 */
enum class RuntimeVariant(
    val label: String,
    val sizeMb: Int,
    val armUrl: String,
    val vendorUrl: String,
) {
    Vanilla(
        label = "LineageOS 20 · Vanilla",
        sizeMb = 689,
        armUrl = IMAGES + "system/lineage/waydroid_arm/lineage-20.0-20260927-VANILLA-waydroid_arm-system.zip/download",
        vendorUrl = IMAGES + "vendor/waydroid_arm/lineage-20.0-20260927-MAINLINE-waydroid_arm-vendor.zip/download",
    ),
    Gapps(
        label = "LineageOS 20 · GApps",
        sizeMb = 1126,
        armUrl = IMAGES + "system/lineage/waydroid_arm/lineage-20.0-20260926-GAPPS-waydroid_arm-system.zip/download",
        vendorUrl = IMAGES + "vendor/waydroid_arm/lineage-20.0-20260927-MAINLINE-waydroid_arm-vendor.zip/download",
    ),
    ;
}

private const val IMAGES = "https://sourceforge.net/projects/waydroid/files/images/"
