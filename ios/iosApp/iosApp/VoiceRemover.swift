//
// OpenMusix (2026)
// GPL-3.0 License | Contributors: see git history
//

import AVFoundation
import CryptoKit
import Foundation
import Network
import OnnxRuntimeBindings
import Shared
import UIKit
import os

/// The networks that remove the voice. Same files and checksums as Android's `KaraokeModels.kt`.
enum VoiceModel: String, CaseIterable {
    case fast = "FAST"
    case high = "HIGH"

    struct File {
        let name: String
        let bytes: Int64
        let sha256: String
        let urls: [String]
    }

    var files: [File] {
        switch self {
        case .fast:
            let base = "https://huggingface.co/csukuangfj/sherpa-onnx-spleeter-2stems-fp16/resolve/main/"
            return [
                File(
                    name: "spleeter-vocals.onnx",
                    bytes: 19_681_017,
                    sha256: "24cef84aedcd1fe87c0b743ef3370ad34dc1fabf6c9014d6128a75a538c7b668",
                    urls: [base + "vocals.fp16.onnx"]
                ),
                File(
                    name: "spleeter-accompaniment.onnx",
                    bytes: 19_681_024,
                    sha256: "d14cea55793cc531a5875f5f4da08207d1c5ab9292e8e0099a104eecb014fcc0",
                    urls: [base + "accompaniment.fp16.onnx"]
                ),
            ]
        case .high:
            return [
                File(
                    name: "uvr-karaoke-2.onnx",
                    bytes: 52_787_030,
                    sha256: "c05b3b7a3ab73362c85511dd0386ad173f28570e23ce1d8d3f87391396a85c08",
                    urls: [
                        "https://github.com/k2-fsa/sherpa-onnx/releases/download/source-separation-models/UVR_MDXNET_KARA_2.onnx",
                        "https://huggingface.co/k2-fsa/sherpa-onnx-models/resolve/main/source-separation-models/UVR_MDXNET_KARA_2.onnx",
                    ]
                ),
            ]
        }
    }

    var nativeId: Int32 { self == .fast ? Int32(KK_MODEL_FAST) : Int32(KK_MODEL_HIGH) }

    var shape: [NSNumber] { self == .fast ? [2, 1, 512, 1024] : [1, 4, 2048, 256] }

    var totalBytes: Int64 { files.reduce(0) { $0 + $1.bytes } }
}

/// Karaoke settings, model downloads, and the thread that runs the networks ahead of the music.
final class VoiceRemover {
    static let shared = VoiceRemover()

    struct Config: Equatable {
        var enabled = false
        var vocalGain: Float = 0
        var quality = "AUTO"
        var semitones = 0
    }

    private struct Failure: Error {}

    private let lock = NSLock()
    private var current = Config()
    private var sessions: [VoiceRemoverSession] = []
    private var ready: Set<VoiceModel> = []
    private var failed: Set<VoiceModel> = []
    private var background = false
    private var workerRunning = false
    private let wakeUp = DispatchSemaphore(value: 0)

    // Main thread only.
    private var downloads: [VoiceModel: Double] = [:]
    private var downloadFailed = false
    private var engineName = "OFF"

    // Worker thread only.
    private var networks: [VoiceModel: VoiceNetwork] = [:]
    private var lastJobSeconds: [VoiceModel: Double] = [:]
    private var slowJobs: [VoiceModel: Int] = [:]

    private let network = NWPathMonitor()

    /// The large network needs about 850 MB while it runs: iPhones and iPads with 8 GB of memory.
    private let highSuited = ProcessInfo.processInfo.physicalMemory >= 7_000_000_000

