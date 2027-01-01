package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.core.designsystem.R

val RoundedUiFont = FontFamily(
    Font(R.font.aperire_round_regular, FontWeight.Normal),
    Font(R.font.aperire_round_bold, FontWeight.Bold),
)

private fun Typography.rounded(): Typography = copy(
    displayLarge = displayLarge.copy(fontFamily = RoundedUiFont),
    displayMedium = displayMedium.copy(fontFamily = RoundedUiFont),
    displaySmall = displaySmall.copy(fontFamily = RoundedUiFont),
    headlineLarge = headlineLarge.copy(fontFamily = RoundedUiFont),
    headlineMedium = headlineMedium.copy(fontFamily = RoundedUiFont),
    headlineSmall = headlineSmall.copy(fontFamily = RoundedUiFont),
    titleLarge = titleLarge.copy(fontFamily = RoundedUiFont),
    titleMedium = titleMedium.copy(fontFamily = RoundedUiFont),
    titleSmall = titleSmall.copy(fontFamily = RoundedUiFont),
    bodyLarge = bodyLarge.copy(fontFamily = RoundedUiFont),
    bodyMedium = bodyMedium.copy(fontFamily = RoundedUiFont),
    bodySmall = bodySmall.copy(fontFamily = RoundedUiFont),
    labelLarge = labelLarge.copy(fontFamily = RoundedUiFont),
    labelMedium = labelMedium.copy(fontFamily = RoundedUiFont),
    labelSmall = labelSmall.copy(fontFamily = RoundedUiFont),
    displayLargeEmphasized = displayLargeEmphasized.copy(fontFamily = RoundedUiFont),
    displayMediumEmphasized = displayMediumEmphasized.copy(fontFamily = RoundedUiFont),
    displaySmallEmphasized = displaySmallEmphasized.copy(fontFamily = RoundedUiFont),
    headlineLargeEmphasized = headlineLargeEmphasized.copy(fontFamily = RoundedUiFont),
    headlineMediumEmphasized = headlineMediumEmphasized.copy(fontFamily = RoundedUiFont),
    headlineSmallEmphasized = headlineSmallEmphasized.copy(fontFamily = RoundedUiFont),
    titleLargeEmphasized = titleLargeEmphasized.copy(fontFamily = RoundedUiFont),
    titleMediumEmphasized = titleMediumEmphasized.copy(fontFamily = RoundedUiFont),
    titleSmallEmphasized = titleSmallEmphasized.copy(fontFamily = RoundedUiFont),
    bodyLargeEmphasized = bodyLargeEmphasized.copy(fontFamily = RoundedUiFont),
    bodyMediumEmphasized = bodyMediumEmphasized.copy(fontFamily = RoundedUiFont),
    bodySmallEmphasized = bodySmallEmphasized.copy(fontFamily = RoundedUiFont),
    labelLargeEmphasized = labelLargeEmphasized.copy(fontFamily = RoundedUiFont),
    labelMediumEmphasized = labelMediumEmphasized.copy(fontFamily = RoundedUiFont),
    labelSmallEmphasized = labelSmallEmphasized.copy(fontFamily = RoundedUiFont),
)

internal val RoundedMenuTypography = Typography().rounded()

val ExpressiveTypography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.25).sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 34.sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
).rounded()
