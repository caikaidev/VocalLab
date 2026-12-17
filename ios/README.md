# VocalLab · iPhone 和 iPad 开发版

需求与验收见 [#107](https://github.com/caikaidev/VocalLab/issues/107)。一个 SwiftUI target，iOS 17 起，Apple Silicon 模拟器或 arm64 设备。KMP 只负责句库、继续位置、进度和录音长度规则。录音、TTS、账号和存储留在原生端。

## 从源码运行

1. 在有仓库权限的 Mac 上安装 Xcode、平台支持、JDK 21 和 XcodeGen（`brew install xcodegen`）。确认 `/usr/libexec/java_home -v 21` 返回有效路径。首次编译要联网下载 Swift 包、Gradle 与 Kotlin/Native。
2. 在新目录运行以下命令。测试尚未合入的版本时，在生成工程前切到对应 PR 分支。

```sh
git clone https://github.com/caikaidev/VocalLab.git
cd VocalLab
bash gradlew -p shared jvmTest
cd ios
xcodegen generate
open VocalLab.xcodeproj
```

3. 选择 VocalLab 和 iPhone 或 iPad 模拟器，按 ⌘R。无需 plist、模型 Key 或登录。真机在 Xcode Settings → Accounts 自行添加 Apple ID，Signing & Capabilities 选择 Personal Team、自动签名，改用个人唯一 Bundle ID。连接并信任设备，按系统提示启用开发者模式，再选择设备运行。免费配置到期后需重新签装。不要删除应用，删除可能清除本机录音。重新生成工程后需重新确认签名设置。
4. 句子库选句 → 听示范 → 开始录音 → 停止 → 回听或重录 → 保存到本机。至少半秒，最长 90 秒。示范使用系统美式英语声音，离线前请先下载。切句前会停止音频，草稿仅在本次会话保留。记录导出为当前身份在本机保存的 JSON，不含音频或其他设备的记录。

## 读完说（离线预览）

跟读首页 →「读完说」→ 日常、职场或技术 → 选一段 → 听全文或点任一句听 → 展开两条短语释义 → 收起原文 → 录音和回听。12 条均为项目自编示例，朗读由系统合成，不含第三方录音。此入口不需要登录或模型 Key；录音只用于当次回听，不加到跟读历史，不上传，不生成分数。返回素材列表或关闭页面会清理本段草稿。

首次运行先检查：iPhone / iPad 入口、三类各四条、点句试听不会叠音、拒绝麦克风后仍能听、录音回听和退出清理。可用飞行模式验证；英语朗读音色应先安装。网页导入、任意查词、真人原声音轨、复述反馈和新内容同步不在本原型。

## 可选跨端同步

先安装含本 PR 兼容处理的 Android 版本。旧版本可能把未评分记录当成零分。使用隔离测试项目和账号，按以下步骤配置，不要改生产规则或关闭 App Check。

- 使用与测试 Android 相同的 Firebase 项目和 Google 登录提供方。Apple 客户端的 Bundle ID 须和 Xcode 一致。将其客户端配置放在 `ios/Sources/GoogleService-Info.plist`。在 `ios/Local.xcconfig` 填以下两行，重新运行 `xcodegen generate` 并确认签名设置。两文件都仅留本机。回调 scheme 来自 plist 的 REVERSED_CLIENT_ID。命名库取测试 Android 的 `app/src/main/res/values/firebase_applet_config.xml` 中的 `firestore_database_id`，对应 firebase.json 的 database。不能填 (default)。

```xcconfig
GOOGLE_REVERSED_CLIENT_ID = 替换为客户端反向标识
PRACTICE_DATABASE = 替换为测试命名库
```

- 本版无 App Check provider，若强制校验则先用独立开发环境。不要提交调试令牌、上游模型 Key、服务账号或密钥文件。未配置时仅本机可用。两端用相同 Google 身份并核对 Firebase UID，匿名账号不自动合并。
- 登录后才同步该身份保存的跟读。访客历史不迁移，退出后账号数据仍在本机分区。云端路径为 `users/{uid}/practice_sessions/{UUID}`。录音只留本机。每条保存使用稳定 UUID，先落盘，再用事务检查并创建。已存在的匹配记录视作确认，不覆写。断网后重开或点「刷新 / 重试」。设备时钟明显超前可能被规则拒绝。
- Android 的学习状态由历史和正式评分推导。iOS 使用 ACCENT 和固定「【本地跟读 · 未评分】」标记，零值只用于满足字段类型。共享句按英文原句匹配，已练不代表掌握。当前选句只在本机恢复，为限制读取，每次只获取最近 100 条练习，从其中最多 20 条跟读点「继续练这句」。未收录的句子展示记录。没有同步光标、音频、个人设置、Live 或 AI 评分。

## 隔离验收

- 同 UID 先在 iPhone 保存一条共享句，在 Android 刷新历史核对同一 ID、未评分、次数 +1、掌握状态不变。反向从 Android 完成另一共享句，在 iPad 刷新并继续。退出后换身份应看不到前一账号的历史。断网保存、结束进程、重开联网重试两次，只能有一条。
- CI 使用无签名模拟器、合成音频和替身服务，另把模拟器输出的字段送入本地 Firestore 规则模拟器。该测试使用隔离的模拟默认库，不验证真实 Google 登录、命名库部署、App Check 或真实 Android 联机。
- 真机另验首次权限允许和拒绝、切后台和来电、耳机断开、听录互斥、重录失败后回听旧录音、重新启动和导出。检查 iPad 分屏与减少动态效果。
