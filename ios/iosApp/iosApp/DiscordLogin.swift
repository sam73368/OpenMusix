//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//


import AuthenticationServices
import Foundation
import UIKit

final class DiscordLogin: NSObject, ASWebAuthenticationPresentationContextProviding {
    private static var current: DiscordLogin?
    private var session: ASWebAuthenticationSession?

    static func start(authorizeUrl: String, callbackScheme: String, completion: @escaping (String?, String?) -> Void) {
        guard let url = URL(string: authorizeUrl) else {
            completion(nil, "Adresse Discord invalide.")
            return
        }
        let login = DiscordLogin()
        current = login
        let session = ASWebAuthenticationSession(url: url, callbackURLScheme: callbackScheme) { callbackURL, error in
            DispatchQueue.main.async {
                current = nil
                if let callbackURL {
                    completion(callbackURL.absoluteString, nil)
                } else if let authError = error as? ASWebAuthenticationSessionError, authError.code == .canceledLogin {
                    completion(nil, nil)
                } else {
                    completion(nil, error?.localizedDescription ?? "Connexion Discord impossible.")
                }
            }
        }
        session.presentationContextProvider = login
        session.prefersEphemeralWebBrowserSession = false
        login.session = session
        if !session.start() {
            current = nil
            completion(nil, "Impossible d'ouvrir la page de connexion Discord.")
        }
    }

    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        return scenes.flatMap { $0.windows }.first { $0.isKeyWindow } ?? scenes.first?.windows.first ?? ASPresentationAnchor()
    }
}
