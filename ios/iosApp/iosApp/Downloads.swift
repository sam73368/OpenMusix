//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import CryptoKit
import Foundation

enum Downloads {
    struct DownloadFailed: LocalizedError {
        let status: Int
        var errorDescription: String? { "Téléchargement refusé (HTTP \(status))" }
    }

    static let directory: URL = {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        var dir = base.appendingPathComponent("OpenMusixDownloads", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? dir.setResourceValues(values)
        return dir
    }()

    private static let chunkSize: Int64 = 4 * 1024 * 1024

    /// Podcast episodes carry the address of their audio file as id: `ompod:https://…`.
    private static let podcastPrefix = "ompod:"
    private static let podcastNamesKey = "openmusix.downloads.podcasts.v1"

    static func podcastURL(for id: String) -> URL? {
        id.hasPrefix(podcastPrefix) ? URL(string: String(id.dropFirst(podcastPrefix.count))) : nil
    }

    /// Name of the song's files on disk: its id, or a digest when the id is an address.
    static func fileName(for id: String) -> String {
        guard id.hasPrefix(podcastPrefix) else { return id }
        let digest = SHA256.hash(data: Data(id.utf8)).map { String(format: "%02x", $0) }.joined()
        return "pod-\(digest)"
    }

    static func rememberName(of id: String) {
        guard id.hasPrefix(podcastPrefix) else { return }
        var names = UserDefaults.standard.dictionary(forKey: podcastNamesKey) as? [String: String] ?? [:]
        names[fileName(for: id)] = id
        UserDefaults.standard.set(names, forKey: podcastNamesKey)
    }

    static func fileURL(for videoId: String) -> URL {
        var type = "m4a"
        if let source = podcastURL(for: videoId) {
            // AVPlayer trusts the extension of a local file. An OHdio address is the episode's page, not its file.
            type = source.host == OhdioAudio.host ? "mp4" : ["m4a", "mp4", "aac"].contains(source.pathExtension.lowercased()) ? source.pathExtension.lowercased() : "mp3"
        }
        return directory.appendingPathComponent(fileName(for: videoId)).appendingPathExtension(type)
    }

    static func localURL(for videoId: String) -> URL? {
        let url = fileURL(for: videoId)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    static func allIds() -> [String] {
        let files = (try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)) ?? []
        let names = UserDefaults.standard.dictionary(forKey: podcastNamesKey) as? [String: String] ?? [:]
        return files.filter { ["m4a", "mp3", "mp4", "aac"].contains($0.pathExtension) }.map {
            let name = $0.deletingPathExtension().lastPathComponent
            return names[name] ?? name
        }
    }

    static func delete(_ videoId: String) {
        try? FileManager.default.removeItem(at: fileURL(for: videoId))
    }

    static func download(videoId: String, progress: @escaping (Double) -> Void) async throws {
        try await BackgroundDownloader.shared.download(videoId: videoId, progress: progress)
    }

    static func chunkURL(videoId: String, index: Int) -> URL {
        directory.appendingPathComponent("\(fileName(for: videoId)).chunk\(index)")
    }

    static func probe(_ source: URL) async throws -> Int64? {
        var request = URLRequest(url: source)
        request.setValue("bytes=0-0", forHTTPHeaderField: "Range")
        let (_, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw DownloadFailed(status: 0) }
        guard (200...299).contains(http.statusCode) else { throw DownloadFailed(status: http.statusCode) }
        guard http.statusCode == 206,
              let range = http.value(forHTTPHeaderField: "Content-Range"),
              let slash = range.lastIndex(of: "/"),
              let size = Int64(range[range.index(after: slash)...]),
              size > 0
        else { return nil }
        return size
    }

    static var chunkBytes: Int64 { chunkSize }
}
