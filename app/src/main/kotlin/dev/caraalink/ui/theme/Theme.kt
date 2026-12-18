package dev.caraalink.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The app's single visual language: a slate dark base, one calm blue for anything interactive and
 * green/amber used only for status.
 *
 * Separation comes from a visible border (1.7:1 on the background) rather than hue, so the cards
 * stay readable in daylight while the palette stays quiet.
 */
object Dash {
    val Background = Color(0xFF0B0F14)
    val Surface = Color(0xFF141B23)
    val SurfaceHigh = Color(0xFF1C2631)
    val Border = Color(0xFF33424F)
    val BorderStrong = Color(0xFF425466)
    val Track = Color(0xFF1D2935)

    /** Interactive accent: buttons, links, the active step. */
    val Accent = Color(0xFF6EA8FE)
    /** Ink on an accent fill. */
    val Ink = Color(0xFF07172E)
    val AccentSoft = Color(0xFF14243C)

    /** Healthy / connected / done. */
    val Success = Color(0xFF34D399)
    val InkSuccess = Color(0xFF04241A)
    val SuccessSoft = Color(0xFF0E2A23)

    /** Needs attention. */
    val Warning = Color(0xFFF5B94A)
    val InkWarning = Color(0xFF2A1B00)
    val WarningSoft = Color(0xFF2B2110)

    val Text = Color(0xFFF2F5F8)
    val Muted = Color(0xFF94A3B8)
    /** Labels for something switched off -- still 5:1 on a surface. */
    val Off = Color(0xFF7C8B9C)
}

private val Scheme = darkColorScheme(
    primary = Dash.Accent, onPrimary = Dash.Ink,
    primaryContainer = Dash.AccentSoft, onPrimaryContainer = Color(0xFFBCD5FF),
    secondary = Dash.Success, onSecondary = Dash.InkSuccess,
    tertiary = Dash.Warning, onTertiary = Dash.InkWarning,
    tertiaryContainer = Dash.WarningSoft, onTertiaryContainer = Color(0xFFFCE3B3),
    error = Dash.Warning, onError = Dash.InkWarning,
    background = Dash.Background, onBackground = Dash.Text,
    surface = Dash.Background, onSurface = Dash.Text,
    surfaceVariant = Dash.Track, onSurfaceVariant = Dash.Muted,
    surfaceContainerLowest = Color(0xFF0E1319), surfaceContainerLow = Dash.Surface,
    surfaceContainer = Dash.Surface, surfaceContainerHigh = Dash.SurfaceHigh,
    surfaceContainerHighest = Color(0xFF243140),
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
