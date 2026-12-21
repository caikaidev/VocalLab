import Foundation
import Security

let officialGeminiOrigin = "https://generativelanguage.googleapis.com"
let defaultTextModel = "gemini-4-hydrogen"

/// Mirrors the Android TEXT service profile (base URL, API key, model, optional relay token).
struct AIServiceProfile: Codable, Equatable {
    var baseUrl = ""
    var apiKey = ""
    var model = ""
    var relayToken = ""

    var effectiveBaseUrl: String {
        let trimmed = baseUrl.trimmingCharacters(in: .whitespaces)
        let base = trimmed.hasSuffix("/") ? String(trimmed.dropLast()) : trimmed
        return base.isEmpty ? officialGeminiOrigin : base
    }
    var effectiveModel: String {
        let trimmed = model.trimmingCharacters(in: .whitespaces)
        return trimmed.isEmpty ? defaultTextModel : trimmed
    }
    var hasCustomBaseUrl: Bool { effectiveBaseUrl.caseInsensitiveCompare(officialGeminiOrigin) != .orderedSame }
    var hasApiKey: Bool { !apiKey.trimmingCharacters(in: .whitespaces).isEmpty }
    var hasRelayToken: Bool { !relayToken.trimmingCharacters(in: .whitespaces).isEmpty }
    /// A relay that injects the upstream key itself only needs its address and token.
    var isReady: Bool { hasApiKey || (hasCustomBaseUrl && hasRelayToken) }

    struct Invalid: Error, Equatable { let message: String }

    /// Returns a trimmed copy or the first validation problem, using the Android rules.
    func validated() throws -> AIServiceProfile {
        var copy = self
        copy.apiKey = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        copy.relayToken = relayToken.trimmingCharacters(in: .whitespacesAndNewlines)
        copy.model = model.trimmingCharacters(in: .whitespacesAndNewlines)
        let rawBase = baseUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        if !rawBase.isEmpty {
            guard rawBase.lowercased().hasPrefix("https://"),
                  let parts = URLComponents(string: rawBase), parts.scheme?.lowercased() == "https",
                  let host = parts.host, !host.isEmpty else {
                throw Invalid(message: "服务地址必须是以 https:// 开头的合法 URL")
            }
            guard parts.query == nil, parts.fragment == nil else {
                throw Invalid(message: "服务地址不能包含查询参数（?）或锚点（#）")
            }
            var base = rawBase
            while base.hasSuffix("/") { base.removeLast() }
            copy.baseUrl = base
        } else {
            copy.baseUrl = ""
        }
        let printable: (String) -> Bool = { $0.unicodeScalars.allSatisfy { (0x21...0x7E).contains($0.value) } }
        guard printable(copy.apiKey), printable(copy.relayToken) else {
            throw Invalid(message: "密钥或中转令牌含空格、换行或不支持的字符，请检查后重试。")
        }
        guard copy.model.isEmpty || copy.model.unicodeScalars.allSatisfy({
            CharacterSet.alphanumerics.contains($0) || "-._".unicodeScalars.contains($0)
        }) else { throw Invalid(message: "模型名称只能包含字母、数字、点、横线和下划线。") }
        return copy
    }
}

@MainActor
protocol AIProfileStore: AnyObject {
    func load() -> AIServiceProfile?
    func save(_ profile: AIServiceProfile) throws
    func clear()
}

/// Stores the profile only in this device's keychain; never bundled, synced or backed up to other devices.
final class KeychainProfileStore: AIProfileStore {
    struct Failure: Error { let status: OSStatus }
    let service: String
    init(service: String = "im.kaiye.vocalab.ai.text-profile") { self.service = service }

    private var query: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: service,
         kSecAttrAccount as String: "text"]
    }

    func load() -> AIServiceProfile? {
        var lookup = query
        lookup[kSecReturnData as String] = true
        lookup[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        guard SecItemCopyMatching(lookup as CFDictionary, &item) == errSecSuccess, let data = item as? Data else { return nil }
        return try? JSONDecoder().decode(AIServiceProfile.self, from: data)
    }

    func save(_ profile: AIServiceProfile) throws {
        SecItemDelete(query as CFDictionary)
        var add = query
        add[kSecValueData as String] = try JSONEncoder().encode(profile)
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        let status = SecItemAdd(add as CFDictionary, nil)
        guard status == errSecSuccess else { throw Failure(status: status) }
    }

    func clear() { SecItemDelete(query as CFDictionary) }
}

struct RetellContext: Equatable {
    let title: String
    let lines: [String]
    let prompt: String
}

struct RetellFeedback: Codable, Equatable {
    struct Coverage: Codable, Equatable {
        var score: Int
        var covered: [String]
        var missed: [String]
    }
    struct Correction: Codable, Equatable {
        var original: String
        var corrected: String
        var explanation: String
    }
    struct Rewrite: Codable, Equatable {
        var original: String
        var natural: String
    }
    var coverage: Coverage
    var corrections: [Correction]
    var rewrites: [Rewrite]
    var summary: String
}

