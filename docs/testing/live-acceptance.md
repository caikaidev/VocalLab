# VocalLab Live：Mac + Android 真机验收

本目录提供可执行的采集工具、复用现有单元测试的入口，以及 TapHound `tap-check` 验收输入。**交付脚本不代表完成真机验收。** 未连接真机、未听到双向音频、未核对服务端 App Check 证据的项目必须保留为 `BLOCKED` / `UNVERIFIED`。

## 1. 本次依据和验收边界

| 依据 | 已核对内容 |
| --- | --- |
| [Issue #100](https://github.com/caikaidev/VocalLab/issues/100) | Firebase 路线；超过 5 分钟对话且可打断、不断线；至少一处真实表达问题的复盘；费用记录与 T45；10 分钟上限；模型可用性、转写、延迟与实际费用仍需实测 |
| [PR #101](https://github.com/caikaidev/VocalLab/pull/101) | Live 已实现，复用 controller、Firebase Live、T45、转写复盘、UsageLogRecorder 和 Play Integrity；本次不重写这些功能 |
| [本次 main](https://github.com/caikaidev/VocalLab/commit/003b4b39cbd92dc059d4d07f1c1f576bec96c454) | `003b4b39cbd92dc059d4d07f1c1f576bec96c454`，已包含 #102 GPT Live 和 #103 结果页吸附/TTS 修正；不能只按 #101 合入时的源码验收 |
| [TapHound main](https://github.com/caikaidev/TapHound/commit/7b91c86ca463a92ec97f2df27011649e50c8c38d) | `7b91c86ca463a92ec97f2df27011649e50c8c38d`，包含真机包装脚本 APK 身份校验；采用 `field-skills/tap-check`，无需 TapHound Core CLI |

**主验收必须选择 Gemini 引擎 + Firebase AI 路线。** 最新 main 的 GPT 引擎走不同 connector，绕过 Firebase 路线限制及 Live 启动前 T45 检查，客户端成本记为零；GPT 成功不能证明 Gemini、费用守卫或 Play Integrity 通过。GPT 只作为已有行为的边界回归。既有 GPT 单测的 `cap=0` 会被规范化为默认上限，它可支持非 Firebase 路线和 usage cost=0 的结论，不能独立证明“真实已超预算仍然可用”；代码分支分析与实际预算场景实测要区分。

源码中的实际限制也必须保留：

- `ACTIVE` 在连接成功后设置，控制器没有完整的会话中断线回调链。因此“状态一直是对话中”不是“连续双向音频不断线”的充分证据。
- `ENDED` 先更新 UI，再异步关闭 handle。按钮变成“再次开始”不是麦克风已释放的充分证据。
- T45 在 Gemini **开始前**以及文本复盘调用前检查；Live 不在每秒按账单扣费。10 分钟硬上限是另一条规则，不能要求现有实现“达到金额立即挂断”。
- 显式“结束”会尝试自动复盘；页面返回/切换的停止路径默认不触发复盘。Home/锁屏不一定 dispose 当前 Compose 页面，当前代码不保证后台立即停止，这两项作为探索并记录实际行为。
- Live 费用为音频时长估算，不能替代云端账单；复盘是独立的文本请求与费用记录。

对应源码：[`LiveDialogueController.kt`](../../app/src/main/java/im/kaiye/vocalab/ui/LiveDialogueController.kt)、[`LiveDialogueLogic.kt`](../../app/src/main/java/im/kaiye/vocalab/data/ai/LiveDialogueLogic.kt)、[`LiveDialogueScreen.kt`](../../app/src/main/java/im/kaiye/vocalab/ui/screens/LiveDialogueScreen.kt)、[`AppCheckConfig.kt`](../../app/src/main/java/im/kaiye/vocalab/core/AppCheckConfig.kt)。

## 2. 准备条件

Mac 需要 Python 3.9+、Android SDK Platform Tools（`adb`）、Build Tools（`apksigner`、`aapt` 或 `aapt2`）、GitHub CLI（`gh`，已获当前仓库 Actions 读取权限）。TapHound journal 需要 Node.js 22+；本地单测沿用项目 CI 的 JDK 21，Gradle Wrapper 为 9.9.3，AGP 为 9.5.3，compileSdk 为 37.2，并需要联网下载依赖。版本依据是本次源码的 `gradle/libs.versions.toml`、`gradle/wrapper/gradle-wrapper.properties`、`app/build.gradle.kts` 和现有工作流。使用项目 `gradlew`，不要更换 Gradle、Firebase SDK 或签名来迁就验收。

`unit` 还需要项目可编译的本地配置；如果缺少 `google-services.json` 等资源，应按现有 CI 或项目开发配置处理。CI 的 compile-only stub 只支持编译/单元验证，不能用于真实 Firebase / Play Integrity 验收。签名 preview 始终由原工作流注入真实配置，本工具不生成或读取签名私钥。

真机需要 USB 调试、显式选定的 serial、稳定网络与可用 Google Play 服务。先用一台原生系统设备跑完整主流程，再单独建 case 跑 vivo；两台设备的记录不能混成一次验收。若多台在线，始终传 `--serial`，不猜“第一台”。

人工完成以下准备并截图：

1. 登录专用测试账号，确认配额和 T45 有空间，避免主流程被准入守卫截断。
2. 设置“实时对话引擎”为 Gemini，“账号与连接”为 Firebase AI。不要把 GPT 或直连成功当作本次完成。
3. 选择真实课程中的固定情景“站会同步（daily_standup）”，保持手机扬声器播放，音量适中；第一次主流程不要混入蓝牙切换变量。
4. 打开 Live 页面，确认开始按钮、麦克风授权和当前情景；关闭会影响录音的其他应用。
5. 如要测量声学延迟，在 Mac QuickTime 或另一台设备上录制同一段声音，确保同时能听到人的话音和手机扬声器。Android `screenrecord` 的画面本身不保证包含双方声音。

准备时不要卸载/清空数据，也不要注入 debug token 使 release 验收绕过 App Check。遇到签名冲突先确认旧包来源，保留数据和失败证据。

## 3. 获取同一提交的签名 preview

使用已有 `.github/workflows/release-apk.yml` 的 `mode=preview` 分支和其 `signed-preview-apk-<SHA>-<attempt>` artifact。preview 是签名 release APK，不能拿 debug APK替代；本次工具没有另建打包工作流。

先在 GitHub Actions 选择对应成功运行，记下 run ID。证书 SHA-256 从可信发布资料或 Firebase 已登记的证书记录取得，不能从待验 APK 读出后直接当成“预期证书”。

```bash
# 在 VocalLab 项目根目录执行；替换三处明确的占位值。
SOURCE_SHA=003b4b39cbd92dc059d4d07f1c1f576bec96c454
RUN_ID='<成功的 preview workflow run ID>'
TRUSTED_CERT_SHA256='<可信发布证书的 64 位十六进制 SHA-256>'

python3 scripts/live_preview.py fetch \
  --run-id "$RUN_ID" \
  --expected-sha "$SOURCE_SHA" \
  --cert-sha256 "$TRUSTED_CERT_SHA256" \
  --out .taphound/build/live-preview
```

`preview.json` 保留来源及校验结果。旧提交 `2e4fc480...` 的 preview [run 48939419136](https://github.com/caikaidev/VocalLab/actions/runs/48939419136) 不能用于最新 `003b4b39...` 的验收，expected SHA 不同时工具应拒绝。新 SHA 的 [run 48977972526](https://github.com/caikaidev/VocalLab/actions/runs/48977972526) 虽然成功，但实际走了正式 release，preview 上传/摘要步骤被跳过，artifact 为 `release-assets-48977972526-1`；它也不是本方案需要的 signed preview 来源。

当前尚未核实 `003b4b39...` 的有效 preview。执行者准备好后可显式触发现有工作流的固定 preview 模式：

```bash
python3 scripts/live_preview.py dispatch \
  --expected-sha "$SOURCE_SHA" --confirm-dispatch
```

等待该 preview 运行真正成功，核对 head SHA 和 `signed-preview-apk-<SHA>-<attempt>` artifact，再把新的 run ID 填入前面的 `fetch` 命令。本交付没有替用户触发 CI。触发新 CI 是准备动作，成功下载/签名校验也不是业务验收。脚本不能替你推断 Firebase Console 当前的注册配置。

本次代码基线如已不是最新 main，应先复查其差异，重新选择同 SHA 的 preview、重新跑相关单测并创建新 case。记录**被测 app 源码 SHA**和**测试工具源码 SHA**；工具文件新增不等于 APK 含有新增业务代码。

## 4. 安装与设备预检

```bash
adb devices -l
SERIAL='<本次明确选择的设备 serial>'

python3 scripts/live_acceptance.py doctor --serial "$SERIAL"
python3 scripts/live_acceptance.py install \
  --serial "$SERIAL" \
  --manifest .taphound/build/live-preview/preview.json \
  --out ".taphound/build/live-installs/$(date +%Y%m%d-%H%M%S)"
```

安装命令使用同一个 serial，校验 manifest 指向的 APK。签名冲突、设备离线、权限不可用等归类为环境阻塞，不能算业务失败，也不能靠自动卸载后重装掩盖。正式采集前还要比较本地 APK 与设备已安装 APK 的 SHA-256。摘要相符证明两个 APK 字节一致；来源是否对应 CI 提交仍由 preview 来源链单独证明。

## 5. 采集一次主流程

本脚本负责观测与留证，语音和页面操作由操作者或已绑定该 serial 的 UI agent 完成。也提供 `snapshot --run RUN`、`tap --run RUN --label '开始实时对话'`（默认 content-desc，可选 `--field text`）和 `key --run RUN --key back|home|lock`。点击读取当前真实 UI 并要求唯一命中，无法定位就阻塞；点击“开始”会发起真实付费会话，只有执行者明确准备好才调用。它不会自动合成对话去冒充真实人声交互。建议预留 **480 秒（8 分钟）**采集窗口，实际稳定 ACTIVE 后持续对话约 **360 秒（6 分钟）**。自动检查仍要求同一会话的有效 UI 采样跨度至少 330 秒；首个 ACTIVE 采样会晚于真正接通，只聊 330 秒可能只能留下 320 秒跨度。Issue 硬要求仍是超过五分钟，6 分钟是留给采样的余量。

```bash
RUN=".taphound/build/live-runs/gemini-$(date +%Y%m%d-%H%M%S)"

python3 scripts/live_acceptance.py collect \
  --serial "$SERIAL" \
  --manifest .taphound/build/live-preview/preview.json \
  --out "$RUN" --seconds 480 --interval 10
```

采集启动后再点“开始实时对话”。下面的时间是相对于实际接通，用来保证覆盖，不是模拟用户对话：

| 阶段 | 实际操作 | 必留证据 |
| --- | --- | --- |
| 接通 | 开始，查看最终模型徽标并听到/完成第一轮回复 | active 日志、模型徽标、首轮双方声音、设备时间窗 |
| 0–60 秒 | 正常往返两三轮，记录正常延迟样本 | 双方可辨认话语，首音时间点 |
| 60–120 秒 | 模型说话过程中打断三次，换成新请求 | 旧回复正在播放、用户开始、新请求被接收、旧回复停止的同一时间轴 |
| 120–240 秒 | 混合中英文；说出可核对的真实错误，例如 “Yesterday I go to the office.” | 预期原句、本次转写、模型实际回答；勿只依赖不断变化的文本 |
| 240–360+ 秒 | 继续真实往返，不以长时间静默凑时长 | 最后有效往返与起点相隔超过 300 秒；操作者确认期间无中断 |
| 结束后 | 点“结束”，等待复盘，核对一处真实问题及费用，观察麦克风释放 | 已结束、复盘内容、费用记录、释放观测及录音器验证 |

现有可用 UI 标识包括 `contentDescription`：`开始实时对话`、`结束实时对话`、`取消连接`、`返回情景列表`，以及状态文本 `未开始` / `连接中` / `对话中` / `已结束` / `出错`。当前源码没有 `testTagsAsResourceId`，**Compose `testTag` 不能直接当 adb resource-id**。自动点击前应读取新 UI hierarchy，唯一匹配才操作；不使用硬编码坐标。

源码已有正向日志：`LiveDialogueController` 的 `Live dialogue active: model=...`、主模型失败后回退、回退也失败、复盘失败。没有专门的声学首音或麦克风释放日志。没有找到错误日志不能证明不存在断线、卡顿或资源泄漏。

## 6. 延迟与人工确认

可以在第二个终端给本次采集添加人工观察时间点：

```bash
python3 scripts/live_acceptance.py mark --run "$RUN" --event speech_end --pair turn-01
# 实际听到模型第一个声音时执行：
python3 scripts/live_acceptance.py mark --run "$RUN" --event ai_audio_start --pair turn-01

# 用户开始插话和确实听到旧语音停止时分别执行：
python3 scripts/live_acceptance.py mark --run "$RUN" --event interrupt_start --pair interruption-01
python3 scripts/live_acceptance.py mark --run "$RUN" --event ai_audio_stop --pair interruption-01
```

这些是带有人类反应及命令执行误差的**人工时间标记**，只保留为操作日志，不进入声学延迟统计。声学延迟应在同一音视频记录中逐帧/波形读出时间，再用 `timing` 录入；不能把 adb 采样间隔、点击“开始”到 `ACTIVE` 的连接耗时、转写出现时间当成声音响应延迟。

```bash
# 数字须替换为本次同一录制内真实读出的毫秒数，sample ID 不可重复。
python3 scripts/live_acceptance.py timing \
  --run "$RUN" --kind first_audio --sample turn-01 \
  --start-ms 12500 --end-ms 13280 \
  --evidence /absolute/path/to/this-run-recording.m4a \
  --note '填写录制内该轮用户结束/模型首音的定位方法'

python3 scripts/live_acceptance.py timing \
  --run "$RUN" --kind barge_in --sample interruption-01 \
  --start-ms 64120 --end-ms 64560 \
  --evidence /absolute/path/to/this-run-recording.m4a \
  --note '填写用户插话起点/旧回复停止的定位方法'
```

上面数值仅演示参数格式，不是本次测量结果，不能原样填写到实际报告。

至少保存 5 个正常轮次、3 个打断轮次，列出原始样本、中位数和最大值，并说明冷启动/首次请求是否单列。Issue #100 没有规定毫秒级硬阈值，本次不虚构性能 SLO；“测量完成”和“体验可接受”分别记录，后者由真实操作者写结论。报告中的 p95 只是当前样本的近邻排序分位数，少量样本时通常等于最大值，不证明真实长期 p95 或任何 SLO。

UI dump、截图和系统音频快照会带来额外采集开销。报告注明采样间隔；若需要进一步评价日常体验，可另开同条件、较低采样频率的 run 做对照并保留外部录音。不要把 10 秒 UI 采样间隔当作延迟测量精度。

人工确认必须附本次真实文件，不能只写“已通过”。例如：

```bash
python3 scripts/live_acceptance.py confirm \
  --run "$RUN" --item audio_continuity --status passed --observer '填写操作者姓名' \
  --note '填入真实开始/结束时间、连续对话观察、设备和网络情况' \
  --evidence /absolute/path/to/this-run-audio-or-observation.md

python3 scripts/live_acceptance.py report --run "$RUN"
# 要让未完整的证据返回非零，增加 --require-complete；这仍不自动通过 TapHound。
```

`passed` 是操作者提供的确认，不会升级为自动测得的事实。未执行、没看清、没有所需数据时用 `blocked`，观测到明确不符合需求时用 `failed`。

| 人工项目 ID | 自动部分 | 必需人工/外部证据 |
| --- | --- | --- |
| `audio_continuity` | 计时、状态采样、active 日志和采集窗口 | 超过 5 分钟持续双向音频可用，没有假连接或长时间静默断线 |
| `barge_in` | 留存时间标记、前后 UI | 至少三次真实播放中插话，旧回复停止并针对新输入回复 |
| `transcript_quality` | 转写区域、文本快照 | 双方角色、分词、混说与实际话语一致，非旧会话残留 |
| `review_quality` | 复盘 UI 出现及截图 | 至少一处真实错误确实被指出，原句与自然表达对应 |
| `latency` | 汇总同一录制的人工标注样本（按键 mark 不参与） | 样本及误差来源；声音时间轴；主观体验记录 |
| `model_fallback` | 真实模型日志，原有单元测试验证顺序 | 真实主模型失败时，备用模型实际成功并可对话；未触发故障则保留未实测 |
| `cost_accounting` | 时长和可见费用数据留证 | 同一会话与复盘记录的归属、次数、单位；云账单另列 |
| `cost_guard` | 原有 T45 单元测试 | 真实已用额超过设定的正数上限后，Gemini 新会话被拦；恢复设置后可用 |
| `mic_release` | appops / audio dumps 与前后状态 | 正常结束后录音占用解除；另一录音器实际录音可用；不能只看 granted |
| `play_integrity` | 可信证书、release 属性、provider 初始化证据 | 同时间窗 Firebase 项目 App Check enforcement 与有效请求证据；渠道策略明确 |

完整报告必须同时显示自动观察和人工确认。任何必需项缺证据时不得给整个需求 PASS。可以给出“脚本预检通过”“UI 观察完成”“相关单测通过”等范围清楚的局部结论。

报告的自动部分只采纳原始 collection 窗口内、安装 APK 身份相符、原始 `ui.xml` hash 完好的采样。采集结束后 `snapshot` 会再次核对 APK，标记为 `supplemental`；它可以补充人工审阅资料，不能延长主会话的 330 秒跨度，也不能把后来另一会话的复盘拼到主会话。延迟证据完整检查至少需要 5 个 `first_audio` 和 3 个 `barge_in` 有效录制标注；只填写 `latency=passed` 而没有样本不会使完整性检查通过。

## 7. 模型回退与失败分支

**已有单元测试是确定性回退验证的入口。** `LiveDialogueControllerTest` 已验证主模型失败时按顺序尝试 `gemini-3.8-live` → `gemini-3.1-flash-live-preview`，备用成功成为 ACTIVE；两者都失败保留两条原始错误。不要为验收复制一个 connector、添加虚假的 model 名或重写回退逻辑。

签名 preview 没有“只让主模型失败”的控制开关。真实现场有主模型不可用的条件时，单独开新 run，保存主失败 → 回退日志 → 备用模型徽标 → 双向对话的完整链路。没有该条件时报告“单元分支已验证/真机回退未触发”，不能把主模型成功说成回退验证通过。

可在操作者控制下断开测试机网络，观察连接错误及可重试性，但断网同时影响两个模型。它只能验证一般失败处理，**不能证明备用模型成功或判断模型服务端不可用**。恢复网络后新建一次重试证据，不复写旧失败。

## 8. 转写和复盘

主流程故意说一处有清楚改进空间的句子，再自然交流。核对录音、转写、复盘原句和纠正表达四者。检查中文混入、短暂停顿、流式片段间空格和双方角色是否合理。

正常点“结束”应尝试生成复盘；如果本次没有用户转写，现有行为是跳过，不能硬写成功。模型生成空的建议列表对于“全部表达自然”可以是合法结果，但不满足本次带真实错误句的验收条件。复盘失败后应保留原会话记录、允许重试，原会话费用不应再次入账。

一次 run 中复盘的消失、返回页面或新会话重置，都要区分用户操作的预期结果与数据丢失。现有源码没有把全部 Live 文本保存为可长期恢复历史的承诺，不扩充验收为新功能。

## 9. 费用记账与 T45

`estimateLiveSessionUsage()` 按时长估算：输入约 1,920 tokens/分钟、输出约 1,500 tokens/分钟，费用按当前用户设置单价计算；`audioSeconds` 上限 600，operation 为 `DIALOGUE_TURN`。例如 360 秒在当前公式下为 11,520 输入、9,000 输出 tokens，这只是复核估算公式的值，**不是服务端返回的实耗 tokens**。

核对本次会话的时长、模型、情景标签与一条会话费用记录。复盘有独立 usage 记录且 `audioSeconds=0`。对于异步上传，先区分“本地已记待上传”和“服务端已落账”，不要因短时间看不到服务端行就立即重复提交。

费用守卫的真机步骤：

1. 在测试账号完成一次会话并等待用量统计可见，保存当前已用额与原上限。
2. 通过既有设置页面将上限设为**小于当前已用额的正数**。`0` 不是可靠的阻断设置，当前规范化会回落到默认值。
3. Gemini + Firebase 再次开始，确认被拦且没有新 active / 有效音频会话；核对无新增本次 Live 使用记录。UI 提示是主要证据，连接日志缺失仅辅助。
4. 恢复原上限，重新开始一个短会话，确认恢复正常，再结束并核对释放。

不要靠真正消耗大量金额来撞限，也不要直接修改线上数据库。无法通过真实 UI 安全构造已用额条件时，保留现有单元测试通过的范围，真机项标阻塞。

实际每分钟费用另从云账单/服务端统计获取，写明时间粒度、包含哪些会话、是否混入复盘或其他功能，以及账单延迟。若无法归属到本次测试，只报告估算与实际费用待确认，不给伪精确单价。

## 10. 麦克风、结束、取消与页面离开

| 独立场景 | 操作 | 判定 |
| --- | --- | --- |
| 正常结束 | ACTIVE 点“结束”，等待资源关闭，再打开系统录音器录短音 | 同一测试后录音占用消失且录音器可用；保持 VocalLab 进程存活，不靠 force-stop 证明释放 |
| 连接取消 | 网络较慢时点“取消”，等待迟到的连接结果 | 不进入 ACTIVE、不遗留录音；下次正常连接可用 |
| 页面返回 | ACTIVE 点“返回情景列表” | 当前会话结束，麦克风释放；这一退出路径默认不要求生成复盘 |
| 结束重开 | 结束后点“再次开始”，再正常结束 | 新计时和转写不包含旧会话，连接/记账不重复 |
| 原回合制 | 离开 Live 后走原情景对话录音、提交、评分/回复，并播放一次示范/回复语音 | 音频栈和提交链路仍可用；实际听音没有 Read aloud 等指令前缀（新 main #103 回归） |
| Home / 锁屏探索 | 单独 run 中 Home 或锁屏，再返回 | 记录音频、计时与资源实际行为；当前代码不保证这些操作立即停止，不能预设已经支持 |

`appops RECORD_AUDIO` 的允许状态或历史访问时间不等于当前正在录音。`dumpsys audio` / `media.audio_flinger` 各系统格式不同，脚本保存原文；解析失败或看不清时保留未知，不能默认空结果意味着已释放。系统隐私点、录音器的实际可用性与资源 dump 要相互核对。不能把人为强停进程后的释放算作产品正常清理通过。

十分钟硬上限另开一段真实会话，持续进行有声交互到 10 分钟附近，保存自动结束、记账与释放证据。现有单元测试用缩短的 cap 验证控制器时间分支；它不证明真实 600 秒连接稳定。

## 11. Play Integrity 的证据链

依次核对以下四层，并分别报告状态：

1. **构建来源**：workflow run、head SHA、preview 模式、具体 artifact、APK SHA-256。
2. **设备安装**：同一 serial 上包名 `im.kaiye.vocalab`，安装 APK 摘要与本地相同，非 debug 属性，签名证书与可信登记值相符。
3. **客户端配置**：`AppCheckConfig.kt` release 分支是 `PlayIntegrityAppCheckProviderFactory`；有初始化日志则保存，但日志本身只是 provider 安装成功。
4. **服务端结果**：Firebase 项目、Android 应用、签名 SHA-256 登记和分发策略与本次 preview 相符；对应产品 enforcement 的当前状态有证据；同时间窗口实际请求被识别为有效。如果只能看到聚合指标，使用低噪声的专用测试窗口并明确其归因限制。

侧载 preview 不等同 Google Play 安装。Firebase 官方文档支持 Google Play 外分发，但要求其 `PLAY_RECOGNIZED` / `LICENSED` / device integrity 设置与分发方式相符。验收只检查并记录这些配置；不要为得到绿灯临时关闭 enforcement、登记 debug token 或降低生产策略。无法满足当前渠道策略则报告阻塞。

App Check SDK 不会让本工具自然获得完整的原始 Integrity verdict。没有服务端证据时，正确结论是“签名与 provider 前置条件已验证，服务端 App Check 有效性未证实”。没有 403、登录成功、Firestore 任意一次请求成功，都不能单独证明本次 Gemini Live 请求通过了当前要求的 Integrity 策略。

官方依据：[Firebase Android Play Integrity provider](https://firebase.google.com/docs/app-check/android/play-integrity-provider)、[Play Integrity verdicts](https://developer.android.com/google/play/integrity/verdicts)。需要保存 Console 截图时仅保存配置/指标，遮去 token、密钥和无关用户数据。

## 12. 复用现有单元测试

以下七类测试已经存在，不为本次新增重复实现。单测是 JVM/Robolectric 或仿真依赖验证，结果必须与真机结果分开：

| 测试类 | 支持的结论 |
| --- | --- |
| `LiveDialogueControllerTest` | 重复开始、重开、回退/双失败、路由与 T45 拦截、计时 cap、复盘失败隔离、GPT 边界 |
| `LiveDialogueLogicTest` | 转写拼接、角色、复盘解析、提示词、时长与估算公式 |
| `MonthlyCostCapTest` | 月度窗口、待提交用量、上限和共享守卫逻辑 |
| `UsageLogRecorderTest` | 既有记录写入/去重/失败处理 |
| `DialogueServiceContractTest` | 既有回合制 AI 服务约定 |
| `DialogueSubmissionTest` | 既有对话提交链路和状态 |
| `DirectGeminiRestClientRelayTest` | #103 触及的既有 relay 请求合约；不能单独证明生产 TTS 没有指令前缀，需实际听音 |

```bash
# 推荐入口：复用下列七类，检查每一类真实 fresh XML，并保留报告。
python3 scripts/live_acceptance.py unit \
  --out ".taphound/build/live-unit/$(date +%Y%m%d-%H%M%S)"

# 等价的核心 Gradle 测试选择：
./gradlew :app:testDebugUnitTest --rerun-tasks --no-build-cache \
  --tests im.kaiye.vocalab.ui.LiveDialogueControllerTest \
  --tests im.kaiye.vocalab.data.ai.LiveDialogueLogicTest \
  --tests im.kaiye.vocalab.core.MonthlyCostCapTest \
  --tests im.kaiye.vocalab.data.firestore.UsageLogRecorderTest \
  --tests im.kaiye.vocalab.ui.DialogueServiceContractTest \
  --tests im.kaiye.vocalab.ui.DialogueSubmissionTest \
  --tests im.kaiye.vocalab.data.ai.DirectGeminiRestClientRelayTest
```

保留 `app/build/test-results/testDebugUnitTest/TEST-*.xml` 的原始 fresh 文件。编译失败、依赖无法下载、Gradle UP-TO-DATE/FROM-CACHE、零测试或全跳过，均不能写“单测已通过”。TapHound 要求 fresh JUnit XML / TAP，而不是 `BUILD SUCCESSFUL` 文本。报告注明此单测任务的 debug variant 与签名 release 真机测试的区别。

## 13. 接入 TapHound

正式输入位于 [`testing/live/taphound/`](../../testing/live/taphound/README.md)：

- `impact-plan.json`：target、受影响回归和七组已有测试。
- `oracle-review.json`：每个期望的真实需求与源码依据。
- `README.md`：journal 命令、门禁、人工证据归属和只读结果导出约束。

这些是 TapHound field-skills 输入，不是伪造的 Core Journey 或已经完成的 case。没有真机时不能生成“verified” Journey、finished feedback 或 passed `check-result.json`。真实 UI 测试使用 Mobile MCP → Appium → ADB 的预检优先级，且不在失败断言后悄悄换后端重试。

`target` 必须来自本次主验收，`regression` 来自单独的回归 Attempt，`existing-tests` 附真实报告。所有必需的人工项都应映射到证据；TapHound journal 不会替操作者判断声音、语义或云账单。

## 14. 最终交付记录

每台设备一个独立报告，至少包含：

- app SHA、测试工具 SHA、workflow run/attempt、artifact、证书、APK/安装摘要；设备型号、Android、网络、引擎和路线。
- 每项自动观察和人工确认的状态、实际执行步骤、时间窗、证据文件、限制。
- 五分钟主流程、回退、十分钟边界与原路径回归分别执行到哪里；失败重试完整保留。
- 实际延迟样本、费用估算口径、可获取的云端账单和 App Check 有效性证据。
- 是否扩展全部情景/是否值得做直连版的结论，或还缺什么证据才能决策。

可据此起草 Issue #100 回填文本，先给用户审阅。本工具不自动发 GitHub 评论，不自动关闭 Issue，也不从本地证据推导“可发布”。

**当前交付的验证范围应写成工具验证。只有真实执行者在设备上完成对应步骤并留下证据后，才增加真机通过项。**
