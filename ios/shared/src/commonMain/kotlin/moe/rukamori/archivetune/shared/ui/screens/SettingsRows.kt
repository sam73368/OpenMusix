/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.ui.AppIcons

private const val FOLDED_LINES = 4
private val BarHeight = 64.dp
private val BarFade = 20.dp
private val GroupShape = RoundedCornerShape(20.dp)
private val LocalInSettingsGroup = staticCompositionLocalOf { false }

@Composable
internal fun SettingsLayout(
    title: String,
    onBack: () -> Unit,
    contentPadding: PaddingValues,
    content: LazyListScope.() -> Unit,
) {
    val top = contentPadding.calculateTopPadding()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(top = top + BarHeight, bottom = contentPadding.calculateBottomPadding() + 16.dp),
            modifier = Modifier.fillMaxSize(),
            content = content,
        )
        SettingsTopBar(title, onBack, top)
    }
}

@Composable
internal fun SettingsTopBar(
    title: String,
    onBack: () -> Unit,
    topInset: Dp,
) {
    val scheme = MaterialTheme.colorScheme
    val page = scheme.background
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val fade = BarFade.toPx()
                drawRect(page)
                drawRect(
                    Brush.verticalGradient(listOf(page, page.copy(alpha = 0.6f), page.copy(alpha = 0f)), startY = size.height, endY = size.height + fade),
                    topLeft = Offset(0f, size.height),
                    size = Size(size.width, fade),
                )
            }.padding(top = topInset)
            .height(BarHeight),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 68.dp),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 12.dp)
                .size(48.dp)
                .clip(CircleShape)
                .background(scheme.surfaceContainerHigh)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(AppIcons.Back, contentDescription = "Retour", tint = scheme.onSurface, modifier = Modifier.size(22.dp)) }
    }
}

internal class SettingsGroupScope {
    val rows = mutableListOf<@Composable () -> Unit>()

    fun row(content: @Composable () -> Unit) {
        rows += content
    }
}

internal fun LazyListScope.settingsGroup(
    title: String? = null,
    build: SettingsGroupScope.() -> Unit,
) {
    val rows = SettingsGroupScope().apply(build).rows
    if (rows.isEmpty()) return
    item { SettingsGroup(title, rows) }
}

@Composable
internal fun SettingsGroup(
    title: String?,
    rows: List<@Composable () -> Unit>,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        if (title != null) SettingsSection(title)
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(GroupShape).background(scheme.surfaceContainerHigh)) {
            rows.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 52.dp), thickness = 0.5.dp, color = scheme.outlineVariant.copy(alpha = 0.3f))
                CompositionLocalProvider(LocalInSettingsGroup provides true, content = row)
            }
        }
    }
}

@Composable
private fun Modifier.settingsCard(): Modifier =
    if (LocalInSettingsGroup.current) {
        fillMaxWidth()
    } else {
        fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .clip(GroupShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    }

private fun Modifier.rowInside(): Modifier = heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp)

@Composable
internal fun SettingsSection(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 9.dp, bottom = 6.dp),
    )
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    icon: ImageVector? = null,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.settingsCard().toggleable(checked, role = Role.Switch, onValueChange = onChange).rowInside(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon)
        RowTexts(title, subtitle, Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        SettingsSwitch(checked)
    }
}

@Composable
internal fun ActionRow(
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.settingsCard().clickable(enabled = enabled, onClick = onClick).alpha(if (enabled) 1f else 0.62f).rowInside(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon)
        RowTexts(title, subtitle, Modifier.weight(1f))
        if (!LocalInSettingsGroup.current) {
            Spacer(Modifier.width(6.dp))
            RowChevron()
        }
    }
}

@Composable
internal fun InfoRow(
    title: String,
    value: String,
    icon: ImageVector? = null,
) {
    Row(Modifier.settingsCard().rowInside(), verticalAlignment = Alignment.CenterVertically) {
        RowIcon(icon)
        RowTexts(title, value)
    }
}

@Composable
internal fun <T> ChoiceRow(
    title: String,
    subtitle: String,
    choices: List<Pair<T, String>>,
    selected: T,
    icon: ImageVector? = null,
    onSelect: (T) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Row(Modifier.settingsCard().clickable { open = true }.rowInside(), verticalAlignment = Alignment.CenterVertically) {
        RowIcon(icon)
        Column(Modifier.weight(1f)) {
            RowTexts(title, subtitle)
            Text(
                choices.firstOrNull { it.first == selected }?.second.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.primary,
                modifier =
                    Modifier
                        .padding(top = 8.dp)
                        .clip(CircleShape)
                        .background(scheme.primary.copy(alpha = 0.12f))
                        .padding(horizontal = 16.dp, vertical = 7.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        RowChevron()
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    choices.forEach { (value, label) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    open = false
                                    onSelect(value)
                                }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = value == selected, onClick = null)
                            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Annuler") } },
        )
    }
}

@Composable
internal fun ContentRow(
    title: String,
    subtitle: String,
    icon: ImageVector? = null,
    content: @Composable () -> Unit,
) {
    Row(Modifier.settingsCard().rowInside(), verticalAlignment = Alignment.CenterVertically) {
        RowIcon(icon)
        Column(Modifier.weight(1f)) {
            RowTexts(title, subtitle)
            content()
        }
    }
}

@Composable
private fun RowIcon(icon: ImageVector?) {
    if (icon == null) return
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
    Spacer(Modifier.width(14.dp))
}

@Composable
private fun RowChevron() =
    Icon(AppIcons.NavigateNext, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f), modifier = Modifier.size(18.dp))

@Composable
private fun RowTexts(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var expanded by remember(subtitle) { mutableStateOf(false) }
    var overflowing by remember(subtitle) { mutableStateOf(false) }
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = scheme.onSurface)
        if (subtitle.isNotBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else FOLDED_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) overflowing = it.hasVisualOverflow },
                modifier = Modifier.padding(top = 1.dp),
            )
            if (overflowing || expanded) {
                Text(
                    if (expanded) "Voir moins" else "Voir plus",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.primary,
                    modifier = Modifier.clickable { expanded = !expanded }.padding(vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsSwitch(checked: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val track by animateColorAsState(if (checked) scheme.primary else scheme.surfaceVariant)
    val place by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.68f, stiffness = 1500f))
    Box(
        Modifier.size(52.dp, 32.dp).clip(CircleShape).background(track).border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .padding(start = 2.dp)
                .graphicsLayer { translationX = place * 24.dp.toPx() }
                .size(24.dp)
                .clip(CircleShape)
                .background(if (checked) scheme.onPrimary else scheme.onSurface),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(AppIcons.Check, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(15.dp))
            }
        }
    }
}
