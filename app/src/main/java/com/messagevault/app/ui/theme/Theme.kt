package com.messagevault.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.messagevault.app.R

/*
 * Tampilan 2.0: panel instrumen alat berat. Gelap = kabin malam (baja arang, lampu kuning alat berat); terang = siang di
 * lapangan (beton, tinta hitam). Warna kuat hanya dipakai untuk status, supaya BD merah langsung terlihat.
 */

/** Huruf isi. Barlow meminjam bentuk rambu jalan dan pelat nomor, jadi angka dan kode unit mudah dibedakan. */
val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold)
)

/** Huruf pelat: judul, kode unit, jam, dan angka besar. */
val BarlowPlate = FontFamily(
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold)
)

/** Warna satu status: [lamp] untuk lampu dan titik, [text] untuk tulisan (cukup kontras di kartu). */
@Immutable
data class StatusTone(val lamp: Color, val text: Color)

/** Warna panel yang tidak ada di skema Material. */
@Immutable
data class PanelColors(
    val dark: Boolean,
    val background: Color,
    val card: Color,
    val raised: Color,
    val groove: Color,
    val line: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    /** Kuning alat berat: tombol utama, jarum shift, sorot menu. */
    val accent: Color,
    val onAccent: Color,
    /** Kuning yang cukup gelap untuk tulisan. */
    val accentText: Color,
    val plate: Color,
    val onPlate: Color,
    val bd: StatusTone,
    val continued: StatusTone,
    val rfu: StatusTone,
    val running: StatusTone,
    val service: StatusTone,
    val greasing: StatusTone,
    val check: StatusTone
)

private val NightPanel = PanelColors(
    dark = true,
    background = Color(0xFF0D0F11), card = Color(0xFF15181B), raised = Color(0xFF1C2024), groove = Color(0xFF272C31), line = Color(0xFF30363C),
    ink = Color(0xFFF3F1EA), ink2 = Color(0xFFA9AEB1), ink3 = Color(0xFF7C848A),
    accent = Color(0xFFFFC629), onAccent = Color(0xFF17130A), accentText = Color(0xFFFFC629), plate = Color(0xFFF1EEE4), onPlate = Color(0xFF17191B),
    bd = StatusTone(Color(0xFFFF4F45), Color(0xFFFF6A61)), continued = StatusTone(Color(0xFFFFA733), Color(0xFFFFA733)), rfu = StatusTone(Color(0xFF4CD07D), Color(0xFF4CD07D)),
    running = StatusTone(Color(0xFF5B9BFF), Color(0xFF76ABFF)), service = StatusTone(Color(0xFFF08CE8), Color(0xFFF08CE8)), greasing = StatusTone(Color(0xFF2BC4D9), Color(0xFF2BC4D9)),
    check = StatusTone(Color(0xFFFFC629), Color(0xFFFFC629))
)

private val DayPanel = PanelColors(
    dark = false,
    background = Color(0xFFECEBE6), card = Color(0xFFFBFAF7), raised = Color(0xFFF4F2ED), groove = Color(0xFFE2DFD6), line = Color(0xFFD3CFC5),
    ink = Color(0xFF16181A), ink2 = Color(0xFF54595D), ink3 = Color(0xFF666B6E),
    accent = Color(0xFFF2B400), onAccent = Color(0xFF17130A), accentText = Color(0xFF7A5500), plate = Color(0xFF17191B), onPlate = Color(0xFFF6F3EA),
    bd = StatusTone(Color(0xFFC0261C), Color(0xFFA81D14)), continued = StatusTone(Color(0xFFC77700), Color(0xFF8A4C00)), rfu = StatusTone(Color(0xFF1B7F3E), Color(0xFF11652F)),
    running = StatusTone(Color(0xFF1F62D6), Color(0xFF1A54B8)), service = StatusTone(Color(0xFFA13AA8), Color(0xFF8B2C92)), greasing = StatusTone(Color(0xFF00808F), Color(0xFF00626E)),
    check = StatusTone(Color(0xFFE0A400), Color(0xFF6B4B00))
)

val LocalPanel = staticCompositionLocalOf { NightPanel }

