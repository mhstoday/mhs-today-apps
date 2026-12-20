import Foundation
import MhsCore
#if canImport(Security)
import Security
#endif

/// Where every target (iPhone app, widgets, Live Activity, watch app, watch complications) finds the saved copy.
/// The calendar, your classes and the options live in the app group's folder; the session itself stays in this
/// device's Keychain (the widgets don't need it; the watch gets its own copy from the phone, see WatchLink).
enum MhsEnv {
    static let groupID = "group.app.mhstoday"
    static var defaults: UserDefaults { UserDefaults(suiteName: groupID) ?? .standard }
    static var folder: URL {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: groupID)
            ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
    }
    static let repo = Repo(folder: folder, defaults: defaults, tokens: KeychainTokenStore())
}

struct KeychainTokenStore: TokenStore {
    private let service = "app.mhstoday.session"
    private let account = "mhs_sid"

    private var query: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: account]
    }

    func read() -> String? {
        var q = query
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let d = out as? Data else { return nil }
        return String(data: d, encoding: .utf8)
    }

    func write(_ token: String?) {
        SecItemDelete(query as CFDictionary)
        guard let token else { return }
        var q = query
        q[kSecValueData as String] = Data(token.utf8)
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
        SecItemAdd(q as CFDictionary, nil)
    }
}
