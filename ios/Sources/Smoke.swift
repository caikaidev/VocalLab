#if DEBUG
import AVFoundation
import Foundation

@MainActor
private final class TestCloud: PracticeCloud {
    let namespace = "demo-test"
    var pause = false
    var delayed: CheckedContinuation<Void, Never>?
    var uid: String? = "sim-A"
    var offline = true
    var lostReply = true
    var saved = [String: [String: PracticeEvent]]()

    func signIn() async throws { uid = "sim-B" }
    func signOut() throws { uid = nil }

    func put(_ record: Attempt, owner: String) async throws {
        guard owner == uid, !offline else { throw SyncError.account }
        let key = record.id.uuidString
        saved[owner, default: [:]][key] = PracticeEvent(id: key, text: record.english, date: record.date)
        if lostReply {
            lostReply = false
            throw SyncError.conflict
        }
    }

    func fetch(owner: String) async throws -> [PracticeEvent] {
        guard owner == uid, !offline else { throw SyncError.account }
        if pause { await withCheckedContinuation { delayed = $0 } }
        return Array(saved[owner, default: [:]].values)
    }
}

@MainActor
enum Smoke {
    static func run() async throws {
        let catalog = ReadAlongLesson.catalog
        precondition(catalog.count == 12 && Set(catalog.map(\.id)).count == 12)
        for group in ReadAlongGroup.allCases {
            precondition(ReadAlongLesson.lessons(in: group).count == 4)
        }
        precondition(catalog.allSatisfy {
            $0.lines.count == 4 && $0.phrases.count == 2 && !$0.prompt.isEmpty
        })
        let root = URL.temporaryDirectory.appending(path: UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let history = LocalHistory(root: root)
        let server = TestCloud()
        var model = Practice(history: history, cloud: server)
        let line = model.book.sentences[1]
        model.select(line)
        let url = root.appendingPathExtension("caf")
        do {
            let format = AVAudioFormat(standardFormatWithSampleRate: 44100, channels: 1)!
            let sample = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 44100)!
            sample.frameLength = 44100
            memset(sample.floatChannelData![0], 0, 44100 * 4)
            let file = try AVAudioFile(forWriting: url, settings: format.settings)
            try file.write(from: sample)
        }
        let reading = Practice(history: LocalHistory(root: root.appending(path: "reading")))
        let draft = root.appendingPathExtension("read-along.caf")
        try FileManager.default.copyItem(at: url, to: draft)
        reading.accept(draft)
        precondition(reading.hasDraft && reading.records.isEmpty)
        try await FeedbackSmoke.checkLocalRecognition(reading)
        reading.discardDraft()
        precondition(!reading.hasDraft && !FileManager.default.fileExists(atPath: draft.path))
        model.accept(url)
        precondition(model.hasDraft)
        model.save()
        await model.waitForSync()
        precondition(model.pending.count == 1 && model.progress == 1)
        let id = model.records[0].id.uuidString
        var fields = FirebasePractice.payload(model.records[0], owner: "sim-A")
        fields["createdAt"] = model.records[0].date.timeIntervalSince1970
        try JSONSerialization.data(withJSONObject: ["id": id, "fields": fields])
            .write(to: URL.documentsDirectory.appending(path: "fixture.json"))
        model = Practice(history: history, cloud: server)
        precondition(model.current.id == line.id && model.pending.count == 1)
        server.offline = false
        model.refresh()
        await model.waitForSync()
        precondition(model.pending.count == 1 && server.saved["sim-A"]?[id] != nil)
        model.refresh()
        await model.waitForSync()
        precondition(model.pending.isEmpty && server.saved["sim-A"]?.count == 1)
        let second = Practice(history: LocalHistory(root: root.appending(path: "second")), cloud: server)
        second.refresh()
        await second.waitForSync()
        precondition(second.progress == 1 && second.recent.first?.text == line.english)
        precondition(second.records.isEmpty && second.lastAttempt == nil)
        server.pause = true
        model.refresh()
        while server.delayed == nil { await Task.yield() }
        await model.changeLogin()
        server.pause = false
        server.delayed?.resume()
        await Task.yield()
        precondition(model.records.isEmpty && model.recent.isEmpty)
        await model.changeLogin()
        await model.waitForSync()
        precondition(model.owner == "sim-B" && model.progress == 0 && model.pending.isEmpty)
        try await FeedbackSmoke.run()
        try Data("ok".utf8).write(to: URL.documentsDirectory.appending(path: "practice-ok"))
    }
}
#endif
