#if DEBUG
import Foundation
import Security
import AVFoundation
import Speech

@MainActor
private final class MemoryStore: AIProfileStore {
    var profile: AIServiceProfile?
    func load() -> AIServiceProfile? { profile }
    func save(_ profile: AIServiceProfile) throws { self.profile = profile }
    func clear() { profile = nil }
}

private final class ScriptedEar: Transcriber {
    var calls = 0
    var next: [Result<String, Error>] = []
    func transcribe(_ recording: URL) async throws -> String {
        calls += 1
        precondition(FileManager.default.fileExists(atPath: recording.path))
        return try next.removeFirst().get()
    }
}

private final class ScriptedModel: FeedbackModel {
    var calls = 0
    var hold = false
    var held: CheckedContinuation<Void, Never>?
    var next: [Result<RetellFeedback, Error>] = []
    var lastTranscript = ""
    func feedback(for context: RetellContext, transcript: String) async throws -> RetellFeedback {
        calls += 1
        lastTranscript = transcript
        if hold { await withCheckedContinuation { held = $0 } }
        return try next.removeFirst().get()
    }
}

@MainActor
enum FeedbackSmoke {
    static let sample = RetellFeedback(
        coverage: .init(score: 80, covered: ["说明了迟到原因"], missed: ["没有提出新时间"]),
        corrections: [.init(original: "I am late because train stop", corrected: "I'm late because my train stopped",
                            explanation: "过去发生的事用过去式 stopped。")],
        rewrites: [.init(original: "Can we later 20 minutes?", natural: "Could we push it back by twenty minutes?")],
        summary: "讲清了原因。下次记得提出一个具体的新时间。")

    // Exercise the same coach and SpeechTranscriber as the feedback button.
    // Replace only the system authorization/engine and the remote model.
    static func checkLocalRecognition(_ audio: Practice) async throws {
        guard let draft = audio.draftURL else { preconditionFailure("missing synthetic draft") }
        let store = MemoryStore()
        store.profile = AIServiceProfile(apiKey: "test-key")
        let original = try Data(contentsOf: draft)
        for supported in [false, true] {
            var starts = 0
            let model = ScriptedModel()
            let speech = SpeechTranscriber(authorizedEngine: {
                SpeechTranscriber.Engine(supportsOnDeviceRecognition: supported) { request, callback in
                    starts += 1
                    precondition(supported && starts == 1 && request.requiresOnDeviceRecognition)
                    callback(nil, NSError(domain: "TestSpeech", code: 1101))
                    return nil
                }
            })
            let coach = RetellCoach(store: store, transcriber: speech, makeModel: { _ in model })
            coach.request(recording: draft, context: ReadAlongLesson.catalog[0].retellContext)
            await coach.waitForWork()
            precondition(coach.phase == .failed(transcript: nil, problem: .speechUnavailable))
            precondition(starts == (supported ? 1 : 0) && model.calls == 0)
            precondition(audio.hasDraft && audio.draftURL == draft)
            let data = try Data(contentsOf: draft)
            let player = try AVAudioPlayer(contentsOf: draft)
            precondition(data == original && player.duration > 0 && player.prepareToPlay())
        }
    }

