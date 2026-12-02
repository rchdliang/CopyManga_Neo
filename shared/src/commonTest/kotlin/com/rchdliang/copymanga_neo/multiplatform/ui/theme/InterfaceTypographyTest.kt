package com.rchdliang.copymanga_neo.multiplatform.ui.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.text.font.FontWeight
import kotlin.test.Test
import kotlin.test.assertEquals

class InterfaceTypographyTest {
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test fun standardAndEmphasizedRolesUseRegularWeight() = with(Typography) {
        val styles = listOf(
            displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall,
            titleLarge, titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall,
            displayLargeEmphasized, displayMediumEmphasized, displaySmallEmphasized,
            headlineLargeEmphasized, headlineMediumEmphasized, headlineSmallEmphasized,
            titleLargeEmphasized, titleMediumEmphasized, titleSmallEmphasized,
            bodyLargeEmphasized, bodyMediumEmphasized, bodySmallEmphasized,
            labelLargeEmphasized, labelMediumEmphasized, labelSmallEmphasized
        )
        styles.forEach { assertEquals(FontWeight.Normal, it.fontWeight) }
    }
}
