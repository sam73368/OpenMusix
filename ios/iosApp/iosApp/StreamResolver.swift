//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import Foundation
import YouTubeKit

/// Turns a YouTube video id into a URL AVPlayer can stream.
///
/// Uses YouTubeKit (MIT, github.com/alexeichhorn/YouTubeKit): local extraction first (signature
/// deciphering through JavaScriptCore), then its remote fallback. Audio-only m4a is preferred,
/// like the Android app's audio-only playback.
enum StreamResolver {
    struct NoPlayableStream: LocalizedError {
        var errorDescription: String? { "Aucun flux audio lisible pour cette chanson" }
    }

    static func audioURL(videoId: String) async throws -> URL {
        if let episode = Downloads.podcastURL(for: videoId) {
            return episode.host == OhdioAudio.host ? try await OhdioAudio.address(of: episode) : episode
        }
        let streams = try await YouTubeKit.YouTube(videoID: videoId, methods: [.local, .remote]).streams

        let m4aAudio: YouTubeKit.Stream? = streams
            .filterAudioOnly()
            .filter { $0.fileExtension == .m4a }
            .highestAudioBitrateStream()
        if let stream = m4aAudio {
            return stream.url
        }

        let playableAudio: YouTubeKit.Stream? = streams
            .filterAudioOnly()
            .filter { $0.isNativelyPlayable }
            .highestAudioBitrateStream()
        if let stream = playableAudio {
            return stream.url
        }

        let muxed: YouTubeKit.Stream? = streams
            .filterVideoAndAudio()
            .filter { $0.isNativelyPlayable }
            .highestResolutionStream()
        if let stream = muxed {
            return stream.url
        }

        throw NoPlayableStream()
    }
}

/// An episode of OHdio is known by its page: the site says where the audio is, and changes it.
/// Same reading as Ohdio.kt, for the downloads.
enum OhdioAudio {
    static let host = "ici.radio-canada.ca"

    private struct Answer: Decodable {
        let url: String?
        let errorCode: Int
    }

    static func address(of episode: URL) async throws -> URL {
        let items = URLComponents(url: episode, resolvingAgainstBaseURL: false)?.queryItems ?? []
        var number = items.first { $0.name == "idMedia" }?.value ?? ""
        if number.isEmpty {
            guard let page = URL(string: String(episode.absoluteString.prefix { $0 != "?" })) else { throw StreamResolver.NoPlayableStream() }
            let (data, _) = try await URLSession.shared.data(from: page)
            number = mediaNumber(in: String(decoding: data, as: UTF8.self)) ?? ""
        }
        let request = "https://services.radio-canada.ca/media/validation/v2/?appCode=medianet&connectionType=hd&deviceType=ipad&output=json&tech=progressive&idMedia="
        guard !number.isEmpty, let question = URL(string: request + number) else { throw StreamResolver.NoPlayableStream() }
        let (data, _) = try await URLSession.shared.data(from: question)
        let answer = try JSONDecoder().decode(Answer.self, from: data)
        guard answer.errorCode == 0, let address = answer.url.flatMap(URL.init(string:)), address.scheme == "https" else {
            throw StreamResolver.NoPlayableStream()
        }
        return address
    }

    private static func mediaNumber(in page: String) -> String? {
        guard let found = page.range(of: "\"mediaId\":\"[0-9]+\"", options: .regularExpression) else { return nil }
        return page[found].filter(\.isNumber)
    }
}