private val DarkColors = darkColorScheme(
    primary = NightPanel.accent,
    onPrimary = NightPanel.onAccent,
    primaryContainer = Color(0xFF3B300F),
    onPrimaryContainer = Color(0xFFFFE9A8),
    secondary = Color(0xFF76ABFF),
    onSecondary = Color(0xFF0A1B33),
    secondaryContainer = Color(0xFF1B2F4B),
    onSecondaryContainer = Color(0xFFD6E5FF),
    tertiary = Color(0xFF2BC4D9),
    onTertiary = Color(0xFF00262C),
    tertiaryContainer = Color(0xFF103C43),
    onTertiaryContainer = Color(0xFFC6F3FA),
    background = NightPanel.background,
    onBackground = NightPanel.ink,
    surface = NightPanel.background,
    onSurface = NightPanel.ink,
    surfaceVariant = NightPanel.groove,
    onSurfaceVariant = NightPanel.ink2,
    surfaceContainerLowest = Color(0xFF090B0C),
    surfaceContainerLow = Color(0xFF121517),
    surfaceContainer = NightPanel.card,
    surfaceContainerHigh = NightPanel.raised,
    surfaceContainerHighest = NightPanel.groove,
    outline = Color(0xFF4E565D),
    outlineVariant = NightPanel.line,
    error = Color(0xFFFF6A61),
    onError = Color(0xFF3A0906),
    errorContainer = Color(0xFF4A1C19),
    onErrorContainer = Color(0xFFFFDAD5),
    // Pesan singkat di bawah layar: pelat terang di kabin malam.
    inverseSurface = NightPanel.plate,
    inverseOnSurface = NightPanel.onPlate,
    inversePrimary = Color(0xFF7A5500)
)

// Siang: tombol Material memakai tinta hitam; kuningnya dipakai lewat komponen panel, karena tulisan kuning tidak terbaca di terang.
private val LightColors = lightColorScheme(
    primary = Color(0xFF24282B),
    onPrimary = Color(0xFFFBFAF7),
    primaryContainer = Color(0xFFFFE7A3),
    onPrimaryContainer = Color(0xFF2B2000),
    secondary = Color(0xFF1A54B8),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE7FB),
    onSecondaryContainer = Color(0xFF0B2450),
    tertiary = Color(0xFF00626E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDEBEF),
    onTertiaryContainer = Color(0xFF00272C),
    background = DayPanel.background,
    onBackground = DayPanel.ink,
    surface = DayPanel.background,
    onSurface = DayPanel.ink,
    surfaceVariant = DayPanel.groove,
    onSurfaceVariant = DayPanel.ink2,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6F4EF),
    surfaceContainer = DayPanel.card,
    surfaceContainerHigh = DayPanel.raised,
    surfaceContainerHighest = DayPanel.groove,
    outline = Color(0xFF8D9193),
    outlineVariant = DayPanel.line,
    error = Color(0xFFA81D14),
    onError = Color.White,
    errorContainer = Color(0xFFF8DAD6),
    onErrorContainer = Color(0xFF410E0B),
    inverseSurface = DayPanel.plate,
    inverseOnSurface = DayPanel.onPlate,
    inversePrimary = Color(0xFFFFC629)
)

/** Warna status tambahan yang dipakai layar arsip, Status, dan media. */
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
    success = NightPanel.rfu.text,
    onSuccessContainer = Color(0xFFCFF7DB),
    successContainer = Color(0xFF16351F),
    warning = NightPanel.continued.text,
    warningContainer = Color(0xFF3A2A10),
    onWarningContainer = Color(0xFFFFE6C2),
    incomingBubble = NightPanel.raised,
    outgoingBubble = Color(0xFF3B300F),
    onOutgoingBubble = Color(0xFFFFEFC2)
)

private val LightStatus = StatusColors(
    success = DayPanel.rfu.text,
    onSuccessContainer = Color(0xFF0B3B1C),
    successContainer = Color(0xFFD5EFDC),
    warning = DayPanel.continued.text,
    warningContainer = Color(0xFFFFEBCB),
    onWarningContainer = Color(0xFF4A2A00),
    incomingBubble = Color.White,
    outgoingBubble = Color(0xFFFFEBB0),
    onOutgoingBubble = Color(0xFF2B2000)
)

val LocalStatusColors = staticCompositionLocalOf { DarkStatus }

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(9.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

private val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = 88.sp, lineHeight = 88.sp),
    displayMedium = TextStyle(fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = 50.sp, lineHeight = 52.sp),
    displaySmall = TextStyle(fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = 38.sp, lineHeight = 42.sp),
    headlineLarge = TextStyle(fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp),
    headlineMedium = TextStyle(fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 29.sp, letterSpacing = 0.2.sp),
    titleMedium = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Normal, fontSize = 16.5.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Normal, fontSize = 15.5.sp, lineHeight = 21.5.sp),
    bodySmall = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, lineHeight = 17.sp),
    labelSmall = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 12.5.sp, lineHeight = 16.sp)
)

/** Jam, HM, dan angka di baris laporan: huruf pelat dengan lebar angka sama. */
val PlateNumber = TextStyle(fontFamily = BarlowPlate, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 22.sp, fontFeatureSettings = "tnum")

val MonoStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, letterSpacing = 0.2.sp)

@Composable
fun MessageVaultTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalStatusColors provides if (darkTheme) DarkStatus else LightStatus,
        LocalPanel provides if (darkTheme) NightPanel else DayPanel
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
