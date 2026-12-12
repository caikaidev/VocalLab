# VocalLab Live 的 TapHound 用例

这里的 JSON 是 **TapHound field-skills 原生的 impact / oracle 输入**。它们定义要执行的验收，不包含真机结果，不是 Core Journey，不修改已完成的 case。完整步骤与自动/人工边界见 [真机验收文档](../../../docs/testing/live-acceptance.md)。

兼容依据：TapHound `main@7b91c86ca463a92ec97f2df27011649e50c8c38d`，`tap-check` skill metadata `3.13-copy-ready`。复用其 feedback journal、APK 身份校验、三门禁和结果导出，不在 VocalLab 复制这些实现。

## 文件

| 文件 | 用途 |
| --- | --- |
| `impact-plan.json` | Gemini 主验收目标、十项关联回归、七组原有单测、证据限制 |
| `oracle-review.json` | 每项期望的需求与源码依据；`supported` 表示期望有依据，不表示测试通过 |
| `collect.sh` | 将已有 Python collector 输出放入 journal 提供的 `TAPHOUND_EVIDENCE_DIR/live`；兼容 Mac Bash 3.2 |
| `validate.mjs` | 调用实际安装的 TapHound validator 验证两份 JSON，不访问真机、不创建 finished case |
| `scenario-results.template.json` | v2 回归断言草稿，默认全部 `blocked`、`actual=null`；不能直接作为通过结果 |
| `observed.template.json` | 每项原始测量、人工/设备/单测来源及证据哈希的待填写模板 |
| `observations.mjs` | 在真实 open case 的既有 Attempt 内创建 blocked 草稿；只验证证据一致性，不执行 gate/finish，不把勾选转换为自动证明 |
| `observations.test.mjs` | 无设备的合成 fixture 测试：操作符变更、目标 testcase 跳过/失败/错类、证据篡改、finished case 等必须拒绝 |

## 1. 校验模板

```bash
node testing/live/taphound/validate.mjs --taphound-root /absolute/path/to/TapHound
```

只有模板解析和引用路径检查在此执行；命令的 `passed` 带有 `scope=host-template-validation-only`，不得作为产品或真机的 PASS。

要复核观测校验器的拒绝行为，可运行以下纯宿主测试。它生成明确标注的临时合成 fixture，并在测试后删除；不会生成产品验收证据：

```bash
TAPHOUND_TEST_ROOT=/absolute/path/to/TapHound \
  node --test testing/live/taphound/observations.test.mjs
```

未提供 `TAPHOUND_TEST_ROOT` 时这组测试会 skipped，不能报告为通过。`observations.mjs` 的 JUnit 解析使用 Python 3 标准 XML 库，对被引用的具体 testcase 检查 class/name/跳过或失败节点，而非只看整个 suite 有至少一个通过。

## 2. 创建唯一 case

先阅读所安装 TapHound 的 `field-skills/tap-check/SKILL.md` 和共享 references。如果版本不同，先确认 schema 和 APK 校验行为。三个 field-skills 目录需要保持相邻。

```bash
# 从 VocalLab 项目根目录执行；把路径和 serial 替换为实际值。
JOURNAL='/absolute/path/to/TapHound/field-skills/taphound-flash/scripts/feedback.mjs'
SERIAL='<明确绑定的设备 serial>'
FB=".taphound/feedback/vocalab-live-$(date +%Y%m%d-%H%M%S)"
MANIFEST="$PWD/.taphound/build/live-preview/preview.json"
APK='/absolute/path/to/the-verified-preview.apk'

node "$JOURNAL" start --dir "$FB" --skill tap-check --device "$SERIAL" \
  --task 'Issue #100 与 PR #101：最新 main 的 Gemini Firebase Live 真机验收；人工项独立留证'
node "$JOURNAL" impact --dir "$FB" --file testing/live/taphound/impact-plan.json
node "$JOURNAL" discover --dir "$FB" --project "$PWD"
node "$JOURNAL" oracle --dir "$FB" --file testing/live/taphound/oracle-review.json
```

`APK` 必须来自该 manifest，且包含相同 SHA-256；不要拿任意同版本 APK 填入。将 preview manifest 和预检结果 `attach` 到本 case。主用例为 Gemini + Firebase；GPT 行为仅作为 `gpt-boundary` 回归。

