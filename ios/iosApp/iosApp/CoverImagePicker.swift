//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import Foundation
import PhotosUI
import UIKit

final class CoverImagePicker: NSObject, PHPickerViewControllerDelegate {
    private static var active: CoverImagePicker?
    private let completion: (String?) -> Void

    private let convert: (UIImage) -> String?

    private init(convert: @escaping (UIImage) -> String?, completion: @escaping (String?) -> Void) {
        self.convert = convert
        self.completion = completion
    }

    static func presentAvatar(completion: @escaping (String?) -> Void) {
        present(convert: { avatar($0) }, completion: completion)
    }

    static func present(completion: @escaping (String?) -> Void) {
        present(convert: { save($0) }, completion: completion)
    }

    private static func present(convert: @escaping (UIImage) -> String?, completion: @escaping (String?) -> Void) {
        guard let presenter = topViewController() else {
            completion(nil)
            return
        }
        var configuration = PHPickerConfiguration()
        configuration.filter = .images
        configuration.selectionLimit = 1
        let picker = PHPickerViewController(configuration: configuration)
        let handler = CoverImagePicker(convert: convert, completion: completion)
        active = handler
        picker.delegate = handler
        presenter.present(picker, animated: true)
    }

    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        picker.dismiss(animated: true)
        guard let provider = results.first?.itemProvider, provider.canLoadObject(ofClass: UIImage.self) else {
            finish(nil)
            return
        }
        provider.loadObject(ofClass: UIImage.self) { [weak self] object, _ in
            guard let self else { return }
            let result = (object as? UIImage).flatMap { self.convert($0) }
            DispatchQueue.main.async { self.finish(result) }
        }
    }

    private func finish(_ url: String?) {
        completion(url)
        CoverImagePicker.active = nil
    }

    private static func avatar(_ image: UIImage) -> String? {
        let side: CGFloat = 192
        let scale = side / min(image.size.width, image.size.height)
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1
        let square = UIGraphicsImageRenderer(size: CGSize(width: side, height: side), format: format).image { _ in
            image.draw(in: CGRect(x: (side - size.width) / 2, y: (side - size.height) / 2, width: size.width, height: size.height))
        }
        return square.jpegData(compressionQuality: 0.7)?.base64EncodedString()
    }

    private static func save(_ image: UIImage) -> String? {
        let maxSide: CGFloat = 1400
        let scale = min(1, maxSide / max(image.size.width, image.size.height))
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1
        let resized = UIGraphicsImageRenderer(size: size, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: size))
        }
        guard let data = resized.jpegData(compressionQuality: 0.9) else { return nil }
        let fileManager = FileManager.default
        guard let base = fileManager.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else { return nil }
        let folder = base.appendingPathComponent("OpenMusixCovers", isDirectory: true)
        do {
            try fileManager.createDirectory(at: folder, withIntermediateDirectories: true)
            let file = folder.appendingPathComponent(UUID().uuidString + ".jpg")
            try data.write(to: file, options: .atomic)
            return file.absoluteString
        } catch {
            return nil
        }
    }

    static func topViewController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let window = scenes.flatMap(\.windows).first(where: \.isKeyWindow) ?? scenes.first?.windows.first
        var top = window?.rootViewController
        while let presented = top?.presentedViewController {
            top = presented
        }
        return top
    }
}
