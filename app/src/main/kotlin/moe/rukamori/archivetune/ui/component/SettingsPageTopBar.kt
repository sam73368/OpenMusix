/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.component

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.LocalStableSystemBarsTopPadding
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.ui.tv.tvBackButtonFocus

/** Height of the soft fade drawn under the bar so rows never cut hard into it. */
private val SettingsTopBarFade = 20.dp

/**
 * The one top bar for every settings-style page (OpenMusix 2.x redesign).
 *
 * The bar paints an OPAQUE page-coloured backing behind the status bar and the
 * title row, then fades out over [SettingsTopBarFade] below it, so the title and
 * the clock never sit on top of the rows scrolling underneath — whatever the
 * Liquid Glass setting or Android version (the header haze draws nothing below
 * Android 12 or with Liquid Glass off). The title is centred on the screen and
 * scrolls (marquee) instead of being cut with an ellipsis.
 */
@Composable
fun SettingsPageTopBar(
    titleText: String,
    onBack: () -> Unit,
    onBackLongClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val systemBarsTopPadding = LocalStableSystemBarsTopPadding.current
    val isTv = LocalTvLayout.current
    val pageColor = MaterialTheme.colorScheme.surface

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .drawBehind {
                    val fade = SettingsTopBarFade.toPx()
                    drawRect(color = pageColor, size = Size(size.width, size.height))
                    drawRect(
                        brush =
                            Brush.verticalGradient(
                                colors = listOf(pageColor, pageColor.copy(alpha = 0.6f), Color.Transparent),
                                startY = size.height,
                                endY = size.height + fade,
                            ),
                        topLeft = Offset(0f, size.height),
                        size = Size(size.width, fade),
                    )
                }.padding(top = systemBarsTopPadding)
                .height(64.dp),
    ) {
        Text(
            text = titleText,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 64.dp)
                    .basicMarquee(iterations = Int.MAX_VALUE),
        )

        Surface(
            shape = CircleShape,
            color = if (isTv) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier =
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp),
        ) {
            IconButton(
                modifier = Modifier.tvBackButtonFocus(),
                onClick = onBack,
                onLongClick = onBackLongClick,
            ) {
                Icon(
                    painter = painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp),
            content = actions,
        )
    }
}
