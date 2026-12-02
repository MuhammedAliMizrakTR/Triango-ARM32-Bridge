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
    }
}
