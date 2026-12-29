package com.meemo.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val MeemoDarkColorScheme = darkColorScheme(
    primary = MeemoColors.CyanCore,
    onPrimary = MeemoColors.BgVoid,
    secondary = MeemoColors.AmberAccent,
    onSecondary = MeemoColors.BgVoid,
    tertiary = MeemoColors.CyanElectric,
    background = MeemoColors.BgVoid,
    onBackground = MeemoColors.IceWhite,
    surface = MeemoColors.BgSurfaceSolid,
    onSurface = MeemoColors.IceWhite,
    surfaceVariant = MeemoColors.BgDeepNavy,
    onSurfaceVariant = MeemoColors.TextSecondary,
    error = MeemoColors.DangerCoral,
    onError = MeemoColors.BgVoid,
    outline = MeemoColors.BgCardBorder
)

@Composable
fun MeemoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MeemoDarkColorScheme,
        typography = MeemoTypography,
        content = content
    )
}
