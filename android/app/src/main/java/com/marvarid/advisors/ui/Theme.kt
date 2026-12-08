package com.marvarid.advisors.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marvarid.advisors.R

object MarvaridColors {
    val Pearl = Color(0xFFF7F4EE)       // مرواریدی روشن (پس‌زمینه)
    val PearlDeep = Color(0xFFEDE7DA)
    val Emerald = Color(0xFF0B7A5A)     // زمردی (رنگ اصلی)
    val EmeraldDark = Color(0xFF075A42)
    val Champagne = Color(0xFFC9A96E)   // طلایی شامپاینی (تاکیدی)
    val Ink = Color(0xFF1E2A26)
    val Muted = Color(0xFF5B6763)
    val Danger = Color(0xFFB3261E)
}

private val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_bold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Medium),
)

private val PersianTypography: Typography = run {
    fun ts(size: Int, weight: FontWeight = FontWeight.Normal, line: Int = size + 8) = TextStyle(
        fontFamily = Vazirmatn, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp,
    )
    Typography(
        displayLarge = ts(48, FontWeight.Bold, 56), displayMedium = ts(40, FontWeight.Bold, 48),
        displaySmall = ts(32, FontWeight.Bold, 40), headlineLarge = ts(28, FontWeight.Bold, 36),
        headlineMedium = ts(24, FontWeight.Bold, 32), headlineSmall = ts(20, FontWeight.Bold, 28),
        titleLarge = ts(20, FontWeight.Bold, 28), titleMedium = ts(16, FontWeight.Bold, 24),
        titleSmall = ts(14, FontWeight.Bold, 20), bodyLarge = ts(16, line = 26),
        bodyMedium = ts(14, line = 22), bodySmall = ts(12, line = 18),
        labelLarge = ts(14, FontWeight.Bold, 20), labelMedium = ts(12, FontWeight.Medium, 16),
        labelSmall = ts(11, FontWeight.Medium, 16),
    )
}

private val PearlScheme: ColorScheme = lightColorScheme(
    primary = MarvaridColors.Emerald,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEFE2),
    onPrimaryContainer = MarvaridColors.EmeraldDark,
    secondary = MarvaridColors.Champagne,
    onSecondary = MarvaridColors.Ink,
    secondaryContainer = Color(0xFFF3E8D2),
    onSecondaryContainer = Color(0xFF4A3A18),
    tertiary = MarvaridColors.Champagne,
    background = MarvaridColors.Pearl,
    onBackground = MarvaridColors.Ink,
    surface = Color.White,
    onSurface = MarvaridColors.Ink,
    surfaceVariant = MarvaridColors.PearlDeep,
    onSurfaceVariant = MarvaridColors.Muted,
    outline = Color(0xFF8A9590),
    error = MarvaridColors.Danger,
)

@Composable
fun MarvaridTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = PearlScheme, typography = PersianTypography, content = content)
}

/** Standard card used across lists and detail panels. Meets 48dp touch targets via its content. */
@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

/** Brand header: pearl towers on an emerald band with a champagne rule. */
@Composable
fun BrandHeader(subtitle: String? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
            .background(Brush.verticalGradient(listOf(MarvaridColors.EmeraldDark, MarvaridColors.Emerald)))
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Towers(Modifier.size(44.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text("مشاوران مروارید", style = MaterialTheme.typography.titleLarge, color = Color.White)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MarvaridColors.Pearl)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().height(2.dp).background(MarvaridColors.Champagne)) {}
    }
}

@Composable
private fun Towers(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun tower(x: Float, top: Float, color: Color) {
            drawRect(color = color, topLeft = Offset(x * w, top * h), size = Size(0.16f * w, (0.95f - top) * h))
        }
        tower(0.10f, 0.45f, MarvaridColors.Pearl)
        tower(0.32f, 0.12f, MarvaridColors.Pearl)
        tower(0.54f, 0.28f, MarvaridColors.Champagne)
        tower(0.76f, 0.38f, MarvaridColors.Champagne)
    }
}
