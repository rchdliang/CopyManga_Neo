package com.rchdliang.copymanga_neo.multiplatform.ui.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun TextStyle.regular() = copy(fontWeight = FontWeight.Normal)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val Typography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    )
).run {
    copy(
        titleMedium = titleMedium.regular(),
        titleSmall = titleSmall.regular(),
        labelLarge = labelLarge.regular(),
        labelMedium = labelMedium.regular(),
        labelSmall = labelSmall.regular(),
        displayLargeEmphasized = displayLargeEmphasized.regular(),
        displayMediumEmphasized = displayMediumEmphasized.regular(),
        displaySmallEmphasized = displaySmallEmphasized.regular(),
        headlineLargeEmphasized = headlineLargeEmphasized.regular(),
        headlineMediumEmphasized = headlineMediumEmphasized.regular(),
        headlineSmallEmphasized = headlineSmallEmphasized.regular(),
        titleLargeEmphasized = titleLargeEmphasized.regular(),
        titleMediumEmphasized = titleMediumEmphasized.regular(),
        titleSmallEmphasized = titleSmallEmphasized.regular(),
        bodyLargeEmphasized = bodyLargeEmphasized.regular(),
        bodyMediumEmphasized = bodyMediumEmphasized.regular(),
        bodySmallEmphasized = bodySmallEmphasized.regular(),
        labelLargeEmphasized = labelLargeEmphasized.regular(),
        labelMediumEmphasized = labelMediumEmphasized.regular(),
        labelSmallEmphasized = labelSmallEmphasized.regular()
    )
}