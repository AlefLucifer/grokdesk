package ir.morvarid.desk.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import ir.morvarid.desk.ui.theme.LocalExtras
import kotlin.math.cos
import kotlin.math.sin

/**
 * The slow moving light behind every screen. Two large, very low-alpha halos drift around
 * the navy field so the glass cards have something to sit on — the interface reads as
 * layered rather than flat.
 */
@Composable
fun AuroraBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val extras = LocalExtras.current
    val transition = rememberInfiniteTransition(label = "aurora")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(26_000), RepeatMode.Restart),
        label = "drift"
    )
    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val ax = w * (0.22f + 0.10f * cos(drift))
            val ay = h * (0.12f + 0.06f * sin(drift * 0.8f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(extras.teal.copy(alpha = 0.13f), Color.Transparent),
                    center = Offset(ax, ay),
                    radius = w * 0.62f
                ),
                radius = w * 0.62f,
                center = Offset(ax, ay)
            )
            val bx = w * (0.82f + 0.08f * sin(drift * 0.6f))
            val by = h * (0.72f + 0.07f * cos(drift * 0.9f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(extras.gold.copy(alpha = 0.08f), Color.Transparent),
                    center = Offset(bx, by),
                    radius = w * 0.55f
                ),
                radius = w * 0.55f,
                center = Offset(bx, by)
            )
        }
        content()
    }
}

/** A tiny helper: a colour multiplied down for glass tints. */
fun Color.glass(alpha: Float): Color = this.copy(alpha = alpha)

/** Scales a node slightly while it is pressed — the whole app reacts to touch. */
fun Modifier.pressLayer(scale: Float): Modifier = graphicsLayer {
    scaleX = scale
    scaleY = scale
}
