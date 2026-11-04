package com.pdfshelf.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.pdfshelf.R

private val LightColors = lightColorScheme(
    primary = Color(0xFF2C5C86),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E4F7),
    onPrimaryContainer = Color(0xFF0B1E2E),
    secondary = Color(0xFF4F5F6E),
    background = Color(0xFFFBFAF8),
    onBackground = Color(0xFF1B1C1E),
    surface = Color(0xFFFBFAF8),
    onSurface = Color(0xFF1B1C1E),
    surfaceVariant = Color(0xFFE3E2E0),
    onSurfaceVariant = Color(0xFF46474A),
    surfaceContainerLow = Color(0xFFF4F3F1),
    surfaceContainer = Color(0xFFEEEDEC),
    outlineVariant = Color(0xFFC7C6C4),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA6C9EE),
    onPrimary = Color(0xFF0A2F4D),
    primaryContainer = Color(0xFF23445F),
    onPrimaryContainer = Color(0xFFD3E4F7),
    secondary = Color(0xFFB6C6D6),
    background = Color(0xFF121315),
    onBackground = Color(0xFFE5E2E0),
    surface = Color(0xFF121315),
    onSurface = Color(0xFFE5E2E0),
    surfaceVariant = Color(0xFF292A2C),
    onSurfaceVariant = Color(0xFFC8C7C5),
    surfaceContainerLow = Color(0xFF1B1C1E),
    surfaceContainer = Color(0xFF1F2022),
    outlineVariant = Color(0xFF3A3B3D),
)

/**
 * Inter (SIL Open Font License) ships with the app so the UI looks the same on every OEM
 * skin — Roboto is replaced by Vivo/Xiaomi/Samsung system faces on some phones.
 */
private val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private val PdfShelfTypeScale = Typography(
    titleLarge = TextStyle(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
)

private val PdfShelfTypography = PdfShelfTypeScale.withFontFamily(Inter)

/** Applies one family to every Material 3 type role, keeping the sizes above. */
private fun Typography.withFontFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

@Composable
fun PdfShelfTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PdfShelfTypography,
        content = content,
    )
}
