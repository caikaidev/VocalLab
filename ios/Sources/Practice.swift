import CryptoKit
import AVFoundation
import SwiftUI
import PracticeKit

@MainActor
final class Practice: NSObject, ObservableObject, AVSpeechSynthesizerDelegate, AVAudioPlayerDelegate, AVAudioRecorderDelegate {
    enum Mode { case idle, requesting, speaking, recording, playing }
    let book = PracticeBook()
    private var history: LocalHistory
    private let guest: LocalHistory
    private let cloud: PracticeCloud?
    private var epoch = UUID()
    private var syncing: Task<Void, Never>?
    private var positionKey: String { "currentSentence." + history.root.path.replacingOccurrences(of: guest.root.path, with: "guest") }
    @Published private var snapshot = SyncSnapshot()
    @Published private(set) var owner: String?
    @Published private(set) var busy = false
    @Published private(set) var authenticating = false
    @Published private(set) var syncMessage = ""
    var configured: Bool { cloud != nil }
    var pending: [Attempt] { owner == nil ? [] : records.filter { !snapshot.sent.contains($0.id) } }
    var recent: [PracticeEvent] { snapshot.remote }
    var completed: [String] {
        let texts = Set(snapshot.remote.map(\.text))
        return records.map(\.sentenceID) + book.sentences.filter { texts.contains($0.english) }.map(\.id)
    }
    private let session = AVAudioSession.sharedInstance()
    private var speech: AVSpeechSynthesizer?
    private var player: AVAudioPlayer?
    private var recorder: AVAudioRecorder?
    private var ticket = UUID()
    private var audioSessionActive = false
    private var drafts: [String: URL] = [:]
    @Published private(set) var mode = Mode.idle
    @Published private(set) var current: Sentence
    @Published private(set) var records: [Attempt] = []
    @Published var message = ""
    @Published var exportURL: URL?

    init(history: LocalHistory = LocalHistory(), cloud: PracticeCloud? = nil) {
        self.guest = history
        self.cloud = cloud
        self.history = history
        current = book.resume(savedId: "")
        super.init()
        switchAccount()
    }

    func switchAccount() {
        stop()
        syncing?.cancel()
        syncing = nil
        epoch = UUID()
        busy = false
        for file in drafts.values { try? FileManager.default.removeItem(at: file) }
        drafts = [:]
        exportURL = nil
        message = ""
        syncMessage = ""
        records = []
        snapshot = SyncSnapshot()
        owner = cloud?.uid
        history = guest
        if let owner {
            let hash = SHA256.hash(data: Data(((cloud?.namespace ?? "") + "/" + owner).utf8)).map { String(format: "%02x", $0) }.joined()
            history = LocalHistory(root: guest.root.appending(path: hash))
        }
        current = book.resume(savedId: UserDefaults.standard.string(forKey: positionKey) ?? "")
        do {
            records = try history.load()
            if owner != nil { snapshot = try history.snapshot() }
        } catch { message = "历史读取异常，请检查本机存储。" }
    }

    func changeLogin() async {
        guard let cloud, !authenticating else { return }
        guard drafts.isEmpty else { message = "请先保存待处理录音再切换账号。"; return }
        stop()
        authenticating = true
        defer { authenticating = false }
        do {
            if owner == nil { try await cloud.signIn() } else { try cloud.signOut() }
            switchAccount()
            refresh()
        } catch { syncMessage = "账号切换未完成，请检查网络及登录配置。" }
    }

    func refresh() {
        if owner != cloud?.uid { switchAccount() }
        guard let cloud, let owner, !busy else { return }
        let token = epoch
        busy = true
        syncMessage = ""
        syncing = Task {
            defer { if token == epoch { busy = false } }
            var attempted = Set<UUID>()
            var failed = false
            repeat {
                for attempt in pending where attempted.insert(attempt.id).inserted {
                    guard token == epoch, cloud.uid == owner else { return }
                    do {
                        try await cloud.put(attempt, owner: owner)
                        guard token == epoch, cloud.uid == owner else { return }
                        snapshot.sent.insert(attempt.id)
                        try history.persist(snapshot)
                    } catch { failed = true }
                }
                guard token == epoch, cloud.uid == owner else { return }
                do {
                    let events = try await cloud.fetch(owner: owner)
                    guard token == epoch, cloud.uid == owner else { return }
                    snapshot.remote = events
                    try history.persist(snapshot)
                } catch { failed = true }
                guard token == epoch, cloud.uid == owner else { return }
            } while pending.contains { !attempted.contains($0.id) }
            syncMessage = failed ? "同步未完成，检查网络或权限后重试" : "已同步"
        }
    }

    #if DEBUG
    func waitForSync() async { await syncing?.value }
    #endif

    var hasDraft: Bool { drafts[current.id] != nil }
    var draftURL: URL? { drafts[current.id] }
    var lastAttempt: Attempt? { records.last { $0.sentenceID == current.id } }
    var progress: Int { Int(book.completedCount(savedIds: completed)) }

