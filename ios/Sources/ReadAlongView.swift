import AVFoundation
import SwiftUI

struct ReadAlongView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var phase
    @StateObject private var audio = Practice(history: LocalHistory(
        root: URL.temporaryDirectory.appending(path: "vocalab-read-along-" + UUID().uuidString)
    ))
    @State private var group: ReadAlongGroup = .daily
    @State private var selected: ReadAlongLesson?
    @State private var playingLine: Int?
    @State private var showingOriginal = true
    @State private var configuring = false
    @StateObject private var coach = RetellCoach(store: KeychainProfileStore(), transcriber: SpeechTranscriber())

    var body: some View {
        NavigationStack {
            Group {
                if let lesson = selected { detail(lesson) } else { library }
            }
            .navigationTitle(selected?.title ?? "读完说")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if selected != nil {
                    ToolbarItem(placement: .topBarLeading) {
                        Button("素材") { closeLesson() }
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { closeLesson(); dismiss() }
                }
            }
        }
        .onDisappear { coach.reset(); audio.discardDraft() }
        .onChange(of: audio.draftURL) { _, _ in coach.reset() }
        .sheet(isPresented: $configuring) {
            AISettingsView(store: coach.store) { coach.settingsChanged() }
        }
        .onChange(of: audio.mode) { _, mode in
            if mode != .speaking { playingLine = nil }
        }
        .onChange(of: phase) { _, state in
            if state == .background || (state == .inactive && audio.mode != .requesting) {
                audio.stop()
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { note in
            if note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt ==
                AVAudioSession.InterruptionType.began.rawValue { audio.stop() }
        }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.routeChangeNotification)) { note in
            if note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt ==
                AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue { audio.stop() }
        }
    }

    private var library: some View {
        List {
            Section {
                Picker("选一个想练的场景", selection: $group) {
                    ForEach(ReadAlongGroup.allCases) { item in
                        Text(item.rawValue).tag(item)
                    }
                }.pickerStyle(.segmented)
            } footer: { Text("先听一小段，再用自己的话说。无需登录。") }
            Section {
                Button {
                    configuring = true
                } label: {
                    Label("AI 服务设置（复述反馈用）", systemImage: "gearshape")
                }
            } footer: { Text("不配置也能听、录和回听；配置后可以对复述录音获取 AI 反馈。") }
            Section(group.rawValue) {
                ForEach(ReadAlongLesson.lessons(in: group)) { lesson in
                    Button {
                        selected = lesson
                    } label: {
                        Label(lesson.title, systemImage: "text.bubble")
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .accessibilityIdentifier("readAlong-" + lesson.id)
                }
            }
        }
    }

    private func detail(_ lesson: ReadAlongLesson) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                if showingOriginal {
                    VStack(alignment: .leading, spacing: 12) {
                        Button {
                            audio.listen(text: lesson.lines.joined(separator: " "))
                        } label: {
                            Label(audio.mode == .speaking ? "停止示范" : "听全文 · 系统朗读",
                                  systemImage: audio.mode == .speaking ? "stop.fill" : "speaker.wave.2")
                        }
                        .disabled(inputBusy)
                        ForEach(lesson.lines.indices, id: \.self) { index in
                            Button {
                                let wasSpeaking = audio.mode == .speaking
                                let wasCurrent = playingLine == index
                                if wasSpeaking && !wasCurrent { audio.stop() }
                                audio.listen(text: lesson.lines[index])
                                playingLine = audio.mode == .speaking ? index : nil
                            } label: {
                                HStack(alignment: .firstTextBaseline, spacing: 12) {
                                    Image(systemName: playingLine == index ? "stop.fill" : "play.circle")
                                    Text(lesson.lines[index]).multilineTextAlignment(.leading)
                                    Spacer(minLength: 0)
                                }
                                .padding(10)
                                .background(playingLine == index ? Color.teal.opacity(0.14) : Color.secondary.opacity(0.08),
                                            in: RoundedRectangle(cornerRadius: 12))
                            }
                            .buttonStyle(.plain)
                            .disabled(inputBusy)
                            .accessibilityHint("朗读这一句")
                        }
                        ForEach(lesson.phrases) { phrase in
                            DisclosureGroup(phrase.english) {
                                Text(phrase.chinese).foregroundStyle(.secondary)
                            }
                        }
                    }
                }

                VStack(alignment: .leading, spacing: 12) {
                    Text("用自己的话说").font(.headline)
                    Text(lesson.prompt)
                    Button(showingOriginal ? "收起原文" : "展开原文") {
                        if audio.mode == .speaking { audio.stop() }
                        showingOriginal.toggle()
                    }
                    Button(action: audio.record) {
                        Label(inputBusy ? "停止录音" : (audio.hasDraft ? "重新录音" : "开始录音"),
                              systemImage: inputBusy ? "stop.fill" : "mic.fill")
                    }
                    .buttonStyle(.borderedProminent)
                    .accessibilityIdentifier("readAlongRecord")
                    if audio.hasDraft {
                        Button(audio.mode == .playing ? "停止回听" : "回听录音", action: audio.replay)
                            .disabled(inputBusy)
                        Text("回听时检查：有没有讲清发生了什么，以及你会怎么做？")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                    if audio.hasDraft || coach.phase != .idle {
                        feedback(lesson)
                    }
                    if !audio.message.isEmpty {
                        Text(audio.message == "可以回听，满意后保存到本机。"
                             ? "录音可回听，退出这段练习后会清除。" : audio.message)
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                }
            }
            .frame(maxWidth: 620, alignment: .leading)
            .padding(22)
            .frame(maxWidth: .infinity)
        }
    }

    private var inputBusy: Bool { audio.mode == .recording || audio.mode == .requesting }

    @ViewBuilder private func feedback(_ lesson: ReadAlongLesson) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Divider()
            Text("AI 反馈").font(.headline)
            switch coach.phase {
            case .idle:
                Button {
                    askForFeedback(lesson)
                } label: {
                    Label("获取 AI 反馈", systemImage: "sparkles")
                }
                .buttonStyle(.bordered)
                .disabled(inputBusy || !audio.hasDraft)
                .accessibilityIdentifier("readAlongFeedback")
                Text("仅在本机转写。获取反馈时会将素材标题、原文、复述任务和转写文本发送给你配置的 AI 服务或中转。录音不会发送。")
                    .font(.footnote).foregroundStyle(.secondary)
            case .needsSetup:
                Text("还没有配置 AI 服务。打开「AI 服务设置」，填写 API Key（或中转地址和中转令牌）并保存，再点获取反馈。录音仍在，可以继续回听。")
                    .font(.callout)
                    .accessibilityIdentifier("readAlongFeedbackSetup")
                Button("打开 AI 服务设置") { configuring = true }
                    .buttonStyle(.borderedProminent)
            case .transcribing:
                ProgressView("正在转写录音…")
            case .requesting(let transcript):
                heard(transcript)
                ProgressView("正在生成反馈…")
            case .ready(let transcript, let result):
                heard(transcript)
                report(result)
                Button("重新获取反馈") { coach.reset(); askForFeedback(lesson) }
                    .disabled(inputBusy || !audio.hasDraft)
            case .failed(let transcript, let problem):
                if let transcript { heard(transcript) }
                Label(problem.message, systemImage: "exclamationmark.triangle")
                    .font(.callout)
                    .accessibilityIdentifier("readAlongFeedbackError")
                Text("录音仍在，可以回听、重录，或稍后重试。").font(.footnote).foregroundStyle(.secondary)
                HStack {
                    Button("重试") { askForFeedback(lesson) }
                        .buttonStyle(.bordered)
                        .disabled(inputBusy || !audio.hasDraft)
                    if case .service = problem {
                        Button("AI 服务设置") { configuring = true }
                    }
                }
            }
        }
    }

    private func heard(_ transcript: String) -> some View {
        DisclosureGroup("我说的（转写）") {
            Text(transcript).font(.callout).foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .textSelection(.enabled)
        }
    }

    private func report(_ result: RetellFeedback) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 6) {
                Text("内容覆盖度 · \(result.coverage.score) / 100").font(.subheadline.weight(.semibold))
                ProgressView(value: Double(result.coverage.score), total: 100)
                ForEach(result.coverage.covered.indices, id: \.self) { index in
                    Label(result.coverage.covered[index], systemImage: "checkmark.circle").font(.callout)
                }
                ForEach(result.coverage.missed.indices, id: \.self) { index in
                    Label(result.coverage.missed[index], systemImage: "circle.dashed").font(.callout)
                        .foregroundStyle(.secondary)
                }
            }
            VStack(alignment: .leading, spacing: 8) {
                Text("语法与用词").font(.subheadline.weight(.semibold))
                if result.corrections.isEmpty {
                    Text("没有发现明显的语法或用词问题。").font(.callout).foregroundStyle(.secondary)
                }
                ForEach(result.corrections.indices, id: \.self) { index in
                    let item = result.corrections[index]
                    VStack(alignment: .leading, spacing: 4) {
                        Text(item.original).strikethrough().foregroundStyle(.secondary)
                        Text(item.corrected).fontWeight(.medium)
                        Text(item.explanation).font(.footnote).foregroundStyle(.secondary)
                    }.font(.callout)
                }
            }
            if !result.rewrites.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    Text("更自然的说法").font(.subheadline.weight(.semibold))
                    ForEach(result.rewrites.indices, id: \.self) { index in
                        let item = result.rewrites[index]
                        VStack(alignment: .leading, spacing: 4) {
                            Text(item.original).foregroundStyle(.secondary)
                            Label(item.natural, systemImage: "arrow.turn.down.right")
                        }.font(.callout)
                    }
                }
            }
            VStack(alignment: .leading, spacing: 6) {
                Text("总评").font(.subheadline.weight(.semibold))
                Text(result.summary).font(.callout)
            }
        }
        .padding(14)
        .background(Color.teal.opacity(0.08), in: RoundedRectangle(cornerRadius: 14))
        .accessibilityIdentifier("readAlongFeedbackReport")
    }

    private func askForFeedback(_ lesson: ReadAlongLesson) {
        guard let recording = audio.draftURL else { return }
        audio.stop()
        coach.request(recording: recording, context: lesson.retellContext)
    }

    private func closeLesson() {
        coach.reset()
        audio.discardDraft()
        playingLine = nil
        showingOriginal = true
        selected = nil
    }
}
