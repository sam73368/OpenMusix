/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.listentogether.LtCodec
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.SuggestionChip
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.shared.listentogether.GiphyApi
import moe.rukamori.archivetune.shared.listentogether.GiphyItem
import moe.rukamori.archivetune.shared.listentogether.LtChatEntry
import moe.rukamori.archivetune.shared.listentogether.LtTypingUser
import moe.rukamori.archivetune.shared.listentogether.SharedGif
import moe.rukamori.archivetune.shared.listentogether.TrackInfo
import moe.rukamori.archivetune.shared.platform.GifUploadCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.ui.AnimatedGif
import moe.rukamori.archivetune.shared.ui.OpenMusixCyan
import moe.rukamori.archivetune.shared.ui.OpenMusixPink

private val quickReactions = listOf("❤️", "👍", "😂", "😮", "😢", "🔥")

@Composable
internal fun LtAvatar(
    name: String,
    image: ByteArray?,
    size: Dp,
) {
    if (image != null) {
        AsyncImage(
            model = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape),
        )
        return
    }
    val hash = name.fold(0) { total, char -> total * 31 + char.code }
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(Color.hsv(hash.mod(360).toFloat(), 0.42f, 0.58f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            (name.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar() ?: '?').toString(),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.46f).sp,
        )
    }
}

@Composable
internal fun TypingLine(users: List<LtTypingUser>) {
    if (users.isEmpty()) return
    val names = users.map { it.username }
    Text(
        when (names.size) {
            1 -> "${names[0]} écrit…"
            2 -> "${names[0]} et ${names[1]} écrivent…"
            else -> "${names.size} personnes écrivent…"
        },
        style = MaterialTheme.typography.bodySmall,
        fontStyle = FontStyle.Italic,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

private fun withMentions(
    text: String,
    myName: String,
): AnnotatedString =
    buildAnnotatedString {
        append(text)
        LtCodec.mentionRanges(text).forEach { range ->
            val color = if (text.substring(range.first + 1, range.last + 1).equals(myName.trim(), ignoreCase = true)) OpenMusixPink else OpenMusixCyan
            addStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold), range.first, range.last + 1)
        }
    }