    private let directory: URL = {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        var dir = base.appendingPathComponent("OpenMusixKaraoke", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? dir.setResourceValues(values)
        return dir
    }()

    private init() {
        network.start(queue: DispatchQueue(label: "openmusix.karaoke.network"))
        for model in VoiceModel.allCases where model.files.allSatisfy({ size(of: $0) == $0.bytes }) {
            // Files only get their final name once their checksum was verified.
            ready.insert(model)
        }
        let center = NotificationCenter.default
        center.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: nil) { [weak self] _ in
            self?.setBackground(true)
        }
        center.addObserver(forName: UIApplication.willEnterForegroundNotification, object: nil, queue: nil) { [weak self] _ in
            self?.setBackground(false)
        }
    }

    var config: Config {
        lock.lock()
        defer { lock.unlock() }
        return current
    }

    /// Main thread.
    func configure(_ next: Config) {
        lock.lock()
        let previous = current
        current = next
        lock.unlock()
        if next.enabled, !previous.enabled || next.quality != previous.quality { download() }
        if next.quality != previous.quality { forgetTooSlow() }
        if !next.enabled { publish("OFF") }
        report()
    }

    private func setBackground(_ value: Bool) {
        lock.lock()
        background = value
        lock.unlock()
    }

    // MARK: - What the app shows

    /// Any thread: what takes the voice out right now.
    func publish(_ name: String) {
        DispatchQueue.main.async {
            let shown = self.config.enabled ? name : "OFF"
            guard shown != self.engineName else { return }
            self.engineName = shown
            self.report()
        }
    }

    private func report() {
        lock.lock()
        let stored = ready.reduce(Int64(0)) { $0 + $1.totalBytes }
        lock.unlock()
        // The large model comes after the small one is already at work: only the first matters here.
        let progress = (downloads[.fast] ?? downloads[.high]).map { Int32($0 * 100) } ?? -1
        Karaoke.shared.report(
            engine: engineName,
            downloadPercent: progress,
            downloadFailed: downloadFailed,
            storedBytes: stored,
            highSuited: highSuited
        )
    }

    // MARK: - Models

    private func url(of file: VoiceModel.File) -> URL { directory.appendingPathComponent(file.name) }

    private func size(of file: VoiceModel.File) -> Int64 {
        let attributes = try? FileManager.default.attributesOfItem(atPath: url(of: file).path)
        return (attributes?[.size] as? NSNumber)?.int64Value ?? 0
    }

    private func tooSlow(_ model: VoiceModel) -> Bool { UserDefaults.standard.bool(forKey: "karaoke.tooslow." + model.rawValue) }

    private func forgetTooSlow() {
        VoiceModel.allCases.forEach { UserDefaults.standard.removeObject(forKey: "karaoke.tooslow." + $0.rawValue) }
    }

    /// Best first. HIGH always brings FAST, which answers right after a seek.
    private func wanted(_ quality: String) -> [VoiceModel] {
        guard highSuited, quality != "FAST" else { return [.fast] }
        if quality == "AUTO", tooSlow(.high) { return [.fast] }
        return [.high, .fast]
    }

    /// Main thread. On a metered network AUTO only takes the small model.
    func download() {
        let quality = config.quality
        let path = network.currentPath
        let metered = path.isExpensive || path.isConstrained
        downloadFailed = false
        for model in wanted(quality).reversed() {
            if model == .high, metered, quality == "AUTO" { continue }
            lock.lock()
            let done = ready.contains(model)
            lock.unlock()
            if done || downloads[model] != nil { continue }
            downloads[model] = 0
            Task {
                var ok = true
                do { try await self.fetch(model) } catch { ok = false }
                let succeeded = ok
                await MainActor.run {
                    self.downloads[model] = nil
                    if succeeded {
                        self.lock.lock()
                        self.ready.insert(model)
                        self.failed.remove(model)
                        self.lock.unlock()
                        self.wakeUp.signal()
                    } else {
                        self.downloadFailed = true
                    }
                    self.report()
                }
            }
        }
        report()
    }

    /// Main thread.
    func deleteModels() {
        lock.lock()
        ready.removeAll()
        lock.unlock()
        for model in VoiceModel.allCases {
            model.files.forEach { try? FileManager.default.removeItem(at: url(of: $0)) }
        }
        forgetTooSlow()
        report()
    }

