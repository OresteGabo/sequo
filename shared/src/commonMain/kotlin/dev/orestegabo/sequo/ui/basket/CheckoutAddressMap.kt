package dev.orestegabo.sequo.ui.basket

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

// Decorative street pattern for the saved address summary. It uses no location data.
@Composable
internal fun Modifier.checkoutAddressMap(): Modifier {
    val colors = MaterialTheme.colorScheme

    return drawWithCache {
        val width = minOf(146.dp.toPx(), size.width)
        val left = size.width - width
        val streets = Path().apply {
            moveTo(-6f, 16f)
            lineTo(150f, 62f)
            moveTo(-4f, 46f)
            lineTo(97f, 81f)
            moveTo(39f, -7f)
            lineTo(153f, 28f)
            moveTo(52f, -8f)
            lineTo(13f, 78f)
            moveTo(106f, -8f)
            lineTo(67f, 78f)
            moveTo(150f, -10f)
            lineTo(113f, 80f)
        }
        val park = Path().apply {
            moveTo(112f, 0f)
            lineTo(129f, 0f)
            lineTo(96f, 69f)
            lineTo(80f, 64f)
            close()
        }
        val fade = Brush.horizontalGradient(
            0f to colors.surface,
            0.27f to colors.surface,
            0.62f to colors.surface.copy(alpha = 0f),
            startX = left,
            endX = size.width,
        )

        onDrawBehind {
            clipRect(left = left) {
                withTransform({
                    translate(left = left)
                    scale(width / 144f, size.height / 72f, pivot = Offset.Zero)
                }) {
                    drawRect(colors.surfaceContainerLow, size = Size(144f, 72f))
                    drawPath(park, lerp(colors.surfaceContainerLow, colors.primaryContainer, 0.72f))
                    drawPath(streets, colors.outlineVariant.copy(alpha = 0.6f), style = Stroke(width = 5f))
                    drawPath(streets, colors.surfaceBright, style = Stroke(width = 3.6f))
                }
                drawRect(fade, topLeft = Offset(left, 0f), size = Size(width, size.height))
            }
        }
    }
}
