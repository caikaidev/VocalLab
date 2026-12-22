import Foundation
import Speech

protocol SpeechRecognitionTaskHandle: AnyObject {
    func cancel()
}

extension SFSpeechRecognitionTask: SpeechRecognitionTaskHandle {}

/// English speech-to-text with the system Speech framework, strictly on device.
struct SpeechTranscriber: Transcriber {
    struct Engine {
        let supportsOnDeviceRecognition: Bool
        let start: (SFSpeechURLRecognitionRequest, @escaping (SFSpeechRecognitionResult?, Error?) -> Void) -> (any SpeechRecognitionTaskHandle)?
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

    /// Synchronizes task registration, cancellation, and completion under a single lock so:
    /// - cancellation before task registration cancels the task as soon as it is registered;
    /// - cancellation always resumes a waiting continuation even if the Speech task never fires a callback;
    /// - the continuation is resumed at most (and exactly) once, always outside the lock to prevent deadlocks.
    private final class Session: @unchecked Sendable {
        private let lock = NSLock()
        private var continuation: CheckedContinuation<String, Error>?
        private var task: (any SpeechRecognitionTaskHandle)?
        private var isCancelled = false
        private var isFinished = false

        func begin(_ continuation: CheckedContinuation<String, Error>) -> Bool {
            let shouldResumeCancelled: Bool
            lock.lock()
            if isCancelled || isFinished {
                isFinished = true
                shouldResumeCancelled = true
            } else {
                self.continuation = continuation
                shouldResumeCancelled = false
            }
            lock.unlock()

            if shouldResumeCancelled {
                continuation.resume(throwing: CancellationError())
                return false
            }
            return true
        }

        func register(_ task: (any SpeechRecognitionTaskHandle)?) {
            guard let task else { return }
            let shouldCancelImmediately: Bool
            lock.lock()
            if isCancelled {
                shouldCancelImmediately = true
            } else if isFinished {
                shouldCancelImmediately = false
            } else {
                self.task = task
                shouldCancelImmediately = false
            }
            lock.unlock()

            if shouldCancelImmediately {
                task.cancel()
            }
        }

        func finish(_ result: Result<String, Error>) {
            let cont: CheckedContinuation<String, Error>?
            lock.lock()
            if isFinished {
                cont = nil
            } else {
                isFinished = true
                cont = continuation
                continuation = nil
                task = nil
            }
            lock.unlock()

            cont?.resume(with: result)
        }

        func cancel() {
            let cont: CheckedContinuation<String, Error>?
            let taskToCancel: (any SpeechRecognitionTaskHandle)?
            lock.lock()
            isCancelled = true
            taskToCancel = task
            task = nil
            if isFinished {
                cont = nil
            } else {
                isFinished = true
                cont = continuation
                continuation = nil
            }
            lock.unlock()

            taskToCancel?.cancel()
            cont?.resume(throwing: CancellationError())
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
        let session = Session()
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<String, Error>) in
                guard session.begin(continuation) else { return }
                let startedTask = engine.start(request) { result, error in
                    if let result, result.isFinal {
                        session.finish(.success(result.bestTranscription.formattedString))
                    } else if let error {
                        let code = (error as NSError).code
                        // 1110: no speech detected; 1101/1107: on-device assets or service unavailable.
                        if code == 1110 { session.finish(.failure(FeedbackProblem.noSpeech)) }
                        else if code == 1101 || code == 1107 { session.finish(.failure(FeedbackProblem.speechUnavailable)) }
                        else { session.finish(.failure(FeedbackProblem.transcription(error.localizedDescription))) }
                    }
                }
                session.register(startedTask)
            }
        } onCancel: { session.cancel() }
    }
}
