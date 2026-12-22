//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import Shared
import UIKit
import UserNotifications

final class RoomNotifications: NSObject, UNUserNotificationCenterDelegate {
    static let shared = RoomNotifications()

    private struct Action {
        let name: String
        let kind: String
        let target: String
        let text: String?
    }

    private static let chat = "CHAT"
    private static let join = "JOIN"
    private static let suggestion = "SUGGESTION"
    private static let thread = "listentogether"

    private var listener: RoomNotificationListener?
    private var waiting: Action?

    func activate() {
        let center = UNUserNotificationCenter.current()
        center.delegate = self
        let reply = UNTextInputNotificationAction(
            identifier: "reply",
            title: "Répondre",
            options: [],
            textInputButtonTitle: "Envoyer",
            textInputPlaceholder: "Répondre dans le salon…"
        )
        let approve = UNNotificationAction(identifier: "approve", title: "Accepter", options: [])
        let reject = UNNotificationAction(identifier: "reject", title: "Refuser", options: [.destructive])
        center.setNotificationCategories([
            UNNotificationCategory(identifier: Self.chat, actions: [reply], intentIdentifiers: [], options: []),
            UNNotificationCategory(identifier: Self.join, actions: [approve, reject], intentIdentifiers: [], options: []),
            UNNotificationCategory(identifier: Self.suggestion, actions: [approve, reject], intentIdentifiers: [], options: []),
        ])
    }

    func attach(_ listener: RoomNotificationListener) {
        self.listener = listener
        if let action = waiting {
            waiting = nil
            deliver(action)
        }
    }

    func requestPermission() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }

    func show(id: String, kind: String, title: String, body: String, target: String) {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        content.categoryIdentifier = kind
        content.threadIdentifier = Self.thread
        content.userInfo = ["target": target]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: id, content: content, trigger: nil))
    }

    func cancel(prefix: String) {
        let center = UNUserNotificationCenter.current()
        center.getDeliveredNotifications { delivered in
            let ids = delivered.map { $0.request.identifier }.filter { $0.hasPrefix(prefix) }
            center.removeDeliveredNotifications(withIdentifiers: ids)
        }
    }

    private func deliver(_ action: Action) {
        guard let listener else {
            waiting = action
            return
        }
        listener.onAction(action: action.name, kind: action.kind, target: action.target, text: action.text)
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .list, .sound])
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let content = response.notification.request.content
        let name: String
        switch response.actionIdentifier {
        case UNNotificationDefaultActionIdentifier: name = "open"
        case UNNotificationDismissActionIdentifier: name = ""
        default: name = response.actionIdentifier
        }
        let action = Action(
            name: name,
            kind: content.categoryIdentifier,
            target: content.userInfo["target"] as? String ?? "",
            text: (response as? UNTextInputNotificationResponse)?.userText
        )
        DispatchQueue.main.async {
            if !name.isEmpty, content.threadIdentifier == Self.thread { self.deliver(action) }
            completionHandler()
        }
    }
}
