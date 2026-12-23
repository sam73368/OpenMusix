//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import Foundation

final class BackgroundDownloader: NSObject, URLSessionDownloadDelegate {
    static let shared = BackgroundDownloader()
    static let identifier = "openmusix.downloads.background"

    private struct Job: Codable {
        let count: Int
        let total: Int64
    }

    private struct Waiter {
        let progress: (Double) -> Void
        let completion: (Error?) -> Void
    }

    private let manifestKey = "openmusix.downloads.background.v1"
    private let queue = DispatchQueue(label: "openmusix.downloads")
    private var waiters: [String: Waiter] = [:]
    private var written: [String: [Int: Int64]] = [:]
    private var failed: Set<String> = []
    var eventsCompletion: (() -> Void)?

    private lazy var session: URLSession = {
        let configuration = URLSessionConfiguration.background(withIdentifier: Self.identifier)
        configuration.isDiscretionary = false
        configuration.sessionSendsLaunchEvents = true
        configuration.httpMaximumConnectionsPerHost = 2
        return URLSession(configuration: configuration, delegate: self, delegateQueue: nil)
    }()

    func activate() {
        _ = session
    }

    private func manifest() -> [String: Job] {
        guard let data = UserDefaults.standard.data(forKey: manifestKey),
              let jobs = try? JSONDecoder().decode([String: Job].self, from: data)
        else { return [:] }
        return jobs
    }

    private func saveManifest(_ jobs: [String: Job]) {
        UserDefaults.standard.set(try? JSONEncoder().encode(jobs), forKey: manifestKey)
    }

