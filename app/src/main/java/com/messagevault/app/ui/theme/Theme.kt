package com.messagevault.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Palet: biru tua (navy) + cyan, dengan aksen status.
private val Navy950 = Color(0xFF060C18)
private val Navy900 = Color(0xFF0A1222)
private val Navy850 = Color(0xFF0E182C)
private val Navy800 = Color(0xFF131F36)
private val Navy700 = Color(0xFF1A2842)
private val Navy600 = Color(0xFF24344F)
private val Cyan400 = Color(0xFF22D3EE)
private val Cyan700 = Color(0xFF0E7490)
private val Blue400 = Color(0xFF60A5FA)
private val Blue700 = Color(0xFF1D4ED8)

private val DarkColors = darkColorScheme(
    primary = Cyan400,
    onPrimary = Color(0xFF00252D),
    primaryContainer = Color(0xFF0B4A5C),
    onPrimaryContainer = Color(0xFFCCF6FF),
    secondary = Blue400,
    onSecondary = Color(0xFF04193A),
    secondaryContainer = Color(0xFF16305A),
    onSecondaryContainer = Color(0xFFD9E6FF),
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF00201C),
    tertiaryContainer = Color(0xFF0F4A44),
    onTertiaryContainer = Color(0xFFCFFAF1),
    background = Navy900,
    onBackground = Color(0xFFE4EAF4),
    surface = Navy900,
    onSurface = Color(0xFFE4EAF4),
    surfaceVariant = Navy700,
    onSurfaceVariant = Color(0xFFA7B4CA),
    surfaceContainerLowest = Navy950,
    surfaceContainerLow = Navy850,
    surfaceContainer = Navy800,
    surfaceContainerHigh = Navy700,
    surfaceContainerHighest = Navy600,
    outline = Color(0xFF3B4A66),
    outlineVariant = Color(0xFF26344D),
    error = Color(0xFFFF8E86),
    onError = Color(0xFF4A0C08),
    errorContainer = Color(0xFF5B1A16),
    onErrorContainer = Color(0xFFFFDAD5)
)

private val LightColors = lightColorScheme(
    primary = Cyan700,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCBF3FB),
    onPrimaryContainer = Color(0xFF003642),
    secondary = Blue700,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE7FF),
    onSecondaryContainer = Color(0xFF0B1E47),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCCF5EF),
    onTertiaryContainer = Color(0xFF00201C),
    background = Color(0xFFF4F7FB),
    onBackground = Color(0xFF0D1626),
    surface = Color(0xFFF4F7FB),
    onSurface = Color(0xFF0D1626),
    surfaceVariant = Color(0xFFE1E8F2),
    onSurfaceVariant = Color(0xFF4A5871),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9FBFE),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEDF2F8),
    surfaceContainerHighest = Color(0xFFE3EAF3),
    outline = Color(0xFF9AA8BE),
    outlineVariant = Color(0xFFD4DCE8),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

/** Warna status tambahan yang tidak ada di skema Material. */
@Immutable
data class StatusColors(
    val success: Color,
    val onSuccessContainer: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val incomingBubble: Color,
    val outgoingBubble: Color,
    val onOutgoingBubble: Color
)

private val DarkStatus = StatusColors(
    success = Color(0xFF4ADE80),
    onSuccessContainer = Color(0xFFCFF7DB),
    successContainer = Color(0xFF12391F),
    warning = Color(0xFFFBBF24),
    warningContainer = Color(0xFF3D2E07),
    onWarningContainer = Color(0xFFFFEBB8),
    incomingBubble = Navy700,
    outgoingBubble = Color(0xFF0B4A5C),
    onOutgoingBubble = Color(0xFFDDF8FF)
)

private val LightStatus = StatusColors(
    success = Color(0xFF15803D),
    onSuccessContainer = Color(0xFF0B3B1C),
    successContainer = Color(0xFFD7F5E0),
    warning = Color(0xFFB45309),
    warningContainer = Color(0xFFFFF0CC),
    onWarningContainer = Color(0xFF4A2A00),
    incomingBubble = Color.White,
    outgoingBubble = Color(0xFFCBF3FB),
    onOutgoingBubble = Color(0xFF003642)
)

val LocalStatusColors = staticCompositionLocalOf { DarkStatus }

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

private val base = Typography()
private val AppTypography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = base.bodyLarge.copy(lineHeight = 24.sp),
    bodyMedium = base.bodyMedium.copy(lineHeight = 21.sp),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = base.labelMedium,
    labelSmall = base.labelSmall
)

val MonoStyle = TextStyle(fontSize = 12.sp, letterSpacing = 0.2.sp)

@Composable
fun MessageVaultTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(
        LocalStatusColors provides if (darkTheme) DarkStatus else LightStatus
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
