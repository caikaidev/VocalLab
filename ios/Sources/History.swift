import Foundation

struct Attempt: Codable, Identifiable {
    let id: UUID
    let sentenceID: String
    let english: String
    let date: Date
    let duration: Double
}

struct LocalHistory {
    let root: URL
    init(root: URL = URL.applicationSupportDirectory.appending(path: "Practice")) {
        self.root = root
    }

    func audio(_ id: UUID) -> URL {
        root.appending(path: id.uuidString + ".m4a")
    }

    func load() throws -> [Attempt] {
        let file = root.appending(path: "history.json")
        guard FileManager.default.fileExists(atPath: file.path) else { return [] }
        return try JSONDecoder().decode([Attempt].self, from: Data(contentsOf: file))
    }

    func save(_ attempt: Attempt, recording: URL) throws -> [Attempt] {
        let records = try load() + [attempt]
        let data = try JSONEncoder().encode(records)
        let manager = FileManager.default
        try manager.createDirectory(at: root, withIntermediateDirectories: true)
        var directory = root
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try directory.setResourceValues(values)
        let destination = audio(attempt.id)
        try manager.copyItem(at: recording, to: destination)
        do {
            try data.write(to: root.appending(path: "history.json"), options: .atomic)
        } catch {
            try? manager.removeItem(at: destination)
            throw error
        }
        return records
    }

    func export(_ records: [Attempt]) throws -> URL {
        let url = FileManager.default.temporaryDirectory.appending(path: "VocalLab-records.json")
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        try encoder.encode(records).write(to: url, options: .atomic)
        return url
    }
}