    private func fetch(_ model: VoiceModel) async throws {
        var finished: Int64 = 0
        for file in model.files {
            if size(of: file) != file.bytes {
                var stored = false
                for address in file.urls where !stored {
                    guard let source = URL(string: address) else { continue }
                    let before = finished
                    stored = await fetch(file, from: source) { fraction in
                        let part = (Double(before) + fraction * Double(file.bytes)) / Double(model.totalBytes)
                        DispatchQueue.main.async {
                            guard let shown = self.downloads[model], part >= shown + 0.01 else { return }
                            self.downloads[model] = part
                            self.report()
                        }
                    }
                }
                guard stored else { throw Failure() }
            }
            finished += file.bytes
        }
    }

    private func fetch(_ file: VoiceModel.File, from source: URL, progress: @escaping (Double) -> Void) async -> Bool {
        let target = url(of: file)
        return await withCheckedContinuation { continuation in
            var observation: NSKeyValueObservation?
            let task = URLSession.shared.downloadTask(with: source) { temporary, response, _ in
                observation?.invalidate()
                observation = nil
                guard
                    let temporary,
                    (response as? HTTPURLResponse)?.statusCode == 200,
                    let data = try? Data(contentsOf: temporary, options: .mappedIfSafe),
                    Int64(data.count) == file.bytes,
                    SHA256.hash(data: data).map({ String(format: "%02x", $0) }).joined() == file.sha256
                else {
                    continuation.resume(returning: false)
                    return
                }
                try? FileManager.default.removeItem(at: target)
                continuation.resume(returning: (try? FileManager.default.moveItem(at: temporary, to: target)) != nil)
            }
            observation = task.progress.observe(\.fractionCompleted) { value, _ in progress(value.fractionCompleted) }
            task.resume()
        }
    }

    // MARK: - Work

    func open(_ session: VoiceRemoverSession) {
        lock.lock()
        sessions.append(session)
        let start = !workerRunning
        workerRunning = true
        lock.unlock()
        if start {
            let thread = Thread { [weak self] in self?.work() }
            thread.name = "karaoke-ai"
            thread.qualityOfService = .userInitiated
            thread.stackSize = 4 << 20
            thread.start()
        }
        wakeUp.signal()
    }

    func close(_ session: VoiceRemoverSession) {
        lock.lock()
        sessions.removeAll { $0 === session }
        lock.unlock()
        session.cancel()
    }

    private func usableModels() -> [VoiceModel] {
        lock.lock()
        let config = current
        let stored = ready
        let broken = failed
        let away = background
        lock.unlock()
        guard config.enabled else { return [] }
        return wanted(config.quality).filter {
            stored.contains($0) && !broken.contains($0) && !tooSlow($0)
                // iOS stops apps that keep several cores busy in the background.
                && !(away && $0 == .high)
        }
    }

    private func work() {
        var idleSince = Date()
        while true {
            lock.lock()
            let open = sessions
            lock.unlock()
            if !open.isEmpty { idleSince = Date() }
            let models = usableModels()
            var worked = false
            for session in open {
                worked = autoreleasepool { run(session, models) }
                if worked { break }
            }
            if worked { continue }
            lock.lock()
            if sessions.isEmpty, Date().timeIntervalSince(idleSince) > 20 {
                networks.removeAll()
                failed.removeAll()
                workerRunning = false
                lock.unlock()
                return
            }
            lock.unlock()
            _ = wakeUp.wait(timeout: .now() + (open.isEmpty ? 1 : 0.05))
        }
    }

