package com.aras.client.ui.compose

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The Glass theme's canvas: one solid, deep navy-black behind every screen.
 * Nothing is painted on top of it except the panels and the content they carry.
 */
val GlassCanvas: Color = Color(0xFF0B0A18)

/**
 * Tokens for the glass skin: solid translucent iOS-style panes, crisp rims and
 * readable text over one quiet background colour. No gradients anywhere.
 */
@Immutable
data class GlassPalette(
    val isDark: Boolean,
    val glassTop: Color,
    val glassBorder: Color,
    val railFill: Color,
    val railBorder: Color,
    val railSelectedTop: Color,
    val railSelectedText: Color,
    val railText: Color,
    val selectedTop: Color,
    val chipFill: Color,
    val chipBorder: Color,
    val chipText: Color,
    val hairline: Color,
    val faint: Color,
    val accent: Color,
    val sky: Color,
    val amber: Color,
    val lit: Color,
    val danger: Color,
    val pingGood: Color,
    val pingMid: Color,
    val pingBad: Color,
    val scrim: Color,
    val sheet: Color,
    /** Solid screen canvas behind every pane in the Glass mode. */
    val canvas: Color = Color(0xFF0B0A18),
    /** True for the Glass theme, where liquid-glass panes replace the flat card fills. */
    val isLiquid: Boolean = false,
)

val DarkGlassPalette = GlassPalette(
    isDark = true,
    glassTop = Color(0x12FFFFFF),
    glassBorder = Color(0x26E0E7FF),
    railFill = Color(0x14E0E7FF),
    railBorder = Color(0x2EE0E7FF),
    railSelectedTop = Color(0xFF4F46E5),
    railSelectedText = Color(0xFFFFFFFF),
    railText = Color(0xFFC7C7DA),
    selectedTop = Color(0x33818CF8),
    chipFill = Color(0x29818CF8),
    chipBorder = Color(0x1FFFFFFF),
    chipText = Color(0xFFC7D2FE),
    hairline = Color(0x13E0E7FF),
    faint = Color(0xFF9292AA),
    accent = Color(0xFF818CF8),
    sky = Color(0xFFA5B4FC),
    amber = Color(0xFFF3C969),
    lit = Color(0xFF30E08A),
    danger = Color(0xFFEF8F86),
    pingGood = Color(0xFF4ADE9A),
    pingMid = Color(0xFFF3C969),
    pingBad = Color(0xFFF08A82),
    scrim = Color(0xFF0B0A0C),
    sheet = Color(0xF2151526),
    canvas = Color(0xFF12121F),
)

/**
 * The Glass theme's own palette: light ink and Aras blue over [GlassCanvas].
 * Panes carry their own body from the material presets in LiquidGlass.kt; these
 * tokens are the ink, accents, hairlines and chip tints used on top of them.
 */
val DarkLiquidGlassPalette = GlassPalette(
    isDark = true,
    glassTop = Color(0xFF181828),
    glassBorder = Color(0x24FFFFFF),
    railFill = Color(0xFF11111F),
    railBorder = Color(0x1FFFFFFF),
    railSelectedTop = Color(0xFF4F46E5),
    railSelectedText = Color(0xFFFFFFFF),
    railText = Color(0xFFD9D9E8),
    selectedTop = Color(0x33818CF8),
    chipFill = Color(0x2E818CF8),
    chipBorder = Color(0x33FFFFFF),
    chipText = Color(0xFFC7D2FE),
    hairline = Color(0x1AFFFFFF),
    faint = Color(0xFF9292AA),
    accent = Color(0xFF818CF8),
    sky = Color(0xFFA5B4FC),
    amber = Color(0xFFF3C969),
    lit = Color(0xFF30E08A),
    danger = Color(0xFFFF9A93),
    pingGood = Color(0xFF3BE08C),
    pingMid = Color(0xFFF3C969),
    pingBad = Color(0xFFFF948C),
    scrim = Color(0xFF05060D),
    sheet = Color(0xFF10101F),
    canvas = GlassCanvas,
    isLiquid = true,
)

/**
 * The light half of the Glass mode: the same solid-canvas liquid glass over a
 * soft neutral daylight canvas, with dark ink so every label stays readable.
 * Panes still carry their body from the NullUI material presets.
 */
val LightLiquidGlassPalette = GlassPalette(
    isDark = false,
    glassTop = Color(0xF7FFFFFF),
    glassBorder = Color(0x2E1A2233),
    railFill = Color(0xFFF4F3FB),
    railBorder = Color(0x1F1A2233),
    railSelectedTop = Color(0xFF4F46E5),
    railSelectedText = Color(0xFFFFFFFF),
    railText = Color(0xFF4B4B63),
    selectedTop = Color(0x334F46E5),
    chipFill = Color(0x244F46E5),
    chipBorder = Color(0x264F46E5),
    chipText = Color(0xFF4338CA),
    hairline = Color(0x1F27273D),
    faint = Color(0xFF5F5F76),
    accent = Color(0xFF4F46E5),
    sky = Color(0xFF6366F1),
    amber = Color(0xFFA66900),
    lit = Color(0xFF118A55),
    danger = Color(0xFFBA3D34),
    pingGood = Color(0xFF128A52),
    pingMid = Color(0xFF9A6B0C),
    pingBad = Color(0xFFB03A30),
    scrim = Color(0xFFE9E9F4),
    sheet = Color(0xFFF8F8FD),
    canvas = Color(0xFFF4F3FB),
    isLiquid = true,
)

