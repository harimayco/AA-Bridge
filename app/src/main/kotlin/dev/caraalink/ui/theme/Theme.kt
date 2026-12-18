package dev.caraalink.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The app's single visual language: always dark, teal when things are fine, amber when something
 * needs the driver.
 *
 * Two layers of contrast do the work. Text sits on `Surface` at 5.9:1 or better; the surfaces
 * themselves are separated from `Background` by a border (1.85:1) rather than a faint fill, so cards
 * stay readable in daylight on a car mount.
 */
object Dash {
    val Background = Color(0xFF0A0E12)
    val Surface = Color(0xFF111A20)
    val SurfaceHigh = Color(0xFF17252D)
    val Border = Color(0xFF2F424C)
    val BorderStrong = Color(0xFF3A4E59)
    val Track = Color(0xFF1B2C34)

    val Teal = Color(0xFF5EEAD4)
    val Cyan = Color(0xFF22D3EE)
    val Amber = Color(0xFFFBBF24)
    val Orange = Color(0xFFF97316)

    val Text = Color(0xFFE8F1F2)
    val Muted = Color(0xFF8AA3A8)
    /** Ink on a teal fill (10.8:1). */
    val Ink = Color(0xFF032724)
    /** Ink on an amber/orange fill (11.3:1). */
    val InkAmber = Color(0xFF1A0F02)
    /** A label for something that is switched off -- dim, but still 3:1 on a surface. */
    val Off = Color(0xFF6F8288)

    val GlowTeal = Color(0xFF0F2A2E)
    val GlowAmber = Color(0xFF2A1D0A)
    val GlowIdle = Color(0xFF0E1D22)

    // Names the car-side screens still refer to; same values, kept so one palette serves both UIs.
    val Tile = Surface
    val TileBorder = Border
}

private val Scheme = darkColorScheme(
    primary = Dash.Teal, onPrimary = Dash.Ink,
    primaryContainer = Dash.GlowTeal, onPrimaryContainer = Color(0xFF99F6E4),
    secondary = Dash.Cyan, onSecondary = Color(0xFF00222A),
    tertiary = Dash.Amber, onTertiary = Dash.InkAmber,
    tertiaryContainer = Dash.GlowAmber, onTertiaryContainer = Color(0xFFFDE68A),
    error = Dash.Amber, onError = Dash.InkAmber,
    background = Dash.Background, onBackground = Dash.Text,
    surface = Dash.Background, onSurface = Dash.Text,
    surfaceVariant = Dash.Track, onSurfaceVariant = Dash.Muted,
    surfaceContainerLowest = Color(0xFF0C1116), surfaceContainerLow = Dash.Surface,
    surfaceContainer = Dash.Surface, surfaceContainerHigh = Dash.SurfaceHigh,
    surfaceContainerHighest = Color(0xFF1E2F38),
    outline = Dash.Border, outlineVariant = Dash.Track,
)

/**
 * One type scale for the whole phone UI -- no 10sp micro-labels, no ad-hoc sizes. Body is 16/24,
 * secondary 14/20, labels 14 and 12. Screen titles use headlineMedium, section titles titleLarge.
 */
private val Base = Typography()
private val Type = Base.copy(
    headlineMedium = Base.headlineMedium.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold),
    headlineSmall = Base.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleLarge = Base.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = Base.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = Base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = Base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = Base.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = Base.labelLarge.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = Base.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun AaBridgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type, content = content)
}