    private func run(_ session: VoiceRemoverSession, _ models: [VoiceModel]) -> Bool {
        let playhead = session.playhead
        let decoded = session.decodeAhead(of: playhead)
        guard let best = models.first, let fallback = models.last else { return decoded }
        let covered = session.coveredUntil(playhead)
        // The small network fills the hole left by a seek, the large one then takes over ahead of it.
        let model = best == .high && covered < playhead + 0.5 ? fallback : best
        let lead = session.untouched ? 0 : (lastJobSeconds[model] ?? 0) * 1.2
        if job(session, model, from: playhead + lead, playhead: playhead) { return true }
        if model != best, job(session, best, from: playhead + (lastJobSeconds[best] ?? 0) * 1.2, playhead: playhead) { return true }
        return decoded
    }

    private func job(_ session: VoiceRemoverSession, _ model: VoiceModel, from: Double, playhead: Double) -> Bool {
        guard let analyzer = session.analyzer else { return false }
        do {
            let net: VoiceNetwork
            if let loaded = networks[model] {
                net = loaded
            } else {
                if model == .high, os_proc_available_memory() < 1_300_000_000 { throw Failure() }
                net = try VoiceNetwork(model, files: model.files.map { url(of: $0).path })
                networks[model] = net
            }
            guard kk_analyzer_next(analyzer, model.nativeId, from, playhead, net.input) != 0 else { return false }
            let start = Date()
            try net.run()
            kk_analyzer_finish(analyzer, net.output(0), net.output(1))
            session.lastModel = model
            judge(model, Date().timeIntervalSince(start))
            return true
        } catch {
            // Karaoke goes on with the other network, or with the filter alone.
            networks[model] = nil
            lock.lock()
            failed.insert(model)
            lock.unlock()
            return false
        }
    }

    private func judge(_ model: VoiceModel, _ seconds: Double) {
        lastJobSeconds[model] = seconds
        guard seconds > kk_model_step_seconds(model.nativeId) * 0.8 else {
            slowJobs[model] = 0
            return
        }
        slowJobs[model, default: 0] += 1
        if slowJobs[model, default: 0] >= 3 {
            UserDefaults.standard.set(true, forKey: "karaoke.tooslow." + model.rawValue)
            networks[model] = nil
        }
    }
}

/// ONNX Runtime sessions of a model with their input and output memory.
private final class VoiceNetwork {
    private static let environment = try? ORTEnv(loggingLevel: ORTLoggingLevel.warning)

    private let inputData: NSMutableData
    private let outputData: [NSMutableData]
    private let inputValue: ORTValue
    private let outputValues: [ORTValue]
    private let sessions: [(session: ORTSession, input: String, output: String)]

    var input: UnsafeMutablePointer<Float> { inputData.mutableBytes.assumingMemoryBound(to: Float.self) }

    func output(_ index: Int) -> UnsafePointer<Float>? {
        index < outputData.count ? outputData[index].bytes.assumingMemoryBound(to: Float.self) : nil
    }

    init(_ model: VoiceModel, files: [String]) throws {
        struct NoRuntime: Error {}
        guard let environment = Self.environment else { throw NoRuntime() }
        let options = try ORTSessionOptions()
        try options.setIntraOpNumThreads(model == .high ? 4 : 2)
        try options.addConfigEntry(withKey: "session.intra_op.allow_spinning", value: "0")
        let bytes = Int(kk_model_floats(model.nativeId)) * MemoryLayout<Float>.size
        guard let input = NSMutableData(length: bytes) else { throw NoRuntime() }
        inputData = input
        inputValue = try ORTValue(tensorData: input, elementType: ORTTensorElementDataType.float, shape: model.shape)
        var data: [NSMutableData] = []
        var values: [ORTValue] = []
        var opened: [(session: ORTSession, input: String, output: String)] = []
        for file in files {
            guard let output = NSMutableData(length: bytes) else { throw NoRuntime() }
            data.append(output)
            values.append(try ORTValue(tensorData: output, elementType: ORTTensorElementDataType.float, shape: model.shape))
            let session = try ORTSession(env: environment, modelPath: file, sessionOptions: options)
            guard let from = try session.inputNames().first, let to = try session.outputNames().first else { throw NoRuntime() }
            opened.append((session, from, to))
        }
        outputData = data
        outputValues = values
        sessions = opened
    }

