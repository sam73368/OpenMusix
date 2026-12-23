//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import Shared
import SwiftUI
import UIKit

final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        BackgroundDownloader.shared.activate()
        RoomNotifications.shared.activate()
        removeKaraokeModels()
        return true
    }

    /// 22.1 downloaded voice separation models that nothing uses any more.
    private func removeKaraokeModels() {
        for model in ["FAST", "HIGH"] {
            UserDefaults.standard.removeObject(forKey: "karaoke.tooslow." + model)
        }
        guard let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else { return }
        let folder = base.appendingPathComponent("OpenMusixKaraoke", isDirectory: true)
        DispatchQueue.global(qos: .utility).async { try? FileManager.default.removeItem(at: folder) }
    }

    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String, completionHandler: @escaping () -> Void) {
        guard identifier == BackgroundDownloader.identifier else {
            completionHandler()
            return
        }
        BackgroundDownloader.shared.eventsCompletion = completionHandler
        BackgroundDownloader.shared.activate()
    }
}

@main
struct OpenMusixApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    /// One audio engine for the whole app lifetime (keeps playing in the background).
    private let engine = AudioEngineImpl()
    private let platform = PlatformServicesImpl()

    var body: some Scene {
        WindowGroup {
            ComposeView(engine: engine, platform: platform)
                .ignoresSafeArea(.all)
        }
    }
}

/// Hosts the shared Compose Multiplatform UI.
struct ComposeView: UIViewControllerRepresentable {
    let engine: AudioEngineImpl
    let platform: PlatformServicesImpl

    // Spelled out: the shared Kotlin framework exports its own `Context` model, which would
    // shadow SwiftUI's `Context` typealias here.
    func makeUIViewController(context: UIViewControllerRepresentableContext<ComposeView>) -> UIViewController {
        MainViewControllerKt.MainViewController(engine: engine, platform: platform, video: LoopingVideoFactory())
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: UIViewControllerRepresentableContext<ComposeView>) {}
}
