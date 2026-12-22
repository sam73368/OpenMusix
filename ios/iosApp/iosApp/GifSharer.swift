//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//


import Foundation
import ImageIO
import PhotosUI
import UIKit
import UniformTypeIdentifiers

struct UploadedGif {
    let url: String
    let width: Int
    let height: Int
}

enum GifShareError: LocalizedError {
    case unreadable
    case tooLarge
    case rejected

    var errorDescription: String? {
        switch self {
        case .unreadable: return "Ce GIF n'a pas pu être lu."
        case .tooLarge: return "Ce GIF dépasse 20 Mo."
        case .rejected: return "L'envoi du GIF a échoué."
        }
    }
}

final class GifSharer: NSObject, PHPickerViewControllerDelegate {
    typealias Completion = (Result<UploadedGif?, Error>) -> Void

    private static var active: GifSharer?
    private static let maxBytes = 20 * 1024 * 1024
    private static let endpoint = "https://catbox.moe/user/api.php"
    private static let temporaryEndpoint = "https://litterbox.catbox.moe/resources/internals/api.php"

    private let completion: Completion

    private init(completion: @escaping Completion) {
        self.completion = completion
    }

    static func present(completion: @escaping Completion) {
        guard let presenter = CoverImagePicker.topViewController() else {
            completion(.success(nil))
            return
        }
        var configuration = PHPickerConfiguration()
        configuration.filter = .images
        configuration.selectionLimit = 1
        configuration.preferredAssetRepresentationMode = .current
        let picker = PHPickerViewController(configuration: configuration)
        let handler = GifSharer(completion: completion)
        active = handler
        picker.delegate = handler
        presenter.present(picker, animated: true)
    }

    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        picker.dismiss(animated: true)
        guard let provider = results.first?.itemProvider else {
            finish(.success(nil))
            return
        }
        guard provider.hasItemConformingToTypeIdentifier(UTType.gif.identifier) else {
            finish(.failure(GifShareError.unreadable))
            return
        }
        provider.loadDataRepresentation(forTypeIdentifier: UTType.gif.identifier) { data, _ in
            guard let data else {
                self.finish(.failure(GifShareError.unreadable))
                return
            }
            guard data.count <= GifSharer.maxBytes else {
                self.finish(.failure(GifShareError.tooLarge))
                return
            }
            Task {
                let size = GifSharer.dimensions(of: data)
                var url = await GifSharer.upload(data, temporary: false)
                if url == nil { url = await GifSharer.upload(data, temporary: true) }
                if let url {
                    self.finish(.success(UploadedGif(url: url, width: size.width, height: size.height)))
                } else {
                    self.finish(.failure(GifShareError.rejected))
                }
            }
        }
    }

    private func finish(_ result: Result<UploadedGif?, Error>) {
        DispatchQueue.main.async {
            self.completion(result)
            GifSharer.active = nil
        }
    }

    private static func dimensions(of data: Data) -> (width: Int, height: Int) {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any]
        else { return (0, 0) }
        return (properties[kCGImagePropertyPixelWidth] as? Int ?? 0, properties[kCGImagePropertyPixelHeight] as? Int ?? 0)
    }

    private static func upload(_ data: Data, temporary: Bool) async -> String? {
        guard let target = URL(string: temporary ? temporaryEndpoint : endpoint) else { return nil }
        let boundary = "openmusix-\(UUID().uuidString)"
        var request = URLRequest(url: target, timeoutInterval: 120)
        request.httpMethod = "POST"
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        var fields = [("reqtype", "fileupload")]
        if temporary { fields.append(("time", "72h")) }
        var body = Data()
        for (name, value) in fields {
            body.append(Data("--\(boundary)\r\nContent-Disposition: form-data; name=\"\(name)\"\r\n\r\n\(value)\r\n".utf8))
        }
        body.append(Data("--\(boundary)\r\nContent-Disposition: form-data; name=\"fileToUpload\"; filename=\"shared.gif\"\r\nContent-Type: image/gif\r\n\r\n".utf8))
        body.append(data)
        body.append(Data("\r\n--\(boundary)--\r\n".utf8))
        guard let (answer, response) = try? await URLSession.shared.upload(for: request, from: body),
              (response as? HTTPURLResponse)?.statusCode == 200,
              let text = String(data: answer, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines),
              text.hasPrefix("https://"), !text.contains(where: \.isWhitespace)
        else { return nil }
        return text
    }
}
