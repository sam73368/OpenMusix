//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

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

    static func fileURL(for videoId: String) -> URL {
        directory.appendingPathComponent(videoId).appendingPathExtension("m4a")
    }

    static func localURL(for videoId: String) -> URL? {
        let url = fileURL(for: videoId)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    static func allIds() -> [String] {
        let files = (try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)) ?? []
        return files.filter { $0.pathExtension == "m4a" }.map { $0.deletingPathExtension().lastPathComponent }
    }

    static func delete(_ videoId: String) {
        try? FileManager.default.removeItem(at: fileURL(for: videoId))
    }

    static func download(videoId: String, progress: @escaping (Double) -> Void) async throws {
        try await BackgroundDownloader.shared.download(videoId: videoId, progress: progress)
    }

    static func chunkURL(videoId: String, index: Int) -> URL {
        directory.appendingPathComponent("\(videoId).chunk\(index)")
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
