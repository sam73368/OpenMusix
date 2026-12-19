//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import Foundation
import Shared
import UIKit

/// iOS side of the shared `PlatformServices`.
final class PlatformServicesImpl: NSObject, PlatformServices {
    func signingExpiryEpochMs() -> Int64 {
        guard let date = ProvisioningProfile.expirationDate() else { return 0 }
        return Int64(date.timeIntervalSince1970 * 1000)
    }

    func openSideStore() -> Bool {
        // SideStore first, AltStore as a fallback; both declared in LSApplicationQueriesSchemes.
        for scheme in ["sidestore://", "altstore://"] {
            guard let url = URL(string: scheme) else { continue }
            if UIApplication.shared.canOpenURL(url) {
                UIApplication.shared.open(url)
                return true
            }
        }
        return false
    }

    func appVersion() -> String {
        let info = Bundle.main.infoDictionary
        let version = info?["CFBundleShortVersionString"] as? String ?? "?"
        let build = info?["CFBundleVersion"] as? String ?? "?"
        return "\(version) (build \(build))"
    }

    func startYouTubeLogin(callback: YouTubeLoginCallback) {
        DispatchQueue.main.async {
            YouTubeLoginController.present { cookie in
                callback.onLoginFinished(cookie: cookie)
            }
        }
    }

    func clearYouTubeLogin() {
        DispatchQueue.main.async {
            YouTubeLoginController.clearWebsiteData()
        }
    }

    func readSecret(key: String) -> String? {
        Keychain.read(key)
    }

    func writeSecret(key: String, value: String?) {
        if let value {
            Keychain.write(key, value)
        } else {
            Keychain.delete(key)
        }
    }

    func downloadSong(videoId: String, callback: DownloadCallback) {
        Task {
            do {
                try await Downloads.download(videoId: videoId) { fraction in
                    DispatchQueue.main.async { callback.onProgress(videoId: videoId, fraction: fraction) }
                }
                await MainActor.run { callback.onFinished(videoId: videoId, error: nil) }
            } catch {
                let message = error.localizedDescription
                await MainActor.run { callback.onFinished(videoId: videoId, error: message) }
            }
        }
    }

    func deleteDownload(videoId: String) {
        Downloads.delete(videoId)
    }

    func downloadedSongIds() -> [String] {
        Downloads.allIds()
    }
}

/// Reads the provisioning profile SideStore/AltStore embedded when signing the app.
///
/// `embedded.mobileprovision` is a CMS-signed plist; the XML plist is stored in clear inside it,
/// so it can be read without verifying the signature (we only need the expiry date).
enum ProvisioningProfile {
    static func expirationDate() -> Date? {
        guard
            let url = Bundle.main.url(forResource: "embedded", withExtension: "mobileprovision"),
            let data = try? Data(contentsOf: url),
            let start = data.range(of: Data("<?xml".utf8)),
            let end = data.range(of: Data("</plist>".utf8), in: start.lowerBound..<data.endIndex)
        else { return nil }
        let plistData = data.subdata(in: start.lowerBound..<end.upperBound)
        guard
            let plist = try? PropertyListSerialization.propertyList(from: plistData, format: nil) as? [String: Any]
        else { return nil }
        return plist["ExpirationDate"] as? Date
    }
}