enum FeedbackProblem: Error, Equatable {
    case speechDenied, speechUnavailable, noSpeech, offline, timeout, badResponse
    case transcription(String)
    case service(String)

    var message: String {
        switch self {
        case .speechDenied: return "未允许语音识别，无法转写。可在系统设置 → 隐私与安全性 → 语音识别中开启。"
        case .speechUnavailable: return "本机暂时无法识别英语语音。可在系统设置中添加英语（美国）听写，或联网后重试。"
        case .noSpeech: return "没有识别到英语内容。靠近麦克风再录一次，或直接重试。"
        case .offline: return "网络不可用，未能获取反馈。联网后点「重试」即可，已有转写不会重新识别。"
        case .timeout: return "模型响应超时，请稍后点「重试」。"
        case .badResponse: return "模型返回的内容无法解析。请重试，或在 AI 服务设置中换一个模型。"
        case .transcription(let detail): return "转写失败：\(detail)"
        case .service(let detail): return detail
        }
    }

    static func from(_ error: Error) -> FeedbackProblem {
        if let problem = error as? FeedbackProblem { return problem }
        if let url = error as? URLError {
            switch url.code {
            case .timedOut: return .timeout
            case .notConnectedToInternet, .networkConnectionLost, .dataNotAllowed, .internationalRoamingOff,
                 .cannotFindHost, .cannotConnectToHost, .dnsLookupFailed, .secureConnectionFailed:
                return .offline
            default: return .service("网络请求失败（\(url.code.rawValue)），请检查服务地址或网络后重试。")
            }
        }
        if error is DecodingError { return .badResponse }
        return .service("获取反馈失败，请稍后重试。")
    }
}

protocol Transcriber {
    func transcribe(_ recording: URL) async throws -> String
}

protocol FeedbackModel {
    func feedback(for context: RetellContext, transcript: String) async throws -> RetellFeedback
}

/// Calls the configured Gemini-compatible `generateContent` endpoint with only the transcript text.
struct GeminiFeedbackClient: FeedbackModel {
    let profile: AIServiceProfile
    var session: URLSession = GeminiFeedbackClient.session

    static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 30
        config.timeoutIntervalForResource = 45
        config.waitsForConnectivity = false
        return URLSession(configuration: config)
    }()

    static let schema: [String: Any] = {
        let text: [String: Any] = ["type": "STRING"]
        let texts: [String: Any] = ["type": "ARRAY", "items": text]
        func object(_ fields: [String: Any]) -> [String: Any] {
            ["type": "OBJECT", "properties": fields, "required": Array(fields.keys).sorted()]
        }
        return object([
            "coverage": object(["score": ["type": "INTEGER"], "covered": texts, "missed": texts]),
            "corrections": ["type": "ARRAY", "items": object(["original": text, "corrected": text, "explanation": text])],
            "rewrites": ["type": "ARRAY", "items": object(["original": text, "natural": text])],
            "summary": text
        ])
    }()

    static let instruction = """
    你是一位耐心的英语口语教练，学习者的母语是中文。学习者先读了一段英文短文，然后合上原文，用自己的话完成复述任务。\
    你会收到原文、任务和语音识别得到的复述转写。转写来自自动识别，不要因为大小写、标点或明显的识别错字扣分。\
    请只输出 JSON：
    - coverage.score：0 到 100 的整数，表示复述覆盖了原文和任务要点的程度；covered 和 missed 用简短中文列出已讲到和遗漏的要点。
    - corrections：最多 5 条最影响理解或最常见的语法、用词错误。original 摘自转写原句，corrected 是改正后的英文，explanation 用中文说明原因。没有错误时返回空数组。
    - rewrites：最多 3 条，把转写里的说法改成更自然、更地道的英文；original 摘自转写，natural 是建议说法。
    - summary：2 到 3 句中文总评，先肯定做得好的地方，再给一个最值得改进的下一步。
    """

    func request(for context: RetellContext, transcript: String) throws -> URLRequest {
        let model = profile.effectiveModel.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? defaultTextModel
        guard let url = URL(string: profile.effectiveBaseUrl + "/v1beta/models/" + model + ":generateContent") else {
            throw FeedbackProblem.service("请求地址无效，请检查 AI 服务设置中的服务地址和模型。")
        }
        let userText = """
        素材标题：\(context.title)
        原文：
        \(context.lines.joined(separator: "\n"))
        复述任务：\(context.prompt)
        学习者复述（语音转写）：
        \(transcript)
        """
        let body: [String: Any] = [
            "systemInstruction": ["parts": [["text": Self.instruction]]],
            "contents": [["role": "user", "parts": [["text": userText]]]],
            "generationConfig": ["responseMimeType": "application/json", "responseSchema": Self.schema, "temperature": 0.3]
        ]
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue(profile.apiKey.trimmingCharacters(in: .whitespaces), forHTTPHeaderField: "x-goog-api-key")
        if profile.hasRelayToken {
            request.setValue(profile.relayToken.trimmingCharacters(in: .whitespaces), forHTTPHeaderField: "x-relay-token")
        }
        request.httpBody = try JSONSerialization.data(withJSONObject: body)
        return request
    }

    func feedback(for context: RetellContext, transcript: String) async throws -> RetellFeedback {
        let (data, response) = try await session.data(for: request(for: context, transcript: transcript))
        guard let http = response as? HTTPURLResponse else { throw FeedbackProblem.badResponse }
        guard http.statusCode == 200 else { throw FeedbackProblem.service(Self.message(status: http.statusCode, relay: profile.hasCustomBaseUrl)) }
        return try Self.parse(data)
    }

    static func message(status: Int, relay: Bool) -> String {
        switch status {
        case 400: return "模型拒绝了请求 (400)，请在 AI 服务设置中检查模型名称。"
        case 401, 403: return relay ? "中转令牌或 API Key 无效 (\(status))，请在 AI 服务设置中检查。"
                                    : "API Key 无效或没有权限 (\(status))，请在 AI 服务设置中检查。"
        case 404: return "找不到该模型或接口 (404)，请检查服务地址和模型名称。"
        case 429: return "额度或请求频率受限 (429)，请稍后再试。"
        case 500...599: return "模型服务暂时不可用 (\(status))，请稍后重试。"
        default: return "获取反馈失败 (\(status))，请稍后重试。"
        }
    }

    static func parse(_ data: Data) throws -> RetellFeedback {
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let candidates = root["candidates"] as? [[String: Any]],
              let parts = (candidates.first?["content"] as? [String: Any])?["parts"] as? [[String: Any]] else {
            throw FeedbackProblem.badResponse
        }
        var text = parts.filter { $0["thought"] as? Bool != true }.compactMap { $0["text"] as? String }.joined()
            .trimmingCharacters(in: .whitespacesAndNewlines)
        if text.hasPrefix("```") {
            text = text.components(separatedBy: "\n").dropFirst().joined(separator: "\n")
            if text.hasSuffix("```") { text.removeLast(3) }
        }
        guard var result = try? JSONDecoder().decode(RetellFeedback.self, from: Data(text.utf8)),
              !result.summary.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            throw FeedbackProblem.badResponse
        }
        result.coverage.score = min(100, max(0, result.coverage.score))
        return result
    }
}

