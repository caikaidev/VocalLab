import SwiftUI

/// On-device AI service settings, matching the Android "text service" profile fields.
struct AISettingsView: View {
    @Environment(\.dismiss) private var dismiss
    let store: AIProfileStore
    let onChange: () -> Void
    @State private var draft = AIServiceProfile()
    @State private var problem = ""
    @State private var loaded = false

    init(store: AIProfileStore, onChange: @escaping () -> Void = {}) {
        self.store = store
        self.onChange = onChange
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("服务地址（留空使用官方 Gemini 接口）", text: $draft.baseUrl)
                        .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                        .accessibilityIdentifier("aiBaseUrl")
                    SecureField("API Key", text: $draft.apiKey)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                        .accessibilityIdentifier("aiApiKey")
                    TextField("模型（留空使用 \(defaultTextModel)）", text: $draft.model)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                    SecureField("中转令牌（可选）", text: $draft.relayToken)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                } header: {
                    Text("文本服务")
                } footer: {
                    Text("与 Android 设置页的文本服务字段相同。直连官方接口时填 API Key；使用中转时填 https 中转地址和中转令牌，中转会代填 Key 时可不填 API Key。配置只保存在本机钥匙串，不随应用打包、不同步、不上传。")
                }
                if !problem.isEmpty {
                    Section { Text(problem).foregroundStyle(.red) }
                }
                Section {
                    Button("清除本机配置", role: .destructive) {
                        store.clear()
                        draft = AIServiceProfile()
                        problem = ""
                        onChange()
                    }
                }
            }
            .navigationTitle("AI 服务设置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { save() }.accessibilityIdentifier("aiSave")
                }
            }
            .onAppear {
                guard !loaded else { return }
                loaded = true
                draft = store.load() ?? AIServiceProfile()
            }
        }
    }

    private func save() {
        do {
            let profile = try draft.validated()
            guard profile.isReady else {
                problem = "请填写 API Key；使用中转时也可以只填中转地址和中转令牌。"
                return
            }
            try store.save(profile)
            onChange()
            dismiss()
        } catch let invalid as AIServiceProfile.Invalid {
            problem = invalid.message
        } catch {
            problem = "无法写入本机钥匙串，请重试。"
        }
    }
}
