/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.listentogether

enum class LtNoticeKind { CHAT, JOIN, SUGGESTION }

data class LtNotification(
    val id: String,
    val kind: LtNoticeKind,
    val title: String,
    val body: String,
    val target: String = "",
)

interface LtNotifier {
    fun prepare()

    fun show(notification: LtNotification)

    fun cancel(idPrefix: String)

    fun inForeground(): Boolean
}

object LtNotifications {
    const val APPROVE = "approve"
    const val REJECT = "reject"
    const val REPLY = "reply"
    const val OPEN = "open"
    const val MAX_BODY = 300
    const val PREFIX = "lt-"
    const val CHAT_PREFIX = "lt-chat-"
    const val TITLE = "Écoute partagée"

    fun joinId(userId: String): String = "lt-join-$userId"

    fun suggestionId(suggestionId: String): String = "lt-suggestion-$suggestionId"

    fun chatBody(entry: LtChatEntry): String {
        val text = entry.text.take(MAX_BODY)
        return when {
            entry.deleted -> "Ce message a été supprimé"
            text.isNotBlank() -> text
            entry.gifUrl != null -> "A envoyé un GIF"
            else -> entry.sharedTrack?.title.orEmpty()
        }
    }

    fun forChat(
        entry: LtChatEntry,
        mentioned: Boolean,
    ) = LtNotification(
        id = CHAT_PREFIX + entry.id,
        kind = LtNoticeKind.CHAT,
        title = if (mentioned) "${entry.username} t'a mentionné" else entry.username,
        body = chatBody(entry),
    )

    fun forJoin(request: JoinRequestPayload) =
        LtNotification(joinId(request.userId), LtNoticeKind.JOIN, TITLE, "${request.username} veut rejoindre le salon", request.userId)

    fun forSuggestion(suggestion: SuggestionReceivedPayload) =
        LtNotification(
            suggestionId(suggestion.suggestionId),
            LtNoticeKind.SUGGESTION,
            TITLE,
            "${suggestion.fromUsername} a demandé ${suggestion.trackInfo.title}",
            suggestion.suggestionId,
        )
}
