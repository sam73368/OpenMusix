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
        let source = try await StreamResolver.audioURL(videoId: videoId)
        let partURL = directory.appendingPathComponent(videoId).appendingPathExtension("part")
        try? FileManager.default.removeItem(at: partURL)
        FileManager.default.createFile(atPath: partURL.path, contents: nil)
        do {
            let handle = try FileHandle(forWritingTo: partURL)
            defer { try? handle.close() }
            var offset: Int64 = 0
            var total: Int64?
            while true {
                try Task.checkCancellation()
                var request = URLRequest(url: source)
                request.setValue("bytes=\(offset)-\(offset + chunkSize - 1)", forHTTPHeaderField: "Range")
                let (data, response) = try await URLSession.shared.data(for: request)
                guard let http = response as? HTTPURLResponse else { throw DownloadFailed(status: 0) }
                guard (200...299).contains(http.statusCode) else { throw DownloadFailed(status: http.statusCode) }
                if total == nil {
                    if let range = http.value(forHTTPHeaderField: "Content-Range"),
                       let slash = range.lastIndex(of: "/"),
                       let size = Int64(range[range.index(after: slash)...]) {
                        total = size
                    } else {
                        total = Int64(data.count)
                    }
                }
                try handle.write(contentsOf: data)
                offset += Int64(data.count)
                if let total, total > 0 {
                    progress(min(1.0, Double(offset) / Double(total)))
                }
                if data.isEmpty || http.statusCode == 200 { break }
                if let total, offset >= total { break }
            }
        } catch {
            try? FileManager.default.removeItem(at: partURL)
            throw error
        }
        let destination = fileURL(for: videoId)
        try? FileManager.default.removeItem(at: destination)
        try FileManager.default.moveItem(at: partURL, to: destination)
    }
}
