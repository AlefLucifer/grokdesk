package ir.morvarid.desk.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.morvarid.desk.ui.theme.LocalExtras

/** One bottom-bar destination. */
data class NavTab(
    val key: String,
    val label: String,
    val idle: ImageVector,
    val active: ImageVector
)

/**
 * The bottom navigation, drawn by hand.
 *
 * Instead of the stock Material pill, the selected destination sits under a lamp: a
 * narrow light bar on the top edge of the dock with a soft cone falling onto its icon.
 * When the selection moves, the lamp travels with a spring — it overshoots a little and
 * settles, the way a hanging light would — while the icon lifts, grows and brightens as
 * the light reaches it.
 */
@Composable
fun MorvaridNavBar(
    tabs: List<NavTab>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    lampColor: Color = Color.Unspecified,
    badge: (String) -> Int = { 0 }
) {
    val extras = LocalExtras.current
    val glow = if (lampColor == Color.Unspecified) extras.teal else lampColor
    var barWidth by remember { mutableStateOf(0f) }
    val index = tabs.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val slot = if (barWidth <= 0f || tabs.isEmpty()) 0f else barWidth / tabs.size
    val targetX = (index + 0.5f) * slot

    // The lamp travels with a slightly under-damped spring: it arrives, swings past,
    // and settles back. Everything else fades in on its own shorter curve.
    val lampX by animateFloatAsState(targetX, LAMP_SPRING, label = "lamp")
    var warmed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { warmed = true }
    val lit by animateFloatAsState(if (warmed) 1f else 0f, tween(460), label = "lit")

    Box(
        modifier
            .fillMaxWidth()
            .height(78.dp)
            .background(
                Brush.verticalGradient(
                    0f to extras.card.copy(alpha = 0.94f),
                    0.5f to MaterialTheme.colorScheme.surface,
                    1f to MaterialTheme.colorScheme.surface
                )
            )
            .onSizeChanged { barWidth = it.width.toFloat() }
    ) {
        // Top hairline, brightest directly under the lamp.
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(1.2.dp)
                .align(Alignment.TopCenter)
        ) {
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        glow.copy(alpha = 0.04f * lit),
                        glow.copy(alpha = 0.60f * lit),
                        glow.copy(alpha = 0.04f * lit)
                    ),
                    startX = lampX - size.width * 0.24f,
                    endX = lampX + size.width * 0.24f
                ),
                start = Offset(0f, 0.6f.dp.toPx()),
                end = Offset(size.width, 0.6f.dp.toPx()),
                strokeWidth = 1.2.dp.toPx()
            )
        }

        Canvas(Modifier.fillMaxSize()) {
            if (size.width <= 0f || lit <= 0.01f) return@Canvas
            val x = lampX
            val beamBottom = size.height * 0.94f

            // Two nested cones: a wide wash plus a narrow core reads as light
            // rather than as a flat tint.
            drawPath(
                path = cone(x, 20.dp.toPx(), 104.dp.toPx(), beamBottom),
                brush = Brush.verticalGradient(
                    0f to glow.copy(alpha = 0.17f * lit),
                    0.55f to glow.copy(alpha = 0.05f * lit),
                    1f to Color.Transparent
                )
            )
            drawPath(
                path = cone(x, 7.dp.toPx(), 48.dp.toPx(), size.height * 0.74f),
                brush = Brush.verticalGradient(
                    0f to glow.copy(alpha = 0.36f * lit),
                    1f to Color.Transparent
                )
            )
            // Pool of light where the icon sits.
            val pool = Offset(x, size.height * 0.40f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow.copy(alpha = 0.32f * lit), Color.Transparent),
                    center = pool,
                    radius = 34.dp.toPx()
                ),
                radius = 34.dp.toPx(),
                center = pool
            )
            // The fixture: a gold lip on the dock edge with a hot white filament.
            drawRoundRect(
                color = glow.copy(alpha = 0.95f * lit),
                topLeft = Offset(x - 17.dp.toPx(), 0f),
                size = Size(34.dp.toPx(), 3.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.62f * lit),
                topLeft = Offset(x - 7.dp.toPx(), 0f),
                size = Size(14.dp.toPx(), 1.8.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
            drawRoundRect(
                color = extras.gold.copy(alpha = 0.34f * lit),
                topLeft = Offset(x - 25.dp.toPx(), 0.4f),
                size = Size(50.dp.toPx(), 1.4.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx()),
                style = Stroke(width = 0.8.dp.toPx())
            )
        }

        Row(Modifier.fillMaxSize()) {
            tabs.forEach { tab ->
                val selected = tab.key == selectedKey
                val lift by animateFloatAsState(
                    if (selected) -2.5f else 0f,
                    spring(dampingRatio = 0.45f, stiffness = 520f),
                    label = "lift"
                )
                val scale by animateFloatAsState(
                    if (selected) 1.12f else 1f,
                    spring(dampingRatio = 0.42f, stiffness = 460f),
                    label = "scale"
                )
                val tint by animateColorAsState(
                    if (selected) glow else extras.secondaryText,
                    tween(240),
                    label = "tint"
                )
                val labelColor by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.onSurface
                    else extras.secondaryText.copy(alpha = 0.85f),
                    tween(240),
                    label = "label"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(tab.key) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Spacer(Modifier.height(8.dp))
                    Box {
                        Icon(
                            imageVector = if (selected) tab.active else tab.idle,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier
                                .size(23.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationY = lift
                                }
                        )
                        val count = badge(tab.key)
                        if (count > 0) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .offset { IntOffset((-5.dp).roundToPx(), (-7.dp).roundToPx()) }
                                    .wrapContentSize()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(extras.rose)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    if (count > 9) "9+" else count.toString(),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.Black,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = labelColor,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}

private fun cone(cx: Float, topHalf: Float, bottomHalf: Float, height: Float) = Path().apply {
    moveTo(cx - topHalf, 0f)
    lineTo(cx + topHalf, 0f)
    lineTo(cx + bottomHalf, height)
    lineTo(cx - bottomHalf, height)
    close()
}

/** Slight overshoot, then settle — a hanging lamp, not a sliding pill. */
private val LAMP_SPRING = spring<Float>(dampingRatio = 0.68f, stiffness = 380f)
