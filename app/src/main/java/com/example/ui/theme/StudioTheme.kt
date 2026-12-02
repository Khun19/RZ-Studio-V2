package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

enum class StudioThemeMode(val labelEn: String, val labelMy: String) {
    SILVER_CHROME("Silver Chrome", "ငွေရောင် Chrome"),
    DARK_STUDIO("Dark Studio", "အမှောင် စတူဒီယို"),
    LIGHT_STUDIO("Light Studio", "အလင်း စတူဒီယို")
}

data class StudioExtendedColors(
    val themeMode: StudioThemeMode,
    val backgroundGradient: Brush,
    val glassSurface: Color,
    val glassBorderBrush: Brush,
    val chromeHighlight: Color,
    val accentCyan: Color,
    val recordCrimson: Color,
    val safeEmerald: Color,
    val warnAmber: Color,
    val isDark: Boolean
)

val LocalStudioColors = staticCompositionLocalOf {
    StudioExtendedColors(
        themeMode = StudioThemeMode.SILVER_CHROME,
        backgroundGradient = Brush.verticalGradient(listOf(Color(0xFF0A0F16), Color(0xFF131B26))),
        glassSurface = Color(0xCC16202C),
        glassBorderBrush = Brush.linearGradient(listOf(Color(0x88E2E8F0), Color(0x2238BDF8))),
        chromeHighlight = Color(0xFFDCE4EE),
        accentCyan = Color(0xFF38BDF8),
        recordCrimson = Color(0xFFFB7185),
        safeEmerald = Color(0xFF34D399),
        warnAmber = Color(0xFFFBBF24),
        isDark = true
    )
}

private val SilverChromeScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF041C2C),
    primaryContainer = Color(0xFF13334C),
    onPrimaryContainer = Color(0xFFD6EEFF),
    secondary = Color(0xFFC0CAD8),
    onSecondary = Color(0xFF101822),
    secondaryContainer = Color(0xFF233040),
    onSecondaryContainer = Color(0xFFE6EEF8),
    tertiary = Color(0xFF67E8F9),
    onTertiary = Color(0xFF06252B),
    background = Color(0xFF0A0F16),
    onBackground = Color(0xFFEAF0F7),
    surface = Color(0xFF121A24),
    onSurface = Color(0xFFEAF0F7),
    surfaceVariant = Color(0xFF1D2836),
    onSurfaceVariant = Color(0xFFA9B7C9),
    outline = Color(0xFF47596E),
    error = Color(0xFFFB7185),
    onError = Color(0xFF2E0710)
)

private val DarkStudioScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFF59E0B),
    onPrimary = Color(0xFF241400),
    primaryContainer = Color(0xFF442A06),
    onPrimaryContainer = Color(0xFFFFE5B8),
    secondary = Color(0xFFA1A1AA),
    onSecondary = Color(0xFF18181B),
    secondaryContainer = Color(0xFF27272A),
    onSecondaryContainer = Color(0xFFF4F4F5),
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF071E2B),
    background = Color(0xFF09090B),
    onBackground = Color(0xFFFAFAFA),
    surface = Color(0xFF141418),
    onSurface = Color(0xFFFAFAFA),
    surfaceVariant = Color(0xFF202026),
    onSurfaceVariant = Color(0xFFA1A1AA),
    outline = Color(0xFF3F3F46),
    error = Color(0xFFEF4444),
    onError = Color(0xFF2A0505)
)

private val LightStudioScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF475569),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF0EA5E9),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF1F5F9),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE6ECF3),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF)
)

val SpaceGroteskFont = FontFamily(Font(R.font.space_grotesk, FontWeight.Normal))
val PlusJakartaFont = FontFamily(Font(R.font.plus_jakarta_sans, FontWeight.Normal))
val JetBrainsMonoFont = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))
val NotoMyanmarFont = FontFamily(Font(R.font.noto_sans_myanmar, FontWeight.Normal))

fun buildStudioTypography(isBurmese: Boolean): Typography {
    val bodyFont = if (isBurmese) NotoMyanmarFont else PlusJakartaFont
    val displayFont = if (isBurmese) NotoMyanmarFont else SpaceGroteskFont
    return Typography(
        displaySmall = TextStyle(
            fontFamily = displayFont,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 36.sp
        ),
        headlineSmall = TextStyle(
            fontFamily = displayFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 28.sp
        ),
        titleMedium = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 24.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 24.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 20.sp
        ),
        labelLarge = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        labelSmall = TextStyle(
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )
    )
}

private val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun RzStudioTheme(
    themeMode: StudioThemeMode = StudioThemeMode.SILVER_CHROME,
    isBurmese: Boolean = false,
    content: @Composable () -> Unit
) {
    val (scheme, extended) = when (themeMode) {
        StudioThemeMode.SILVER_CHROME -> SilverChromeScheme to StudioExtendedColors(
            themeMode = themeMode,
            backgroundGradient = Brush.verticalGradient(
                listOf(Color(0xFF0A0F16), Color(0xFF131D29), Color(0xFF0B1119))
            ),
            glassSurface = Color(0xCC16202C),
            glassBorderBrush = Brush.linearGradient(
                listOf(Color(0x99E2E8F0), Color(0x3364748B), Color(0x6638BDF8))
            ),
            chromeHighlight = Color(0xFFE2E8F0),
            accentCyan = Color(0xFF38BDF8),
            recordCrimson = Color(0xFFFB7185),
            safeEmerald = Color(0xFF34D399),
            warnAmber = Color(0xFFFBBF24),
            isDark = true
        )
        StudioThemeMode.DARK_STUDIO -> DarkStudioScheme to StudioExtendedColors(
            themeMode = themeMode,
            backgroundGradient = Brush.verticalGradient(
                listOf(Color(0xFF09090B), Color(0xFF141418), Color(0xFF09090B))
            ),
            glassSurface = Color(0xD916161B),
            glassBorderBrush = Brush.linearGradient(
                listOf(Color(0x66F59E0B), Color(0x223F3F46), Color(0x44A1A1AA))
            ),
            chromeHighlight = Color(0xFFFAFAFA),
            accentCyan = Color(0xFFF59E0B),
            recordCrimson = Color(0xFFEF4444),
            safeEmerald = Color(0xFF22C55E),
            warnAmber = Color(0xFFF59E0B),
            isDark = true
        )
        StudioThemeMode.LIGHT_STUDIO -> LightStudioScheme to StudioExtendedColors(
            themeMode = themeMode,
            backgroundGradient = Brush.verticalGradient(
                listOf(Color(0xFFF1F5F9), Color(0xFFE2E8F0), Color(0xFFF8FAFC))
            ),
            glassSurface = Color(0xEBFFFFFF),
            glassBorderBrush = Brush.linearGradient(
                listOf(Color(0xFFFFFFFF), Color(0xFFCBD5E1), Color(0x660284C7))
            ),
            chromeHighlight = Color(0xFF1E293B),
            accentCyan = Color(0xFF0284C7),
            recordCrimson = Color(0xFFDC2626),
            safeEmerald = Color(0xFF059669),
            warnAmber = Color(0xFFD97706),
            isDark = false
        )
    }

    CompositionLocalProvider(LocalStudioColors provides extended) {
        MaterialTheme(
            colorScheme = scheme,
            typography = buildStudioTypography(isBurmese),
            shapes = StudioShapes,
            content = content
        )
    }
}