    func run() throws {
        for (index, entry) in sessions.enumerated() {
            try entry.session.run(withInputs: [entry.input: inputValue], outputs: [entry.output: outputValues[index]], runOptions: nil)
        }
    }
}

/// One song: its file read ahead of the music, and what the networks answered about it.
final class VoiceRemoverSession {
    private static let aheadSeconds = 26.0
    private static let storeSeconds = 90.0
    private static let sampleRate = 44_100.0

    let store: OpaquePointer
    /// Worker thread only.
    private(set) var analyzer: OpaquePointer?
    /// Written by the worker, read by the audio thread for display only.
    var lastModel = VoiceModel.fast

    private let lock = NSLock()
    private var position = 0.0
    private var moved = false
    private var file: URL?
    private var ownsFile = false
    private var fetchTask: Task<Void, Never>?

    // Worker thread only.
    private var reader: AVAssetReader?
    private var output: AVAssetReaderTrackOutput?
    private var asset: AVURLAsset?
    private var decodedFrom = 0.0
    private var decodedTo = 0.0
    private var furthest = 0.0
    private var ended = false
    private var unreadable = false

    init(track: PlayerTrack) {
        store = kk_store_create(Self.storeSeconds)
        let id = track.id
        let stream = track.streamUrl
        fetchTask = Task.detached(priority: .userInitiated) { [weak self] in
            let url: URL?
            if let stream {
                url = await Self.copy(of: stream)
            } else {
                url = try? await SongAudioFiles.fetch(videoId: id)
            }
            guard let url else { return }
            let mine = url.path.hasPrefix(FileManager.default.temporaryDirectory.path)
            guard let self, !Task.isCancelled else {
                if mine { try? FileManager.default.removeItem(at: url) }
                return
            }
            self.lock.lock()
            self.file = url
            self.ownsFile = mine
            self.lock.unlock()
        }
    }

    deinit {
        fetchTask?.cancel()
        reader?.cancelReading()
        if let analyzer { kk_analyzer_destroy(analyzer) }
        kk_store_destroy(store)
        if ownsFile, let file { try? FileManager.default.removeItem(at: file) }
    }

    func cancel() { fetchTask?.cancel() }

    /// Seconds of the song already handed to the output.
    var playhead: Double {
        lock.lock()
        defer { lock.unlock() }
        return position
    }

    /// The music has not started: the first job can cover the very beginning.
    var untouched: Bool {
        lock.lock()
        defer { lock.unlock() }
        return !moved
    }

    func move(to seconds: Double) {
        lock.lock()
        position = seconds
        moved = true
        lock.unlock()
    }

    func coveredUntil(_ seconds: Double) -> Double { kk_store_covered_until(store, seconds) }

    /// A song that is not from YouTube (SoundCloud, Plex) needs its own copy: `AVAssetReader` only reads files.
    private static func copy(of stream: String) async -> URL? {
        guard let source = URL(string: stream), source.pathExtension.lowercased() != "m3u8" else { return nil }
        if source.isFileURL { return source }
        guard let (temporary, response) = try? await URLSession.shared.download(from: source) else { return nil }
        let name = response.suggestedFilename ?? source.lastPathComponent
        let kind = (name as NSString).pathExtension
        let target = FileManager.default.temporaryDirectory.appendingPathComponent("karaoke-\(UUID().uuidString)").appendingPathExtension(kind.isEmpty ? "mp3" : kind)
        return (try? FileManager.default.moveItem(at: temporary, to: target)) == nil ? nil : target
    }

