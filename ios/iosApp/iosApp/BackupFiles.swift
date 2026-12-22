//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import Foundation
import UIKit
import UniformTypeIdentifiers

final class BackupFiles: NSObject, UIDocumentPickerDelegate {
    private static var active: BackupFiles?
    private let completion: (String?, String?) -> Void

    private let folder: Bool
    private static let bookmarkKey = "openmusix.autobackup.bookmark"

    private init(folder: Bool = false, completion: @escaping (String?, String?) -> Void) {
        self.folder = folder
        self.completion = completion
    }

    static func export(fileName: String, content: String, completion: @escaping (String?) -> Void) {
        guard let presenter = topViewController() else {
            completion("Impossible d'ouvrir la fenêtre de partage.")
            return
        }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(fileName)
        do {
            try content.data(using: .utf8)?.write(to: url, options: .atomic)
        } catch {
            completion(error.localizedDescription)
            return
        }
        let controller = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        controller.completionWithItemsHandler = { _, completed, _, error in
            if let error {
                completion(error.localizedDescription)
            } else {
                completion(completed ? nil : "Sauvegarde annulée.")
            }
        }
        if let popover = controller.popoverPresentationController {
            popover.sourceView = presenter.view
            popover.sourceRect = CGRect(x: presenter.view.bounds.midX, y: presenter.view.bounds.midY, width: 1, height: 1)
            popover.permittedArrowDirections = []
        }
        presenter.present(controller, animated: true)
    }

    static func pick(completion: @escaping (String?, String?) -> Void) {
        guard let presenter = topViewController() else {
            completion(nil, "Impossible d'ouvrir les fichiers.")
            return
        }
        let picker = UIDocumentPickerViewController(forOpeningContentTypes: [.json, .plainText, .data], asCopy: true)
        let handler = BackupFiles(completion: completion)
        active = handler
        picker.delegate = handler
        picker.allowsMultipleSelection = false
        presenter.present(picker, animated: true)
    }

    static func pickFolder(completion: @escaping (String?, String?) -> Void) {
        guard let presenter = topViewController() else {
            completion(nil, "Impossible d'ouvrir les fichiers.")
            return
        }
        let picker = UIDocumentPickerViewController(forOpeningContentTypes: [.folder])
        let handler = BackupFiles(folder: true, completion: completion)
        active = handler
        picker.delegate = handler
        presenter.present(picker, animated: true)
    }

    static func writeToFolder(fileName: String, content: String, completion: @escaping (String?) -> Void) {
        DispatchQueue.global(qos: .utility).async {
            let error = write(fileName: fileName, content: content)
            DispatchQueue.main.async { completion(error) }
        }
    }

    private static func write(fileName: String, content: String) -> String? {
        let lost = "Le dossier n'est plus accessible. Choisis-le de nouveau."
        guard let bookmark = UserDefaults.standard.data(forKey: bookmarkKey) else { return lost }
        var stale = false
        guard let directory = try? URL(resolvingBookmarkData: bookmark, bookmarkDataIsStale: &stale) else { return lost }
        let scoped = directory.startAccessingSecurityScopedResource()
        defer { if scoped { directory.stopAccessingSecurityScopedResource() } }
        if stale, let fresh = try? directory.bookmarkData() {
            UserDefaults.standard.set(fresh, forKey: bookmarkKey)
        }
        var coordinationError: NSError?
        var writeError: Error?
        let target = directory.appendingPathComponent(fileName)
        NSFileCoordinator().coordinate(writingItemAt: target, options: .forReplacing, error: &coordinationError) { url in
            do {
                try Data(content.utf8).write(to: url, options: .atomic)
            } catch {
                writeError = error
            }
        }
        return (writeError ?? coordinationError)?.localizedDescription
    }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        guard let url = urls.first else {
            finish(nil, "Aucun fichier choisi.")
            return
        }
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        if folder {
            if let bookmark = try? url.bookmarkData() {
                UserDefaults.standard.set(bookmark, forKey: BackupFiles.bookmarkKey)
                finish(url.lastPathComponent, nil)
            } else {
                finish(nil, "Ce dossier ne peut pas être utilisé. Essaie un dossier d'iCloud Drive.")
            }
            return
        }
        if let data = try? Data(contentsOf: url), let text = String(data: data, encoding: .utf8) {
            finish(text, nil)
        } else {
            finish(nil, "Impossible de lire ce fichier.")
        }
    }

    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
        finish(nil, nil)
    }

    private func finish(_ content: String?, _ error: String?) {
        completion(content, error)
        BackupFiles.active = nil
    }

    private static func topViewController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let window = scenes.flatMap(\.windows).first(where: \.isKeyWindow) ?? scenes.first?.windows.first
        var top = window?.rootViewController
        while let presented = top?.presentedViewController {
            top = presented
        }
        return top
    }
}
