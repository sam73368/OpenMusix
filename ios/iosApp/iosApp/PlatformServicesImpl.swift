//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import Foundation
import LocalAuthentication
import Network
import Shared
import UIKit

/// iOS side of the shared `PlatformServices`.
final class PlatformServicesImpl: NSObject, PlatformServices {
    private let networkMonitor = NWPathMonitor()
    private var lastLeftAt: Int64 = 0

    override init() {
        super.init()
        networkMonitor.start(queue: DispatchQueue(label: "openmusix.network"))
        NotificationCenter.default.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main) { [weak self] _ in
            self?.lastLeftAt = Int64(Date().timeIntervalSince1970 * 1000)
        }
    }

    func isMeteredNetwork() -> Bool {
        let path = networkMonitor.currentPath
        return path.isExpensive || path.isConstrained || path.usesInterfaceType(.cellular)
    }

    func isOnline() -> Bool {
        networkMonitor.currentPath.status == .satisfied
    }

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

    func loadArtworkPixels(url: String, callback: ArtworkPixelsCallback) {
        guard let address = URL(string: url) else {
            callback.onPixels(pixels: nil)
            return
        }
        URLSession.shared.dataTask(with: address) { data, _, _ in
            let pixels = data.flatMap { ArtworkPixels.sample($0, side: 48) }
            DispatchQueue.main.async { callback.onPixels(pixels: pixels) }
        }.resume()
    }

    func pickCoverImage(callback: CoverImageCallback) {
        DispatchQueue.main.async {
            CoverImagePicker.present { url in
                callback.onPicked(fileUrl: url)
            }
        }
    }

    func keepScreenAwake(enabled: Bool) {
        DispatchQueue.main.async { UIApplication.shared.isIdleTimerDisabled = enabled }
    }

    func pickAvatar(callback: AvatarCallback) {
        DispatchQueue.main.async {
            CoverImagePicker.presentAvatar { base64 in
                callback.onPicked(base64: base64)
            }
        }
    }

    func shareGifFromPhotos(callback: GifUploadCallback) {
        DispatchQueue.main.async {
            GifSharer.present { result in
                switch result {
                case .success(let gif):
                    callback.onUploaded(url: gif?.url, width: Int32(gif?.width ?? 0), height: Int32(gif?.height ?? 0), error: nil)
                case .failure(let error):
                    callback.onUploaded(url: nil, width: 0, height: 0, error: error.localizedDescription)
                }
            }
        }
    }

    func exportBackup(fileName: String, content: String, callback: BackupCallback) {
        DispatchQueue.main.async {
            BackupFiles.export(fileName: fileName, content: content) { error in
                callback.onDone(content: error == nil ? content : nil, error: error)
            }
        }
    }

    func importBackup(callback: BackupCallback) {
        DispatchQueue.main.async {
            BackupFiles.pick { content, error in
                callback.onDone(content: content, error: error)
            }
        }
    }

    func pickBackupFolder(callback: BackupCallback) {
        DispatchQueue.main.async {
            BackupFiles.pickFolder { name, error in
                callback.onDone(content: name, error: error)
            }
        }
    }

    func writeToBackupFolder(fileName: String, content: String, callback: BackupCallback) {
        BackupFiles.writeToFolder(fileName: fileName, content: content) { error in
            callback.onDone(content: error == nil ? fileName : nil, error: error)
        }
    }

    func prepareRoomNotifications(listener: RoomNotificationListener) {
        RoomNotifications.shared.attach(listener)
    }

    func requestNotificationPermission() {
        RoomNotifications.shared.requestPermission()
    }

    func showRoomNotification(id: String, kind: String, title: String, body: String, target: String) {
        RoomNotifications.shared.show(id: id, kind: kind, title: title, body: body, target: target)
    }

    func cancelRoomNotifications(idPrefix: String) {
        RoomNotifications.shared.cancel(prefix: idPrefix)
    }

    func authenticateOwner(reason: String, callback: AuthenticationCallback) {
        let context = LAContext()
        var problem: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &problem) else {
            callback.onResult(error: "Configure un code sur l'iPhone pour utiliser le verrou.")
            return
        }
        context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason) { success, _ in
            DispatchQueue.main.async {
                callback.onResult(error: success ? nil : "Déverrouillage annulé.")
            }
        }
    }

    func lastLeftAtMs() -> Int64 {
        lastLeftAt
    }

    func isInForeground() -> Bool {
        UIApplication.shared.applicationState == .active
    }

    func alarmsSupported() -> Bool {
        MusicAlarms.supported
    }

    func scheduleAlarm(id: String, hour: Int32, minute: Int32, weekdays: KotlinIntArray, title: String, songId: String?, callback: AlarmCallback) {
        var days: [Int] = []
        for index in 0..<Int(weekdays.size) {
            days.append(Int(weekdays.get(index: Int32(index))))
        }
        MusicAlarms.schedule(id: id, hour: Int(hour), minute: Int(minute), weekdays: days, title: title, songId: songId) { error in
            callback.onResult(error: error)
        }
    }

    func cancelAlarm(id: String) {
        MusicAlarms.cancel(id: id)
    }

    func consumeTriggeredAlarm() -> String? {
        MusicAlarms.consumeTriggered()
    }

    func romanize(text: String) -> String? {
        LyricsRomanizer.romanize(text)
    }

    func recordMicrophone(durationMs: Int64, callback: MicrophoneCallback) {
        MicrophoneSampler.record(durationMs: durationMs) { samples, error in
            guard let samples else {
                callback.onRecorded(samples: nil, error: error)
                return
            }
            let array = KotlinShortArray(size: Int32(samples.count))
            for (index, value) in samples.enumerated() {
                array.set(index: Int32(index), value: value)
            }
            callback.onRecorded(samples: array, error: nil)
        }
    }

    func cancelMicrophone() {
        MicrophoneSampler.cancel()
    }

    func startDiscordLogin(authorizeUrl: String, callbackScheme: String, callback: DiscordLoginCallback) {
        DispatchQueue.main.async {
            DiscordLogin.start(authorizeUrl: authorizeUrl, callbackScheme: callbackScheme) { redirect, error in
                callback.onFinished(redirectUrl: redirect, error: error)
            }
        }
    }

    func coverDirectoryUrl() -> String? {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first?
            .appendingPathComponent("OpenMusixCovers", isDirectory: true).absoluteString
    }

    func applyInterfaceStyle(style: Int32) {
        let interfaceStyle: UIUserInterfaceStyle
        switch style {
        case 1: interfaceStyle = .dark
        case 2: interfaceStyle = .light
        default: interfaceStyle = .unspecified
        }
        DispatchQueue.main.async {
            for scene in UIApplication.shared.connectedScenes {
                guard let windowScene = scene as? UIWindowScene else { continue }
                for window in windowScene.windows {
                    window.overrideUserInterfaceStyle = interfaceStyle
                }
            }
        }
    }
}

enum ArtworkPixels {
    static func sample(_ data: Data, side: Int) -> KotlinIntArray? {
        guard let image = UIImage(data: data)?.cgImage else { return nil }
        var buffer = [UInt8](repeating: 0, count: side * side * 4)
        let drawn: Bool = buffer.withUnsafeMutableBytes { raw in
            guard let context = CGContext(
                data: raw.baseAddress,
                width: side,
                height: side,
                bitsPerComponent: 8,
                bytesPerRow: side * 4,
                space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            ) else { return false }
            context.interpolationQuality = .medium
            context.draw(image, in: CGRect(x: 0, y: 0, width: side, height: side))
            return true
        }
        guard drawn else { return nil }
        let result = KotlinIntArray(size: Int32(side * side))
        for index in 0..<(side * side) {
            let r = UInt32(buffer[index * 4])
            let g = UInt32(buffer[index * 4 + 1])
            let b = UInt32(buffer[index * 4 + 2])
            let argb = 0xFF00_0000 | (r << 16) | (g << 8) | b
            result.set(index: Int32(index), value: Int32(bitPattern: argb))
        }
        return result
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