    static func run() async throws {
        let root = URL.temporaryDirectory.appending(path: "feedback-" + UUID().uuidString)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        let take = root.appending(path: "take.m4a")
        let retake = root.appending(path: "retake.m4a")
        try Data("draft".utf8).write(to: take)
        try Data("draft".utf8).write(to: retake)
        let context = ReadAlongLesson.catalog[0].retellContext
        let store = MemoryStore()
        let ear = ScriptedEar()
        let model = ScriptedModel()
        let coach = RetellCoach(store: store, transcriber: ear, makeModel: { _ in model })

        // Not configured: guide the user, do not transcribe, keep the draft.
        coach.request(recording: take, context: context)
        precondition(coach.phase == .needsSetup && ear.calls == 0)
        store.profile = AIServiceProfile(relayToken: "relay-only")
        coach.request(recording: take, context: context)
        precondition(coach.phase == .needsSetup, "official origin with only a relay token is not usable")
        coach.settingsChanged()
        precondition(coach.phase == .idle)
        store.profile = AIServiceProfile(apiKey: "test-key")

        // Speech recognition failure keeps no transcript.
        ear.next = [.failure(FeedbackProblem.noSpeech)]
        coach.request(recording: take, context: context)
        precondition(coach.phase == .transcribing && coach.busy)
        await coach.waitForWork()
        precondition(coach.phase == .failed(transcript: nil, problem: .noSpeech))

        ear.next = [.success("   ")]
        coach.request(recording: take, context: context)
        await coach.waitForWork()
        precondition(coach.phase == .failed(transcript: nil, problem: .noSpeech))

        // Offline after transcription: transcript survives, retry skips speech recognition.
        let said = "I'm late because train stop. Can we later 20 minutes?"
        ear.next = [.success("  " + said + "\n")]
        model.next = [.failure(URLError(.notConnectedToInternet))]
        coach.request(recording: take, context: context)
        await coach.waitForWork()
        precondition(coach.phase == .failed(transcript: said, problem: .offline) && ear.calls == 3)
        precondition(model.lastTranscript == said)

        model.next = [.failure(URLError(.timedOut))]
        coach.request(recording: take, context: context)
        precondition(coach.phase == .requesting(transcript: said))
        coach.request(recording: take, context: context)
        await coach.waitForWork()
        precondition(coach.phase == .failed(transcript: said, problem: .timeout) && ear.calls == 3 && model.calls == 2)

        let denied = GeminiFeedbackClient.message(status: 401, relay: false)
        model.next = [.failure(FeedbackProblem.service(denied))]
        coach.request(recording: take, context: context)
        await coach.waitForWork()
        precondition(coach.phase == .failed(transcript: said, problem: .service(denied)) && denied.contains("API Key"))

        model.next = [.failure(DecodingError.dataCorrupted(.init(codingPath: [], debugDescription: "x")))]
        coach.request(recording: take, context: context)
        await coach.waitForWork()
        precondition(coach.phase == .failed(transcript: said, problem: .badResponse))

        model.next = [.success(sample)]
        coach.request(recording: take, context: context)
        await coach.waitForWork()
        precondition(coach.phase == .ready(transcript: said, feedback: sample) && ear.calls == 3)
        precondition(FileManager.default.fileExists(atPath: take.path))

        // A reply for an abandoned request is ignored.
        ear.next = [.success("A new take.")]
        model.hold = true
        model.next = [.success(sample)]
        coach.request(recording: retake, context: context)
        while model.held == nil { await Task.yield() }
        precondition(ear.calls == 4 && coach.phase == .requesting(transcript: "A new take."))
        coach.reset()
        model.held?.resume()
        model.hold = false
        await Task.yield()
        for _ in 0..<20 { await Task.yield() }
        precondition(coach.phase == .idle)

        // Real client against a closed local port degrades to the offline message.
        let live = RetellCoach(store: store, transcriber: ear)
        store.profile = AIServiceProfile(baseUrl: "https://127.0.0.1:9", apiKey: "test-key")
        ear.next = [.success(said)]
        live.request(recording: take, context: context)
        await live.waitForWork()
        precondition(live.phase == .failed(transcript: said, problem: .offline), "\(live.phase)")
        precondition(FileManager.default.fileExists(atPath: take.path) && FileManager.default.fileExists(atPath: retake.path))

        try checkProblems()
        try checkProfiles()
        try checkRequest(context: context, transcript: said)
        try checkParse()
        checkKeychain()
    }

    static func checkProblems() throws {
        precondition(FeedbackProblem.from(URLError(.cannotFindHost)) == .offline)
        precondition(FeedbackProblem.from(URLError(.networkConnectionLost)) == .offline)
        precondition(FeedbackProblem.from(URLError(.timedOut)) == .timeout)
        precondition(FeedbackProblem.from(CocoaError(.fileReadUnknown)) == .service("获取反馈失败，请稍后重试。"))
        precondition(GeminiFeedbackClient.message(status: 403, relay: true).contains("中转令牌"))
        precondition(GeminiFeedbackClient.message(status: 429, relay: false).contains("429"))
        precondition(GeminiFeedbackClient.message(status: 503, relay: false).contains("503"))
    }