## 3. 记录安装和采集

安装是准备动作，与业务断言分开：

```bash
node "$JOURNAL" exec --dir "$FB" --phase install \
  --device "$SERIAL" --package im.kaiye.vocalab \
  --oracle-file scripts/live_acceptance.py --oracle-file scripts/live_preview.py \
  -- python3 scripts/live_acceptance.py install --serial "$SERIAL" --manifest "$MANIFEST" \
    --out "$FB/install"
```

每次设备验证传显式 `--device`、`--package` 和 `--apk`，TapHound 在执行前比较本地与安装 APK。摘要不可取或不相符时，该 attempt 为 INCONCLUSIVE，不得跳过检查。脚本只采集，实际话音及页面操作按 runbook 完成：

```bash
node "$JOURNAL" exec --dir "$FB" --phase target-validation \
  --label gemini-five-minute-capture \
  --device "$SERIAL" --package im.kaiye.vocalab --apk "$APK" \
  --require-logcat \
  --oracle-file scripts/live_acceptance.py \
  --oracle-file scripts/live_preview.py \
  --oracle-file testing/live/taphound/collect.sh \
  -- bash testing/live/taphound/collect.sh "$SERIAL" "$MANIFEST" 480 10
```

从命令返回值取得实际 Attempt ID，不预设一定是 `001`。本次 run 位于 `attempts/<实际 ID>/evidence/live/`。所有失败、重试和连接阻塞都保留。使用 `mark` 和 `confirm` 向这个 run 写入真实观测及其证据，引用当前 run，不能复制上一次的“通过”。随后通过 journal `event` 说明新增的人为确认和来源。

`collect` 成功只说明采集命令完成；**即使 exit 0，也不能立即写 target PASS**。每个必要的语音/语义/费用/Integrity 项都需要相应证据。显式检查完整报告：

```bash
RUN='<本次实际 attempts/NNN/evidence/live 的路径>'
node "$JOURNAL" exec --dir "$FB" --phase target-validation \
  --label evaluate-complete-live-evidence \
  --oracle-file scripts/live_acceptance.py \
  -- python3 scripts/live_acceptance.py report --run "$RUN" --require-complete
```

这个命令验证已保存的证据集合，属于报告评估；它不重新执行真机对话。完整报告也不自动满足十项关联回归。审阅者还要核对人工文件是否确实来自同一次会话，文件 hash 一致只能证明字节一致，不能证明内容真实。

Python 报告只使用原始采集窗口内、同一安装身份且原始 UI XML 哈希完整的样本。后续 snapshot 属于 supplemental，不能补足主会话跨度或拼接另一会话的复盘；完整延迟资料至少包括 5 个首音和 3 个打断的录制标注。缺项仍会阻塞完整性检查。

TapHound `feedback.mjs run` 的 Flash runner 会重新启动应用，不能在一段正在测量的 Live 会话中插入它，否则会扰动主流程。需要全自动导航时，先用所选 UI backend 实际观察并冻结完整入口步骤；本次不从源码虚构可回放 Journey。

## 4. 现有单测和关联回归

按 runbook 中的七类精确测试运行。用 `feedback.mjs exec` 包住真实 Gradle 命令，并把七份实际测试源码都作为 `--oracle-file`。不要用一个新建的简单测试代替已有相关测试。

```bash
node "$JOURNAL" exec --dir "$FB" --phase existing-tests --label existing-live-tests \
  --oracle-file scripts/live_acceptance.py \
  --oracle-file app/src/test/java/im/kaiye/vocalab/ui/LiveDialogueControllerTest.kt \
  --oracle-file app/src/test/java/im/kaiye/vocalab/data/ai/LiveDialogueLogicTest.kt \
  --oracle-file app/src/test/java/im/kaiye/vocalab/core/MonthlyCostCapTest.kt \
  --oracle-file app/src/test/java/im/kaiye/vocalab/data/firestore/UsageLogRecorderTest.kt \
  --oracle-file app/src/test/java/im/kaiye/vocalab/ui/DialogueServiceContractTest.kt \
  --oracle-file app/src/test/java/im/kaiye/vocalab/ui/DialogueSubmissionTest.kt \
  --oracle-file app/src/test/java/im/kaiye/vocalab/data/ai/DirectGeminiRestClientRelayTest.kt \
  -- python3 scripts/live_acceptance.py unit --out "$FB/unit"
```

