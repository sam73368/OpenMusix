//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//

import Foundation
import Security
import UIKit
import WebKit

final class YouTubeLoginController: UIViewController, WKNavigationDelegate {
    private static let loginURL = URL(string: "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&passive=true&continue=https%3A%2F%2Fmusic.youtube.com%2F")!
    private static let safariUserAgent =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"
    private static let loginCookieNames: Set<String> = ["SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID"]

    private var webView: WKWebView!
    private var completion: ((String?) -> Void)?
    private var finished = false

    static func present(completion: @escaping (String?) -> Void) {
        guard let presenter = topViewController() else {
            completion(nil)
            return
        }
        let controller = YouTubeLoginController()
        controller.completion = completion
        let navigation = UINavigationController(rootViewController: controller)
        navigation.modalPresentationStyle = .formSheet
        presenter.present(navigation, animated: true)
    }

    static func clearWebsiteData() {
        let store = WKWebsiteDataStore.default()
        store.fetchDataRecords(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes()) { records in
            let targets = records.filter { record in
                record.displayName.contains("youtube") || record.displayName.contains("google")
            }
            store.removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), for: targets) {}
        }
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        title = "Connexion YouTube Music"
        view.backgroundColor = .systemBackground
        navigationItem.leftBarButtonItem = UIBarButtonItem(barButtonSystemItem: .cancel, target: self, action: #selector(cancel))

        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = .default()
        webView = WKWebView(frame: view.bounds, configuration: configuration)
        webView.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        webView.customUserAgent = Self.safariUserAgent
        webView.navigationDelegate = self
        view.addSubview(webView)
        webView.load(URLRequest(url: Self.loginURL))
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        if !finished {
            finish(with: nil)
        }
    }

    @objc private func cancel() {
        finish(with: nil)
        dismiss(animated: true)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        guard let host = webView.url?.host, host.hasSuffix("music.youtube.com") else { return }
        readLoginCookie { [weak self] cookie in
            guard let self, let cookie else { return }
            self.finish(with: cookie)
            self.dismiss(animated: true)
        }
    }

    private func readLoginCookie(_ result: @escaping (String?) -> Void) {
        webView.configuration.websiteDataStore.httpCookieStore.getAllCookies { cookies in
            let youtubeCookies = cookies.filter { $0.domain.hasSuffix("youtube.com") }
            guard youtubeCookies.contains(where: { Self.loginCookieNames.contains($0.name) && !$0.value.isEmpty }) else {
                result(nil)
                return
            }
            var seen = Set<String>()
            let header = youtubeCookies
                .filter { seen.insert($0.name).inserted }
                .map { "\($0.name)=\($0.value)" }
                .joined(separator: "; ")
            result(header)
        }
    }

    private func finish(with cookie: String?) {
        guard !finished else { return }
        finished = true
        let completion = self.completion
        self.completion = nil
        completion?(cookie)
    }

    private static func topViewController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let window = scenes.flatMap(\.windows).first(where: \.isKeyWindow) ?? scenes.first?.windows.first
        var top = window?.rootViewController
        while let presented = top?.presentedViewController {
            top = presented
        }
        return top
    }
}

enum Keychain {
    private static let service = "openmusix"

    private static func query(_ key: String) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key,
        ]
    }

    static func read(_ key: String) -> String? {
        var request = query(key)
        request[kSecReturnData as String] = true
        request[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        guard SecItemCopyMatching(request as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data
        else { return nil }
        return String(data: data, encoding: .utf8)
    }

    static func write(_ key: String, _ value: String) {
        let data = Data(value.utf8)
        let attributes: [String: Any] = [
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlock,
        ]
        let status = SecItemUpdate(query(key) as CFDictionary, attributes as CFDictionary)
        if status == errSecItemNotFound {
            var insert = query(key)
            insert.merge(attributes) { _, new in new }
            SecItemAdd(insert as CFDictionary, nil)
        }
    }

    static func delete(_ key: String) {
        SecItemDelete(query(key) as CFDictionary)
    }
}
