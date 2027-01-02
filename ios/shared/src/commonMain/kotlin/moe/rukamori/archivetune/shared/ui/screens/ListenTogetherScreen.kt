/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import moe.rukamori.archivetune.shared.account.AccountState
import moe.rukamori.archivetune.shared.account.LocalAccount
import moe.rukamori.archivetune.shared.listentogether.ListenTogether
import moe.rukamori.archivetune.shared.listentogether.LtChatEntry
import moe.rukamori.archivetune.shared.listentogether.LtCodec
import moe.rukamori.archivetune.shared.listentogether.LtConnectionState
import moe.rukamori.archivetune.shared.listentogether.LtRole
import moe.rukamori.archivetune.shared.listentogether.LtServers
import moe.rukamori.archivetune.shared.listentogether.RepliedMessage
import moe.rukamori.archivetune.shared.listentogether.TrackInfo
import moe.rukamori.archivetune.shared.listentogether.UserInfo
import moe.rukamori.archivetune.shared.platform.AvatarCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.OpenMusixCyan
import moe.rukamori.archivetune.shared.ui.OpenMusixPink
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.Thumbnail

@Composable
fun ListenTogetherScreen(
    navigator: Navigator,
    platform: PlatformServices,
    contentPadding: PaddingValues,
) {
    val session = ListenTogether.shared
    if (session == null) {
        LazyColumn(contentPadding = contentPadding) {
            item { ScreenHeader(title = "Écoute partagée", onBack = navigator::back) }
            item { EmptyText("L'écoute partagée n'est pas disponible.") }
        }
        return
    }
    DisposableEffect(session) {
        session.setRoomVisible(true)
        onDispose { session.setRoomVisible(false) }
    }
    val room by session.room.collectAsState()
    val notice by session.notice.collectAsState()
    if (room == null) LobbyContent(session, notice, navigator, platform, contentPadding) else RoomContent(session, notice, navigator, platform, contentPadding)
}

@Composable
private fun NoticeRow(
    text: String,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss) { Icon(AppIcons.Close, contentDescription = "Fermer") }
    }
}

