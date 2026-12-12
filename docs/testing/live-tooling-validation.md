# Live 验收工具交付验证记录

记录日期：2026-12-12，上海时间。**这是一份工具验证记录，不是 Android 真机验收结果。**

## 基线与范围

- 被测应用源码基线：[main `003b4b39cbd92dc059d4d07f1c1f576bec96c454`](https://github.com/caikaidev/VocalLab/commit/003b4b39cbd92dc059d4d07f1c1f576bec96c454)。包含 [PR #101](https://github.com/caikaidev/VocalLab/pull/101)、GPT Live #102，以及工作期间新合入的 #103。
- 需求依据：[Issue #100](https://github.com/caikaidev/VocalLab/issues/100)。主流程固定 Gemini + Firebase；GPT 不替代该验收。
- TapHound 兼容基线：`7b91c86ca463a92ec97f2df27011649e50c8c38d` 的 field-skills。
- 本次只增加脚本、测试用例、证据模板和说明，并忽略本地证据/缓存目录。App 源码、SDK 依赖、签名与原工作流没有修改。

## 实际执行过的校验

在 Linux 宿主执行，使用 Python 标准库、Node.js、Bash。没有连接 Mac 或 Android。

| 检查 | 实际结果 | 结论范围 |
| --- | --- | --- |
| Python 工具测试 | 65 个通过，0 失败 | 合成 fixture / mock；包含 preview 来源、错误包/签名、空证据、跨 run、单会话、原始 XML 哈希、人工确认、延迟样本、既有测试结果的归因与新鲜度 |
| Node observation 测试 | 9 个通过，0 skipped | 合成宿主 fixture；默认 blocked、固定期望/操作符、指定 JUnit testcase、本地证据摘要、finished case 保护 |
| TapHound 原生输入校验 | 通过 | 17 个 expectation、10 项 required 回归、7 组 required 既有测试；不证明需求已通过 |
| Python 编译、Bash 语法、Git whitespace | 通过 | 语法与差异卫生；没有宣称已在 macOS 执行 |
| 真实 GitHub run 元数据的负向校验 | 正确拒绝 run `48977972526` | preview 步骤被跳过、artifact 为 `release-assets-*`；这是正式 release，不能被误认成 preview |
| 既有 Android 单测入口 | `blocked` | 检测到缺少 Android SDK 后停止；**没有运行项目 JUnit/Robolectric 测试** |

可复现工具测试：

```bash
python3 -m unittest discover -s scripts/tests

TAPHOUND_TEST_ROOT=/absolute/path/to/TapHound \
  node --test testing/live/taphound/observations.test.mjs

node testing/live/taphound/validate.mjs \
  --taphound-root /absolute/path/to/TapHound

bash -n testing/live/taphound/collect.sh
git diff --check
```

这 74 个宿主测试不能作为下面 7 类 App 测试通过的证据。`unit` 将复用已有 `LiveDialogueControllerTest`、`LiveDialogueLogicTest`、`MonthlyCostCapTest`、`UsageLogRecorderTest`、`DialogueServiceContractTest`、`DialogueSubmissionTest`、`DirectGeminiRestClientRelayTest`，当前源码合计 39 个 `@Test`。执行时必须产生本轮 fresh XML，不能借用缓存结果。

## 尚未执行的事项

| 项目 | 当前状态 |
| --- | --- |
| 在 Mac 上实际运行命令 | 未执行 |
| 下载并验签当前 main 对应的 preview APK | 未执行 |
| Android 安装、五分钟以上双向对话、打断、真机回退 | 未执行 |
| 转写及真实表达问题复盘 | 未执行 |
| 实际声学延迟、费用明细及 T45 阻断 | 未执行 |
| 麦克风正常释放、取消/离页/十分钟边界 | 未执行 |
| 服务端 Play Integrity / App Check 有效请求 | 未执行 |
| TapHound 真机三门禁、finished case、check-result | 未创建 |

没有生成虚假的设备 ID、通过截图、声学样本、账单或 App Check verdict。测试 fixture 的合成结果仅存在临时测试目录，不能作为真实验收附件。

## 已核对的签名工作流来源

- 旧提交 `2e4fc480...` 的 [run 48939419136](https://github.com/caikaidev/VocalLab/actions/runs/48939419136) 有 signed preview，但不是最新应用基线。
- 新提交 `003b4b39...` 的 [run 48977972526](https://github.com/caikaidev/VocalLab/actions/runs/48977972526) 成功，实际为正式 release：preview upload/summary skipped，formal staging/publish success，artifact 为 `release-assets-48977972526-1`。
- 截至本次核查，尚未确认同 `003b4b39...` 的有效 preview。用现有工作流显式 `mode=preview` 构建后再执行 `fetch`。工具不会把“workflow 成功”直接当作“正确 preview 已就绪”。

## 源码审查发现的待验证边界

1. **Home/锁屏释放没有完整保证。** 当前停止主要在显式退出/页面 dispose；Home 或锁屏不一定触发同一路径。必须实测，不能把正常结束按钮通过扩写为全部后台行为通过。
2. **ACTIVE/ENDED 是 UI 状态。** ACTIVE 未完整映射运行中断线；ENDED 早于异步 handle close。脚本不将二者作为音频持续或释放的充分证明。
3. **T45 是准入检查，Live 成本是估算。** 不承诺通话中达到金额上限即时停止；复盘另有费用记录，不能把两条合法 usage 误判为重复记账。
4. **既有时长单测有零时钟哨兵风险。** 测试使用从 0 开始的 scheduler 时间，而控制器对 `sessionStartedAtMillis <= 0` 返回旧 elapsed；这可能影响该测试的 cap 路径。当前缺 SDK，未执行，不能写成已复现的产品 bug，也没有修改测试来获得绿色结果。
5. **GPT 的 cap=0 测试不代表真实超额测试。** 非正上限会规范化为默认值。已有 test 能支持实际执行的路线/零成本断言，不得扩写为已经构造并验证了真实超预算环境。
6. **#103 的真实 TTS 前缀需听音。** 既有 relay 单测是请求合约证据；生产播报是否读出指令前缀，已列入原回合制的人工回归。

现场步骤与结果规则见 [live-acceptance.md](live-acceptance.md)；TapHound journal 与同 Attempt 的证据映射见 [TapHound 用例说明](../../testing/live/taphound/README.md)。
