import AVFoundation
import SwiftUI
import PracticeKit

@MainActor
final class Practice: NSObject, ObservableObject, AVSpeechSynthesizerDelegate, AVAudioPlayerDelegate, AVAudioRecorderDelegate {
    enum Mode { case idle, requesting, speaking, recording, playing }
    let book = PracticeBook()
    private let history: LocalHistory
    private let session = AVAudioSession.sharedInstance()
    private var speech: AVSpeechSynthesizer?
    private var player: AVAudioPlayer?
    private var recorder: AVAudioRecorder?
    private var ticket = UUID()
    private var drafts: [String: URL] = [:]
    @Published private(set) var mode = Mode.idle
    @Published private(set) var current: Sentence
    @Published private(set) var records: [Attempt] = []
    @Published var message = ""
    @Published var exportURL: URL?

    init(history: LocalHistory = LocalHistory()) {
        self.history = history
        current = book.resume(savedId: UserDefaults.standard.string(forKey: "currentSentence") ?? "")
        super.init()
        do { records = try history.load() }
        catch { message = "练习历史读取失败，请检查本机存储。" }
    }

    var hasDraft: Bool { drafts[current.id] != nil }
    var lastAttempt: Attempt? { records.last { $0.sentenceID == current.id } }
    var progress: Int { Int(book.completedCount(savedIds: records.map(\.sentenceID))) }

    func select(_ sentence: Sentence) {
        guard current.id != sentence.id else { return }
        stop()
        current = sentence
        UserDefaults.standard.set(sentence.id, forKey: "currentSentence")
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
        try? session.setActive(false, options: .notifyOthersOnDeactivation)
    }

    private func accept(_ url: URL) {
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
    }

    func listen() {
        let stopping = mode == .speaking
        stop()
        guard !stopping else { return }
        do {
            try activate(.playback)
            let engine = AVSpeechSynthesizer()
            engine.delegate = self
            speech = engine
            let line = AVSpeechUtterance(string: current.english)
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