`existing-tests PASS` 需要本次执行生成的七份 fresh JUnit XML；报告未生成、过期、零执行、全跳过或失败都不能通过。标记的 `--test` ID 必须涵盖 `impact-plan.json` 所有 required 项。

| 回归 ID | 主要证据 | 未覆盖时 |
| --- | --- | --- |
| `route-guard` | 原有 controller test + 真机非 Firebase 拒绝后恢复 | 真机与单测分别列状态 |
| `restart-after-end` | 原有 controller test + 独立真机重开/结束 | 不能用五分钟主流程中的一次启动替代 |
| `cancel-connecting` | 独立真机取消/迟到连接观察 | 现有测试不直接证明这一路径；缺实测保持 INCONCLUSIVE |
| `leave-releases-mic` | 独立真机页面返回与实际录音器可用 | 仅 fake handle.close 不够 |
| `duration-cap` | 原有缩短 cap 的单测 + 独立真实 600 秒场景 | 单测证明控制器分支，真机边界另列 |
| `fallback-double-failure` | 原有假 connector 单测，真实条件发生时补 field 证据 | 不断网冒充“备用成功” |
| `cost-cap-block` | 原有 T45 单测 + 专用测试账号的正数上限场景 | 未构造真实上限不假称 field 通过 |
| `review-failure-isolated` | 原有 controller 单测 + 真实失败/重试可发生时留证 | 单元范围清楚标注 |
| `gpt-boundary` | 已有 GPT branch test，支持非 Firebase 路线及 usage cost=0 | cap=0 会被规范化，不能声称真实超预算已验；不用 GPT PASS 替代 Gemini 主验收 |
| `legacy-turn-based` | 原有 service/submission/relay 测试 + 离开 Live 后实际录音提交及 TTS 听音 | 原路径不可用则记录回归失败 |

回归使用独立 Attempt。引用真正覆盖场景的测试报告可以支持对应的**单元范围**，却不能悄悄覆盖需要真实声音的场景。`scenario-results.json` 如使用自定义脚本，必须满足 TapHound v2 的 measured-assertion + 独立 JSON observation 规则；不能把人工勾选一律改写成自动测量。本交付没有生成这种假报告。

原生 regression gate 即使附 JUnit，也要求每一个 scenario ID 出现在真实冻结 plan 的 `scenarioChecks`，或该 Attempt 的 `evidence/scenario-results.json` v2 中；只有 `--scenario` 字符串和一份测试成功 XML 不够。现场执行者须将**真正观测/执行的断言**逐项映射后再 gate。缺少这层映射应保持未完成，不放宽模板 required 场景。

### 为真实回归 Attempt 填写并校验 v2 观测

提供 `observations.mjs` 是为减少现场手写 schema 的错误。它不把 Python 报告的 `manualConfirmations` 自动变成 native `passed`：例如主会话“麦克风已释放”的勾选，不能证明另一次连接取消或页面返回后的资源行为。

先执行该回归并保留真实证据，取得该 Attempt ID。采集正常完成只是允许整理证据的前提，不代表业务通过。以下命令只接受已存在且 execution status 为 `passed` 的 open case Attempt，并拒绝覆盖任何已存在的观测文件：

```bash
ATTEMPT='<真正执行了这个场景的 Attempt ID>'
node testing/live/taphound/observations.mjs init \
  --feedback-dir "$FB" --attempt "$ATTEMPT" \
  --scenario leave-releases-mic
```

可以重复 `--scenario` 指定同一 Attempt 真正执行的多个场景。不能把多个不同会话泛称为同一次主验收。输出为该 Attempt 下的 `evidence/scenario-results.json` 和 `evidence/observed.json`，初始值全部是 **blocked/null/unverified**；这时原生回归 gate 会拒绝，`null` 不能被理解为测得 false。

操作者按实际记录填写两份文件：

