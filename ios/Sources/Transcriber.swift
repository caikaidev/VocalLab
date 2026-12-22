import Foundation
import Speech

/// English speech-to-text with the system Speech framework, strictly on device.
struct SpeechTranscriber: Transcriber {
    struct Engine {
        let supportsOnDeviceRecognition: Bool
        let start: (SFSpeechURLRecognitionRequest, @escaping (SFSpeechRecognitionResult?, Error?) -> Void) -> SFSpeechRecognitionTask?
    }

    var authorizedEngine: () async throws -> Engine = {
        let status = await withCheckedContinuation { continuation in
            SFSpeechRecognizer.requestAuthorization { continuation.resume(returning: $0) }
        }
        guard status == .authorized else { throw FeedbackProblem.speechDenied }
        guard let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "en-US")), recognizer.isAvailable else {
            throw FeedbackProblem.speechUnavailable
        }
        return Engine(supportsOnDeviceRecognition: recognizer.supportsOnDeviceRecognition) { request, callback in
            recognizer.recognitionTask(with: request, resultHandler: callback)
        }
    }

    private final class Once: @unchecked Sendable {
        private let lock = NSLock()
        private var done = false
        var task: SFSpeechRecognitionTask?
        func claim() -> Bool {
            lock.lock(); defer { lock.unlock() }
            if done { return false }
            done = true
            return true
        }
    }

    func transcribe(_ recording: URL) async throws -> String {
        let engine = try await authorizedEngine()
        guard engine.supportsOnDeviceRecognition else { throw FeedbackProblem.speechUnavailable }
        try Task.checkCancellation()
        let request = SFSpeechURLRecognitionRequest(url: recording)
        request.shouldReportPartialResults = false
        request.addsPunctuation = true
        request.requiresOnDeviceRecognition = true
        let once = Once()
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<String, Error>) in
                once.task = engine.start(request) { result, error in
                    if let result, result.isFinal {
                        if once.claim() { continuation.resume(returning: result.bestTranscription.formattedString) }
                    } else if let error {
                        guard once.claim() else { return }
                        let code = (error as NSError).code
                        // 1110: no speech detected; 1101/1107: on-device assets or service unavailable.
                        if code == 1110 { continuation.resume(throwing: FeedbackProblem.noSpeech) }
                        else if code == 1101 || code == 1107 { continuation.resume(throwing: FeedbackProblem.speechUnavailable) }
                        else { continuation.resume(throwing: FeedbackProblem.transcription(error.localizedDescription)) }
                    }
                }
            }
        } onCancel: { once.task?.cancel() }
    }
}
