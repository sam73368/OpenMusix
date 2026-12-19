/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.tv

import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.R

@Stable
class TvTextEntryState {
    var target by mutableStateOf<TvTextFieldTarget?>(null)
}

@Composable
fun rememberTvTextEntryState(): TvTextEntryState = remember { TvTextEntryState() }

@Composable
fun Modifier.tvTextEntry(
    state: TvTextEntryState,
    onlyInFocusScope: Boolean = false,
): Modifier {
    if (!LocalTvLayout.current) return this
    val view = LocalView.current
    return onPreviewKeyEvent { event ->
        val confirmKey = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
        if (!confirmKey || state.target != null) return@onPreviewKeyEvent false
        if (onlyInFocusScope && !TvFocusFallback.focusInScope) return@onPreviewKeyEvent false
        val field = TvFocusFallback.focusedTextField(view) ?: return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyUp) state.target = field
        true
    }
}

@Composable
fun TvTextEntryDialog(state: TvTextEntryState) {
    val target = state.target ?: return
    val view = LocalView.current
    var text by remember(target) { mutableStateOf(target.text) }
    val firstKey = remember(target) { FocusRequester() }
    LaunchedEffect(target) {
        val imm = view.context.getSystemService(InputMethodManager::class.java)
        repeat(4) {
            imm?.hideSoftInputFromWindow(view.windowToken, 0)
            delay(90)
        }
    }
    Dialog(
        onDismissRequest = { state.target = null },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier =
                Modifier
                    .height(470.dp)
                    .clip(RoundedCornerShape(20.dp)),
        ) {
            TvSearchKeyboard(
                focusRequester = firstKey,
                query = text,
                onQueryChange = { text = it },
                onSearch = { value ->
                    target.setText(value)
                    state.target = null
                },
                onVoiceSearch = null,
                title = stringResource(R.string.tv_text_entry_title),
                confirmLabel = stringResource(R.string.tv_text_entry_confirm),
                confirmIcon = R.drawable.done,
                masked = target.masked,
                extendedKeys = true,
            )
        }
    }
}

@Composable
fun TvTextEntryHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!LocalTvLayout.current) {
        content()
        return
    }
    val state = rememberTvTextEntryState()
    Box(modifier = modifier.tvTextEntry(state)) {
        content()
    }
    TvTextEntryDialog(state)
}

@Composable
fun TvTextEntryColumnHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!LocalTvLayout.current) {
        content()
        return
    }
    val state = rememberTvTextEntryState()
    Column(modifier = modifier.fillMaxWidth().tvTextEntry(state)) {
        content()
    }
    TvTextEntryDialog(state)
}

/**
 * TV stand-in for a search text field. A real text field pops up the system
 * keyboard as soon as the remote focuses it, and that keyboard then swallows
 * the D-pad (the remote could not get past the Radio search field). This pill
 * is a plain focusable row: OK opens the app's own TV keyboard dialog.
 */
@Composable
fun TvTextEntryPill(
    text: String,
    placeholder: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int = R.drawable.search,
) {
    val state = rememberTvTextEntryState()
    val focus = rememberTvFocusState()
    val latestText = androidx.compose.runtime.rememberUpdatedState(text)
    val latestOnChange = androidx.compose.runtime.rememberUpdatedState(onTextChange)
    val shape = RoundedCornerShape(28.dp)
    androidx.compose.foundation.layout.Row(
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        modifier =
            modifier
                .height(56.dp)
                .tvFocusRing(focus, 28.dp, 2.dp)
                .onFocusChanged { focus.focused = it.isFocused }
                .clip(shape)
                .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable {
                    state.target =
                        TvTextFieldTarget(
                            text = latestText.value,
                            masked = false,
                            setText = { value ->
                                latestOnChange.value(value)
                                true
                            },
                            submit = null,
                        )
                }.padding(horizontal = 18.dp),
    ) {
        androidx.compose.material3.Icon(
            painter = androidx.compose.ui.res.painterResource(iconRes),
            contentDescription = null,
            tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
        androidx.compose.material3.Text(
            text = text.ifEmpty { placeholder },
            style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
            color =
                if (text.isEmpty()) {
                    androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                },
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
    TvTextEntryDialog(state)
}
