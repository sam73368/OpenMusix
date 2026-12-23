/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val NavigationLabelMaxSize = 10.5.sp
private val NavigationLabelGap = 4.dp
private const val NavigationLabelMinScale = 0.5f

/**
 * One text size for every tab of a bottom bar, small enough for the longest label ("Bibliothèque")
 * to stay inside its own tab. The bar's width and the phone's font size are both user settings.
 * Labels must be drawn with no letter spacing.
 */
@Composable
fun rememberNavigationLabelSize(
    labels: List<String>,
    tabWidthPx: Float,
    style: TextStyle = MaterialTheme.typography.labelMedium,
    maxSize: TextUnit = NavigationLabelMaxSize,
): TextUnit {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val widest =
        remember(labels, style, maxSize, measurer, density) {
            val measured = style.copy(fontSize = maxSize, letterSpacing = 0.sp)
            labels.maxOfOrNull { measurer.measure(it, measured, softWrap = false, maxLines = 1).size.width } ?: 0
        }
    val room = tabWidthPx - with(density) { NavigationLabelGap.toPx() }
    if (widest <= 0 || room <= 0f) return maxSize
    return maxSize * (room / widest).coerceIn(NavigationLabelMinScale, 1f)
}
