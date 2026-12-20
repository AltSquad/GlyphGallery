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

private val ExpressiveDarkScheme = darkColorScheme(
    primary = Color(0xFFFF8A6B),
    onPrimary = Color(0xFF3E0A04),
    primaryContainer = Color(0xFF74232A),
    onPrimaryContainer = Color(0xFFFFDAD2),
    secondary = Color(0xFFE7BDB6),
    onSecondary = Color(0xFF442925),
    secondaryContainer = Color(0xFF4A1B1E),
    onSecondaryContainer = Color(0xFFFFDAD2),
    tertiary = Color(0xFFF3C677),
    onTertiary = Color(0xFF3D2A00),
    background = Color(0xFF140D0E),
    onBackground = Color(0xFFF5ECEC),
    surface = Color(0xFF140D0E),
    onSurface = Color(0xFFF5ECEC),
    surfaceVariant = Color(0xFF3A2829),
    onSurfaceVariant = Color(0xFFCBB8B7),
    surfaceContainerLowest = Color(0xFF0E0809),
    surfaceContainerLow = Color(0xFF1C1314),
    surfaceContainer = Color(0xFF231819),
    surfaceContainerHigh = Color(0xFF2E2022),
    surfaceContainerHighest = Color(0xFF39292B)
)

private val ExpressiveLightScheme = lightColorScheme(
    primary = Color(0xFF9C3D35),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDAD3),
    onPrimaryContainer = Color(0xFF3F0404),
    secondary = Color(0xFF775650),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDAD3),
    onSecondaryContainer = Color(0xFF2C1511),
    background = Color(0xFFFFF8F6),
    onBackground = Color(0xFF231918),
    surface = Color(0xFFFFF8F6),
    onSurface = Color(0xFF231918),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF0ED),
    surfaceContainer = Color(0xFFFCEAE6),
    surfaceContainerHigh = Color(0xFFF6E4E0),
    surfaceContainerHighest = Color(0xFFF0DEDB)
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
            surfaceContainerLow = Color(0xFF0C0C0E),
            surfaceContainer = Color(0xFF141417),
            surfaceContainerHigh = Color(0xFF1D1D21),
            surfaceContainerHighest = Color(0xFF27272C)
        )
    }

    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        content = content
    )
}
