package com.blupie.app.ui.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

object BlupieTheme {
    val colors: BlupieColorPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalBlupieColors.current

    val typography: BlupieTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalBlupieTypography.current

    val spacing: BlupieSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalBlupieSpacing.current
}

@Composable
fun BlupieTheme(
    colors: BlupieColorPalette = BlupieColorPalette(),
    typography: BlupieTypography = BlupieTypography(),
    spacing: BlupieSpacing = BlupieSpacing(),
    content: @Composable () -> Unit,
) {
    val materialColors = lightColorScheme(
        primary = colors.cobaltPrimary,
        onPrimary = colors.inkOnPrimary,
        primaryContainer = colors.cobaltSoft,
        onPrimaryContainer = colors.inkPrimary,
        background = colors.skyIce,
        onBackground = colors.inkPrimary,
        surface = colors.skyHighlight,
        onSurface = colors.inkPrimary,
        onSurfaceVariant = colors.inkSecondary,
        error = colors.failureContent,
        errorContainer = colors.failureContainer,
    )

    val materialTypography = Typography(
        headlineLarge = typography.editorialHero,
        headlineMedium = typography.editorialTitle,
        titleLarge = typography.sectionTitle,
        titleMedium = typography.cardTitle,
        bodyLarge = typography.bodyLarge,
        bodyMedium = typography.bodyMedium,
        labelLarge = typography.buttonLabel,
        labelMedium = typography.chipLabel,
        labelSmall = typography.caption,
    )

    CompositionLocalProvider(
        LocalBlupieColors provides colors,
        LocalBlupieTypography provides typography,
        LocalBlupieSpacing provides spacing,
    ) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = materialTypography,
            content = content,
        )
    }
}
