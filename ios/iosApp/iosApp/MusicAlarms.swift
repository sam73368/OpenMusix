//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import AVFoundation
import ActivityKit
import AlarmKit
import AppIntents
import Foundation
import SwiftUI

enum MusicAlarms {
    static let triggeredKey = "openmusix.alarm.triggered"

    static var supported: Bool {
        if #available(iOS 26.0, *) {
            return true
        }
        return false
    }

    static func consumeTriggered() -> String? {
        let defaults = UserDefaults.standard
        guard let id = defaults.string(forKey: triggeredKey) else { return nil }
        defaults.removeObject(forKey: triggeredKey)
        return id
    }

    static func soundsDirectory() -> URL? {
        guard let library = FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask).first else { return nil }
        let folder = library.appendingPathComponent("Sounds", isDirectory: true)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        return folder
    }

    static func soundName(_ id: String) -> String {
        "openmusix-alarm-\(id).caf"
    }

    static func makeClip(from source: URL, id: String) -> String? {
        guard let folder = soundsDirectory() else { return nil }
        let target = folder.appendingPathComponent(soundName(id))
        try? FileManager.default.removeItem(at: target)
        do {
            let input = try AVAudioFile(forReading: source)
            let format = input.processingFormat
            let maxFrames = AVAudioFrameCount(min(Double(input.length), format.sampleRate * 29))
            guard maxFrames > 0, let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: maxFrames) else { return nil }
            try input.read(into: buffer, frameCount: maxFrames)
            let settings: [String: Any] = [
                AVFormatIDKey: kAudioFormatLinearPCM,
                AVSampleRateKey: format.sampleRate,
                AVNumberOfChannelsKey: format.channelCount,
                AVLinearPCMBitDepthKey: 16,
                AVLinearPCMIsFloatKey: false,
                AVLinearPCMIsBigEndianKey: false,
            ]
            let output = try AVAudioFile(forWriting: target, settings: settings, commonFormat: format.commonFormat, interleaved: format.isInterleaved)
            try output.write(from: buffer)
            return soundName(id)
        } catch {
            try? FileManager.default.removeItem(at: target)
            return nil
        }
    }

    static func schedule(id: String, hour: Int, minute: Int, weekdays: [Int], title: String, songId: String?, completion: @escaping (String?) -> Void) {
        guard #available(iOS 26.0, *) else {
            completion("Les réveils demandent iOS 26 ou plus récent.")
            return
        }
        Task {
            let error = await AlarmScheduler.schedule(id: id, hour: hour, minute: minute, weekdays: weekdays, title: title, songId: songId)
            await MainActor.run { completion(error) }
        }
    }

    static func cancel(id: String) {
        if #available(iOS 26.0, *) {
            AlarmScheduler.cancel(id: id)
        }
        if let folder = soundsDirectory() {
            try? FileManager.default.removeItem(at: folder.appendingPathComponent(soundName(id)))
        }
    }
}

@available(iOS 26.0, *)
struct OpenMusixAlarmData: AlarmMetadata {}

@available(iOS 26.0, *)
struct OpenAlarmIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Écouter"
    static var description = IntentDescription("Ouvre OpenMusix et lance la musique du réveil.")
    static var openAppWhenRun = true

    @Parameter(title: "alarmID")
    var alarmID: String

    init(alarmID: String) {
        self.alarmID = alarmID
    }

    init() {
        alarmID = ""
    }

    func perform() async throws -> some IntentResult {
        UserDefaults.standard.set(alarmID, forKey: MusicAlarms.triggeredKey)
        return .result()
    }
}

@available(iOS 26.0, *)
enum AlarmScheduler {
    static func schedule(id: String, hour: Int, minute: Int, weekdays: [Int], title: String, songId: String?) async -> String? {
        guard let uuid = UUID(uuidString: id) else { return "Identifiant de réveil invalide." }
        let manager = AlarmManager.shared
        do {
            let state = try await manager.requestAuthorization()
            guard state == .authorized else {
                return "OpenMusix n'a pas le droit de créer des réveils. Active-le dans Réglages › OpenMusix."
            }
        } catch {
            return error.localizedDescription
        }
        try? manager.cancel(id: uuid)
        var sound: AlertConfiguration.AlertSound = .default
        if let songId, let local = Downloads.localURL(for: songId), let name = MusicAlarms.makeClip(from: local, id: id) {
            sound = .named(name)
        }
        let days: [Locale.Weekday] = weekdays.compactMap { day in
            switch day {
            case 1: return .monday
            case 2: return .tuesday
            case 3: return .wednesday
            case 4: return .thursday
            case 5: return .friday
            case 6: return .saturday
            case 7: return .sunday
            default: return nil
            }
        }
        let time = Alarm.Schedule.Relative.Time(hour: hour, minute: minute)
        let schedule = Alarm.Schedule.relative(.init(time: time, repeats: days.isEmpty ? .never : .weekly(days)))
        let alert = AlarmPresentation.Alert(
            title: LocalizedStringResource(stringLiteral: title),
            stopButton: AlarmButton(text: "Arrêter", textColor: .white, systemImageName: "stop.circle"),
            secondaryButton: AlarmButton(text: "Écouter", textColor: .white, systemImageName: "music.note"),
            secondaryButtonBehavior: .custom
        )
        let attributes = AlarmAttributes<OpenMusixAlarmData>(
            presentation: AlarmPresentation(alert: alert),
            metadata: OpenMusixAlarmData(),
            tintColor: Color(red: 0.31, green: 0.89, blue: 1.0)
        )
        let configuration = AlarmManager.AlarmConfiguration<OpenMusixAlarmData>.alarm(
            schedule: schedule,
            attributes: attributes,
            secondaryIntent: OpenAlarmIntent(alarmID: id),
            sound: sound
        )
        do {
            _ = try await manager.schedule(id: uuid, configuration: configuration)
            return nil
        } catch {
            return error.localizedDescription
        }
    }

    static func cancel(id: String) {
        guard let uuid = UUID(uuidString: id) else { return }
        try? AlarmManager.shared.cancel(id: uuid)
    }
}