    func select(_ sentence: Sentence) {
        guard current.id != sentence.id else { return }
        stop()
        current = sentence
        UserDefaults.standard.set(sentence.id, forKey: positionKey)
        message = hasDraft ? "有待保存的录音" : ""
    }

    func stop() {
        ticket = UUID()
        speech?.delegate = nil
        speech?.stopSpeaking(at: .immediate)
        speech = nil
        player?.delegate = nil
        player?.stop()
        player = nil
        if let recording = recorder {
            recording.delegate = nil
            recording.stop()
            recorder = nil
            accept(recording.url)
        }
        mode = .idle
        if audioSessionActive {
            audioSessionActive = false
            try? session.setActive(false, options: .notifyOthersOnDeactivation)
        }
    }

    func accept(_ url: URL) {
        guard let clip = try? AVAudioPlayer(contentsOf: url),
              book.acceptsRecording(duration: clip.duration) else {
            try? FileManager.default.removeItem(at: url)
            message = "录音太短或已中断，请再试一次。"
            return
        }
        if let previous = drafts.updateValue(url, forKey: current.id) {
            try? FileManager.default.removeItem(at: previous)
        }
        message = "可以回听，满意后保存到本机。"
    }

    private func activate(_ category: AVAudioSession.Category) throws {
        try session.setCategory(category, mode: .default,
            options: category == .playAndRecord ? [.defaultToSpeaker] : [])
        try session.setActive(true)
        audioSessionActive = true
    }

    func listen() { listen(text: current.english) }

    func discardDraft() {
        stop()
        if let url = drafts.removeValue(forKey: current.id) {
            try? FileManager.default.removeItem(at: url)
        }
        message = ""
    }

    func listen(text: String) {
        let stopping = mode == .speaking
        stop()
        guard !stopping else { return }
        do {
            try activate(.playback)
            let engine = AVSpeechSynthesizer()
            engine.delegate = self
            speech = engine
            let line = AVSpeechUtterance(string: text)
            guard let voice = AVSpeechSynthesisVoice(language: "en-US") else {
                stop()
                message = "请在系统设置中下载英语朗读声音。"
                return
            }
            line.voice = voice
            line.rate = 0.45
            message = ""
            mode = .speaking
            engine.speak(line)
        } catch { stop(); message = "示范暂时无法播放。" }
    }

    func record() {
        let stopping = mode == .recording || mode == .requesting
        stop()
        guard !stopping else { return }
        mode = .requesting
        let request = ticket
        Task {
            let allowed = await AVAudioApplication.requestRecordPermission()
            guard ticket == request else { return }
            guard allowed else {
                mode = .idle
                message = "麦克风未授权。可在设置中开启，也可以继续听示范。"
                return
            }
            do {
                try activate(.playAndRecord)
                let url = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString + ".m4a")
                let capture = try AVAudioRecorder(url: url, settings: [
                    AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 44100,
                    AVNumberOfChannelsKey: 1, AVEncoderBitRateKey: 64000
                ])
                capture.delegate = self
                guard capture.record(forDuration: 90) else { throw CocoaError(.fileWriteUnknown) }
                recorder = capture
                mode = .recording
                message = ""
            } catch { stop(); message = "录音启动失败，请检查麦克风和可用空间。" }
        }
    }

    func replay() {
        let stopping = mode == .playing
        stop()
        guard !stopping, let url = drafts[current.id] ?? lastAttempt.map({ history.audio($0.id) }) else { return }
        do {
            try activate(.playback)
            let playback = try AVAudioPlayer(contentsOf: url)
            playback.delegate = self
            player = playback
            guard playback.play() else { throw CocoaError(.fileReadUnknown) }
            mode = .playing
            message = ""
        } catch { stop(); message = "录音无法播放，可以重新录制。" }
    }

    func save() {
        stop()
        guard let url = drafts[current.id] else { return }
        do {
            let duration = try AVAudioPlayer(contentsOf: url).duration
            let attempt = Attempt(id: UUID(), sentenceID: current.id, english: current.english,
                                  date: Date(), duration: duration)
            records = try history.save(attempt, recording: url)
            drafts[current.id] = nil
            try? FileManager.default.removeItem(at: url)
            message = "已保存在本机"
            refresh()
        } catch { message = "保存失败，录音仍在，可重试。" }
    }

    func prepareExport() {
        do { exportURL = try history.export(records) }
        catch { message = "导出失败，请检查本机空间。" }
    }

    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        Task { @MainActor in if self.speech === synthesizer { self.stop() } }
    }
    nonisolated func audioPlayerDidFinishPlaying(_ audio: AVAudioPlayer, successfully flag: Bool) {
        Task { @MainActor in if self.player === audio { self.stop() } }
    }
    nonisolated func audioRecorderDidFinishRecording(_ audio: AVAudioRecorder, successfully flag: Bool) {
        Task { @MainActor in
            guard self.recorder === audio else { return }
            if !flag {
                self.recorder = nil
                try? FileManager.default.removeItem(at: audio.url)
                self.message = "录音中断，请重试。"
            }
            self.stop()
        }
    }
}