    func download(videoId: String, progress: @escaping (Double) -> Void) async throws {
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            start(videoId: videoId, progress: progress) { error in
                if let error {
                    continuation.resume(throwing: error)
                } else {
                    continuation.resume()
                }
            }
        }
    }

    private func start(videoId: String, progress: @escaping (Double) -> Void, completion: @escaping (Error?) -> Void) {
        let waiter = Waiter(progress: progress, completion: completion)
        session.getAllTasks { [weak self] tasks in
            guard let self else { return }
            let running = tasks.contains { $0.taskDescription?.hasPrefix(videoId + "|") == true && $0.state == .running }
            self.queue.sync { self.waiters[videoId] = waiter }
            if running, self.manifest()[videoId] != nil {
                return
            }
            tasks.filter { $0.taskDescription?.hasPrefix(videoId + "|") == true }.forEach { $0.cancel() }
            Task { await self.enqueue(videoId: videoId) }
        }
    }

    private func enqueue(videoId: String) async {
        do {
            let source = try await StreamResolver.audioURL(videoId: videoId)
            // An episode comes in one piece: its host can put other ads in it at every request.
            let isEpisode = Downloads.podcastURL(for: videoId) != nil
            if isEpisode { Downloads.rememberName(of: videoId) }
            let total: Int64? = try await isEpisode ? nil : Downloads.probe(source)
            let chunk = Downloads.chunkBytes
            let count = total.map { Int(($0 + chunk - 1) / chunk) } ?? 1
            removeChunks(videoId: videoId, upTo: max(count, 64))
            queue.sync {
                written[videoId] = [:]
                failed.remove(videoId)
                var jobs = manifest()
                jobs[videoId] = Job(count: count, total: total ?? 0)
                saveManifest(jobs)
            }
            for index in 0..<count {
                var request = URLRequest(url: source)
                if let total {
                    let from = Int64(index) * chunk
                    let to = min(total, from + chunk) - 1
                    request.setValue("bytes=\(from)-\(to)", forHTTPHeaderField: "Range")
                }
                let task = session.downloadTask(with: request)
                task.taskDescription = "\(videoId)|\(index)"
                task.resume()
            }
        } catch {
            finish(videoId: videoId, error: error)
        }
    }

    private func parse(_ task: URLSessionTask) -> (String, Int)? {
        guard let description = task.taskDescription, let bar = description.lastIndex(of: "|"),
              let index = Int(description[description.index(after: bar)...])
        else { return nil }
        return (String(description[..<bar]), index)
    }

    private func removeChunks(videoId: String, upTo count: Int) {
        for index in 0..<count {
            try? FileManager.default.removeItem(at: Downloads.chunkURL(videoId: videoId, index: index))
        }
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64, totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        guard let (videoId, index) = parse(downloadTask) else { return }
        let (fraction, waiter): (Double?, Waiter?) = queue.sync {
            written[videoId, default: [:]][index] = totalBytesWritten
            guard let job = manifest()[videoId] else { return (nil, waiters[videoId]) }
            guard job.total > 0 else {
                let known = totalBytesExpectedToWrite > 0
                return (known ? min(1, Double(totalBytesWritten) / Double(totalBytesExpectedToWrite)) : nil, waiters[videoId])
            }
            let sum = written[videoId, default: [:]].values.reduce(0, +)
            return (min(1, Double(sum) / Double(job.total)), waiters[videoId])
        }
        if let fraction, let waiter {
            DispatchQueue.main.async { waiter.progress(fraction) }
        }
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let (videoId, index) = parse(downloadTask) else { return }
        if let http = downloadTask.response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            fail(videoId: videoId, error: Downloads.DownloadFailed(status: http.statusCode))
            return
        }
        let target = Downloads.chunkURL(videoId: videoId, index: index)
        try? FileManager.default.removeItem(at: target)
        do {
            try FileManager.default.moveItem(at: location, to: target)
        } catch {
            fail(videoId: videoId, error: error)
            return
        }
        assembleIfComplete(videoId: videoId)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error, let (videoId, _) = parse(task) else { return }
        if (error as NSError).code == NSURLErrorCancelled { return }
        fail(videoId: videoId, error: error)
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        DispatchQueue.main.async {
            self.eventsCompletion?()
            self.eventsCompletion = nil
        }
    }

    private func assembleIfComplete(videoId: String) {
        guard let job = queue.sync(execute: { manifest()[videoId] }) else { return }
        let chunks = (0..<job.count).map { Downloads.chunkURL(videoId: videoId, index: $0) }
        guard chunks.allSatisfy({ FileManager.default.fileExists(atPath: $0.path) }) else { return }
        let part = Downloads.directory.appendingPathComponent(Downloads.fileName(for: videoId)).appendingPathExtension("part")
        do {
            try? FileManager.default.removeItem(at: part)
            if chunks.count == 1 {
                // Nothing to join: an episode can be too big to pass through memory.
                try FileManager.default.moveItem(at: chunks[0], to: part)
            } else {
                FileManager.default.createFile(atPath: part.path, contents: nil)
                let handle = try FileHandle(forWritingTo: part)
                for chunk in chunks {
                    try handle.write(contentsOf: try Data(contentsOf: chunk))
                }
                try handle.close()
            }
            let destination = Downloads.fileURL(for: videoId)
            try? FileManager.default.removeItem(at: destination)
            try FileManager.default.moveItem(at: part, to: destination)
            removeChunks(videoId: videoId, upTo: job.count)
            finish(videoId: videoId, error: nil)
        } catch {
            try? FileManager.default.removeItem(at: part)
            fail(videoId: videoId, error: error)
        }
    }

    private func fail(videoId: String, error: Error) {
        let first: Bool = queue.sync { failed.insert(videoId).inserted }
        guard first else { return }
        session.getAllTasks { tasks in
            tasks.filter { $0.taskDescription?.hasPrefix(videoId + "|") == true }.forEach { $0.cancel() }
        }
        let count = queue.sync { manifest()[videoId]?.count ?? 0 }
        removeChunks(videoId: videoId, upTo: max(count, 1))
        finish(videoId: videoId, error: error)
    }

    private func finish(videoId: String, error: Error?) {
        let waiter: Waiter? = queue.sync {
            var jobs = manifest()
            jobs[videoId] = nil
            saveManifest(jobs)
            written[videoId] = nil
            return waiters.removeValue(forKey: videoId)
        }
        DispatchQueue.main.async { waiter?.completion(error) }
    }
}
