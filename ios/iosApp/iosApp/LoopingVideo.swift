//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//


import AVFoundation
import Shared
import UIKit

final class LoopingVideoFactory: NSObject, VideoViewFactory {
    func create(url: String) -> UIView {
        LoopingVideoView(url: url)
    }

    func setPlaying(view: UIView, playing: Bool) {
        (view as? LoopingVideoView)?.setPlaying(playing)
    }

    func release(view: UIView) {
        (view as? LoopingVideoView)?.stop()
    }
}

private final class LoopingVideoView: UIView {
    private let player = AVPlayer()
    private var wantsPlayback = true
    private var observers: [NSObjectProtocol] = []

    override static var layerClass: AnyClass { AVPlayerLayer.self }

    init(url: String) {
        super.init(frame: .zero)
        isUserInteractionEnabled = false
        backgroundColor = .black
        if let playerLayer = layer as? AVPlayerLayer {
            playerLayer.videoGravity = .resizeAspectFill
            playerLayer.player = player
        }
        player.isMuted = true
        player.allowsExternalPlayback = false
        player.preventsDisplaySleepDuringVideoPlayback = false
        guard let address = URL(string: url) else { return }
        let item = AVPlayerItem(url: address)
        item.preferredMaximumResolution = CGSize(width: 1080, height: 1920)
        player.replaceCurrentItem(with: item)
        let center = NotificationCenter.default
        observers = [
            center.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { [weak self] _ in
                self?.restart()
            },
            center.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main) { [weak self] _ in
                self?.player.pause()
            },
            center.addObserver(forName: UIApplication.willEnterForegroundNotification, object: nil, queue: .main) { [weak self] _ in
                self?.resume()
            },
        ]
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("init(coder:) is unavailable")
    }

    deinit {
        observers.forEach(NotificationCenter.default.removeObserver)
    }

    func setPlaying(_ playing: Bool) {
        wantsPlayback = playing
        if playing { resume() } else { player.pause() }
    }

    func stop() {
        wantsPlayback = false
        player.pause()
        player.replaceCurrentItem(with: nil)
    }

    private func restart() {
        player.seek(to: .zero)
        resume()
    }

    private func resume() {
        if wantsPlayback { player.play() }
    }
}