val LightGlassPalette = GlassPalette(
    isDark = false,
    glassTop = Color(0xD1FFFFFF),
    glassBorder = Color(0x3D4F46E5),
    railFill = Color(0x66F4F3FB),
    railBorder = Color(0x2E4F46E5),
    railSelectedTop = Color(0xFF4F46E5),
    railSelectedText = Color(0xFFFFFFFF),
    railText = Color(0xFF4B4B63),
    selectedTop = Color(0xA6C7D2FE),
    chipFill = Color(0x1F4F46E5),
    chipBorder = Color(0x144F46E5),
    chipText = Color(0xFF4338CA),
    hairline = Color(0x14000000),
    faint = Color(0xFF71718A),
    accent = Color(0xFF4F46E5),
    sky = Color(0xFF6366F1),
    amber = Color(0xFFB07E18),
    lit = Color(0xFF169B5E),
    danger = Color(0xFFC05B50),
    pingGood = Color(0xFF138A52),
    pingMid = Color(0xFF9A6B0C),
    pingBad = Color(0xFFB03A30),
    scrim = Color(0xFFF0F0F9),
    sheet = Color(0xFFFDFDFF),
)

val LocalGlassPalette = compositionLocalOf { DarkGlassPalette }

/**
 * Smart ping colour, shared by the server card chip and its gauge so both agree.
 * The bands are the user's: 0-300 green, 300-600 pale green, 600-1000 yellow,
 * 1000-1600 orange, 1600+ red, and a failed ping (-1) reads as a darker red than
 * the slow-but-alive band so a dead server never masquerades as a merely laggy one.
 */
fun smartPingColor(delayMillis: Long, palette: GlassPalette): Color {
    val dark = palette.isDark
    return when {
        delayMillis < 0L -> if (dark) Color(0xFFB23B36) else Color(0xFF7A1410)
        delayMillis <= 300L -> palette.pingGood
        delayMillis <= 600L -> if (dark) Color(0xFF9BE6B4) else Color(0xFF3F9D63)
        delayMillis <= 1000L -> palette.pingMid
        delayMillis <= 1600L -> if (dark) Color(0xFFF59E5B) else Color(0xFFC2681B)
        else -> palette.pingBad
    }
}

fun Modifier.glassPanel(
    palette: GlassPalette,
    shape: Shape = RoundedCornerShape(16.dp),
    fill: Color = palette.glassTop,
    borderColor: Color = palette.glassBorder,
    borderWidth: Dp = 0.9.dp,
): Modifier = this
    .clip(shape)
    .background(fill, shape)
    .border(borderWidth, borderColor, shape)

/**
 * The little give a pressed control makes: it sinks a few percent and springs
 * back when the finger lifts. Feed it the same [interactionSource] the clickable
 * uses, so one source drives both the ripple and the motion.
 */
@Composable
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.97f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "pressScale",
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

/** The corner radius every card shares with the ring drawn around it when picked. */
val CardCornerRadius: Dp = 16.dp

/** The stroke of that ring, the same wherever a card can be selected. */
val CardSelectionStroke: Dp = 1.5.dp

/**
 * The ring around a selected card. It is drawn by a single modifier so every
 * section gets the same stroke, radius and corners, with one colour that stays
 * equally visible along all four edges; the earlier top-to-bottom fade made the
 * bottom corners read as a thinner line.
 *
 * The ring is a filled band, not a stroked path. Stroking the rounded rect keeps
 * the right width along the four straight sides but loses about a third of its
 * ink along the middle of each corner arc — measured on device, 3.4px of coverage
 * on the edges against 2.4px at the bisector — which is the uneven corner the eye
 * catches. A band is instead drawn as the area between two rounded rects that
 * share one corner centre, so its width is the inset difference everywhere, on the
 * arcs exactly as on the straights.
 *
 * The band sits a full stroke inside the card's edge so that the clip never
 * touches it.
 */
fun Modifier.glassSelectionRing(
    palette: GlassPalette,
    cornerRadius: Dp = CardCornerRadius,
    strokeWidth: Dp = CardSelectionStroke,
): Modifier = drawWithContent {
    drawContent()
    val stroke = strokeWidth.toPx()
    val inset = stroke
    val radius = cornerRadius.toPx() - inset
    val band = Path().apply {
        fillType = PathFillType.EvenOdd
        addRoundRect(
            RoundRect(
                Rect(Offset(inset, inset), Size(size.width - inset * 2f, size.height - inset * 2f)),
                CornerRadius(radius)
            )
        )
        addRoundRect(
            RoundRect(
                Rect(
                    Offset(inset + stroke, inset + stroke),
                    Size(size.width - (inset + stroke) * 2f, size.height - (inset + stroke) * 2f)
                ),
                CornerRadius(radius - stroke)
            )
        )
    }
    drawPath(band, palette.accent.copy(alpha = 0.9f))
}

/** Normal app background in the non-Glass themes: one solid theme colour. */
@Composable
fun GlassBackground(modifier: Modifier = Modifier) {
    val base = MaterialTheme.colorScheme.background
    Box(
        modifier
            .fillMaxSize()
            .drawBehind { drawRect(base) }
    )
}