@Composable
private fun LobbyContent(
    session: ListenTogether,
    notice: String?,
    navigator: Navigator,
    platform: PlatformServices,
    contentPadding: PaddingValues,
) {
    val settings by session.settings.collectAsState()
    val connection by session.connection.collectAsState()
    val accountState by LocalAccount.current.state.collectAsState()
    val accountName = (accountState as? AccountState.SignedIn)?.info?.name
    var name by remember { mutableStateOf(settings.username.ifBlank { accountName.orEmpty() }) }
    var roomName by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var waitingForHost by remember { mutableStateOf(false) }
    var customServer by remember { mutableStateOf(false) }
    val busy = connection == LtConnectionState.CONNECTING || (waitingForHost && connection == LtConnectionState.CONNECTED)
    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "", onBack = navigator::back) }
        item { LobbyHero() }
        notice?.let { message ->
            item {
                NoticeRow(message) {
                    waitingForHost = false
                    session.dismissNotice()
                }
            }
        }
        item {
            Column(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LobbyField(name, { name = it.take(32) }, "Nom d'utilisateur", AppIcons.Person)
                LobbyField(roomName, { roomName = it.take(64) }, "Nom du salon", AppIcons.Edit)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Group, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Code du salon", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                RoomCodeField(code) { code = it }
                val joining = code.isNotEmpty()
                FilledTonalButton(
                    onClick = {
                        waitingForHost = joining
                        if (joining) session.joinRoom(code, name) else session.createRoom(name, roomName)
                    },
                    enabled = name.isNotBlank() && (!joining || code.length >= 4) && !busy,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(if (joining) AppIcons.Group else AppIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (joining) "Rejoindre" else "Créer")
                }
            }
        }
        if (busy) {
            item {
                Text(
                    if (connection == LtConnectionState.CONNECTING) "Connexion au serveur…" else "Demande envoyée. En attente de l'accord de l'hôte…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpenMusixCyan,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        item { SettingsSection("Photo de profil") }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LtAvatar(name, remember(settings.avatar) { settings.avatar?.let(LtCodec::avatarBytes) }, 48.dp)
                Spacer(Modifier.width(12.dp))
                TextButton(onClick = {
                    platform.pickAvatar(
                        object : AvatarCallback {
                            override fun onPicked(base64: String?) {
                                if (base64 != null) session.setAvatar(base64)
                            }
                        },
                    )
                }) { Text(if (settings.avatar == null) "Choisir une photo" else "Changer la photo") }
                if (settings.avatar != null) TextButton(onClick = { session.setAvatar(null) }) { Text("Retirer") }
            }
        }
        item { SettingsSection("Serveur") }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LtServers.servers.forEach { server ->
                    FilterChip(
                        selected = settings.serverUrl == server.url,
                        onClick = { session.updateSettings { it.copy(serverUrl = server.url) } },
                        label = { Text(server.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
                FilterChip(
                    selected = LtServers.servers.none { it.url == settings.serverUrl },
                    onClick = { customServer = true },
                    label = { Text("Serveur personnalisé") },
                )
            }
            if (customServer) {
                var url by remember { mutableStateOf(settings.customServerUrl) }
                val valid = url.trim().let { it.startsWith("ws://") || it.startsWith("wss://") }
                AlertDialog(
                    onDismissRequest = { customServer = false },
                    title = { Text("Serveur personnalisé") },
                    text = { OutlinedTextField(url, { url = it }, label = { Text("Adresse du serveur") }, placeholder = { Text("wss://") }, singleLine = true) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                session.updateSettings { it.copy(serverUrl = url.trim(), customServerUrl = url.trim()) }
                                customServer = false
                            },
                            enabled = valid,
                        ) { Text("Utiliser ce serveur") }
                    },
                    dismissButton = { TextButton(onClick = { customServer = false }) { Text("Annuler") } },
                )
            }
        }
        item {
            Text(
                "Choisis le même serveur que tes amis. Les salons d'OpenMusix Android et iPhone sont compatibles." +
                    if (LtServers.usesProtobuf(settings.serverUrl)) " Ce serveur ne prend pas en charge la discussion." else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        item { SettingsSection("Notifications") }
        item {
            SwitchRow("Messages de la discussion", "Une notification avec réponse directe quand quelqu'un écrit dans le salon", settings.chatNotifications) { value ->
                session.updateSettings { it.copy(chatNotifications = value) }
            }
        }
        item { SettingsSection("Quand tu es l'hôte") }
        item {
            SwitchRow("Accepter tout le monde", "Les personnes qui ont le code entrent sans que tu aies à accepter", settings.autoApproveJoins) { value ->
                session.updateSettings { it.copy(autoApproveJoins = value) }
            }
        }
        item {
            SwitchRow("Jouer les propositions tout de suite", "Une chanson proposée par un invité passe sans attendre ton accord", settings.autoApproveSuggestions) { value ->
                session.updateSettings { it.copy(autoApproveSuggestions = value) }
            }
        }
        item { SettingsSection("Utilisateurs bloqués") }
        if (settings.blockedUsers.isEmpty()) {
            item {
                Text(
                    "Aucun utilisateur bloqué",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
        items(settings.blockedUsers, key = { "blocked-$it" }) { name ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = { session.unblock(name) }) { Text("Débloquer") }
            }
        }
    }
}

@Composable
private fun LobbyHero() {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(80.dp).clip(CircleShape).background(scheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(AppIcons.Group, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(40.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text("ÉCOUTE PARTAGÉE", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                Text("Écoute partagée", style = MaterialTheme.typography.headlineLarge, color = scheme.onSurface)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Écoutez de la musique avec vos amis en temps réel, sur iPhone ou Android. Créez un salon pour être l'hôte ou entrez un code pour en rejoindre un.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LobbyField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
) = OutlinedTextField(
    value = value,
    onValueChange = onChange,
    placeholder = { Text(label) },
    leadingIcon = { Icon(icon, contentDescription = label) },
    singleLine = true,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth(),
)

/** One box per character of the code, as on Android. */
@Composable
private fun RoomCodeField(
    code: String,
    onChange: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    BasicTextField(
        value = code,
        onValueChange = { value -> onChange(value.filter { it.isLetterOrDigit() }.uppercase().take(CODE_LENGTH)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Code du salon" },
        decorationBox = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(CODE_LENGTH) { index ->
                    val next = index == code.length.coerceAtMost(CODE_LENGTH - 1)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .border(if (next) 2.dp else 1.dp, if (next) scheme.primary else scheme.outlineVariant, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(code.getOrNull(index)?.toString().orEmpty(), style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                    }
                }
            }
        },
    )
}

private const val CODE_LENGTH = 8

@Composable
private fun RoomContent(
    session: ListenTogether,
    notice: String?,
    navigator: Navigator,
    platform: PlatformServices,
    contentPadding: PaddingValues,
) {
    val room by session.room.collectAsState()
    val role by session.role.collectAsState()
    val me by session.userId.collectAsState()
    val connection by session.connection.collectAsState()
    val requests by session.joinRequests.collectAsState()
    val suggestions by session.suggestions.collectAsState()
    val buffering by session.bufferingUsers.collectAsState()
    val chat by session.chat.collectAsState()
    val typing by session.typing.collectAsState()
    val avatars by session.avatars.collectAsState()
    val roomName by session.roomName.collectAsState()
    val myVolume by session.myVolume.collectAsState()
    val memberVolumes by session.memberVolumes.collectAsState()
    val settings by session.settings.collectAsState()
    val myAvatar = remember(settings.avatar) { settings.avatar?.let(LtCodec::avatarBytes) }
    var selected by remember { mutableStateOf<LtChatEntry?>(null) }
    var editing by remember { mutableStateOf<LtChatEntry?>(null) }
    var pickingGif by remember { mutableStateOf(false) }
    var pickingSong by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    var renaming by remember { mutableStateOf<String?>(null) }
    var managed by remember { mutableStateOf<UserInfo?>(null) }
    var draft by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<RepliedMessage?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    val current = room ?: return
    val coHostIds by session.coHostIds.collectAsState()
    val isRoomHost = role == LtRole.HOST

    // A co-host has the host's powers, except naming co-hosts and giving the room away.
    val isHost = isRoomHost || me in coHostIds

    fun avatarOf(userId: String): ByteArray? = if (userId == me) myAvatar else avatars[userId]

    selected?.let { entry ->
        MessageSheet(
            entry = entry,
            canDelete = entry.mine || isHost,
            onDismiss = { selected = null },
            onReact = { emoji -> session.toggleReaction(entry, emoji) },
            onReply = {
                editing = null
                replyTo = RepliedMessage(entry.username, entry.text.ifBlank { if (entry.gifUrl != null) "GIF" else entry.sharedTrack?.title.orEmpty() }.take(80))
            },
            onPin = { session.setPinned(entry, !entry.pinned) },
            onEdit = {
                replyTo = null
                editing = entry
                draft = entry.text
            },
            onDelete = { session.deleteMessage(entry) },
            onCopy = { clipboard.setText(AnnotatedString(entry.text)) },
        )
    }
    if (pickingGif) {
        GifSheet(platform, onDismiss = { pickingGif = false }) { gif ->
            session.sendGif(gif, draft, replyTo)
            draft = ""
            replyTo = null
            pickingGif = false
        }
    }
    if (pickingSong) {
        // As the host the song goes in the chat; a guest may also ask for it to be played.
        SongPickerSheet(
            current = remember { session.currentTrack() },
            canSuggest = !isHost,
            canShare = session.chatSupported,
            onSuggest = { track ->
                session.suggest(track)
                info = "« ${track.title} » proposée à l'hôte."
                pickingSong = false
            },
            onShare = { track ->
                session.sendChat(draft, replyTo, track)
                editing = null
                draft = ""
                replyTo = null
                pickingSong = false
            },
            onDismiss = { pickingSong = false },
        )
    }
    renaming?.let { value ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Nom du salon") },
            text = { OutlinedTextField(value = value, onValueChange = { renaming = it.take(64) }, singleLine = true) },
            confirmButton = {
                TextButton(
                    onClick = {
                        session.renameRoom(value)
                        renaming = null
                    },
                    enabled = value.isNotBlank(),
                ) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Annuler") } },
        )
    }
    managed?.let { user ->
        ManageMemberDialog(
            name = user.username,
            isRoomHost = isRoomHost,
            isCoHost = user.userId in coHostIds,
            // Announcing a volume is what tells that the other app knows co-hosts too.
            canBeCoHost = session.chatSupported && user.userId in memberVolumes,
            onCoHost = { session.setCoHost(user.userId, it) },
            onTransfer = { session.transferHost(user.userId) },
            onKick = { session.kick(user.userId) },
            onBlock = {
                session.block(user.username)
                session.kick(user.userId)
            },
            onDismiss = { managed = null },
        )
    }
    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "Écoute partagée", onBack = navigator::back) }
        notice?.let { message -> item { NoticeRow(message, session::dismissNotice) } }
        item {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(16.dp),
            ) {
                roomName?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                Text("Code du salon", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SelectionContainer {
                    Text(current.roomCode, fontSize = 36.sp, fontWeight = FontWeight.Bold, color = OpenMusixCyan, letterSpacing = 4.sp)
                }
                Text(
                    listOf(
                        if (isRoomHost) "Tu es l'hôte" else if (isHost) "Tu es co-hôte" else "Tu es invité",
                        "${current.users.size} personne" + if (current.users.size > 1) "s" else "",
                        when (connection) {
                            LtConnectionState.CONNECTED -> "connecté"
                            LtConnectionState.CONNECTING -> "reconnexion…"
                            LtConnectionState.ERROR -> "hors ligne"
                            LtConnectionState.DISCONNECTED -> "déconnecté"
                        },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LtServers.inviteLink(settings.serverUrl, current.roomCode)?.let { link ->
                        FilledTonalButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(link))
                                info = "Lien copié."
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Copier le lien", maxLines = 1) }
                    }
                    FilledTonalButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(current.roomCode))
                            info = "Code copié."
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Copier le code", maxLines = 1) }
                }
                if (isHost && session.chatSupported) {
                    TextButton(onClick = { renaming = roomName.orEmpty() }) { Text(if (roomName == null) "Nommer le salon" else "Renommer") }
                }
            }
        }
        current.currentTrack?.let { track ->
            item {
                TrackLine(track, if (current.isPlaying) "En écoute" else "En pause")
            }
        }
        if (buffering.isNotEmpty()) {
            item {
                Text(
                    "Chargement chez ${buffering.size} personne" + (if (buffering.size > 1) "s" else "") + "…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        if (isHost && requests.isNotEmpty()) {
            item { SettingsSection("Demandes pour entrer") }
            items(requests, key = { "req-" + it.userId }) { request ->
                DecisionRow(request.username, "veut rejoindre le salon", onAccept = { session.approveJoin(request.userId) }, onReject = { session.rejectJoin(request.userId) }, onBlock = { session.block(request.username) })
            }
        }
        if (isHost && suggestions.isNotEmpty()) {
            item { SettingsSection("Propositions") }
            items(suggestions, key = { "sug-" + it.suggestionId }) { suggestion ->
                DecisionRow(suggestion.trackInfo.title, "proposée par ${suggestion.fromUsername}", onAccept = { session.approveSuggestion(suggestion) }, onReject = { session.rejectSuggestion(suggestion) }, onBlock = { session.block(suggestion.fromUsername) })
            }
        }
        item { SettingsSection("Dans le salon") }
        items(current.users, key = { "user-" + it.userId }) { user ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LtAvatar(user.username, avatarOf(user.userId), 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(user.username + if (user.userId == me) " (toi)" else "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull("Hôte".takeIf { user.isHost }, "Co-hôte".takeIf { user.userId in coHostIds }, "déconnecté".takeIf { !user.isConnected }).joinToString(" · ").ifEmpty { "Invité" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (session.canRemove(user.userId)) {
                    IconButton(onClick = { managed = user }) { Icon(AppIcons.More, contentDescription = "Gérer ${user.username}") }
                }
            }
        }
        item { SettingsSection("Volume de chacun") }
        item {
            Text(
                if (isHost) {
                    "Baisse le son d'une personne sans toucher à celui des autres. S'ajoute au volume de son téléphone ou de sa voiture."
                } else {
                    "Change seulement ce que tu entends, pas les autres. S'ajoute au volume de ton iPhone."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        val volumeUsers = current.users.filter { it.userId == me } + if (isHost) current.users.filter { it.userId != me && it.isConnected } else emptyList()
        items(volumeUsers, key = { "volume-" + it.userId }) { user ->
            val mine = user.userId == me
            VolumeLine(
                name = user.username + if (mine) " (toi)" else "",
                volume = if (mine) myVolume else memberVolumes[user.userId].takeIf { session.chatSupported },
                unavailable =
                    if (session.chatSupported) {
                        "Volume indisponible : cette personne doit installer OpenMusix 28.7 ou plus récent."
                    } else {
                        "Ce serveur ne permet pas de changer le volume des autres."
                    },
                live = mine,
                onChange = { session.setMemberVolume(user.userId, it) },
            )
        }
        item { SettingsSection("File d'attente du salon") }
        if (current.queue.isEmpty()) item { EmptyText("La file d'attente du salon est vide") }
        itemsIndexed(current.queue.take(ROOM_QUEUE_SHOWN), key = { index, _ -> "queue-$index" }) { index, track ->
            val playing = track.id == current.currentTrack?.id
            Row(
                Modifier.fillMaxWidth().alpha(if (playing) 1f else 0.75f).padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (playing) "▶\uFE0E" else "${index + 1}.",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(28.dp),
                )
                Thumbnail(track.thumbnail, 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.bodyMedium, fontWeight = if (playing) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (current.queue.size > ROOM_QUEUE_SHOWN) {
            item {
                Text(
                    "…et ${current.queue.size - ROOM_QUEUE_SHOWN} de plus",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
        if (!isHost) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = { pickingSong = true }) { Text("Suggérer un titre") }
                    OutlinedButton(onClick = session::requestSync) { Text("Resynchroniser") }
                }
            }
        } else {
            item {
                Text(
                    "Ce que tu écoutes est joué chez tout le monde : lance un album, une playlist ou une chanson comme d'habitude.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        info?.let { text -> item { Text(text, color = OpenMusixCyan, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)) } }
        item { SettingsSection("Discussion") }
        items(chat.filter { it.pinned }, key = { "pin-" + it.id }) { entry ->
            Text(
                "📌 ${entry.username} : " + entry.text.ifBlank { if (entry.gifUrl != null) "GIF" else entry.sharedTrack?.title.orEmpty() },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clickable { selected = entry }.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (chat.isEmpty()) item { EmptyText("Aucun message pour l'instant.") }
        items(chat, key = { "chat-" + it.id }) { entry ->
            ChatLine(
                entry,
                avatar = avatarOf(entry.userId),
                myName = settings.username,
                isHost = isHost,
                onOpen = { selected = entry },
                onReact = { emoji -> session.toggleReaction(entry, emoji) },
                onPlay = { track ->
                    session.playShared(track)
                    if (!isHost) info = "Chanson proposée à l'hôte."
                },
            )
        }
        item { TypingLine(typing) }
        if (!session.chatSupported) {
            item { EmptyText("Ce serveur ne prend pas en charge la discussion.") }
        }
        editing?.let {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Modification du message", style = MaterialTheme.typography.bodySmall, color = OpenMusixCyan, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        editing = null
                        draft = ""
                    }) { Icon(AppIcons.Close, contentDescription = "Annuler la modification") }
                }
            }
        }
        replyTo?.let { target ->
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Réponse à ${target.username} : ${target.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { replyTo = null }) { Icon(AppIcons.Close, contentDescription = "Annuler la réponse") }
                }
            }
        }
        item {
            MentionSuggestions(draft, current.users.filter { it.userId != me }.map { it.username }.distinct()) { draft = it }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = it.take(500)
                        if (draft.isNotBlank()) session.notifyTyping()
                    },
                    enabled = session.chatSupported,
                    placeholder = { Text("Écris un message") },
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { pickingGif = true }, enabled = session.chatSupported && editing == null) { Text("GIF") }
                IconButton(
                    onClick = {
                        val target = editing
                        if (target != null) session.editMessage(target, draft) else session.sendChat(draft, replyTo)
                        editing = null
                        draft = ""
                        replyTo = null
                    },
                    enabled = draft.isNotBlank(),
                ) { Icon(AppIcons.Send, contentDescription = "Envoyer") }
            }
        }
        item {
            TextButton(
                onClick = { pickingSong = true },
                enabled = session.chatSupported,
                modifier = Modifier.padding(horizontal = 8.dp),
            ) { Text("Partager un titre dans la discussion") }
        }
        item {
            OutlinedButton(
                onClick = session::leaveRoom,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            ) { Text(if (isRoomHost) "Fermer le salon et quitter" else "Quitter le salon") }
        }
    }
}

private const val ROOM_QUEUE_SHOWN = 12

@Composable
internal fun TrackLine(
    track: TrackInfo,
    label: String,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .let { if (onClick != null) it.clickable(onClick = onClick) else it }
                .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(track.thumbnail, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = OpenMusixPink)
            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DecisionRow(
    title: String,
    subtitle: String,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onBlock: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onBlock) { Text("Bloquer", color = MaterialTheme.colorScheme.error) }
        IconButton(onClick = onReject) { Icon(AppIcons.Close, contentDescription = "Refuser") }
        IconButton(onClick = onAccept) { Icon(AppIcons.Check, contentDescription = "Accepter", tint = OpenMusixCyan) }
    }
}

@Composable
private fun VolumeLine(
    name: String,
    volume: Float?,
    unavailable: String,
    live: Boolean,
    onChange: (Float) -> Unit,
) {
    // While a finger is on the slider its own position wins over what the room reports.
    var dragged by remember { mutableStateOf<Float?>(null) }
    var beforeMute by remember { mutableStateOf(1f) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        if (volume == null) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(unavailable, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        val shown = dragged ?: volume
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("${(shown * 100).roundToInt()} %", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                if (volume > 0f) {
                    beforeMute = volume
                    onChange(0f)
                } else {
                    onChange(beforeMute)
                }
            }) {
                Icon(
                    if (shown > 0f) AppIcons.VolumeMax else AppIcons.VolumeMin,
                    contentDescription = if (volume > 0f) "Couper le son de $name" else "Remettre le son de $name",
                )
            }
            Slider(
                value = shown,
                onValueChange = {
                    dragged = it
                    if (live) onChange(it)
                },
                onValueChangeFinished = {
                    dragged?.let(onChange)
                    dragged = null
                },
                modifier = Modifier.weight(1f).semantics { contentDescription = "Volume de $name" },
            )
        }
    }
}

@Composable
private fun ManageMemberDialog(
    name: String,
    isRoomHost: Boolean,
    isCoHost: Boolean,
    canBeCoHost: Boolean,
    onCoHost: (Boolean) -> Unit,
    onTransfer: () -> Unit,
    onKick: () -> Unit,
    onBlock: () -> Unit,
    onDismiss: () -> Unit,
) {
    fun done(action: () -> Unit) {
        action()
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(name) },
        text = {
            Column {
                if (isRoomHost) {
                    Text(
                        when {
                            isCoHost -> "Cette personne a les mêmes pouvoirs que toi : musique, demandes, volumes."
                            canBeCoHost -> "Un co-hôte a les mêmes pouvoirs que toi : musique, demandes, volumes. Tu peux les lui retirer quand tu veux."
                            else -> "Co-hôte indisponible : cette personne doit avoir OpenMusix 28.7 ou plus récent, sur un serveur avec discussion."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { done { onCoHost(!isCoHost) } }, enabled = isCoHost || canBeCoHost) {
                        Text(if (isCoHost) "Retirer les pouvoirs de co-hôte" else "Nommer co-hôte")
                    }
                    TextButton(onClick = { done(onTransfer) }) { Text("Rendre hôte à ma place") }
                }
                TextButton(onClick = { done(onKick) }) { Text("Retirer du salon", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = { done(onBlock) }) { Text("Bloquer cette personne", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
    )
}
