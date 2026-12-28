package io.github.zrpc.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.zrpc.R
import io.github.zrpc.data.ThemeMode
import io.github.zrpc.rpc.RpcMode

val Blurple = Color(0xFF5865F2)
val OnlineGreen = Color(0xFF23A55A)
val IdleYellow = Color(0xFFF0B232)
val DndRed = Color(0xFFF23F43)

private val Light = lightColorScheme(
    primary = Color(0xFF4A42D6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE2E0FF),
    onPrimaryContainer = Color(0xFF17105E),
    secondary = Color(0xFF585A78),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4E4F6),
    onSecondaryContainer = Color(0xFF1B1D36),
    tertiary = Color(0xFF17733F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDF3DB),
    onTertiaryContainer = Color(0xFF00391B),
    background = Color(0xFFF5F4FB),
    onBackground = Color(0xFF191A26),
    surface = Color(0xFFF5F4FB),
    onSurface = Color(0xFF191A26),
    surfaceVariant = Color(0xFFE4E3EF),
    onSurfaceVariant = Color(0xFF585A6E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFFCFBFF),
    surfaceContainerHigh = Color(0xFFECEBF6),
    surfaceContainerHighest = Color(0xFFE5E4F1),
    outline = Color(0xFF8A8BA0),
    outlineVariant = Color(0xFFD6D5E4),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFABA6FF),
    onPrimary = Color(0xFF191052),
    primaryContainer = Color(0xFF352D9B),
    onPrimaryContainer = Color(0xFFE6E3FF),
    secondary = Color(0xFFC1C3E0),
    onSecondary = Color(0xFF2A2C45),
    secondaryContainer = Color(0xFF2C2F48),
    onSecondaryContainer = Color(0xFFDFE0F6),
    tertiary = Color(0xFF6FDB9B),
    onTertiary = Color(0xFF00391B),
    tertiaryContainer = Color(0xFF123D27),
    onTertiaryContainer = Color(0xFFB4F2CB),
    background = Color(0xFF0D0E15),
    onBackground = Color(0xFFE9E9F4),
    surface = Color(0xFF0D0E15),
    onSurface = Color(0xFFE9E9F4),
    surfaceVariant = Color(0xFF2A2C3D),
    onSurfaceVariant = Color(0xFFA6A8BE),
    surfaceContainerLowest = Color(0xFF08090E),
    surfaceContainerLow = Color(0xFF161824),
    surfaceContainer = Color(0xFF1A1C29),
    surfaceContainerHigh = Color(0xFF212434),
    surfaceContainerHighest = Color(0xFF292C3E),
    outline = Color(0xFF6E7189),
    outlineVariant = Color(0xFF323548),
)

@OptIn(ExperimentalTextApi::class)
private fun outfit(w: FontWeight) =
    Font(R.font.outfit, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))

val Outfit = FontFamily(outfit(FontWeight.Normal), outfit(FontWeight.Medium), outfit(FontWeight.SemiBold), outfit(FontWeight.Bold))

/** Outfit for headings, labels and buttons; the system font for reading text. */
private val ZrpcType = Typography().run {
    fun TextStyle.head(w: FontWeight) = copy(fontFamily = Outfit, fontWeight = w)
    copy(
        displaySmall = displaySmall.head(FontWeight.Bold),
        headlineLarge = headlineLarge.head(FontWeight.Bold),
        headlineMedium = headlineMedium.head(FontWeight.Bold),
        headlineSmall = headlineSmall.head(FontWeight.SemiBold),
        titleLarge = titleLarge.head(FontWeight.SemiBold),
        titleMedium = titleMedium.head(FontWeight.SemiBold),
        titleSmall = titleSmall.head(FontWeight.SemiBold),
        labelLarge = labelLarge.head(FontWeight.SemiBold),
        labelMedium = labelMedium.head(FontWeight.Medium),
    )
}

private val ZrpcShapes = Shapes(
    extraSmall = RoundedCornerShape(14.dp), // text fields and menus
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

/** Each RPC mode has its own color, so you can tell at a glance what is running. */
@Composable
fun RpcMode.accent(): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (this) {
        RpcMode.CUSTOM -> if (dark) Color(0xFFABA6FF) else Color(0xFF4A42D6)
        RpcMode.APPS -> if (dark) Color(0xFF6FDB9B) else Color(0xFF17733F)
        RpcMode.MEDIA -> if (dark) Color(0xFFFF9DBB) else Color(0xFFB02A5B)
        RpcMode.CONSOLE -> if (dark) Color(0xFF7CC4FF) else Color(0xFF1762A6)
        RpcMode.EXPERIMENTAL -> if (dark) Color(0xFFFFC46B) else Color(0xFF8A5200)
    }
}

@Composable
fun ZrpcTheme(mode: ThemeMode, dynamic: Boolean, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val ctx = LocalContext.current
    val scheme = when {
        dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, typography = ZrpcType, shapes = ZrpcShapes, content = content)
}
