//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import AVFoundation
import AVKit
import Foundation
import MediaPlayer
import Shared
import UIKit

/// iOS implementation of the shared `AudioEngine`: AVPlayer playback, background audio,
/// lock screen / Control Center metadata and remote commands. Queue logic lives in Kotlin
/// (`PlayerController`); this class only plays what it is told and reports events back.
final class AudioEngineImpl: NSObject, AudioEngine {
    private var player = AVPlayer()
    private var outgoing = AVPlayer()
    private var pendingFade: Double = 0
    private var fadeTimer: Timer?
    private var preloadTask: Task<Void, Never>?
    private var preloaded: (id: String, url: URL, date: Date)?
    private var listener: AudioEngineListener?
    private var timeObserver: Any?
    private var endObserver: NSObjectProtocol?
    private var itemStatusObservation: NSKeyValueObservation?
    private var timeControlObservation: NSKeyValueObservation?
    private var loadTask: Task<Void, Never>?
    private var loadGeneration = 0
    private var isResolving = false
    private var pendingSeekMs: Int64?
    private var currentTrack: PlayerTrack?
    private var nowPlaying: [String: Any] = [:]
    private var artworkTask: URLSessionDataTask?
    private var masterVolume: Float = 1
    private var playbackRate: Float = 1.0
    private var equalizer = EqualizerProcessor()
    private var outgoingEqualizer = EqualizerProcessor()
    private var equalizerParameters = EqualizerParameters()
    private var equalizerTask: Task<Void, Never>?
    private var outgoingTapTask: Task<Void, Never>?
    private var armed: ArmedMix?
    private var armedStatus: NSKeyValueObservation?
    private var mixBoundary: (player: AVPlayer, token: Any)?
    private var mixRate: Float = 1

    private struct ArmedMix {
        let trackId: String
        let plan: AutoMixPlan
        let item: AVPlayerItem
    }

