package com.triango.mualiy.larp.arm.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.sin

/**
 * The Triango mark, drawn in code: three nested triangles whose apexes "breathe"
 * out of phase.  It is the visual metaphor of the bridge — a 32-bit user space
 * sitting inside a 64-bit host.
 */
@Composable
fun TriangoMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    animated: Boolean = true,
    colors: List<Color> = emptyList(),
) {
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    val palette = colors.ifEmpty {
        listOf(scheme.primary, scheme.secondary, scheme.tertiary)
    }
    val transition = rememberInfiniteTransition(label = "mark")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(2600, easing = androidx.compose.animation.core.LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    val p = if (animated) phase else 0f

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val levels = 3
        for (i in 0 until levels) {
            val scale = 1f - i * 0.27f
            val wobble = sin(p + i * 1.1f) * 0.035f
            val half = w * 0.44f * (scale + wobble)
            val top = h * (0.10f + i * 0.20f)
            val bottom = h * (0.52f + i * 0.18f)
            val path = Path().apply {
                moveTo(w / 2f, top)
                lineTo(w / 2f + half, bottom)
                lineTo(w / 2f - half, bottom)
                close()
            }
            val color = palette[i % palette.size]
            if (i == 0) {
                drawPath(path, color = color.copy(alpha = 0.18f))
                drawPath(path, color = color, style = Stroke(width = w * 0.045f))
            } else {
                drawPath(path, color = color.copy(alpha = 0.9f))
            }
        }
        drawCircle(
            color = palette.last().copy(alpha = 0.9f),
            radius = w * 0.045f,
            center = Offset(w / 2f, h * 0.94f),
        )
    }
}
