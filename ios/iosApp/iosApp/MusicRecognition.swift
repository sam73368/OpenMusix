//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//


import AVFoundation
import Foundation
import Shared

final class MicrophoneSampler {
    private static var active: MicrophoneSampler?
    private let engine = AVAudioEngine()
    private var samples: [Int16] = []
    private var finished = false

    static func record(durationMs: Int64, completion: @escaping ([Int16]?, String?) -> Void) {
        AVAudioSession.sharedInstance().requestRecordPermission { granted in
            DispatchQueue.main.async {
                guard granted else {
                    completion(nil, "OpenMusix n'a pas accès au micro. Active-le dans Réglages › OpenMusix.")
                    return
                }
                active?.stop()
                let sampler = MicrophoneSampler()
                active = sampler
                sampler.start(durationMs: durationMs) { result, error in
                    active = nil
                    completion(result, error)
                }
            }
        }
    }

    static func cancel() {
        active?.stop()
        active = nil
    }

    private func start(durationMs: Int64, completion: @escaping ([Int16]?, String?) -> Void) {
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playAndRecord, mode: .default, options: [.mixWithOthers, .defaultToSpeaker, .allowBluetoothA2DP])
            try session.setActive(true)
        } catch {
            completion(nil, error.localizedDescription)
            return
        }
        let input = engine.inputNode
        let inputFormat = input.outputFormat(forBus: 0)
        guard inputFormat.sampleRate > 0,
              let target = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 16_000, channels: 1, interleaved: true),
              let converter = AVAudioConverter(from: inputFormat, to: target) else {
            restoreSession()
            completion(nil, "Le micro n'est pas disponible.")
            return
        }
        let wanted = Int(durationMs) * 16
        samples.reserveCapacity(wanted)
        input.installTap(onBus: 0, bufferSize: 4096, format: inputFormat) { [weak self] buffer, _ in
            guard let self else { return }
            let capacity = AVAudioFrameCount(Double(buffer.frameLength) * 16_000 / inputFormat.sampleRate) + 32
            guard let out = AVAudioPCMBuffer(pcmFormat: target, frameCapacity: capacity) else { return }
            var consumed = false
            var conversionError: NSError?
            converter.convert(to: out, error: &conversionError) { _, status in
                if consumed {
                    status.pointee = .noDataNow
                    return nil
                }
                consumed = true
                status.pointee = .haveData
                return buffer
            }
            guard let channel = out.int16ChannelData?[0] else { return }
            let chunk = Array(UnsafeBufferPointer(start: channel, count: Int(out.frameLength)))
            DispatchQueue.main.async {
                guard !self.finished else { return }
                self.samples.append(contentsOf: chunk)
                if self.samples.count >= wanted {
                    self.finish(completion)
                }
            }
        }
        do {
            engine.prepare()
            try engine.start()
        } catch {
            input.removeTap(onBus: 0)
            restoreSession()
            completion(nil, error.localizedDescription)
            return
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + .milliseconds(Int(durationMs) + 2500)) { [weak self] in
            guard let self, !self.finished else { return }
            self.finish(completion)
        }
    }

    private func finish(_ completion: @escaping ([Int16]?, String?) -> Void) {
        guard !finished else { return }
        stop()
        if samples.count < 16_000 {
            completion(nil, "Le micro n'a rien enregistré.")
        } else {
            completion(samples, nil)
        }
    }

    private func stop() {
        finished = true
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        restoreSession()
    }

    private func restoreSession() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .default, policy: .longFormAudio, options: [])
        try? session.setActive(true)
    }
}
