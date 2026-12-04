# T01+T02+T03 规格：教材数据化 + 新教材入库 + 对话提示词收紧

执行人：agy（开发 Agent）。评审：Muse。仓库：caikaidev/VocalLab（Android / Kotlin / Jetpack Compose）。

## 背景
App 现有内置教材是通用语境（咖啡点单、酒店入住等），与用户的雅思 Academic + 工作英语学习计划无关。本票把教材改为数据驱动，并换成计划内教材，同时把对话纠错口径对齐学习主线。

## 任务 1（T01）：教材数据化
- 新建 `app/src/main/assets/curriculum.json`，结构与现有数据类一一对应：
  `{ "phrases": [ {id, level, titleZh, englishText, chineseMeaning, ipaUs, ipaUk, focusHintZh} ], "scenarios": [ {id, titleZh, subtitleZh, roleDescription, openingLineEn, openingLineZh, difficultyLabel, starterHints[]} ] }`
  其中 level 用枚举名：ANCHOR / WORK / IELTS（见任务 2 的枚举改名）。
- `CurriculumCatalog` 改为：`object CurriculumCatalog { var phrases: List<PracticePhrase>; var scenarios: List<DialogueScenario>; fun load(context: Context) }`。load() 用 org.json（项目已在用，不新增任何依赖）读 assets/curriculum.json 解析填充；解析失败或未调用 load 时，phrases/scenarios 退回一份最小应急内容（2 句跟读 + 1 个情景即可，不要保留旧的 9 句/6 情景全量硬编码）。
- 在 `MainActivity` 里、ViewModel 创建之前调用 `CurriculumCatalog.load(appContext)`（MainActivity 已有 appContext）。
- UI 与 ViewModel 对 CurriculumCatalog.phrases / .scenarios 的现有引用方式保持不变。

## 任务 2（T02）：新教材 + 分组改名
- `PhraseLevel` 枚举改为：`ANCHOR("每日锚点")`、`WORK("工作表达")`、`IELTS("雅思口语")`；同步修改 VocaLabViewModel 的默认选中组（改为 ANCHOR）与 AccentStudioScreen 中对枚举的引用（含 testTag 用枚举名小写，会自动跟随）。
- curriculum.json 写入以下内容（旧内容全部下线）：
  跟读句（每句补齐 chineseMeaning、ipaUs、ipaUk、focusHintZh；IPA 按标准词典认真填写，美式为主）：
  - ANCHOR 每日锚点（id 前缀 anchor_）：
    1. We suggest that developers start by using LLM APIs directly: many patterns can be implemented in a few lines of code.
    2. If you do use a framework, ensure you understand the underlying code.
    3. Agents can handle sophisticated tasks, but their implementation is often straightforward.
    4. The key to success, as with any LLM features, is measuring performance and iterating on implementations.
  - WORK 工作表达（id 前缀 work_）：
    1. Yesterday I finished the structured output for the result file, and today I'm wiring it into the main flow.
    2. This pull request adds a fallback path, so if the result file is missing, the app shows a clear error instead of crashing.
    3. I'm blocked on the test data — the fixture doesn't cover the empty-result case yet.
    4. Could you take a look at this change? I mainly want a second pair of eyes on the error handling.
  - IELTS 雅思口语（id 前缀 ielts_）：
    1. I work as an Android developer, and I've been in this field for over six years.
    2. In my free time, I usually go to the gym or spend time with my family.
    3. I prefer studying in the morning, because my mind is clearer and the house is quiet.
    4. Learning English matters to me because it opens up more options in my career.
  情景（6 个，roleDescription 用英文写清角色与追问职责，openingLineEn/Zh、difficultyLabel、starterHints 按现有格式补齐）：
    1. say_one_thing「每天说清一件事」副标题「60–90 秒讲清一件事 + 一个追问」：教练给出话题，用户讲 60–90 秒，教练只追问一个问题。
    2. daily_standup「站会同步」：组长角色问进展并追问阻塞点。
    3. explain_pr「解释一个公开 PR」：同事评审者，预设追问包含 “What happens if the result file is missing?”
    4. code_review「代码评审讨论」：评审者围绕一个示例改动的错误处理讨论。
    5. ielts_part1「雅思口语 Part 1 基线」：考官角色，Work / Home / Free time / Study 四个话题。
    6. ielts_part2「雅思口语 Part 2 独白」：话题卡 “Describe a project you are proud of”，独白后一个追问。

## 任务 3（T03）：对话提示词收紧（只改 GeminiAiService 的 dialogueSystemPrompt）
- 每轮只给 1 条最影响理解的发音/表达提示；naturalAlternative 只在原说法影响理解时才给，否则留空字符串。
- 教练回复（coachReplyEn）每轮以恰好一个追问收尾。
- pronunciationSystemPrompt 与其他逻辑不动。

## 红线
- 不动 app/build.gradle.kts 的 signingConfigs、不动 Firebase/Auth/额度统计、不新增第三方依赖、不改包名与启动流程。
- 练习材料只用本规格给定的句子/情景，不得引入公司代码或内部材料。

## 验收
- curriculum.json 可被标准 JSON 解析器解析，含 12 条 phrases（ANCHOR/WORK/IELTS 各 4）与 6 条 scenarios，字段齐全。
- 代码中不再出现旧教材字符串（如 "oat milk latte"、"Cedar Roasters"、"hotel" 情景 id 等）。
- PhraseLevel 引用全局一致（编译期引用不断裂）：VocaLabModels、CurriculumCatalog、VocaLabViewModel、AccentStudioScreen 四处对齐。
- 完成后输出改动文件清单与每处改动摘要。
