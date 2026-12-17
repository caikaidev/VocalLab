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
        .onDisappear { audio.discardDraft() }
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

    private func closeLesson() {
        audio.discardDraft()
        playingLine = nil
        showingOriginal = true
        selected = nil
    }
}