/// Feedback state machine. It never deletes or moves the recording, so every failure leaves the draft intact.
@MainActor
final class RetellCoach: ObservableObject {
    enum Phase: Equatable {
        case idle
        case needsSetup
        case transcribing
        case requesting(transcript: String)
        case ready(transcript: String, feedback: RetellFeedback)
        case failed(transcript: String?, problem: FeedbackProblem)
    }

    @Published private(set) var phase = Phase.idle
    let store: AIProfileStore
    private let transcriber: Transcriber
    private let makeModel: (AIServiceProfile) -> FeedbackModel
    private var ticket = UUID()
    private var work: Task<Void, Never>?
    private var heard: (recording: URL, text: String)?

    init(store: AIProfileStore, transcriber: Transcriber,
         makeModel: @escaping (AIServiceProfile) -> FeedbackModel = { GeminiFeedbackClient(profile: $0) }) {
        self.store = store
        self.transcriber = transcriber
        self.makeModel = makeModel
    }

    var busy: Bool {
        switch phase {
        case .transcribing, .requesting: return true
        default: return false
        }
    }

    func request(recording: URL, context: RetellContext) {
        guard !busy else { return }
        if heard?.recording != recording { heard = nil }
        guard let profile = store.load(), profile.isReady else {
            phase = .needsSetup
            return
        }
        let token = UUID()
        ticket = token
        let cached = heard?.text
        phase = cached.map { .requesting(transcript: $0) } ?? .transcribing
        work = Task {
            var transcript = cached
            do {
                if transcript == nil {
                    let text = try await transcriber.transcribe(recording).trimmingCharacters(in: .whitespacesAndNewlines)
                    guard token == ticket else { return }
                    guard !text.isEmpty else { throw FeedbackProblem.noSpeech }
                    heard = (recording, text)
                    transcript = text
                    phase = .requesting(transcript: text)
                }
                let result = try await makeModel(profile).feedback(for: context, transcript: transcript ?? "")
                guard token == ticket else { return }
                phase = .ready(transcript: transcript ?? "", feedback: result)
            } catch {
                guard token == ticket else { return }
                phase = .failed(transcript: transcript, problem: FeedbackProblem.from(error))
            }
        }
    }

    /// Drops any in-flight work; late replies for the old recording are ignored.
    func reset() {
        ticket = UUID()
        work?.cancel()
        work = nil
        heard = nil
        phase = .idle
    }

    func settingsChanged() {
        if phase == .needsSetup { phase = .idle }
    }

    #if DEBUG
    func waitForWork() async { await work?.value }
    #endif
}
