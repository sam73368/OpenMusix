//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import AVFoundation
import Accelerate
import Foundation
import MediaToolbox

struct EqualizerParameters: Equatable {
    var enabled = false
    var gainsDb: [Float] = Array(repeating: 0, count: 10)
    var preampDb: Float = 0
    var bassBoostDb: Float = 0
    var balance: Float = 0

    static let frequencies: [Double] = [31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000]
}

private struct Biquad {
    var b0: Double = 1, b1: Double = 0, b2: Double = 0, a1: Double = 0, a2: Double = 0

    static func peaking(frequency: Double, gainDb: Double, q: Double, sampleRate: Double) -> Biquad {
        let a = pow(10, gainDb / 40)
        let w0 = 2 * Double.pi * min(frequency, sampleRate * 0.45) / sampleRate
        let alpha = sin(w0) / (2 * q)
        let cosW0 = cos(w0)
        let a0 = 1 + alpha / a
        return Biquad(
            b0: (1 + alpha * a) / a0,
            b1: (-2 * cosW0) / a0,
            b2: (1 - alpha * a) / a0,
            a1: (-2 * cosW0) / a0,
            a2: (1 - alpha / a) / a0
        )
    }

    static func lowShelf(frequency: Double, gainDb: Double, sampleRate: Double) -> Biquad {
        let a = pow(10, gainDb / 40)
        let w0 = 2 * Double.pi * frequency / sampleRate
        let cosW0 = cos(w0)
        let alpha = sin(w0) / 2 * sqrt(2)
        let root = 2 * sqrt(a) * alpha
        let a0 = (a + 1) + (a - 1) * cosW0 + root
        return Biquad(
            b0: a * ((a + 1) - (a - 1) * cosW0 + root) / a0,
            b1: 2 * a * ((a - 1) - (a + 1) * cosW0) / a0,
            b2: a * ((a + 1) - (a - 1) * cosW0 - root) / a0,
            a1: -2 * ((a - 1) + (a + 1) * cosW0) / a0,
            a2: ((a + 1) + (a - 1) * cosW0 - root) / a0
        )
    }
}

private struct FilterState {
    var x1: Double = 0, x2: Double = 0, y1: Double = 0, y2: Double = 0
}

private struct TransitionFilter {
    static let openHz: Float = 20_000
    static let offHz: Float = 10

    private struct Memory {
        var lowLow: Float = 0, lowBand: Float = 0, highLow: Float = 0, highBand: Float = 0
    }

    var targetLow = TransitionFilter.openHz
    var targetHigh = TransitionFilter.offHz
    private var low = TransitionFilter.openHz
    private var high = TransitionFilter.offHz
    private var memory: [Memory] = []

    private var parked: Bool {
        targetLow >= Self.openHz && targetHigh <= Self.offHz && low >= Self.openHz - 400 && high <= Self.offHz + 5
    }

    mutating func reset(channels: Int) {
        memory = Array(repeating: Memory(), count: channels)
        low = targetLow
        high = targetHigh
    }

    private static func coefficient(_ hz: Float, _ sampleRate: Float) -> Float {
        let limited = min(max(hz, 20), sampleRate * 0.225)
        return min(2 * sin(.pi * limited / sampleRate), 0.8)
    }

    mutating func process(_ buffers: UnsafeMutableAudioBufferListPointer, frames: Int, sampleRate: Float) {
        if parked { return }
        let lowActive = targetLow < Self.openHz - 400 || low < Self.openHz - 400
        let highActive = targetHigh > Self.offHz || high > Self.offHz + 5
        var start = 0
        while start < frames {
            let end = min(start + 64, frames)
            low += (targetLow - low) * 0.25
            high += (targetHigh - high) * 0.25
            let lowF = Self.coefficient(low, sampleRate)
            let highF = Self.coefficient(high, sampleRate)
            for (channel, buffer) in buffers.enumerated() {
                guard channel < memory.count, let raw = buffer.mData else { continue }
                let samples = raw.assumingMemoryBound(to: Float.self)
                let limit = min(end, Int(buffer.mDataByteSize) / MemoryLayout<Float>.size)
                guard start < limit else { continue }
                var state = memory[channel]
                for index in start..<limit {
                    var sample = samples[index]
                    if lowActive {
                        state.lowLow += lowF * state.lowBand
                        state.lowBand += lowF * (sample - state.lowLow - state.lowBand)
                        sample = state.lowLow
                    }
                    if highActive {
                        state.highLow += highF * state.highBand
                        state.highBand += highF * (sample - state.highLow - state.highBand)
                        sample = sample - state.highLow - state.highBand
                    }
                    samples[index] = sample
                }
                memory[channel] = state
            }
            start = end
        }
    }
}

