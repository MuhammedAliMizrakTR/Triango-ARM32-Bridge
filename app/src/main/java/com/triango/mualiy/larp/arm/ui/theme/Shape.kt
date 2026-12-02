package com.triango.mualiy.larp.arm.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Expressive shape scale: corners are noticeably rounder than the baseline M3
 * scale, which is what makes the "squircle" language read as Expressive.
 */
internal val TriangoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

internal val CardShape = RoundedCornerShape(24.dp)
internal val HeroShape = RoundedCornerShape(32.dp)
internal val ChipShape = RoundedCornerShape(50)
