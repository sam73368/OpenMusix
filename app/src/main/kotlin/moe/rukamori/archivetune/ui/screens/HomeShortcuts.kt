/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class HomeShortcut(
    val key: String,
    @DrawableRes val icon: Int,
    val title: String,
    val subtitle: String,
    val accent: Color,
    val showBadge: Boolean = false,
    val onClick: () -> Unit,
)

object HomeShortcutAccents {
    val Pink = Color(0xFFFF4FA3)
    val Cyan = Color(0xFF2FD8FF)
    val Violet = Color(0xFF8B6CFF)
    val Amber = Color(0xFFFFB547)
    val Green = Color(0xFF3EE6A0)
}

@Composable
fun HomeShortcutsRow(
    title: String,
    shortcuts: List<HomeShortcut>,
    modifier: Modifier = Modifier,
) {
    if (shortcuts.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(shortcuts, key = { it.key }) { shortcut ->
                HomeShortcutCard(shortcut)
            }
        }
    }
}

@Composable
private fun HomeShortcutCard(shortcut: HomeShortcut) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier =
            Modifier
                .width(148.dp)
                .height(118.dp)
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            shortcut.accent.copy(alpha = 0.22f),
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                        ),
                    ),
                ).border(1.dp, shortcut.accent.copy(alpha = 0.28f), shape)
                .clickable(onClick = shortcut.onClick)
                .padding(14.dp),
    ) {
        Box {
            Box(
                modifier =
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(shortcut.accent.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(shortcut.icon),
                    contentDescription = null,
                    tint = shortcut.accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            if (shortcut.showBadge) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = shortcut.title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = shortcut.subtitle,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