    /// Reads a little more of the file when the music gets close to what was read. True when it did.
    func decodeAhead(of playhead: Double) -> Bool {
        guard !unreadable else { return false }
        lock.lock()
        let url = file
        lock.unlock()
        guard let url else { return false }
        let lost = playhead < furthest - 2 && coveredUntil(playhead) <= playhead
        if reader == nil || playhead < decodedFrom - 0.1 || (playhead > decodedTo + 1 && !ended) || lost {
            guard restart(url, at: max(0, playhead)) else {
                unreadable = true
                return false
            }
        }
        furthest = max(furthest, playhead)
        guard !ended, decodedTo < playhead + Self.aheadSeconds, let output else { return false }
        guard let buffer = output.copyNextSampleBuffer() else {
            ended = true
            if let analyzer { kk_analyzer_end(analyzer) }
            return true
        }
        guard let block = CMSampleBufferGetDataBuffer(buffer) else { return true }
        let bytes = CMBlockBufferGetDataLength(block)
        let frames = bytes / (2 * MemoryLayout<Float>.size)
        guard frames > 0 else { return true }
        var samples = [Float](repeating: 0, count: frames * 2)
        guard CMBlockBufferCopyDataBytes(block, atOffset: 0, dataLength: frames * 2 * MemoryLayout<Float>.size, destination: &samples) == kCMBlockBufferNoErr else {
            return true
        }
        if analyzer == nil {
            let start = CMSampleBufferGetPresentationTimeStamp(buffer).seconds
            decodedFrom = start.isFinite ? start : decodedFrom
            decodedTo = decodedFrom
            analyzer = kk_analyzer_create(store, Int32(Self.sampleRate), decodedFrom)
        }
        if let analyzer { kk_analyzer_write(analyzer, samples, Int32(frames)) }
        decodedTo += Double(frames) / Self.sampleRate
        return true
    }

    private func restart(_ url: URL, at seconds: Double) -> Bool {
        reader?.cancelReading()
        if let analyzer { kk_analyzer_destroy(analyzer) }
        analyzer = nil
        kk_store_clear(store)
        ended = false
        furthest = seconds
        decodedFrom = seconds
        decodedTo = seconds
        let asset = self.asset ?? AVURLAsset(url: url)
        self.asset = asset
        guard let track = asset.tracks(withMediaType: .audio).first, let reader = try? AVAssetReader(asset: asset) else { return false }
        let output = AVAssetReaderTrackOutput(track: track, outputSettings: [
            AVFormatIDKey: kAudioFormatLinearPCM,
            AVSampleRateKey: Self.sampleRate,
            AVNumberOfChannelsKey: 2,
            AVLinearPCMBitDepthKey: 32,
            AVLinearPCMIsFloatKey: true,
            AVLinearPCMIsBigEndianKey: false,
            AVLinearPCMIsNonInterleaved: false,
        ])
        output.alwaysCopiesSampleData = false
        guard reader.canAdd(output) else { return false }
        reader.add(output)
        reader.timeRange = CMTimeRange(start: CMTime(seconds: seconds, preferredTimescale: 44_100), duration: .positiveInfinity)
        guard reader.startReading() else { return false }
        self.reader = reader
        self.output = output
        return true
    }
}

/// The part that runs in the audio callback of a player.
final class VoiceRemoverTap {
    /// `Karaoke` in the shared code moves the lyrics by the same delay.
    private static let delaySeconds = 4096.0 / 44_100.0
    private static let maxFrames = 16_384

    private let lock = NSLock()
    private var track: PlayerTrack?
    private var session: VoiceRemoverSession?

    // Audio thread, under the lock.
    private var renderer: OpaquePointer?
    private var rendererSession: VoiceRemoverSession?
    private var pitch: OpaquePointer?
    private var pitchSemitones = 0
    private var expected = 0.0
    private var silence = 0
    private let scratch = UnsafeMutablePointer<Float>.allocate(capacity: VoiceRemoverTap.maxFrames * 2)

    deinit {
        dropRenderer()
        if let session { VoiceRemover.shared.close(session) }
        scratch.deallocate()
    }

