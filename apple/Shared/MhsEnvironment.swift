import Foundation
import MhsCore
#if canImport(Security)
import Security
#endif

/// Where every target (iPhone app, widgets, Live Activity, watch app, watch complications) finds the saved copy.
/// The calendar, your classes and the options live in the app group's folder; the session itself stays in this
/// device's Keychain (the widgets don't need it; the watch gets its own copy from the phone, see WatchLink).
enum MhsEnv {
    /// The app group the targets share. Normally "group.app.mhstoday"; an app re-signed for sideloading (iloader,
    /// AltStore, a free Apple ID) gets a group with another name, written in its provisioning profile, so that one
    /// is looked up. Without this the widgets of a sideloaded app never saw the app's saved copy.
    static let groupID: String = {
        let wanted = "group.app.mhstoday"
        if FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: wanted) != nil { return wanted }
        return profileGroups().first { FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: $0) != nil } ?? wanted
    }()

    /// The app groups in this bundle's embedded.mobileprovision (a signed blob with a property list inside).
    private static func profileGroups() -> [String] {
        guard let url = Bundle.main.url(forResource: "embedded", withExtension: "mobileprovision"),
              let data = try? Data(contentsOf: url),
              let from = data.range(of: Data("<?xml".utf8)), let to = data.range(of: Data("</plist>".utf8), in: from.lowerBound..<data.endIndex),
              let plist = (try? PropertyListSerialization.propertyList(from: data.subdata(in: from.lowerBound..<to.upperBound), format: nil)) as? [String: Any],
              let ent = plist["Entitlements"] as? [String: Any] else { return [] }
        return ent["com.apple.security.application-groups"] as? [String] ?? []
    }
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

/// Carries a system callback (a widget's completion handler) into a Task; it is only ever called once, from there.
struct Handoff<T>: @unchecked Sendable { let call: T }