/// Karaoke mode: feeds the shared filter (native/vocal). The song comes out a few hundredths of a second
/// late, starting with that much silence.
private final class VocalReducer {
    private var filter: OpaquePointer?
    private var sampleRate: Double = 0
    private var scratch: [Float] = []

    deinit { stop() }

    func stop() {
        if let filter { vocal_filter_destroy(filter) }
        filter = nil
    }

    func process(_ buffers: UnsafeMutableAudioBufferListPointer, frames: Int, sampleRate: Double, enabled: Bool) {
        if self.sampleRate != sampleRate { stop() }
        // Once started it stays in the chain, so that switching it off does not cut the sound.
        guard enabled || filter != nil else { return }
        guard buffers.count == 2, let leftData = buffers[0].mData, let rightData = buffers[1].mData else { return }
        let count = min(frames, Int(min(buffers[0].mDataByteSize, buffers[1].mDataByteSize)) / MemoryLayout<Float>.size)
        if filter == nil {
            filter = vocal_filter_create(Int32(sampleRate))
            self.sampleRate = sampleRate
            let delay = vocal_filter_delay(filter)
            vocal_filter_write(filter, [Float](repeating: 0, count: Int(delay) * 2), delay)
        }
        vocal_filter_set_amount(filter, enabled ? 1 : 0)
        if scratch.count < count * 2 { scratch = [Float](repeating: 0, count: count * 2) }
        let left = leftData.assumingMemoryBound(to: Float.self)
        let right = rightData.assumingMemoryBound(to: Float.self)
        for i in 0..<count {
            scratch[2 * i] = left[i]
            scratch[2 * i + 1] = right[i]
        }
        vocal_filter_write(filter, scratch, Int32(count))
        let read = Int(vocal_filter_read(filter, &scratch, Int32(count)))
        for i in 0..<read {
            left[i] = scratch[2 * i]
            right[i] = scratch[2 * i + 1]
        }
    }
}

final class EqualizerProcessor {
    private let lock = NSLock()
    private var parameters = EqualizerParameters()
    private var sampleRate: Double = 44100
    private var channelCount = 2
    private var supported = false
    private var filters: [Biquad] = []
    private var states: [[FilterState]] = []
    private var preamp: Float = 1
    private var leftGain: Float = 1
    private var rightGain: Float = 1
    private var active = false
    private var transition = TransitionFilter()
    private let vocal = VocalReducer()
    private var karaoke = false

    func setKaraoke(_ enabled: Bool) {
        lock.lock()
        karaoke = enabled
        lock.unlock()
    }

    func update(_ next: EqualizerParameters) {
        lock.lock()
        parameters = next
        rebuild()
        lock.unlock()
    }

    func setCutoffs(lowPass: Double, highPass: Double) {
        lock.lock()
        transition.targetLow = min(max(Float(lowPass), 20), TransitionFilter.openHz)
        transition.targetHigh = min(max(Float(highPass), TransitionFilter.offHz), 7_000)
        lock.unlock()
    }

    func openCutoffs() {
        setCutoffs(lowPass: Double(TransitionFilter.openHz), highPass: Double(TransitionFilter.offHz))
    }

    func prepare(format: AudioStreamBasicDescription) {
        lock.lock()
        sampleRate = format.mSampleRate > 0 ? format.mSampleRate : 44100
        channelCount = Int(max(1, format.mChannelsPerFrame))
        let isFloat = (format.mFormatFlags & kAudioFormatFlagIsFloat) != 0
        let nonInterleaved = (format.mFormatFlags & kAudioFormatFlagIsNonInterleaved) != 0
        supported = isFloat && nonInterleaved && format.mBitsPerChannel == 32
        transition.reset(channels: channelCount)
        vocal.stop()
        rebuild()
        lock.unlock()
    }

