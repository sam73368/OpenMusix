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

    func update(_ next: EqualizerParameters) {
        lock.lock()
        parameters = next
        rebuild()
        lock.unlock()
    }

    func prepare(format: AudioStreamBasicDescription) {
        lock.lock()
        sampleRate = format.mSampleRate > 0 ? format.mSampleRate : 44100
        channelCount = Int(max(1, format.mChannelsPerFrame))
        let isFloat = (format.mFormatFlags & kAudioFormatFlagIsFloat) != 0
        let nonInterleaved = (format.mFormatFlags & kAudioFormatFlagIsNonInterleaved) != 0
        supported = isFloat && nonInterleaved && format.mBitsPerChannel == 32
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

    func process(_ buffers: UnsafeMutableAudioBufferListPointer, frames: Int) {
        guard lock.try() else { return }
        defer { lock.unlock() }
        guard active, supported, frames > 0 else { return }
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
                    .process(UnsafeMutableAudioBufferListPointer(bufferList), frames: Int(framesOut.pointee))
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
