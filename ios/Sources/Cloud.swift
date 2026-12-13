import FirebaseCore
import FirebaseAuth
import FirebaseFirestore
import GoogleSignIn
import UIKit

struct PracticeEvent: Identifiable, Codable, Equatable {
    let id: String
    let text: String
    let date: Date
}

@MainActor
protocol PracticeCloud {
    var uid: String? { get }
    var namespace: String { get }
    func signIn() async throws
    func signOut() throws
    func put(_ record: Attempt, owner: String) async throws
    func fetch(owner: String) async throws -> [PracticeEvent]
}

@MainActor
final class FirebasePractice: PracticeCloud {
    let namespace: String
    private let database: Firestore
    var uid: String? { Auth.auth().currentUser?.uid }

    init?() {
        guard let path = Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist"),
              let options = FirebaseOptions(contentsOfFile: path),
              let client = options.clientID, !client.isEmpty, options.bundleID == Bundle.main.bundleIdentifier,
              let types = Bundle.main.object(forInfoDictionaryKey: "CFBundleURLTypes") as? [[String: Any]],
              (types.first?["CFBundleURLSchemes"] as? [String])?.contains(client.components(separatedBy: ".").reversed().joined(separator: ".")) == true,
              let name = Bundle.main.object(forInfoDictionaryKey: "PracticeDatabase") as? String,
              !name.isEmpty, name != "(default)" else { return nil }
        if FirebaseApp.app() == nil { FirebaseApp.configure(options: options) }
        GIDSignIn.sharedInstance.configuration = GIDConfiguration(clientID: client)
        namespace = (options.projectID ?? client) + "/" + name
        database = Firestore.firestore(database: name)
        let settings = database.settings
        settings.cacheSettings = MemoryCacheSettings()
        database.settings = settings
    }

    func signIn() async throws {
        guard let controller = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive })?.keyWindow?.rootViewController
        else { throw SyncError.account }
        let user = try await GIDSignIn.sharedInstance.signIn(withPresenting: controller).user
        guard let token = user.idToken?.tokenString else { throw SyncError.account }
        let credential = GoogleAuthProvider.credential(withIDToken: token, accessToken: user.accessToken.tokenString)
        _ = try await Auth.auth().signIn(with: credential)
    }

    func signOut() throws {
        try Auth.auth().signOut()
        GIDSignIn.sharedInstance.signOut()
    }

    private func sessions(_ owner: String) throws -> CollectionReference {
        guard uid == owner else { throw SyncError.account }
        return database.collection("users").document(owner).collection("practice_sessions")
    }

    static func payload(_ record: Attempt, owner: String) -> [String: Any] {
        [
            "userId": owner, "mode": "ACCENT", "accent": "US", "title": "本地跟读",
            "targetText": record.english, "transcript": "", "overallScore": 0,
            "accuracyScore": 0, "fluencyScore": 0, "intonationScore": 0, "rhythmScore": 0,
            "summaryFeedback": "【本地跟读 · 未评分】", "weakWords": [String](),
            "createdAt": Timestamp(date: record.date)
        ]
    }

    func put(_ record: Attempt, owner: String) async throws {
        let ref = try sessions(owner).document(record.id.uuidString)
        let fields = Self.payload(record, owner: owner)
        _ = try await database.runTransaction { transaction, errorPointer -> Any? in
            do {
                let existing = try transaction.getDocument(ref)
                if existing.exists {
                    guard let data = existing.data(), data["userId"] as? String == owner,
                          data["mode"] as? String == "ACCENT",
                          data["summaryFeedback"] as? String == "【本地跟读 · 未评分】",
                          data["overallScore"] as? Int == 0, data["transcript"] as? String == "",
                          data["targetText"] as? String == record.english else { throw SyncError.conflict }
                } else {
                    transaction.setData(fields, forDocument: ref)
                }
                return true
            } catch {
                errorPointer?.pointee = error as NSError
                return nil
            }
        }
    }

    func fetch(owner: String) async throws -> [PracticeEvent] {
        let snapshot = try await sessions(owner).order(by: "createdAt", descending: true).limit(to: 100).getDocuments(source: .server)
        return snapshot.documents.compactMap { document in
            let data = document.data()
            guard data["userId"] as? String == owner, data["mode"] as? String == "ACCENT",
                  let text = data["targetText"] as? String, let time = data["createdAt"] as? Timestamp
            else { return nil }
            return PracticeEvent(id: document.documentID, text: text, date: time.dateValue())
        }
    }
}

enum SyncError: Error { case account, conflict }
