package app.altsquad.glyphgallery.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import app.altsquad.glyphgallery.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.altsquad.glyphgallery.model.ThemeMode

val LocalUseNothingSwitch = compositionLocalOf { false }
val LocalUseMonetMatrix = compositionLocalOf { false }

private val NothingRed = Color(0xFFD71921)
private val NothingRedBright = Color(0xFFFF2B33)

private val ExpressiveDarkScheme = darkColorScheme(
    primary = NothingRedBright,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF4F090C),
    onPrimaryContainer = Color(0xFFFFD6D8),
    secondary = Color(0xFFE0E0E0),
    onSecondary = Color(0xFF1A1A1A),
    secondaryContainer = Color(0xFF2C2C2E),
    onSecondaryContainer = Color(0xFFF2F2F2),
    tertiary = NothingRed,
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFF141416),
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF141416),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF28282C),
    onSurfaceVariant = Color(0xFFB0B0B6),
    outline = Color(0xFF6B6B72),
    outlineVariant = Color(0xFF2E2E33),
    surfaceContainerLowest = Color(0xFF0E0E10),
    surfaceContainerLow = Color(0xFF1A1A1D),
    surfaceContainer = Color(0xFF202024),
    surfaceContainerHigh = Color(0xFF29292E),
    surfaceContainerHighest = Color(0xFF333338)
)

private val ExpressiveLightScheme = lightColorScheme(
    primary = NothingRed,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDADC),
    onPrimaryContainer = Color(0xFF410004),
    secondary = Color(0xFF242426),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E6E9),
    onSecondaryContainer = Color(0xFF151517),
    tertiary = NothingRedBright,
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F7F8),
    onBackground = Color(0xFF111113),
    surface = Color(0xFFF7F7F8),
    onSurface = Color(0xFF111113),
    surfaceVariant = Color(0xFFE8E8EB),
    onSurfaceVariant = Color(0xFF56565C),
    outline = Color(0xFFCBCBD0),
    outlineVariant = Color(0xFFDFDFE3),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F2F4),
    surfaceContainer = Color(0xFFECECEF),
    surfaceContainerHigh = Color(0xFFE5E5E8),
    surfaceContainerHighest = Color(0xFFDDDDDF)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GlyphGalleryTheme(
    themeMode: ThemeMode,
    dynamicColors: Boolean,
    amoledDark: Boolean,
    useNdotFont: Boolean = false,
    useNothingSwitches: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    var scheme = when {
        dynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> ExpressiveDarkScheme
        else -> ExpressiveLightScheme
    }

    if (useDark && amoledDark) {
        scheme = scheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color.Black,
            surfaceContainer = Color(0xFF0D0D0F),
            surfaceContainerHigh = Color(0xFF151518),
            surfaceContainerHighest = Color(0xFF1E1E22)
        )
    }

    val baseTypo = Typography()
    // Bind all common heading weights to the real Regular OTF and disable fake-bold synthesis
    val ndotFamily = FontFamily(
        Font(R.font.ndot57_caps, weight = FontWeight.Normal),
        Font(R.font.ndot57_caps, weight = FontWeight.Medium),
        Font(R.font.ndot57_caps, weight = FontWeight.SemiBold),
        Font(R.font.ndot57_caps, weight = FontWeight.Bold)
    )
    val typography = if (useNdotFont) {
        baseTypo.copy(
            displayLarge = baseTypo.displayLarge.copy(fontFamily = ndotFamily, fontWeight = FontWeight.Normal, fontSynthesis = FontSynthesis.None),
            displayMedium = baseTypo.displayMedium.copy(fontFamily = ndotFamily, fontWeight = FontWeight.Normal, fontSynthesis = FontSynthesis.None),
            displaySmall = baseTypo.displaySmall.copy(fontFamily = ndotFamily, fontWeight = FontWeight.Normal, fontSynthesis = FontSynthesis.None),
            headlineLarge = baseTypo.headlineLarge.copy(fontFamily = ndotFamily, fontWeight = FontWeight.Normal, fontSynthesis = FontSynthesis.None),
            headlineMedium = baseTypo.headlineMedium.copy(fontFamily = ndotFamily, fontWeight = FontWeight.Normal, fontSynthesis = FontSynthesis.None),
            headlineSmall = baseTypo.headlineSmall.copy(fontFamily = ndotFamily, fontWeight = FontWeight.Normal, fontSynthesis = FontSynthesis.None),
            titleLarge = baseTypo.titleLarge.copy(fontFamily = ndotFamily, fontWeight = FontWeight.Normal, fontSynthesis = FontSynthesis.None)
        )
    } else baseTypo

    val useMonetMatrix = dynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    CompositionLocalProvider(
        LocalUseNothingSwitch provides useNothingSwitches,
        LocalUseMonetMatrix provides useMonetMatrix
    ) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            typography = typography,
            motionScheme = MotionScheme.expressive(),
            content = content
        )
    }
}
