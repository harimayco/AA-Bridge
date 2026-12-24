package dev.caraalink.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.caraalink.R

/**
 * Cockpit: a warm, near-black instrument panel. One accent (signal amber) for the primary action
 * and anything that needs the driver, green only for a healthy connection, and a mono face for the
 * technical labels and status values.
 */
object Dash {
    val Background = Color(0xFF0B0C0E)
    val Surface = Color(0xFF141619)
    val SurfaceHigh = Color(0xFF1A1E22)
    val Border = Color(0xFF2A2E34)
    val BorderStrong = Color(0xFF3A4048)
    val Track = Color(0xFF1B1F24)

    /** Signal amber: the one warm colour, for the primary action and "needs you". */
    val Accent = Color(0xFFFF8A3D)
    val Ink = Color(0xFF1F0D00)
    val AccentSoft = Color(0xFF2D1B0E)

    /** Healthy / connected / done. */
    val Success = Color(0xFF3FB68B)
    val InkSuccess = Color(0xFF041A12)
    val SuccessSoft = Color(0xFF10261F)

    val Warning = Accent
    val InkWarning = Ink
    val WarningSoft = AccentSoft

    val Text = Color(0xFFF3F1EC)
    val Muted = Color(0xFF8B9198)
    /** Dots and marks for something switched off -- never used for readable text. */
    val Off = Color(0xFF5F666D)
}

/** Space Grotesk: headings, body and buttons. */
val Grotesk = FontFamily(
    Font(R.font.space_grotesk_regular, FontWeight.Normal),
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_bold, FontWeight.Bold),
)

/** IBM Plex Mono: technical labels, status values, build tags. */
val Mono = FontFamily(
    Font(R.font.plex_mono_medium, FontWeight.Medium),
    Font(R.font.plex_mono_semibold, FontWeight.SemiBold),
)

private val Scheme = darkColorScheme(
    primary = Dash.Accent, onPrimary = Dash.Ink,
    primaryContainer = Dash.AccentSoft, onPrimaryContainer = Color(0xFFFFD9BF),
    secondary = Dash.Success, onSecondary = Dash.InkSuccess,
    tertiary = Dash.Accent, onTertiary = Dash.Ink,
    tertiaryContainer = Dash.AccentSoft, onTertiaryContainer = Color(0xFFFFD9BF),
    error = Dash.Accent, onError = Dash.Ink,
    background = Dash.Background, onBackground = Dash.Text,
    surface = Dash.Background, onSurface = Dash.Text,
    surfaceVariant = Dash.Track, onSurfaceVariant = Dash.Muted,
    surfaceContainerLowest = Color(0xFF0E1012), surfaceContainerLow = Dash.Surface,
    surfaceContainer = Dash.Surface, surfaceContainerHigh = Dash.SurfaceHigh,
    surfaceContainerHighest = Color(0xFF22272D),
    outline = Dash.Border, outlineVariant = Dash.Track,
)

private val Base = Typography()
private val Type = Typography(
    displayLarge = Base.displayLarge.copy(fontFamily = Grotesk),
    displayMedium = Base.displayMedium.copy(fontFamily = Grotesk),
    displaySmall = Base.displaySmall.copy(fontFamily = Grotesk),
    headlineLarge = Base.headlineLarge.copy(fontFamily = Grotesk),
    headlineMedium = Base.headlineMedium.copy(
        fontFamily = Grotesk, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold,
    ),
    headlineSmall = Base.headlineSmall.copy(
        fontFamily = Grotesk, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold,
    ),
    titleLarge = Base.titleLarge.copy(
        fontFamily = Grotesk, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold,
    ),
    titleMedium = Base.titleMedium.copy(
        fontFamily = Grotesk, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium,
    ),
    titleSmall = Base.titleSmall.copy(fontFamily = Grotesk, fontWeight = FontWeight.Medium),
    bodyLarge = Base.bodyLarge.copy(fontFamily = Grotesk, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = Base.bodyMedium.copy(fontFamily = Grotesk, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = Base.bodySmall.copy(fontFamily = Grotesk, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = Base.labelLarge.copy(
        fontFamily = Grotesk, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold,
    ),
    labelMedium = Base.labelMedium.copy(
        fontFamily = Mono, fontSize = 11.sp, lineHeight = 16.sp,
        fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp,
    ),
    labelSmall = Base.labelSmall.copy(fontFamily = Mono),
)

@Composable
fun AaBridgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type, content = content)
}