    /// Main thread: the song this player is about to play, nil when it stops.
    func begin(_ track: PlayerTrack?) {
        lock.lock()
        self.track = track
        let old = session
        session = nil
        lock.unlock()
        if let old { VoiceRemover.shared.close(old) }
        refresh()
    }

    /// Main thread: karaoke was switched on or off.
    func refresh() {
        let enabled = VoiceRemover.shared.config.enabled
        lock.lock()
        let track = self.track
        let old = session
        lock.unlock()
        if enabled, old == nil, let track {
            let next = VoiceRemoverSession(track: track)
            lock.lock()
            session = next
            lock.unlock()
            VoiceRemover.shared.open(next)
        } else if !enabled, let old {
            lock.lock()
            session = nil
            lock.unlock()
            VoiceRemover.shared.close(old)
        }
    }

    private func dropRenderer() {
        if let renderer { kk_renderer_destroy(renderer) }
        renderer = nil
        rendererSession = nil
        if let pitch { kk_pitch_destroy(pitch) }
        pitch = nil
        pitchSemitones = 0
        shown = ""
    }

    /// `time` is the position of the first frame in the song.
    func process(_ buffers: UnsafeMutableAudioBufferListPointer, frames: Int, sampleRate: Double, time: Double?) {
        lock.lock()
        defer { lock.unlock() }
        guard let session else {
            if renderer != nil { dropRenderer() }
            return
        }
        guard
            frames > 0, frames <= Self.maxFrames, buffers.count == 2,
            let left = buffers[0].mData?.assumingMemoryBound(to: Float.self),
            let right = buffers[1].mData?.assumingMemoryBound(to: Float.self)
        else { return }
        let config = VoiceRemover.shared.config
        let start = time ?? expected
        if renderer == nil || rendererSession !== session || abs(start - expected) > 0.05 {
            dropRenderer()
            renderer = kk_renderer_create(session.store, Int32(sampleRate), start)
            rendererSession = session
            silence = sampleRate > 50_000 ? 8192 : 4096
        }
        guard let renderer else { return }
        expected = start + Double(frames) / sampleRate
        session.move(to: start)

        for frame in 0..<frames {
            scratch[frame * 2] = left[frame]
            scratch[frame * 2 + 1] = right[frame]
        }
        kk_renderer_set_vocal_level(renderer, config.vocalGain)
        kk_renderer_write(renderer, scratch, Int32(frames))
        // The engine gives its first frames late. That delay is taken once, as silence.
        let quiet = min(silence, frames)
        silence -= quiet
        let got = quiet < frames ? Int(kk_renderer_read(renderer, scratch, Int32(frames - quiet))) : 0
        for frame in 0..<frames {
            let from = frame - quiet
            let heard = from >= 0 && from < got
            left[frame] = heard ? scratch[from * 2] : 0
            right[frame] = heard ? scratch[from * 2 + 1] : 0
        }
        transpose(left, right, frames, config.semitones, sampleRate)
        VoiceRemover.shared.publishFromAudio(session.coveredUntil(start) > start + 0.02 ? session.lastModel.rawValue : "FILTER", tap: self)
    }

    private func transpose(_ left: UnsafeMutablePointer<Float>, _ right: UnsafeMutablePointer<Float>, _ frames: Int, _ semitones: Int, _ sampleRate: Double) {
        if semitones == 0 {
            if let pitch { kk_pitch_destroy(pitch) }
            pitch = nil
            pitchSemitones = 0
            return
        }
        if pitch == nil { pitch = kk_pitch_create(Int32(sampleRate)) }
        if semitones != pitchSemitones {
            kk_pitch_set_semitones(pitch, Float(semitones))
            pitchSemitones = semitones
        }
        kk_pitch_process(pitch, left, right, Int32(frames))
    }

    fileprivate var shown = ""
}

private extension VoiceRemover {
    /// Only leaves the audio thread when the answer changed.
    func publishFromAudio(_ name: String, tap: VoiceRemoverTap) {
        guard tap.shown != name else { return }
        tap.shown = name
        publish(name)
    }
}
