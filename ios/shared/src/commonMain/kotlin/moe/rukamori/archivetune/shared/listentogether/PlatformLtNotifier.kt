/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.listentogether

import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.platform.RoomNotificationListener

class PlatformLtNotifier(
    private val platform: PlatformServices,
) : LtNotifier {
    fun attach(session: ListenTogether) {
        session.notifier = this
        platform.prepareRoomNotifications(
            object : RoomNotificationListener {
                override fun onAction(
                    action: String,
                    kind: String,
                    target: String,
                    text: String?,
                ) {
                    val known = LtNoticeKind.entries.firstOrNull { it.name == kind } ?: return
                    session.onNotificationAction(action, known, target, text)
                }
            },
        )
    }

    override fun prepare() = platform.requestNotificationPermission()

    override fun show(notification: LtNotification) =
        platform.showRoomNotification(notification.id, notification.kind.name, notification.title, notification.body, notification.target)

    override fun cancel(idPrefix: String) = platform.cancelRoomNotifications(idPrefix)

    override fun inForeground(): Boolean = platform.isInForeground()
}
