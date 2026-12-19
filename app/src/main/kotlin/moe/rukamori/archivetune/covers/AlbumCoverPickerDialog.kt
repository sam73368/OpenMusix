/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.covers

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.ui.tv.TvTokens
import moe.rukamori.archivetune.ui.tv.rememberTvFocusState
import moe.rukamori.archivetune.ui.tv.tvFocusRing
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.delay

/**
 * Full-screen picker opened from the album menu: searches album-art catalogues,
 * shows a grid of covers, a large preview of the one tapped, and saves it.
 */
@Composable
fun AlbumCoverPickerDialog(
    albumId: String,
    albumTitle: String,
    artistName: String?,
    currentThumbnail: String?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    val initialQuery = listOfNotNull(artistName?.takeIf { it.isNotBlank() }, albumTitle).joinToString(" ")
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var submitted by rememberSaveable { mutableStateOf(initialQuery) }
    var loading by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(emptyList<CoverCandidate>()) }
    val failed = remember { mutableStateListOf<String>() }
    var selected by remember { mutableStateOf<CoverCandidate?>(null) }
    var saving by remember { mutableStateOf(false) }
    val hasOverride = remember { AlbumCoverOverrides.hasOverride(albumId) }
    // TV: the field is filled from the TV keyboard (no IME "search" action), so a
    // changed query searches by itself; there is no photo picker on a TV.
    val tv = LocalTvLayout.current
    val firstFocus = remember { FocusRequester() }

    if (tv) {
        LaunchedEffect(query) {
            val trimmed = query.trim()
            if (trimmed.isEmpty() || trimmed == submitted) return@LaunchedEffect
            delay(350)
            submitted = trimmed
        }
    }

    LaunchedEffect(submitted) {
        loading = true
        failed.clear()
        results = AlbumCoverSearch.search(submitted)
        loading = false
    }

    fun save(url: String) {
        if (saving) return
        saving = true
        scope.launch {
            AlbumCoverEditor.apply(context, database, albumId, currentThumbnail, url)
            Toast.makeText(context, R.string.album_cover_updated, Toast.LENGTH_SHORT).show()
            saving = false
            onDismiss()
        }
    }

    val pickImage =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val local = AlbumCoverEditor.importFromDevice(context, albumId, uri)
                if (local == null) {
                    Toast.makeText(context, R.string.album_cover_import_failed, Toast.LENGTH_SHORT).show()
                } else {
                    selected = CoverCandidate(local, local, albumTitle, artistName, context.getString(R.string.album_cover_from_device))
                }
            }
        }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                        .then(
                            if (tv) {
                                Modifier.padding(horizontal = TvTokens.ScreenPaddingHorizontal, vertical = TvTokens.ScreenPaddingVertical)
                            } else {
                                Modifier
                            },
                        ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.focusRequester(firstFocus)) {
                        Icon(painterResource(R.drawable.close), contentDescription = stringResource(R.string.album_cover_close))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.album_cover_change),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = albumTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (tv) {
                    moe.rukamori.archivetune.ui.tv.TvTextEntryPill(
                        text = query,
                        placeholder = stringResource(R.string.album_cover_search_hint),
                        onTextChange = { query = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    )
                } else OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.album_cover_search_hint)) },
                    leadingIcon = { Icon(painterResource(R.drawable.search), contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(painterResource(R.drawable.close), contentDescription = null)
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions =
                        KeyboardActions(onSearch = {
                            keyboard?.hide()
                            submitted = query.trim()
                        }),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    if (!tv) {
                        FilledTonalButton(
                            onClick = {
                                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        ) {
                            Icon(painterResource(R.drawable.image), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.album_cover_from_device))
                        }
                    }
                    if (hasOverride) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    AlbumCoverEditor.reset(context, database, albumId)
                                    Toast.makeText(context, R.string.album_cover_restored, Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                }
                            },
                        ) {
                            Icon(painterResource(R.drawable.restore), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.album_cover_restore))
                        }
                    }
                }

                val visible = results.filterNot { it.url in failed }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        visible.isEmpty() ->
                            Text(
                                text = stringResource(R.string.album_cover_no_results),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.Center).padding(32.dp),
                            )
                        else ->
                            LazyVerticalGrid(
                                columns = if (tv) GridCells.Fixed(6) else GridCells.Adaptive(150.dp),
                                contentPadding = PaddingValues(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(visible, key = { it.url }) { candidate ->
                                    CoverTile(
                                        candidate = candidate,
                                        tv = tv,
                                        onClick = { selected = candidate },
                                        onError = { if (candidate.url !in failed) failed += candidate.url },
                                    )
                                }
                            }
                    }
                }
            }
        }

        // Remote: start on the close button so the first D-pad press lands inside the dialog.
        if (tv) {
            LaunchedEffect(Unit) {
                repeat(5) {
                    delay(80)
                    if (runCatching { firstFocus.requestFocus() }.isSuccess) return@LaunchedEffect
                }
            }
        }

        selected?.let { candidate ->
            val useFocus = remember { FocusRequester() }
            if (tv) {
                LaunchedEffect(candidate) {
                    repeat(5) {
                        delay(80)
                        if (runCatching { useFocus.requestFocus() }.isSuccess) return@LaunchedEffect
                    }
                }
            }
            AlertDialog(
                onDismissRequest = { if (!saving) selected = null },
                title = { Text(stringResource(R.string.album_cover_preview)) },
                text = {
                    Column {
                        AsyncImage(
                            model = candidate.url,
                            contentDescription = candidate.title,
                            contentScale = ContentScale.Crop,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(candidate.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        candidate.artist?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            text = candidate.sourceLabel(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    TextButton(enabled = !saving, onClick = { save(candidate.url) }, modifier = Modifier.focusRequester(useFocus)) {
                        Text(stringResource(R.string.album_cover_use))
                    }
                },
                dismissButton = {
                    TextButton(enabled = !saving, onClick = { selected = null }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                },
            )
        }
    }
}

private fun CoverCandidate.sourceLabel(): String = listOfNotNull(source, size?.let { "${it}×$it" }).joinToString(" · ")

@Composable
private fun CoverTile(
    candidate: CoverCandidate,
    tv: Boolean,
    onClick: () -> Unit,
    onError: () -> Unit,
) {
    val focus = rememberTvFocusState()
    Column(
        modifier =
            Modifier
                .then(
                    if (tv) {
                        Modifier
                            .tvFocusRing(focus, 12.dp)
                            .onFocusChanged { focus.focused = it.isFocused }
                    } else {
                        Modifier
                    },
                ).clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = candidate.previewUrl,
            contentDescription = candidate.title,
            contentScale = ContentScale.Crop,
            onError = { onError() },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = candidate.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        candidate.artist?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = candidate.sourceLabel(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
