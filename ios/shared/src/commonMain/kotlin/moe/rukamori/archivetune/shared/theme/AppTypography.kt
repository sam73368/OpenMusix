/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object AppFont {
    var family: FontFamily = FontFamily.Default
}

val AppShapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )

private fun style(
    size: Int,
    line: Int,
    spacing: Double,
    weight: FontWeight = FontWeight.Normal,
) = TextStyle(
    fontFamily = AppFont.family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = spacing.sp,
)

fun appTypography(): Typography =
    Typography(
        displayLarge = style(57, 64, -0.25),
        displayMedium = style(45, 52, 0.0),
        displaySmall = style(36, 44, 0.0),
        headlineLarge = style(32, 40, 0.0),
        headlineMedium = style(28, 36, 0.0),
        headlineSmall = style(24, 32, 0.0),
        titleLarge = style(22, 28, 0.0),
        titleMedium = style(16, 24, 0.15, FontWeight.Medium),
        titleSmall = style(14, 20, 0.1, FontWeight.Medium),
        bodyLarge = style(16, 24, 0.5),
        bodyMedium = style(14, 20, 0.25),
        bodySmall = style(12, 16, 0.4),
        labelLarge = style(14, 20, 0.1, FontWeight.Medium),
        labelMedium = style(12, 16, 0.5, FontWeight.Medium),
        labelSmall = style(11, 16, 0.5, FontWeight.Medium),
    )