    override init() {
        super.init()
        configureAudioSession()
        configureRemoteCommands()
        player.automaticallyWaitsToMinimizeStalling = true
        outgoing.automaticallyWaitsToMinimizeStalling = true
        observePlayer()
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleInterruption(_:)),
            name: AVAudioSession.interruptionNotification,
            object: AVAudioSession.sharedInstance()
        )
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleRouteChange(_:)),
            name: AVAudioSession.routeChangeNotification,
            object: AVAudioSession.sharedInstance()
        )
        DispatchQueue.main.async {
            UIApplication.shared.beginReceivingRemoteControlEvents()
        }
    }

    private func observePlayer() {
        timeObserver = player.addPeriodicTimeObserver(
            forInterval: CMTime(seconds: 0.5, preferredTimescale: 600),
            queue: .main
        ) { [weak self] _ in
            self?.reportProgress()
        }
        timeControlObservation = player.observe(\.timeControlStatus, options: [.new]) { [weak self] _, _ in
            DispatchQueue.main.async { self?.reportState() }
        }
    }

    // MARK: - Output

    @objc private func handleRouteChange(_ notification: Notification) {
        DispatchQueue.main.async { [weak self] in self?.reportOutput() }
    }

    private func reportOutput() {
        guard let output = AVAudioSession.sharedInstance().currentRoute.outputs.first else { return }
        let builtIn = output.portType == .builtInSpeaker || output.portType == .builtInReceiver
        listener?.onOutputChanged(name: builtIn ? UIDevice.current.model : output.portName)
    }

    func chooseOutput() {
        DispatchQueue.main.async {
            let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            guard let window = scenes.flatMap(\.windows).first(where: \.isKeyWindow) else { return }
            let picker = AVRoutePickerView(frame: CGRect(x: 0, y: window.bounds.maxY - 1, width: 1, height: 1))
            picker.alpha = 0.02
            window.addSubview(picker)
            picker.subviews.compactMap { $0 as? UIButton }.first?.sendActions(for: .touchUpInside)
            DispatchQueue.main.asyncAfter(deadline: .now() + 1) { picker.removeFromSuperview() }
        }
    }

    // MARK: - Crossfade

    func fadeIntoNextLoad(seconds: Float) {
        pendingFade = Double(seconds)
    }

    func analyze(track: PlayerTrack, sink: AudioSampleSink) {
        let videoId = track.id
        Task.detached(priority: .utility) {
            do {
                let url = try await SongAudioFiles.fetch(videoId: videoId)
                try await SongAudioFiles.decode(url, sampleRate: 22050) { sink.onSamples(samples: $0) }
                sink.onFinished(error: nil)
            } catch {
                sink.onFinished(error: error.localizedDescription)
            }
        }
    }

    func armMix(track: PlayerTrack, plan: AutoMixPlan) -> Bool {
        if armed?.trackId == track.id { return true }
        disarmMix()
        guard fadeTimer == nil, let current = player.currentItem, let url = readyURL(for: track.id) else { return false }
        let item = AVPlayerItem(url: url)
        armed = ArmedMix(trackId: track.id, plan: plan, item: item)
        let cue = CMTime(seconds: Double(plan.incomingCueMs) / 1000, preferredTimescale: 600)
        armedStatus = item.observe(\.status, options: [.initial, .new]) { item, _ in
            guard item.status == .readyToPlay, cue.seconds > 0 else { return }
            item.seek(to: cue, toleranceBefore: .zero, toleranceAfter: .zero, completionHandler: nil)
        }
        outgoing.pause()
        outgoing.volume = 0
        outgoing.replaceCurrentItem(with: item)
        outgoingTapTask = tap(item, processor: outgoingEqualizer)
        outgoingEqualizer.karaoke.begin(track)
        if current.audioMix == nil {
            equalizerTask?.cancel()
            equalizerTask = tap(current, processor: equalizer)
        }
        let start = CMTime(seconds: Double(plan.transitionStartMs) / 1000, preferredTimescale: 600)
        let token = player.addBoundaryTimeObserver(forTimes: [NSValue(time: start)], queue: .main) { [weak self] in
            self?.listener?.onMixPoint()
        }
        mixBoundary = (player, token)
        return true
    }

    func disarmMix() {
        guard takeArmedMix() != nil else { return }
        outgoingTapTask?.cancel()
        outgoingEqualizer.karaoke.begin(nil)
        outgoing.replaceCurrentItem(with: nil)
        outgoing.volume = masterVolume
    }

    private func takeArmedMix() -> ArmedMix? {
        if let mixBoundary {
            mixBoundary.player.removeTimeObserver(mixBoundary.token)
        }
        mixBoundary = nil
        armedStatus = nil
        let mix = armed
        armed = nil
        return mix
    }

    private func readyURL(for videoId: String) -> URL? {
        SongAudioFiles.localURL(for: videoId) ?? preloadedURL(for: videoId)
    }

    func preload(track: PlayerTrack) {
        let videoId = track.id
        guard track.streamUrl == nil, readyURL(for: videoId) == nil else { return }
        preloadTask?.cancel()
        preloadTask = Task { [weak self] in
            guard let url = try? await StreamResolver.audioURL(videoId: videoId), !Task.isCancelled else { return }
            await MainActor.run { self?.preloaded = (videoId, url, Date()) }
        }
    }

    private func preloadedURL(for videoId: String) -> URL? {
        guard let preloaded, preloaded.id == videoId, Date().timeIntervalSince(preloaded.date) < 1800 else { return nil }
        return preloaded.url
    }

    private func startFade(seconds: Double, plan: AutoMixPlan? = nil) {
        if let timeObserver {
            player.removeTimeObserver(timeObserver)
        }
        timeControlObservation = nil
        itemStatusObservation = nil
        if let endObserver {
            NotificationCenter.default.removeObserver(endObserver)
        }
        endObserver = nil
        swap(&player, &outgoing)
        swap(&equalizer, &outgoingEqualizer)
        player.volume = 0
        observePlayer()
        let started = Date()
        fadeTimer = Timer.scheduledTimer(withTimeInterval: 0.05, repeats: true) { [weak self] _ in
            guard let self else { return }
            let progress = min(1, Date().timeIntervalSince(started) / seconds)
            self.outgoing.volume = Float(cos(progress * .pi / 2)) * self.masterVolume
            self.player.volume = Float(sin(progress * .pi / 2)) * self.masterVolume
            if let plan {
                let cutoffs = AutoMixRide.shared.cutoffs(plan: plan, progress: progress)
                self.outgoingEqualizer.setCutoffs(lowPass: cutoffs.outgoingLowPassHz, highPass: cutoffs.outgoingHighPassHz)
                self.equalizer.setCutoffs(lowPass: cutoffs.incomingLowPassHz, highPass: cutoffs.incomingHighPassHz)
            }
            if progress >= 1 { self.endFade() }
        }
    }

    private func endFade() {
        guard fadeTimer != nil else { return }
        fadeTimer?.invalidate()
        fadeTimer = nil
        outgoing.pause()
        outgoing.replaceCurrentItem(with: nil)
        outgoingEqualizer.karaoke.begin(nil)
        outgoing.volume = masterVolume
        player.volume = masterVolume
        equalizer.openCutoffs()
        outgoingEqualizer.openCutoffs()
        if mixRate != 1 {
            mixRate = 1
            if player.timeControlStatus != .paused { player.rate = playbackRate }
        }
    }

    // MARK: - AudioEngine

    func setListener(listener: AudioEngineListener) {
        self.listener = listener
        reportOutput()
    }

    func load(track: PlayerTrack, autoplay: Bool) {
        loadGeneration += 1
        let generation = loadGeneration
        loadTask?.cancel()
        currentTrack = track
        pendingSeekMs = nil
        isResolving = true
        let fade = pendingFade
        pendingFade = 0
        endFade()
        if fade >= 0.5, player.timeControlStatus == .playing, armed?.trackId == track.id, let mix = takeArmedMix() {
            updateNowPlayingMetadata(track)
            let cutoffs = AutoMixRide.shared.cutoffs(plan: mix.plan, progress: 0)
            outgoingEqualizer.setCutoffs(lowPass: cutoffs.incomingLowPassHz, highPass: cutoffs.incomingHighPassHz)
            startFade(seconds: fade, plan: mix.plan)
            swap(&equalizerTask, &outgoingTapTask)
            mixRate = Float(mix.plan.incomingPlaybackRate)
            begin(item: mix.item, autoplay: autoplay)
            return
        }
        disarmMix()
        if fade > 0.5, player.timeControlStatus == .playing {
            startFade(seconds: fade)
        } else {
            player.pause()
            player.replaceCurrentItem(with: nil)
        }
        equalizer.karaoke.begin(track)
        listener?.onPlaybackStateChanged(isPlaying: false, isBuffering: true)
        updateNowPlayingMetadata(track)

        let videoId = track.id
        if let direct = track.streamUrl, let directURL = URL(string: direct) {
            start(url: directURL, autoplay: autoplay)
            return
        }
        if let localURL = SongAudioFiles.localURL(for: videoId) {
            start(url: localURL, autoplay: autoplay)
            return
        }
        if let ready = preloadedURL(for: videoId) {
            preloaded = nil
            start(url: ready, autoplay: autoplay)
            return
        }
        loadTask = Task { [weak self] in
            do {
                let url = try await StreamResolver.audioURL(videoId: videoId)
                await MainActor.run {
                    guard let self, generation == self.loadGeneration else { return }
                    self.start(url: url, autoplay: autoplay)
                }
            } catch {
                await MainActor.run {
                    guard let self, generation == self.loadGeneration else { return }
                    self.isResolving = false
                    self.listener?.onError(message: error.localizedDescription)
                }
            }
        }
    }

    func play() {
        try? AVAudioSession.sharedInstance().setActive(true)
        player.playImmediately(atRate: playbackRate * mixRate)
    }

    func pause() {
        endFade()
        player.pause()
    }

    func seekTo(positionMs: Int64) {
        guard let item = player.currentItem, item.status == .readyToPlay else {
            pendingSeekMs = positionMs
            return
        }
        pendingSeekMs = nil
        let time = CMTime(seconds: Double(positionMs) / 1000.0, preferredTimescale: 600)
        player.seek(to: time) { [weak self] _ in
            DispatchQueue.main.async { self?.updateNowPlayingPlayback() }
        }
    }

    func stop() {
        loadTask?.cancel()
        pendingFade = 0
        disarmMix()
        endFade()
        player.pause()
        player.replaceCurrentItem(with: nil)
        equalizer.karaoke.begin(nil)
        currentTrack = nil
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }

    func setVolume(volume: Float) {
        masterVolume = volume
        guard fadeTimer == nil else { return }
        player.volume = volume
        if armed == nil { outgoing.volume = volume }
    }

    func setPlaybackRate(rate: Float) {
        playbackRate = rate
        if player.timeControlStatus != .paused {
            player.rate = rate * mixRate
        }
        updateNowPlayingPlayback()
    }

    func setQueueNavigation(hasNext: Bool, hasPrevious: Bool) {
        let center = MPRemoteCommandCenter.shared()
        center.nextTrackCommand.isEnabled = hasNext
        // "Previous" also restarts the current track, so keep it available.
        center.previousTrackCommand.isEnabled = true
    }

    // MARK: - Playback

    private func start(url: URL, autoplay: Bool) {
        let item = AVPlayerItem(url: url)
        player.replaceCurrentItem(with: item)
        attachEqualizer(to: item)
        begin(item: item, autoplay: autoplay)
    }

    private func begin(item: AVPlayerItem, autoplay: Bool) {
        isResolving = false
        if let endObserver {
            NotificationCenter.default.removeObserver(endObserver)
        }
        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] _ in
            self?.listener?.onTrackEnded()
        }
        itemStatusObservation = item.observe(\.status, options: [.initial, .new]) { [weak self] item, _ in
            if item.status == .readyToPlay {
                DispatchQueue.main.async {
                    guard let self, self.player.currentItem === item, let pending = self.pendingSeekMs else { return }
                    self.seekTo(positionMs: pending)
                }
                return
            }
            guard item.status == .failed else { return }
            let message = item.error?.localizedDescription ?? "Erreur de lecture"
            DispatchQueue.main.async { self?.listener?.onError(message: message) }
        }
        if autoplay {
            play()
        }
        reportState()
    }

    func setEqualizer(enabled: Bool, gainsDb: KotlinFloatArray, preampDb: Float, bassBoostDb: Float, balance: Float) {
        var gains: [Float] = []
        for index in 0..<Int(gainsDb.size) {
            gains.append(gainsDb.get(index: Int32(index)))
        }
        let next = EqualizerParameters(enabled: enabled, gainsDb: gains, preampDb: preampDb, bassBoostDb: bassBoostDb, balance: balance)
        guard next != equalizerParameters else { return }
        equalizerParameters = next
        equalizer.update(next)
        outgoingEqualizer.update(next)
        if enabled, let item = player.currentItem, item.audioMix == nil {
            attachEqualizer(to: item)
        }
    }

    func setKaraoke(enabled: Bool, vocalGain: Float, quality: String, semitones: Int32) {
        VoiceRemover.shared.configure(.init(enabled: enabled, vocalGain: vocalGain, quality: quality, semitones: Int(semitones)))
        equalizer.karaoke.refresh()
        outgoingEqualizer.karaoke.refresh()
        if enabled, let item = player.currentItem, item.audioMix == nil {
            attachEqualizer(to: item)
        }
    }

    func downloadKaraokeModels() { VoiceRemover.shared.download() }

    func deleteKaraokeModels() { VoiceRemover.shared.deleteModels() }

    private func attachEqualizer(to item: AVPlayerItem) {
        equalizerTask?.cancel()
        guard equalizerParameters.enabled || VoiceRemover.shared.config.enabled else { return }
        equalizerTask = tap(item, processor: equalizer)
    }

    private func tap(_ item: AVPlayerItem, processor: EqualizerProcessor) -> Task<Void, Never> {
        Task { [weak item] in
            guard let asset = item?.asset else { return }
            let tracks = (try? await asset.loadTracks(withMediaType: .audio)) ?? []
            guard !Task.isCancelled, let track = tracks.first else { return }
            await MainActor.run {
                guard let item, item.audioMix == nil else { return }
                item.audioMix = EqualizerTap.makeAudioMix(track: track, processor: processor)
            }
        }
    }

    private func reportState() {
        let status = player.timeControlStatus
        let playing = status == .playing
        let buffering = isResolving || status == .waitingToPlayAtSpecifiedRate
        listener?.onPlaybackStateChanged(isPlaying: playing, isBuffering: buffering)
        updateNowPlayingPlayback()
    }

    private func reportProgress() {
        let position = player.currentTime().seconds
        let duration = player.currentItem?.duration.seconds ?? 0
        let positionMs = position.isFinite ? Int64(position * 1000) : 0
        let durationMs = duration.isFinite ? Int64(duration * 1000) : 0
        listener?.onProgress(positionMs: positionMs, durationMs: durationMs)
    }

    @objc private func handleInterruption(_ notification: Notification) {
        guard
            let info = notification.userInfo,
            let rawType = info[AVAudioSessionInterruptionTypeKey] as? UInt,
            let type = AVAudioSession.InterruptionType(rawValue: rawType)
        else { return }
        switch type {
        case .began:
            pause()
        case .ended:
            if let rawOptions = info[AVAudioSessionInterruptionOptionKey] as? UInt,
               AVAudioSession.InterruptionOptions(rawValue: rawOptions).contains(.shouldResume) {
                play()
            }
        @unknown default:
            break
        }
    }

    // MARK: - Audio session & remote commands

    private func configureAudioSession() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .default, policy: .longFormAudio, options: [])
        try? session.setActive(true)
    }

    private func configureRemoteCommands() {
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.addTarget { [weak self] _ in
            self?.play()
            return .success
        }
        center.pauseCommand.addTarget { [weak self] _ in
            self?.pause()
            return .success
        }
        center.togglePlayPauseCommand.addTarget { [weak self] _ in
            guard let self else { return .commandFailed }
            if self.player.timeControlStatus == .playing { self.pause() } else { self.play() }
            return .success
        }
        center.nextTrackCommand.addTarget { [weak self] _ in
            self?.listener?.onRemoteNext()
            return .success
        }
        center.previousTrackCommand.addTarget { [weak self] _ in
            self?.listener?.onRemotePrevious()
            return .success
        }
        center.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let event = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            self?.seekTo(positionMs: Int64(event.positionTime * 1000))
            return .success
        }
    }

    // MARK: - Now playing

    private func updateNowPlayingMetadata(_ track: PlayerTrack) {
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: track.title,
            MPMediaItemPropertyArtist: track.artist,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: 0.0,
            MPNowPlayingInfoPropertyPlaybackRate: 0.0,
        ]
        if let album = track.album {
            info[MPMediaItemPropertyAlbumTitle] = album
        }
        if track.durationMs > 0 {
            info[MPMediaItemPropertyPlaybackDuration] = Double(track.durationMs) / 1000.0
        }
        nowPlaying = info
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        loadArtwork(for: track)
    }

    private func updateNowPlayingPlayback() {
        guard currentTrack != nil else { return }
        let position = player.currentTime().seconds
        if position.isFinite {
            nowPlaying[MPNowPlayingInfoPropertyElapsedPlaybackTime] = position
        }
        if let duration = player.currentItem?.duration.seconds, duration.isFinite, duration > 0 {
            nowPlaying[MPMediaItemPropertyPlaybackDuration] = duration
        }
        nowPlaying[MPNowPlayingInfoPropertyPlaybackRate] = player.timeControlStatus == .playing ? Double(playbackRate) : 0.0
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nowPlaying
    }

    private func loadArtwork(for track: PlayerTrack) {
        artworkTask?.cancel()
        guard let urlString = track.artworkUrl, let url = URL(string: urlString) else { return }
        let trackId = track.id
        artworkTask = URLSession.shared.dataTask(with: url) { [weak self] data, _, _ in
            guard let data, let image = UIImage(data: data) else { return }
            DispatchQueue.main.async {
                guard let self, self.currentTrack?.id == trackId else { return }
                let artwork = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
                self.nowPlaying[MPMediaItemPropertyArtwork] = artwork
                MPNowPlayingInfoCenter.default().nowPlayingInfo = self.nowPlaying
            }
        }
        artworkTask?.resume()
    }
}