    private func rebuild() {
        active = parameters.enabled
        var built: [Biquad] = []
        for (index, frequency) in EqualizerParameters.frequencies.enumerated() {
            let gain = Double(index < parameters.gainsDb.count ? parameters.gainsDb[index] : 0)
            if abs(gain) >= 0.05 {
                built.append(.peaking(frequency: frequency, gainDb: gain, q: 1.41, sampleRate: sampleRate))
            }
        }
        if parameters.bassBoostDb > 0.05 {
            built.append(.lowShelf(frequency: 110, gainDb: Double(parameters.bassBoostDb), sampleRate: sampleRate))
        }
        filters = built
        states = Array(repeating: Array(repeating: FilterState(), count: built.count), count: channelCount)
        preamp = pow(10, parameters.preampDb / 20)
        leftGain = min(1, 1 - parameters.balance)
        rightGain = min(1, 1 + parameters.balance)
    }

    func process(_ buffers: UnsafeMutableAudioBufferListPointer, frames: Int, startOfStream: Bool) {
        guard lock.try() else { return }
        defer { lock.unlock() }
        guard supported, frames > 0 else { return }
        // After a seek, what the filter still holds belongs to the old position.
        if startOfStream { vocal.stop() }
        vocal.process(buffers, frames: frames, sampleRate: sampleRate, enabled: karaoke)
        transition.process(buffers, frames: frames, sampleRate: Float(sampleRate))
        guard active else { return }
        for (channel, buffer) in buffers.enumerated() {
            guard channel < states.count, let raw = buffer.mData else { continue }
            let samples = raw.assumingMemoryBound(to: Float.self)
            let count = min(frames, Int(buffer.mDataByteSize) / MemoryLayout<Float>.size)
            let channelGain = preamp * (buffers.count >= 2 ? (channel == 0 ? leftGain : (channel == 1 ? rightGain : 1)) : 1)
            for f in 0..<filters.count {
                let filter = filters[f]
                var state = states[channel][f]
                for i in 0..<count {
                    let x = Double(samples[i])
                    let y = filter.b0 * x + filter.b1 * state.x1 + filter.b2 * state.x2 - filter.a1 * state.y1 - filter.a2 * state.y2
                    state.x2 = state.x1
                    state.x1 = x
                    state.y2 = state.y1
                    state.y1 = y
                    samples[i] = Float(y)
                }
                states[channel][f] = state
            }
            if channelGain != 1 {
                var gain = channelGain
                vDSP_vsmul(samples, 1, &gain, samples, 1, vDSP_Length(count))
            }
            var low: Float = -1
            var high: Float = 1
            vDSP_vclip(samples, 1, &low, &high, samples, 1, vDSP_Length(count))
        }
    }
}

enum EqualizerTap {
    static func makeAudioMix(track: AVAssetTrack, processor: EqualizerProcessor) -> AVAudioMix? {
        var callbacks = MTAudioProcessingTapCallbacks(
            version: kMTAudioProcessingTapCallbacksVersion_0,
            clientInfo: UnsafeMutableRawPointer(Unmanaged.passRetained(processor).toOpaque()),
            init: { _, clientInfo, storageOut in
                storageOut.pointee = clientInfo
            },
            finalize: { tap in
                Unmanaged<EqualizerProcessor>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).release()
            },
            prepare: { tap, _, format in
                Unmanaged<EqualizerProcessor>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).takeUnretainedValue()
                    .prepare(format: format.pointee)
            },
            unprepare: nil,
            process: { tap, frameCount, _, bufferList, framesOut, flagsOut in
                let status = MTAudioProcessingTapGetSourceAudio(tap, frameCount, bufferList, flagsOut, nil, framesOut)
                guard status == noErr else { return }
                Unmanaged<EqualizerProcessor>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).takeUnretainedValue()
                    .process(
                        UnsafeMutableAudioBufferListPointer(bufferList),
                        frames: Int(framesOut.pointee),
                        startOfStream: flagsOut.pointee & kMTAudioProcessingTapFlag_StartOfStream != 0
                    )
            }
        )
        var tap: MTAudioProcessingTap?
        let status = MTAudioProcessingTapCreate(kCFAllocatorDefault, &callbacks, kMTAudioProcessingTapCreationFlag_PostEffects, &tap)
        guard status == noErr, let tap else {
            Unmanaged<EqualizerProcessor>.fromOpaque(callbacks.clientInfo!).release()
            return nil
        }
        let parameters = AVMutableAudioMixInputParameters(track: track)
        parameters.audioTapProcessor = tap
        let mix = AVMutableAudioMix()
        mix.inputParameters = [parameters]
        return mix
    }
}
