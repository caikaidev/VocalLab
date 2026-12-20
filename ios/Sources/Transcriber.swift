import Foundation
import Speech

/// English speech-to-text with the system Speech framework, on device whenever the device supports it.
struct SpeechTranscriber: Transcriber {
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
        let status = await withCheckedContinuation { continuation in
            SFSpeechRecognizer.requestAuthorization { continuation.resume(returning: $0) }
        }
        guard status == .authorized else { throw FeedbackProblem.speechDenied }
        guard let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "en-US")), recognizer.isAvailable else {
            throw FeedbackProblem.speechUnavailable
        }
        let request = SFSpeechURLRecognitionRequest(url: recording)
        request.shouldReportPartialResults = false
        request.addsPunctuation = true
        let local = recognizer.supportsOnDeviceRecognition
        if local { request.requiresOnDeviceRecognition = true }
        let once = Once()
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<String, Error>) in
                once.task = recognizer.recognitionTask(with: request) { result, error in
                    if let result, result.isFinal {
                        if once.claim() { continuation.resume(returning: result.bestTranscription.formattedString) }
                    } else if let error {
                        guard once.claim() else { return }
                        let code = (error as NSError).code
                        // 1110: no speech detected; 1101/1107: on-device assets or service unavailable.
                        if code == 1110 { continuation.resume(throwing: FeedbackProblem.noSpeech) }
                        else if !local { continuation.resume(throwing: FeedbackProblem.speechUnavailable) }
                        else { continuation.resume(throwing: FeedbackProblem.transcription(error.localizedDescription)) }
                    }
                }
            }
        } onCancel: { once.task?.cancel() }
    }
}
