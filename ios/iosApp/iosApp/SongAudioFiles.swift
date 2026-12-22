//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import AVFoundation
import Foundation
import Shared

enum SongAudioFiles {
    struct Unreadable: LocalizedError {
        var errorDescription: String? { "Audio illisible" }
    }

    private static let maxBytes: Int64 = 48 * 1024 * 1024
    private static let keptFiles = 8

    private static let directory: URL = {
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
        let dir = base.appendingPathComponent("OpenMusixMix", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }()

    static func localURL(for videoId: String) -> URL? {
        if let saved = Downloads.localURL(for: videoId) { return saved }
        let url = directory.appendingPathComponent(videoId).appendingPathExtension("m4a")
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    static func fetch(videoId: String) async throws -> URL {
        if let ready = localURL(for: videoId) { return ready }
        let source = try await StreamResolver.audioURL(videoId: videoId)
        guard let size = try await Downloads.probe(source), size <= maxBytes else { throw Unreadable() }
        let partial = directory.appendingPathComponent("\(videoId)-\(UUID().uuidString).part")
        FileManager.default.createFile(atPath: partial.path, contents: nil)
        do {
            let handle = try FileHandle(forWritingTo: partial)
            defer { try? handle.close() }
            var offset: Int64 = 0
            while offset < size {
                try Task.checkCancellation()
                let end = min(offset + Downloads.chunkBytes, size) - 1
                var request = URLRequest(url: source)
                request.setValue("bytes=\(offset)-\(end)", forHTTPHeaderField: "Range")
                let (data, response) = try await URLSession.shared.data(for: request)
                let status = (response as? HTTPURLResponse)?.statusCode ?? 0
                guard status == 206, !data.isEmpty else { throw Downloads.DownloadFailed(status: status) }
                try handle.write(contentsOf: data)
                offset += Int64(data.count)
            }
        } catch {
            try? FileManager.default.removeItem(at: partial)
            throw error
        }
        let target = directory.appendingPathComponent(videoId).appendingPathExtension("m4a")
        if FileManager.default.fileExists(atPath: target.path) {
            try? FileManager.default.removeItem(at: partial)
        } else {
            try FileManager.default.moveItem(at: partial, to: target)
        }
        prune()
        return target
    }

    private static func prune() {
        let keys: [URLResourceKey] = [.contentModificationDateKey]
        let files = (try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: keys)) ?? []
        let dated = files.map { file -> (URL, Date) in
            (file, (try? file.resourceValues(forKeys: Set(keys)))?.contentModificationDate ?? .distantPast)
        }
        for (file, _) in dated.sorted(by: { $0.1 > $1.1 }).dropFirst(keptFiles) {
            try? FileManager.default.removeItem(at: file)
        }
    }

    static func decode(_ url: URL, sampleRate: Double, onSamples: (KotlinFloatArray) -> Void) async throws {
        let asset = AVURLAsset(url: url)
        guard let track = try await asset.loadTracks(withMediaType: .audio).first else { throw Unreadable() }
        let reader = try AVAssetReader(asset: asset)
        let output = AVAssetReaderTrackOutput(track: track, outputSettings: [
            AVFormatIDKey: kAudioFormatLinearPCM,
            AVSampleRateKey: sampleRate,
            AVNumberOfChannelsKey: 1,
            AVLinearPCMBitDepthKey: 32,
            AVLinearPCMIsFloatKey: true,
            AVLinearPCMIsBigEndianKey: false,
            AVLinearPCMIsNonInterleaved: false,
        ])
        output.alwaysCopiesSampleData = false
        guard reader.canAdd(output) else { throw Unreadable() }
        reader.add(output)
        guard reader.startReading() else { throw reader.error ?? Unreadable() }
        while let buffer = output.copyNextSampleBuffer() {
            autoreleasepool {
                guard let block = CMSampleBufferGetDataBuffer(buffer) else { return }
                let count = CMBlockBufferGetDataLength(block) / MemoryLayout<Float>.size
                guard count > 0 else { return }
                var samples = [Float](repeating: 0, count: count)
                let status = CMBlockBufferCopyDataBytes(
                    block,
                    atOffset: 0,
                    dataLength: count * MemoryLayout<Float>.size,
                    destination: &samples
                )
                guard status == kCMBlockBufferNoErr else { return }
                let array = KotlinFloatArray(size: Int32(count))
                for index in 0..<count {
                    array.set(index: Int32(index), value: samples[index])
                }
                onSamples(array)
            }
        }
        if reader.status != .completed { throw reader.error ?? Unreadable() }
    }
}
