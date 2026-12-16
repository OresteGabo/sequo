package dev.orestegabo.sequo.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import dev.orestegabo.sequo.design.SequoLightColors
import dev.orestegabo.sequo.design.SequoDarkColors
import dev.orestegabo.sequo.design.SequoTypography
import dev.orestegabo.sequo.design.SequoThemeShapes

private val CustomerLightColors = SequoLightColors.copy(
    primary = Color(0xFF214E3A),
    primaryContainer = Color(0xFFE5EEE7),
    onPrimaryContainer = Color(0xFF214E3A),
    surfaceTint = Color(0xFF214E3A),
    background = Color(0xFFF8F7F4),
    onBackground = Color(0xFF1A1C1A),
    surface = Color.White,
    onSurface = Color(0xFF1A1C1A),
    surfaceVariant = Color(0xFFEFECE6),
    onSurfaceVariant = Color(0xFF6B706C),
    outline = Color(0xFF807F78),
    outlineVariant = Color(0xFFE8E6E1),
    surfaceDim = Color(0xFFECE9E2),
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F2ED),
    surfaceContainer = Color(0xFFEFECE6),
    surfaceContainerHigh = Color(0xFFECE9E2),
    surfaceContainerHighest = Color(0xFFE8E6E1),
)

internal val SequoPrimary = CustomerLightColors.primary
internal val SequoSecondary = CustomerLightColors.secondary
internal val SequoAccent = CustomerLightColors.tertiary
internal val SequoSurface = CustomerLightColors.surface
internal val SequoBackground = CustomerLightColors.background
internal val SequoSurfaceVariant = CustomerLightColors.surfaceVariant
internal val SequoOnSurface = CustomerLightColors.onSurface
internal val SequoOnSurfaceVariant = CustomerLightColors.onSurfaceVariant
internal val SequoOutline = CustomerLightColors.outline

@Composable
internal fun SequoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    colorScheme: ColorScheme = if (darkTheme) SequoDarkColors else CustomerLightColors,
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = colorScheme, typography = SequoTypography,
        shapes = SequoThemeShapes, content = content)
}

internal val sequoColorScheme: ColorScheme = CustomerLightColors

internal data class SequoUiPalette(
    val ambientBottom: Color = SequoSurfaceVariant,
    val ambientLineStrong: Color = SequoPrimary.copy(alpha = 0.13f),
    val ambientLineSoft: Color = SequoAccent.copy(alpha = 0.10f),
    val ambientCirclePrimary: Color = SequoPrimary.copy(alpha = 0.08f),
    val ambientCircleSecondary: Color = SequoAccent.copy(alpha = 0.08f),
    val ambientPanelTop: Color = SequoPrimary.copy(alpha = 0.05f),
    val ambientPanelBottom: Color = SequoAccent.copy(alpha = 0.04f),
    val floatingShell: Color = SequoSurface,
    val floatingShellBorder: Color = SequoOutline.copy(alpha = 0.45f),
)

internal val sequoUi = SequoUiPalette()
