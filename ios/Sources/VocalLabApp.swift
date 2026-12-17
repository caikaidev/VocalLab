import GoogleSignIn
import SwiftUI
import AVFoundation
import PracticeKit

@main
struct VocalLabApp: App {
    var body: some Scene { WindowGroup { PracticeView() } }
}

struct PracticeView: View {
    @StateObject private var model = Practice(cloud: FirebasePractice())
    @Environment(\.horizontalSizeClass) private var width
    @Environment(\.scenePhase) private var phase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var choosing = false
    @State private var sharing = false
    @State private var reading = false

    var body: some View {
        NavigationStack {
            HStack(spacing: 0) {
                if width == .regular {
                    library.frame(width: 288)
                    Divider()
                }
                ScrollViewReader { proxy in
                    ScrollView {
                        VStack(alignment: .leading, spacing: 24) {
                            HStack {
                                if width == .compact {
                                    Button { model.stop(); choosing = true } label: {
                                        Label("句子库", systemImage: "books.vertical")
                                    }
                                }
                                Spacer()
                                Text("已练 \(model.progress) / \(model.book.sentences.count) 句")
                                    .foregroundStyle(.secondary)
                            }
                            .id("practiceTop")
                            if model.owner != nil {
                                Button {
                                    proxy.scrollTo("syncPanel", anchor: .center)
                                } label: {
                                    Label(model.busy ? "同步中…" : "待同步 \(model.pending.count) 条 · \(model.syncMessage)",
                                          systemImage: "icloud")
                                }.font(.footnote)
                            }
                            Button {
                                model.stop()
                                reading = true
                            } label: {
                                Label("读完说 · 选一段练习", systemImage: "text.book.closed")
                            }.buttonStyle(.bordered)
                            .accessibilityIdentifier("openReadAlong")
                            ProgressView(value: Double(model.progress), total: Double(model.book.sentences.count))
                            VStack(alignment: .leading, spacing: 16) {
                                Text(model.current.topic).font(.headline).foregroundStyle(.teal)
                                Text(model.current.english)
                                    .font(.system(.largeTitle, design: .rounded, weight: .semibold))
                                    .accessibilityIdentifier("sentence")
                                Text(model.current.chinese).foregroundStyle(.secondary)
                                Button(action: model.listen) {
                                    Label(model.mode == .speaking ? "停止示范" : "听示范",
                                          systemImage: model.mode == .speaking ? "stop.fill" : "speaker.wave.2.fill")
                                }.buttonStyle(.bordered).disabled(model.mode == .recording)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(24).background(.teal.opacity(0.08), in: RoundedRectangle(cornerRadius: 24))
                            VStack(spacing: 14) {
                                Button(action: model.record) {
                                    Label(recordTitle, systemImage: model.mode == .recording ? "stop.fill" : "mic.fill")
                                        .font(.headline).frame(maxWidth: .infinity, minHeight: 42)
                                }
                                .buttonStyle(.borderedProminent)
                                .tint(model.mode == .recording ? Color.red : Color.teal)
                                .accessibilityIdentifier("record")
                                HStack {
                                    Button(model.mode == .playing ? "停止回听" : "回听", action: model.replay)
                                        .disabled(!model.hasDraft && model.lastAttempt == nil)
                                    Spacer()
                                    Button("保存到本机", action: model.save).disabled(!model.hasDraft)
                                }.buttonStyle(.bordered).disabled(model.mode == .recording)
                                Text(status).font(.callout).foregroundStyle(.secondary)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                            Divider()
                            syncPanel.id("syncPanel").disabled(model.mode != .idle || model.authenticating)
                            if let last = model.lastAttempt {
                                Text("上次保存  \(last.date.formatted()) · \(last.duration, specifier: "%.1f") 秒")
                                    .font(.footnote).foregroundStyle(.secondary)
                            }
                            Button("下一句 →") { model.select(model.book.next(currentId: model.current.id)) }
                                .disabled(model.mode == .recording)
                            Button {
                                model.prepareExport()
                                sharing = model.exportURL != nil
                            } label: {
                                Label("导出 \(model.records.count) 条记录（不含录音）", systemImage: "square.and.arrow.up")
                            }.disabled(model.records.isEmpty || model.mode == .recording)
                        }
                        .frame(maxWidth: 600).padding(22).frame(maxWidth: .infinity)
                    }
                    .onChange(of: model.current.id) { _, _ in proxy.scrollTo("practiceTop", anchor: .top) }
                }
            }
            .navigationTitle("跟读").navigationBarTitleDisplayMode(.inline)
            .animation(reduceMotion ? nil : .easeOut(duration: 0.16), value: model.current.id)
            .sheet(isPresented: $choosing) {
                NavigationStack { library.navigationTitle("句子库") }
            }
            .sheet(isPresented: $reading) {
                ReadAlongView()
            }
            .sheet(isPresented: $sharing) {
                if let url = model.exportURL { ShareSheet(url: url) }
            }
        }
        .onOpenURL { _ = GIDSignIn.sharedInstance.handle($0) }
        .onAppear { model.refresh() }
        #if DEBUG
        .task {
            if CommandLine.arguments.contains("-practiceSmoke") { try! await Smoke.run() }
        }
        #endif
        .onDisappear { model.stop() }
        .onChange(of: phase) { _, newValue in
            if newValue == .active && !model.authenticating { model.refresh() }
            if newValue == .background || (newValue == .inactive && model.mode != .requesting) { model.stop() }
        }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.routeChangeNotification)) { note in
            if note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue {
                model.stop()
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { note in
            if note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt == AVAudioSession.InterruptionType.began.rawValue {
                model.stop()
            }
        }
    }

    @ViewBuilder private var syncPanel: some View {
        if !model.configured {
            Label("本机模式 · 未配置同步", systemImage: "iphone")
        } else {
            VStack(alignment: .leading, spacing: 12) {
                if model.owner != nil {
                    Label("待同步 \(model.pending.count) 条", systemImage: "icloud")
                    Button(model.busy ? "同步中…" : "刷新 / 重试", action: model.refresh)
                        .disabled(model.busy)
                    if !model.recent.isEmpty {
                        DisclosureGroup("近期云端跟读") {
                            ForEach(model.recent.prefix(20)) { event in
                                VStack(alignment: .leading) {
                                    Text(event.date.formatted()).font(.caption)
                                    Text(event.text)
                                    if let match = model.book.sentences.first(where: { $0.english == event.text }) {
                                        Button("继续练这句") { model.select(match) }
                                    }
                                }.frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, 6)
                            }
                        }
                    }
                } else {
                    Text("登录后同步新保存的跟读句子和时间。访客记录与录音留在本机。")
                }
                if !model.syncMessage.isEmpty { Text(model.syncMessage) }
                Button(model.owner == nil ? "使用 Google 登录同步" : "退出账号 · 保留本机记录") {
                    Task { await model.changeLogin() }
                }
            }.font(.callout)
        }
    }

    private var library: some View {
        List(model.book.sentences, id: \.id) { sentence in
            Button {
                model.select(sentence)
                choosing = false
            } label: {
                VStack(alignment: .leading, spacing: 6) {
                    Text(sentence.topic).font(.caption).foregroundStyle(.secondary)
                    Text(sentence.english).foregroundStyle(.primary)
                    if model.completed.contains(sentence.id) {
                        Label("已练", systemImage: "checkmark.circle").font(.caption)
                    }
                }.padding(.vertical, 6)
            }
            .listRowBackground(model.current.id == sentence.id ? Color.teal.opacity(0.12) : Color.clear)
        }.listStyle(.plain)
    }

    private var recordTitle: String {
        switch model.mode {
        case .recording: return "停止录音"
        case .requesting: return "取消等待"
        default: return model.hasDraft || model.lastAttempt != nil ? "重新录音" : "开始录音"
        }
    }

    private var status: String {
        switch model.mode {
        case .recording: return "录音中 · 最长 90 秒"
        case .playing: return "正在回听我的录音"
        case .speaking: return "正在播放英语示范"
        case .requesting: return "正在请求麦克风权限"
        case .idle: return model.message.isEmpty ? (model.hasDraft ? "待保存 · 退出应用前请保存" : "录音仅保存在本机") : model.message
        }
    }
}

private struct ShareSheet: UIViewControllerRepresentable {
    let url: URL
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [url], applicationActivities: nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}