    static func checkProfiles() throws {
        func rejects(_ profile: AIServiceProfile) -> Bool {
            do { _ = try profile.validated(); return false } catch { return true }
        }
        precondition(rejects(AIServiceProfile(baseUrl: "http://relay.example", apiKey: "k")))
        precondition(rejects(AIServiceProfile(baseUrl: "https://relay.example/?a=1", apiKey: "k")))
        precondition(rejects(AIServiceProfile(apiKey: "has space")))
        precondition(rejects(AIServiceProfile(apiKey: "k", model: "models/../x")))
        let relay = try AIServiceProfile(baseUrl: " https://relay.example/base/ ", relayToken: " tok ").validated()
        precondition(relay.baseUrl == "https://relay.example/base" && relay.relayToken == "tok" && relay.isReady)
        let plain = try AIServiceProfile(apiKey: " key\n").validated()
        precondition(plain.apiKey == "key" && plain.effectiveBaseUrl == officialGeminiOrigin)
        precondition(plain.effectiveModel == defaultTextModel && plain.isReady && !AIServiceProfile().isReady)
    }

    static func checkRequest(context: RetellContext, transcript: String) throws {
        let relay = GeminiFeedbackClient(profile: AIServiceProfile(baseUrl: "https://relay.example/base", apiKey: "secret-key",
                                                                   model: "gemini-x", relayToken: "relay-token"))
        let request = try relay.request(for: context, transcript: transcript)
        precondition(request.httpMethod == "POST")
        precondition(request.url?.absoluteString == "https://relay.example/base/v1beta/models/gemini-x:generateContent")
        precondition(request.value(forHTTPHeaderField: "x-goog-api-key") == "secret-key")
        precondition(request.value(forHTTPHeaderField: "x-relay-token") == "relay-token")
        precondition(!(request.url?.absoluteString.contains("secret") ?? true))
        let body = try JSONSerialization.jsonObject(with: request.httpBody ?? Data()) as? [String: Any]
        let config = body?["generationConfig"] as? [String: Any]
        precondition(config?["responseMimeType"] as? String == "application/json" && config?["responseSchema"] != nil)
        let user = ((body?["contents"] as? [[String: Any]])?.first?["parts"] as? [[String: Any]])?.first?["text"] as? String ?? ""
        precondition(user.contains(transcript) && user.contains(context.lines[0]) && user.contains(context.prompt))
        let direct = try GeminiFeedbackClient(profile: AIServiceProfile(apiKey: "k")).request(for: context, transcript: transcript)
        precondition(direct.url?.absoluteString == officialGeminiOrigin + "/v1beta/models/" + defaultTextModel + ":generateContent")
        precondition(direct.value(forHTTPHeaderField: "x-relay-token") == nil)
    }

    static func checkParse() throws {
        var payload = try JSONEncoder().encode(sample)
        var inner = String(decoding: payload, as: UTF8.self).replacingOccurrences(of: "\"score\":80", with: "\"score\":140")
        inner = "```json\n" + inner + "\n```"
        func envelope(_ text: String) throws -> Data {
            try JSONSerialization.data(withJSONObject: ["candidates": [["content": ["parts": [
                ["text": "thinking…", "thought": true], ["text": text]
            ]]]]])
        }
        let parsed = try GeminiFeedbackClient.parse(envelope(inner))
        precondition(parsed.coverage.score == 100 && parsed.corrections == sample.corrections && parsed.summary == sample.summary)
        func fails(_ data: Data) -> Bool {
            do { _ = try GeminiFeedbackClient.parse(data); return false } catch { return FeedbackProblem.from(error) == .badResponse }
        }
        precondition(fails(Data("not json".utf8)))
        let partial = try envelope("{\"coverage\":1}")
        precondition(fails(partial))
        payload = try JSONEncoder().encode(RetellFeedback(coverage: sample.coverage, corrections: [], rewrites: [], summary: " "))
        let blankSummary = try envelope(String(decoding: payload, as: UTF8.self))
        precondition(fails(blankSummary))
        let blocked = try JSONSerialization.data(withJSONObject: ["promptFeedback": ["blockReason": "SAFETY"]])
        precondition(fails(blocked))
    }

    static func checkKeychain() {
        let keychain = KeychainProfileStore(service: "im.kaiye.vocalab.smoke." + UUID().uuidString)
        defer { keychain.clear() }
        do {
            try keychain.save(AIServiceProfile(apiKey: "smoke-key"))
            precondition(keychain.load()?.apiKey == "smoke-key")
            keychain.clear()
            precondition(keychain.load() == nil)
        } catch let failure as KeychainProfileStore.Failure where failure.status == errSecMissingEntitlement {
            NSLog("feedback smoke: keychain unavailable in unsigned simulator build, round-trip skipped")
        } catch {
            preconditionFailure("keychain round-trip failed: \(error)")
        }
    }
}
#endif
