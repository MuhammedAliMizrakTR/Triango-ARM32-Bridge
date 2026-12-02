package com.triango.mualiy.larp.arm.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.triango.mualiy.larp.arm.core.settings.ThemeMode
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings

/**
 * Extra tokens that Material 3 does not model: status colours for the runtime
 * badges and a couple of spacing constants shared by every screen.
 */
data class TriangoExtraColors(
    val success: androidx.compose.ui.graphics.Color,
    val successContainer: androidx.compose.ui.graphics.Color,
    val onSuccessContainer: androidx.compose.ui.graphics.Color,
    val warning: androidx.compose.ui.graphics.Color,
    val warningContainer: androidx.compose.ui.graphics.Color,
    val onWarningContainer: androidx.compose.ui.graphics.Color,
)

val LocalTriangoColors = staticCompositionLocalOf {
    TriangoExtraColors(
        success = TriangoColors.Mint40,
        successContainer = TriangoColors.Mint90,
        onSuccessContainer = TriangoColors.Mint20,
        warning = TriangoColors.Amber40,
        warningContainer = TriangoColors.Amber90,
        onWarningContainer = TriangoColors.Amber20,
    )
}

val LocalSpacing = staticCompositionLocalOf { Spacing() }

data class Spacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val screenPadding: Dp = 20.dp,
)

@Composable
fun TriangoTheme(
    settings: TriangoSettings = TriangoSettings.Default,
    content: @Composable () -> Unit,
) {
    val dark = when (settings.themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val context = LocalContext.current
    val base: ColorScheme = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        else -> if (dark) TriangoDarkScheme else TriangoLightScheme
    }
    val scheme = if (!settings.dynamicColor) base.withAccent(settings.accent, dark) else base

    val extras = if (dark) {
        TriangoExtraColors(
            success = TriangoColors.Mint80,
            successContainer = TriangoColors.Mint30,
            onSuccessContainer = TriangoColors.Mint95,
            warning = TriangoColors.Amber80,
            warningContainer = TriangoColors.Amber30,
            onWarningContainer = TriangoColors.Amber90,
        )
    } else {
        TriangoExtraColors(
            success = TriangoColors.Mint40,
            successContainer = TriangoColors.Mint90,
            onSuccessContainer = TriangoColors.Mint20,
            warning = TriangoColors.Amber40,
            warningContainer = TriangoColors.Amber90,
            onWarningContainer = TriangoColors.Amber20,
        )
    }

    CompositionLocalProvider(LocalTriangoColors provides extras, LocalSpacing provides Spacing()) {
        MaterialTheme(
            colorScheme = scheme,
            typography = TriangoTypography,
            shapes = TriangoShapes,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}

/**
 * Rotates the primary/secondary/tertiary roles towards the selected accent.
 * Keeping the surfaces untouched means the accent never fights the containers.
 */
private fun ColorScheme.withAccent(accent: TriangoAccent, dark: Boolean): ColorScheme {
    if (accent == TriangoAccent.Mint) return this
    val container = if (dark) {
        when (accent) {
            TriangoAccent.Iris -> TriangoColors.Iris30
            TriangoAccent.Amber -> TriangoColors.Amber30
            TriangoAccent.Rose -> Color(0xFF6B2E33)
            TriangoAccent.Mint -> TriangoColors.Mint30
        }
    } else {
        when (accent) {
            TriangoAccent.Iris -> TriangoColors.Iris90
            TriangoAccent.Amber -> TriangoColors.Amber90
            TriangoAccent.Rose -> Color(0xFFFFDAD9)
            TriangoAccent.Mint -> TriangoColors.Mint90
        }
    }
    val onContainer = if (dark) {
        when (accent) {
            TriangoAccent.Iris -> TriangoColors.Iris90
            TriangoAccent.Amber -> TriangoColors.Amber90
            TriangoAccent.Rose -> Color(0xFFFFDAD9)
            TriangoAccent.Mint -> TriangoColors.Mint95
        }
    } else {
        when (accent) {
            TriangoAccent.Iris -> TriangoColors.Iris20
            TriangoAccent.Amber -> TriangoColors.Amber20
            TriangoAccent.Rose -> TriangoColors.Rose20
            TriangoAccent.Mint -> TriangoColors.Mint20
        }
    }
    return copy(
        primary = if (dark) accent.toneForDark() else accent.seed,
        onPrimary = if (dark) TriangoColors.Slate10 else androidx.compose.ui.graphics.Color.White,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        surfaceTint = if (dark) accent.toneForDark() else accent.seed,
    )
}

private fun TriangoAccent.toneForDark(): androidx.compose.ui.graphics.Color = when (this) {
    TriangoAccent.Mint -> TriangoColors.Mint80
    TriangoAccent.Iris -> TriangoColors.Iris80
    TriangoAccent.Amber -> TriangoColors.Amber80
    TriangoAccent.Rose -> Color(0xFFFFB3B5)
}

/** Convenience accessor mirroring `MaterialTheme.colorScheme`. */
val MaterialTheme.triango: TriangoExtraColors
    @Composable get() = LocalTriangoColors.current

internal val LocalIsDark = staticCompositionLocalOf { false }