1. 每个 assertion 的 `actual` 和 `measurements[assertionId]` 必须是同一个真实观测值，不能为满足 expected 而改变观测或 expected。
2. `provenance` 保留模板规定的 `scope`。真机项的 `kind` 仅可为 `human-attested` 或 `device-observation`，填写实际操作者、观察时间、观察/解析方法；单元项使用 `junit`，保留已锁定的测试类和 testcase。
3. 将原始证据放到**同一个 Attempt** 的 evidence 子目录，`sourceFiles` 填 `{"path":"attempts/<实际 ID>/evidence/<真实文件>","sha256":"<该文件实际 SHA-256>"}`。Mac 可用 `shasum -a 256 <文件>` 取摘要。声音/语义项的录音与人工观察记录都应保留；结果 JSON 不能作为自己的原始证据。
4. 仅当该场景所有真实断言都满足期望时将场景 `status` 改为 `passed`。未做的仍为 `blocked`，实际失败要保留失败事实，不修改成通过。原始证据不属于本 Attempt、原测试没有执行或只找到旧 XML 时保留阻塞。

再运行只读校验：

```bash
node testing/live/taphound/observations.mjs validate \
  --feedback-dir "$FB" --attempt "$ATTEMPT" \
  --taphound-root /absolute/path/to/TapHound
```

校验会检查固定断言集合、同 Attempt 路径、原始文件哈希、显式来源、单元测试的真实 testcase/计数/时间，并调用 TapHound 原生 `verifyCustomScenarioReport`。成功只输出 `ready-for-gate-review` / `evidence-consistency-only` 和要逐项附加的 `attachEvidence` 路径；**它不验证人工观察的真实性、不执行设备操作、不运行 gate/finish，也不证明整个 suite 完成。** 若来源是人工，它仍明确保留 `human-attested`。

之后用原生 `gate --gate regression` 引用实际 Attempts、全部 required scenario IDs 和工具列出的原始证据路径；单元支持的场景仍须额外提供原生 `--test-report`。不同 Attempt 的映射可以一起引用，target Attempt 不可重复用作 regression。添加观测文件的动作和来源应在 journal 记一条 event。若 case 已 finished，工具拒绝继续写或校验，需创建新 case。

## 5. 门禁与结果

只有审阅者确认真实断言及证据齐全时，才调用原生 gate。示意参数中的 Attempt ID、证据路径、test/scenario ID 都必须来自实际 case：

```bash
node "$JOURNAL" gate --dir "$FB" --gate target --status PASS \
  --attempt '<真正成功的主流程采集 Attempt ID>' \
  --attempt '<完整证据评估 Attempt ID>' \
  --evidence '<主流程 Attempt 内的实际报告路径>' \
  --evidence '<主流程 Attempt 内的人工证据路径>' \
  --summary '填写本次实际验证范围和人工确认来源'
```

对各个必要证据重复 `--evidence`，将报告引用的原始证据和人工附件明确纳入归档。TapHound 的 coverage 记录是 Agent-attested，不是机器读懂声音后的认证。可用原生 `event --type assertion-evaluated` 将 oracle expectation ID 与实际证据关联；`--strength proxy` 不能替代关键项的直接/组合证据。

同样记录 `existing-tests` 与 `regression`。完整 PASS 要求：三门禁均完整、所有 required 场景得到相应强度的证据、没有未覆盖的关键风险、Git HEAD/工作树/Oracle/Impact 没有在门禁后改变。报告评估完成但回归没做时，仍不能 `finish PASS`。

如果没有真机或关键证据未完成：

```bash
node "$JOURNAL" event --dir "$FB" --type verification-gap \
  --summary '填写实际未覆盖项及原因，例如真机未连接、回退条件未出现或没有服务端 App Check 证据'
node "$JOURNAL" export --dir "$FB"
```

可以保留 open case 待完成，或者以真实 `BLOCKED` / `INCONCLUSIVE` 终结。**finished case 不可修改**：后续补证据、换 APK、更新 HEAD、修正 oracle 都要新建唯一 case，并引用前一个 case。不要改写旧 `summary.md`、gate、ZIP 或 `check-result.json`。

仅在有真实 `review.md` 附件、最终 `finish` 已成功且本 case 拥有最终验收时，才调用原生：

```bash
node "$JOURNAL" write-check-result --dir "$FB" --review-file '<真实 review.md 绝对路径>'
```

该命令由 TapHound 生成 schemaVersion 1 的结果及证据引用。本交付不预制 check-result，也不手写 `passed`。最终向用户提供真实 `feedback.zip` 路径，检查其归档状态与遗漏，分享前审阅日志、截图和转写中的私密内容。