@Composable
internal fun MentionSuggestions(
    draft: String,
    names: List<String>,
    onPick: (String) -> Unit,
) {
    val query = LtCodec.mentionBeingTyped(draft) ?: return
    val matches = names.filter { name -> LtCodec.mentionsIn("@$name").singleOrNull() == name && name.startsWith(query, ignoreCase = true) && !name.equals(query, ignoreCase = true) }
    if (matches.isEmpty()) return
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(matches) { name ->
            SuggestionChip(onClick = { onPick(draft.substring(0, draft.lastIndexOf('@')) + "@$name ") }, label = { Text("@$name") })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatLine(
    entry: LtChatEntry,
    avatar: ByteArray?,
    myName: String,
    isHost: Boolean,
    onOpen: () -> Unit,
    onReact: (String) -> Unit,
    onPlay: (TrackInfo) -> Unit,
) {
    if (entry.system) {
        Text(
            entry.text,
            style = MaterialTheme.typography.bodySmall,
            fontStyle = FontStyle.Italic,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        return
    }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = !entry.deleted, onClick = onOpen)
                .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        LtAvatar(entry.username, avatar, 32.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(if (entry.mine) "Toi" else entry.username, "épinglé".takeIf { entry.pinned }, "modifié".takeIf { entry.edited }).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = if (entry.mine) OpenMusixCyan else OpenMusixPink,
            )
            if (entry.deleted) {
                Text(
                    "Message supprimé",
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            entry.replyTo?.let { reply ->
                Text(
                    "↪ ${reply.username} : ${reply.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            entry.gifUrl?.let { url ->
                val ratio = if (entry.gifWidth > 0 && entry.gifHeight > 0) entry.gifWidth.toFloat() / entry.gifHeight else 1.3f
                AnimatedGif(
                    url,
                    Modifier
                        .padding(vertical = 4.dp)
                        .widthIn(max = 220.dp)
                        .fillMaxWidth()
                        .aspectRatio(ratio.coerceIn(0.5f, 2.5f))
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
            if (entry.text.isNotBlank()) Text(withMentions(entry.text, myName), style = MaterialTheme.typography.bodyMedium)
            entry.sharedTrack?.let { track ->
                TrackLine(track, if (isHost) "Touche pour la jouer" else "Touche pour la proposer", onClick = { onPlay(track) })
            }
            if (entry.reactions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    entry.reactions.forEach { (emoji, names) ->
                        Text(
                            "$emoji ${names.size}",
                            style = MaterialTheme.typography.labelMedium,
                            modifier =
                                Modifier
                                    .clip(CircleShape)
                                    .background(if (myName in names) OpenMusixCyan.copy(alpha = 0.3f) else MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { onReact(emoji) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageSheet(
    entry: LtChatEntry,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
) {
    var custom by remember { mutableStateOf("") }

    fun run(action: () -> Unit) {
        action()
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            quickReactions.forEach { emoji ->
                Text(
                    emoji,
                    fontSize = 28.sp,
                    modifier = Modifier.clip(CircleShape).clickable { run { onReact(emoji) } }.padding(8.dp),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = custom,
                onValueChange = { custom = it.take(16) },
                placeholder = { Text("Autre emoji du clavier") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { run { onReact(custom.trim()) } }, enabled = custom.isNotBlank()) { Text("Réagir") }
        }
        ActionRow("Répondre", "Cite ce message dans ta réponse") { run(onReply) }
        if (entry.text.isNotBlank()) ActionRow("Copier", "Copie le texte du message") { run(onCopy) }
        ActionRow(if (entry.pinned) "Désépingler" else "Épingler", "Visible en haut de la discussion pour tout le salon") { run(onPin) }
        if (entry.mine && entry.text.isNotBlank()) ActionRow("Modifier", "Corrige le texte pour tout le monde") { run(onEdit) }
        if (canDelete) ActionRow("Supprimer pour tous", "Le message disparaît chez tout le monde") { run(onDelete) }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GifSheet(
    platform: PlatformServices,
    onDismiss: () -> Unit,
    onPick: (SharedGif) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<GiphyItem>>(emptyList()) }
    var nextOffset by remember { mutableStateOf<Int?>(null) }
    var page by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>("Chargement…") }
    var uploading by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        delay(400)
        message = "Chargement…"
        val result = GiphyApi.load(query)
        items = result?.items.orEmpty()
        nextOffset = result?.nextOffset
        message =
            when {
                result == null -> "GIPHY ne répond pas. Réessaie plus tard."
                result.items.isEmpty() -> "Aucun GIF trouvé."
                else -> null
            }
    }
    LaunchedEffect(page) {
        val offset = nextOffset ?: return@LaunchedEffect
        val asked = query
        val result = GiphyApi.load(asked, offset) ?: return@LaunchedEffect
        if (asked != query) return@LaunchedEffect
        items = items + result.items
        nextOffset = result.nextOffset
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(110.dp),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Chercher un GIF") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = {
                            uploading = true
                            platform.shareGifFromPhotos(
                                object : GifUploadCallback {
                                    override fun onUploaded(
                                        url: String?,
                                        width: Int,
                                        height: Int,
                                        error: String?,
                                    ) {
                                        uploading = false
                                        if (url != null) onPick(SharedGif(url, width, height)) else error?.let { message = it }
                                    }
                                },
                            )
                        },
                        enabled = !uploading,
                        modifier = Modifier.padding(vertical = 6.dp),
                    ) { Text(if (uploading) "Envoi du GIF…" else "GIF de l'iPhone") }
                    Text(
                        "Propulsé par GIPHY. Un GIF de l'iPhone est mis en ligne sur catbox.moe, où toute personne ayant le lien peut le voir.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp)) }
                }
            }
            itemsIndexed(items) { index, item ->
                if (index == items.lastIndex && nextOffset != null) LaunchedEffect(items.size) { page++ }
                AsyncImage(
                    model = item.preview,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { item.shared?.let(onPick) },
                )
            }
        }
    }
}
