package ir.morvarid.desk.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import ir.morvarid.desk.ui.theme.Format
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
 * The selected destination sits under a real light: everything here is painted into a
 * blurred layer with a mask blur, so the beam has no hard edge — it spills out of a
 * small fixture on the dock edge, fades as it falls, pools on the icon and dies out
 * before it reaches the bottom. The whole glow also breathes slowly, so it reads as a
 * lamp that is on rather than a graphic that is drawn.
 *
 * When the selection moves the lamp travels with a slightly under-damped spring: it
 * swings past the new tab and settles, while the icon lifts and warms up under the light.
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
    val glow = if (lampColor == Color.Unspecified) extras.gold else lampColor
    var barWidth by remember { mutableStateOf(0f) }
    val index = tabs.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val slot = if (barWidth <= 0f || tabs.isEmpty()) 0f else barWidth / tabs.size
    val crowded = tabs.size >= 6
    val targetX = (index + 0.5f) * slot

    val lampX by animateFloatAsState(targetX, LAMP_SPRING, label = "lamp")
    var warmed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { warmed = true }
    val lit by animateFloatAsState(if (warmed) 1f else 0f, tween(520), label = "lit")

    // Slow, small intensity change — a filament that is alive, not a flat icon tint.
    val pulseTransition = rememberInfiniteTransition(label = "pulse")
    val breathe by pulseTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(2100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe"
    )

    Box(
        modifier
            .fillMaxWidth()
            .height(80.dp)
            .background(
                Brush.verticalGradient(
                    0f to extras.card.copy(alpha = 0.96f),
                    0.55f to MaterialTheme.colorScheme.surface,
                    1f to MaterialTheme.colorScheme.surface
                )
            )
            .onSizeChanged { barWidth = it.width.toFloat() }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (size.width <= 0f || lit <= 0.02f) return@Canvas
            val x = lampX
            val h = size.height
            val strength = lit * breathe

            drawIntoCanvas { wrap ->
                val canvas = wrap.nativeCanvas
                val layer = canvas.saveLayer(null, null)

                // --- the beam: a wide cone, softly blurred, fading as it falls ---------
                val cone = Path()
                val topHalf = 9.dp.toPx()
                val bottomHalf = 132.dp.toPx()
                val beamBottom = h * 0.98f
                cone.moveTo(x - topHalf, -4.dp.toPx())
                cone.lineTo(x + topHalf, -4.dp.toPx())
                cone.lineTo(x + bottomHalf, beamBottom)
                cone.lineTo(x - bottomHalf, beamBottom)
                cone.close()

                val conePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, beamBottom,
                        intArrayOf(
                            argb(glow, 0.15f * strength),
                            argb(glow, 0.065f * strength),
                            argb(glow, 0.022f * strength),
                            argb(glow, 0f)
                        ),
                        floatArrayOf(0f, 0.28f, 0.62f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    maskFilter = BlurMaskFilter(40.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawPath(cone, conePaint)

                // --- pool of light on the icon ----------------------------------------
                val poolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    isAntiAlias = true
                    shader = RadialGradient(
                        x, h * 0.48f, 62.dp.toPx(),
                        intArrayOf(argb(glow, 0.12f * strength), argb(glow, 0.04f * strength), argb(glow, 0f)),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    maskFilter = BlurMaskFilter(32.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawCircle(x, h * 0.48f, 62.dp.toPx(), poolPaint)

                // --- the fixture: a warm lip on the dock edge, no hard line -----------
                val filament = androidx.compose.ui.graphics.lerp(Color.White, glow, 0.45f)
                val bulbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    isAntiAlias = true
                    shader = RadialGradient(
                        x, 1.dp.toPx(), 26.dp.toPx(),
                        intArrayOf(
                            argb(filament, 0.22f * strength),
                            argb(glow, 0.10f * strength),
                            argb(glow, 0f)
                        ),
                        floatArrayOf(0f, 0.42f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    maskFilter = BlurMaskFilter(20.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawCircle(x, 1.dp.toPx(), 26.dp.toPx(), bulbPaint)

                // --- bleed along the dock edge: an ellipse of light, never a line ------
                val spill = RectF(x - 128.dp.toPx(), -6.dp.toPx(), x + 128.dp.toPx(), 16.dp.toPx())
                val spillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    isAntiAlias = true
                    shader = RadialGradient(
                        x, 4.dp.toPx(), 120.dp.toPx(),
                        intArrayOf(argb(glow, 0.085f * strength), argb(glow, 0.028f * strength), argb(glow, 0f)),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    maskFilter = BlurMaskFilter(30.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawOval(spill, spillPaint)

                canvas.restoreToCount(layer)
            }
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
                    tween(260),
                    label = "tint"
                )
                val labelColor by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.onSurface
                    else extras.secondaryText.copy(alpha = 0.85f),
                    tween(260),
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
                    Spacer(Modifier.height(10.dp))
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
                                    if (count > 9) "۹+" else Format.faDigits(count.toString()),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.Black,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    // Six tabs on a narrow phone: shrink the caption instead of clipping it.
                    Text(
                        tab.label,
                        style = if (crowded) {
                            MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                lineHeight = 11.sp
                            )
                        } else MaterialTheme.typography.labelMedium,
                        color = labelColor,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}

/** A colour with an explicit alpha, packed for the framework paint. */
private fun argb(color: Color, alpha: Float): Int {
    val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
    return (color.toArgb() and 0x00FFFFFF) or (a shl 24)
}

/** Slight overshoot, then settle — a hanging lamp, not a sliding pill. */
private val LAMP_SPRING = spring<Float>(dampingRatio = 0.68f, stiffness = 380f)
