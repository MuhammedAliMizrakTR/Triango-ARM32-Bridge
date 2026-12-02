package com.triango.mualiy.larp.arm.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Triango palette.
 *
 * The brand identity is built around three "bridge" signals that also appear in
 * the launcher mark: mint (32-bit runtime), iris (root shell) and amber
 * (user data).  Material 3 Expressive needs a fairly wide tonal spread, so each
 * role is hand-picked instead of generated, and the container tones stay a
 * little more saturated than plain M3.
 */
object TriangoColors {
    val Mint20 = Color(0xFF00382B)
    val Mint30 = Color(0xFF00513F)
    val Mint40 = Color(0xFF006B53)
    val Mint80 = Color(0xFF58DCB7)
    val Mint90 = Color(0xFF7DF8D2)
    val Mint95 = Color(0xFFB6FFE5)

    val Iris20 = Color(0xFF1F1740)
    val Iris30 = Color(0xFF362E60)
    val Iris40 = Color(0xFF4F4682)
    val Iris80 = Color(0xFFC9BEFF)
    val Iris90 = Color(0xFFE5DEFF)

    val Amber20 = Color(0xFF3D2A00)
    val Amber30 = Color(0xFF5A3F00)
    val Amber40 = Color(0xFF775700)
    val Amber80 = Color(0xFFFFC46B)
    val Amber90 = Color(0xFFFFDFA6)

    val Slate05 = Color(0xFF0E1116)
    val Slate10 = Color(0xFF10131A)
    val Slate20 = Color(0xFF1B1F28)
    val Slate30 = Color(0xFF2A2F3B)
    val Slate90 = Color(0xFFE4E7F0)
    val Slate95 = Color(0xFFF2F3FA)
    val Slate98 = Color(0xFFFBF8FD)

    val Paper = Color(0xFFFFFBFF)
    val Ink = Color(0xFF111318)
    val Rose40 = Color(0xFF9C4146)
    val Rose80 = Color(0xFFFFB3B5)
    val Rose20 = Color(0xFF561D21)
}

internal val TriangoLightScheme = lightColorScheme(
    primary = TriangoColors.Mint40,
    onPrimary = Color.White,
    primaryContainer = TriangoColors.Mint90,
    onPrimaryContainer = TriangoColors.Mint20,
    inversePrimary = TriangoColors.Mint80,

    secondary = TriangoColors.Iris40,
    onSecondary = Color.White,
    secondaryContainer = TriangoColors.Iris90,
    onSecondaryContainer = TriangoColors.Iris20,

    tertiary = TriangoColors.Amber40,
    onTertiary = Color.White,
    tertiaryContainer = TriangoColors.Amber90,
    onTertiaryContainer = TriangoColors.Amber20,

    error = TriangoColors.Rose40,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD9),
    onErrorContainer = TriangoColors.Rose20,

    background = TriangoColors.Slate98,
    onBackground = TriangoColors.Ink,
    surface = TriangoColors.Slate98,
    onSurface = TriangoColors.Ink,
    surfaceVariant = Color(0xFFE1E2EC),
    onSurfaceVariant = Color(0xFF44464F),
    surfaceTint = TriangoColors.Mint40,
    surfaceDim = Color(0xFFDCD8E0),
    surfaceBright = TriangoColors.Slate98,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6F2FA),
    surfaceContainer = Color(0xFFF0ECF4),
    surfaceContainerHigh = Color(0xFFEAE7EF),
    surfaceContainerHighest = Color(0xFFE4E1E9),
    inverseSurface = Color(0xFF303034),
    inverseOnSurface = Color(0xFFF3F0F4),
    outline = Color(0xFF757780),
    outlineVariant = Color(0xFFC5C6D0),
    scrim = Color.Black,
)

internal val TriangoDarkScheme = darkColorScheme(
    primary = TriangoColors.Mint80,
    onPrimary = TriangoColors.Mint20,
    primaryContainer = TriangoColors.Mint30,
    onPrimaryContainer = TriangoColors.Mint95,
    inversePrimary = TriangoColors.Mint40,

    secondary = TriangoColors.Iris80,
    onSecondary = TriangoColors.Iris20,
    secondaryContainer = TriangoColors.Iris30,
    onSecondaryContainer = TriangoColors.Iris90,

    tertiary = TriangoColors.Amber80,
    onTertiary = TriangoColors.Amber20,
    tertiaryContainer = TriangoColors.Amber30,
    onTertiaryContainer = TriangoColors.Amber90,

    error = TriangoColors.Rose80,
    onError = TriangoColors.Rose20,
    errorContainer = Color(0xFF7A2F33),
    onErrorContainer = Color(0xFFFFDAD9),

    background = TriangoColors.Slate10,
    onBackground = TriangoColors.Slate90,
    surface = TriangoColors.Slate10,
    onSurface = TriangoColors.Slate90,
    surfaceVariant = Color(0xFF44464F),
    onSurfaceVariant = Color(0xFFC5C6D0),
    surfaceTint = TriangoColors.Mint80,
    surfaceDim = TriangoColors.Slate10,
    surfaceBright = TriangoColors.Slate30,
    surfaceContainerLowest = TriangoColors.Slate05,
    surfaceContainerLow = Color(0xFF171B22),
    surfaceContainer = TriangoColors.Slate20,
    surfaceContainerHigh = Color(0xFF22262F),
    surfaceContainerHighest = TriangoColors.Slate30,
    inverseSurface = TriangoColors.Slate90,
    inverseOnSurface = TriangoColors.Slate20,
    outline = Color(0xFF8F9099),
    outlineVariant = Color(0xFF44464F),
    scrim = Color.Black,
)

/** Accent presets offered in Settings when dynamic colour is disabled. */
enum class TriangoAccent(val label: String, val seed: Color) {
    Mint("Nane", TriangoColors.Mint40),
    Iris("İris", TriangoColors.Iris40),
    Amber("Kehribar", TriangoColors.Amber40),
    Rose("Gül", TriangoColors.Rose40),
}
