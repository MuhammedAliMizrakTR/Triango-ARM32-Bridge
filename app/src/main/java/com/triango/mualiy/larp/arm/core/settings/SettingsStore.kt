package com.triango.mualiy.larp.arm.core.settings

import android.content.Context
import androidx.core.content.edit
import com.triango.mualiy.larp.arm.ui.theme.TriangoAccent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<TriangoSettings> = _settings.asStateFlow()

    private fun read(): TriangoSettings {
        val d = TriangoSettings.Default
        return TriangoSettings(
            environmentRoot = prefs.getString(KEY_ROOT, d.environmentRoot)!!,
            backupRoot = prefs.getString(KEY_BACKUP, d.backupRoot)!!,
            useChroot = prefs.getBoolean(KEY_CHROOT, d.useChroot),
            autoFullscreenLegacy = prefs.getBoolean(KEY_FULLSCREEN, d.autoFullscreenLegacy),
            themeMode = prefs.getString(KEY_THEME, null)
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC, d.dynamicColor),
            accent = prefs.getString(KEY_ACCENT, null)
                ?.let { runCatching { TriangoAccent.valueOf(it) }.getOrNull() } ?: d.accent,
            sortOrder = prefs.getString(KEY_SORT, null)
                ?.let { runCatching { SortOrder.valueOf(it) }.getOrNull() } ?: d.sortOrder,
            showSystemApps = prefs.getBoolean(KEY_SYSTEM_APPS, d.showSystemApps),
            runtimeVariant = prefs.getString(KEY_VARIANT, null)
                ?.let { runCatching { RuntimeVariant.valueOf(it) }.getOrNull() } ?: d.runtimeVariant,
            runtimeImageUrl = prefs.getString(KEY_IMAGE_URL, d.runtimeImageUrl)!!,
            downloadDir = prefs.getString(KEY_DOWNLOAD_DIR, d.downloadDir)!!,
            autoInstall = prefs.getBoolean(KEY_AUTO_INSTALL, d.autoInstall),
            autoResume = prefs.getBoolean(KEY_AUTO_RESUME, d.autoResume),
            autoFinishFromCache = prefs.getBoolean(KEY_AUTO_CACHE, d.autoFinishFromCache),
            keepAwake = prefs.getBoolean(KEY_KEEP_AWAKE, d.keepAwake),
            runtimeInstalledAt = prefs.getLong(KEY_INSTALLED_AT, d.runtimeInstalledAt),
            runtimeSha256 = prefs.getString(KEY_SHA, d.runtimeSha256)!!,
        )
    }

    fun update(transform: (TriangoSettings) -> TriangoSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit {
            putString(KEY_ROOT, next.environmentRoot)
            putString(KEY_BACKUP, next.backupRoot)
            putBoolean(KEY_CHROOT, next.useChroot)
            putBoolean(KEY_FULLSCREEN, next.autoFullscreenLegacy)
            putString(KEY_THEME, next.themeMode.name)
            putBoolean(KEY_DYNAMIC, next.dynamicColor)
            putString(KEY_ACCENT, next.accent.name)
            putString(KEY_SORT, next.sortOrder.name)
            putBoolean(KEY_SYSTEM_APPS, next.showSystemApps)
            putString(KEY_VARIANT, next.runtimeVariant.name)
            putString(KEY_IMAGE_URL, next.runtimeImageUrl)
            putString(KEY_DOWNLOAD_DIR, next.downloadDir)
            putBoolean(KEY_AUTO_INSTALL, next.autoInstall)
            putBoolean(KEY_AUTO_RESUME, next.autoResume)
            putBoolean(KEY_AUTO_CACHE, next.autoFinishFromCache)
            putBoolean(KEY_KEEP_AWAKE, next.keepAwake)
            putLong(KEY_INSTALLED_AT, next.runtimeInstalledAt)
            putString(KEY_SHA, next.runtimeSha256)
        }
    }

    private companion object {
        const val PREFS = "triango_settings"
        const val KEY_ROOT = "environment_root"
        const val KEY_BACKUP = "backup_root"
        const val KEY_CHROOT = "use_chroot"
        const val KEY_FULLSCREEN = "auto_fullscreen"
        const val KEY_THEME = "theme_mode"
        const val KEY_DYNAMIC = "dynamic_color"
        const val KEY_ACCENT = "accent"
        const val KEY_SORT = "sort_order"
        const val KEY_SYSTEM_APPS = "show_system_apps"
        const val KEY_VARIANT = "runtime_variant"
        const val KEY_IMAGE_URL = "runtime_image_url"
        const val KEY_DOWNLOAD_DIR = "download_dir"
        const val KEY_AUTO_INSTALL = "auto_install"
        const val KEY_AUTO_RESUME = "auto_resume"
        const val KEY_AUTO_CACHE = "auto_finish_cache"
        const val KEY_KEEP_AWAKE = "keep_awake"
        const val KEY_INSTALLED_AT = "runtime_installed_at"
        const val KEY_SHA = "runtime_sha256"
    }
}
