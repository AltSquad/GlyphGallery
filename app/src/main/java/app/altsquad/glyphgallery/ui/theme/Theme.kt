package app.altsquad.glyphgallery.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.altsquad.glyphgallery.model.ThemeMode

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
    background = Color(0xFF0B0B0C),
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF0B0B0C),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF232326),
    onSurfaceVariant = Color(0xFFA9A9AF),
    outline = Color(0xFF3A3A3F),
    outlineVariant = Color(0xFF26262A),
    surfaceContainerLowest = Color(0xFF050506),
    surfaceContainerLow = Color(0xFF121214),
    surfaceContainer = Color(0xFF18181B),
    surfaceContainerHigh = Color(0xFF212124),
    surfaceContainerHighest = Color(0xFF2B2B30)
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
            surfaceContainerLow = Color(0xFF0A0A0B),
            surfaceContainer = Color(0xFF121214),
            surfaceContainerHigh = Color(0xFF1B1B1E),
            surfaceContainerHighest = Color(0xFF242428)
        )
    }

    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        content = content
    )
}
