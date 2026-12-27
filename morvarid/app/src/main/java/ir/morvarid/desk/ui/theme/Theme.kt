package ir.morvarid.desk.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ir.morvarid.desk.R

// Brand palette — dark navy base, teal as the primary action, gold for premium cues.
val Navy = Color(0xFF0B1220)
val NavyLight = Color(0xFF141E32)
val NavyCard = Color(0xFF18243C)
val Teal = Color(0xFF14B8A6)
val TealDark = Color(0xFF0F766E)
val Gold = Color(0xFFE8C47A)
val Mint = Color(0xFF34D399)
val Amber = Color(0xFFF59E0B)
val Rose = Color(0xFFF43F5E)
val Sky = Color(0xFF38BDF8)
val TextPrimary = Color(0xFFE8EEF7)
val TextSecondary = Color(0xFF94A3B8)
val Scrim = Color(0x99000000)

private val Vazir = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_extrabold, FontWeight.ExtraBold)
)

val LocalVazir = staticCompositionLocalOf { Vazir }

private val DarkScheme = darkColorScheme(
    primary = Teal,
    onPrimary = Color(0xFF04211E),
    secondary = Gold,
    onSecondary = Color(0xFF2A2008),
    tertiary = Sky,
    background = Navy,
    onBackground = TextPrimary,
    surface = NavyLight,
    onSurface = TextPrimary,
    surfaceVariant = NavyCard,
    onSurfaceVariant = TextSecondary,
    error = Rose,
    outline = Color(0xFF2B3B58)
)

private val LightScheme = lightColorScheme(
    primary = TealDark,
    onPrimary = Color.White,
    secondary = Color(0xFF8A6A24),
    onSecondary = Color.White,
    tertiary = Color(0xFF0369A1),
    background = Color(0xFFF6F8FB),
    onBackground = Color(0xFF0B1220),
    surface = Color.White,
    onSurface = Color(0xFF0B1220),
    surfaceVariant = Color(0xFFE7EDF5),
    onSurfaceVariant = Color(0xFF475569),
    error = Rose,
    outline = Color(0xFFCBD5E1)
)

data class MorvaridExtras(
    val mint: Color = Mint,
    val amber: Color = Amber,
    val rose: Color = Rose,
    val gold: Color = Gold,
    val teal: Color = Teal,
    val sky: Color = Sky,
    val card: Color = NavyCard,
    val secondaryText: Color = TextSecondary
)

val LocalExtras = staticCompositionLocalOf { MorvaridExtras() }

/** Shared text styles; Vazirmatn carries the whole app. */
object AppText {
    val display = TextStyle(fontFamily = Vazir, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
    val title = TextStyle(fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    val body = TextStyle(fontFamily = Vazir, fontWeight = FontWeight.Normal, fontSize = 15.sp)
    val label = TextStyle(fontFamily = Vazir, fontWeight = FontWeight.Medium, fontSize = 13.sp)
    val number = TextStyle(fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 16.sp)
}

@Composable
fun MorvaridTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val scheme = if (dark) DarkScheme else LightScheme
    androidx.compose.runtime.CompositionLocalProvider(
        LocalExtras provides MorvaridExtras(
            card = if (dark) NavyCard else Color(0xFFE7EDF5),
            secondaryText = if (dark) TextSecondary else Color(0xFF475569)
        )
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = androidx.compose.material3.Typography(
                displaySmall = AppText.display,
                headlineSmall = AppText.title,
                titleMedium = AppText.title,
                bodyMedium = AppText.body,
                bodyLarge = AppText.body,
                labelMedium = AppText.label
            ),
            content = content
        )
    }
}
