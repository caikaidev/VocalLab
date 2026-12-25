---
name: verify
description: 在 VocalLab Android 开 PR、更新 PR、合并或发包前执行本地端到端验收，核对单测、Manifest、APK 三种签名和模拟器关键页，并贴出证据。
---

# VocalLab Android 验收

**Agent 必须亲自跑完、看图并贴结果。** 任一项失败、阻塞、跳过或缺证据，结论均为未通过。继续完成能独立执行的检查，修复后重跑受影响项。换提交、换包或改签名后不得沿用旧包的验收结果。

先记录 `git rev-parse HEAD` 和 `git status --short`。用 JDK 21，将 Android SDK 的 `platform-tools` 和所选 `build-tools/<版本>` 放入 PATH。以下命令在仓库根目录的同一临时 Bash 会话运行，保留退出码和日志。切勿贴出密钥、口令、用户信息或 Firebase 配置。

## 1. 本地单测与候选包

- [ ] 使用与 `.github/workflows/pr-build.yml` 一致的 Robolectric 参数，核对本轮 `app/build/test-results/testDebugUnitTest/TEST-*.xml` 的总数、失败、错误、跳过。零用例或未实际执行时用 `--rerun-tasks` 重跑。

```bash
set -eo pipefail
OUT=$(mktemp -d)
JAVA_TOOL_OPTIONS="--add-exports=java.base/jdk.internal.access=ALL-UNNAMED --add-opens=java.base/java.io=ALL-UNNAMED" \
  ./gradlew :app:testDebugUnitTest --stacktrace | tee "$OUT/unit.log"
```

- [ ] **合并前**可用一次性密钥跑真实 Release 构建，明确标为「仅本地合并验收，禁止分发」。下面的临时密钥仅用于此模式。缺少 Firebase 配置时可用 PR 工作流中的编译占位文件，保护已有文件，结束后清理自己生成的文件。

```bash
# 仅合并前执行，预览和正式发包跳过整个代码块
export KEYSTORE_PATH="$OUT/pr.jks" STORE_PASSWORD="$(openssl rand -hex 18)"
export KEY_PASSWORD="$STORE_PASSWORD"
keytool -genkeypair -keystore "$KEYSTORE_PATH" -alias upload -keyalg RSA -keysize 2048 \
  -storepass:env STORE_PASSWORD -keypass:env KEY_PASSWORD -validity 3 -dname CN=VocalLab-PR
EXPECTED=$(keytool -exportcert -keystore "$KEYSTORE_PATH" -alias upload \
  -storepass:env STORE_PASSWORD | shasum -a 256 | awk '{print $1}')
```

- [ ] **预览或正式发包**跳过上述临时密钥段。用已授权的真实 Firebase 配置和发布环境变量 `KEYSTORE_PATH`（绝对路径、别名 `upload`）、`STORE_PASSWORD`、`KEY_PASSWORD`。从受信的 `release-signing` 证书独立取得 SHA-256 赋给 `EXPECTED`，不可从待验 APK 反推。缺凭据就阻塞发包。

```bash
./gradlew :app:assembleRelease
APK=app/build/outputs/apk/release/app-release.apk
shasum -a 256 "$APK"
aapt2 dump xmltree "$APK" --file AndroidManifest.xml > "$OUT/manifest.txt"
bash .claude/skills/verify/scripts/check-apk.sh "$APK" "$EXPECTED" | tee "$OUT/sign.log"
```

## 2. 逐项核对同一个 APK

- [ ] 对照 `app/src/main/AndroidManifest.xml` 和 `app/build.gradle.kts` 读包内 Manifest。包名 `im.kaiye.vocalab`，版本名、版本号、minSdk 24、targetSdk 36 与候选配置一致，Release 未开启 debuggable。核对唯一 MAIN/LAUNCHER 为导出的 `.MainActivity`，`.data.audio.EarTrainingPlaybackService` 不导出且类型为 mediaPlayback（0x2）。
- [ ] 确认 INTERNET、RECORD_AUDIO、FOREGROUND_SERVICE、FOREGROUND_SERVICE_MEDIA_PLAYBACK、POST_NOTIFICATIONS、WAKE_LOCK 完整，解释合并后新增权限和对外组件，异常即失败。
- [ ] 检查脚本退出码为 0，贴出三行 `Verified using v1/v2/v3` 原文及证书比对结果。vivo 曾因签名不全拒装。与 `.github/workflows/release-apk.yml` 一致，先按 API 24 验证，再用 `apksigner verify --verbose --print-certs --min-sdk-version 23` 强制验证 V1。三项必须分别为 true，且证书指纹、META-INF 证书块、jarsigner、zipalign 都通过。Debug 包、Gradle 开关或单独的 `Verifies` 均不足以放行。

## 3. 模拟器装机与关键页

- [ ] 用 `adb devices -l` 选专用 ARM64 模拟器，记录序列号、API 和分辨率。确认启动完成且已解锁。显式设置 `SERIAL`，不要操作用户真机或清空已有数据。

```bash
P=im.kaiye.vocalab
adb -s "${SERIAL:?选择模拟器}" install -r "$APK"
adb -s "$SERIAL" shell am start -S -W -n "$P/.MainActivity"
# 等首屏稳定后
adb -s "$SERIAL" shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity'
adb -s "$SERIAL" shell pidof "$P"
adb -s "$SERIAL" exec-out screencap -p > "$OUT/release-start.png"
adb -s "$SERIAL" logcat -b crash -d
```

- [ ] 确认安装 Success、启动 Status ok、MainActivity 保持前台、无本轮崩溃或 ANR，打开首屏截图确认渲染正常。登录页只能证明冷启动。
- [ ] 实际进入「口音私教」→「磨耳朵」→「每日精听」，检查跟读录音按钮、切换精听、打开篇库及进入对照页。每页稳定后用 `adb -s "$SERIAL" exec-out screencap -p` 分别保存 PNG。改到情景对话、复习、设置等页面时也要走通并截图。逐张看图，确认内容、选中态和操作入口正确，无白屏、意外遮挡或布局截断。
- [ ] 发包须在签名候选包上走通上述路径。仅合并前若无登录态，可在同提交的 Debug 包上用仓库已有 Compose 测试进入登录后的界面，单列截图来源。用干净的测试模拟器 `UI_SERIAL`（签名不同，可复用仅为本轮创建且已卸载临时包的模拟器），保留上面的 Release 装机、冷启动和首屏检查。不要用占位配置声称云服务已验证。

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb -s "${UI_SERIAL:?选择测试模拟器}" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$UI_SERIAL" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "$UI_SERIAL" shell am instrument -w \
  -e class "$P.HomeButtonsVisualVerificationTest,$P.DailyPassageVisualVerificationTest" \
  "$P.test/androidx.test.runner.AndroidJUnitRunner" | tee "$OUT/ui.log"
for shots in home-buttons-shots vocal-daily-shots; do
  adb -s "$UI_SERIAL" pull "/sdcard/Android/data/$P/files/$shots" "$OUT/"
done
grep -Fx 'OK (2 tests)' "$OUT/ui.log"
```

使用测试路径时必须看到 `OK (2 tests)`。ADB 退出码为 0 也可能有断言失败。检查本次输出和新生成的截图，失败时保留堆栈与现场，不能用旧图或部分截图替代成功。

## 4. 贴出结果再放行

在回复或验收报告中逐项填写，附实际命令、关键输出及可访问的证据路径。保存证据后清理临时密钥和临时签名包，勿提交本地配置、APK 或截图。

| 项目 | 必贴证据 |
| --- | --- |
| 范围 | 合并 / 预览 / 正式，提交、变体、APK SHA-256、配置类型 |
| 单测 | 用例总数、失败、错误、跳过、报告路径 |
| Manifest | 包名、版本、SDK、入口、服务、权限与导出差异 |
| 签名 | 三行原文、证书来源及指纹匹配、证书块和对齐检查 |
| 模拟器 | 设备、安装与冷启动输出、前台与崩溃检查、各页截图和观察 |
| 结论 | 通过 / 未通过，列出失败、阻塞项与复测结果 |

**仅当上述本地检查全部通过并贴出结果后**，才可按用户授权触发 CI 或发包。对 `main` 开 PR、向已有 PR 推送都会触发 `pr-build.yml`，本地验收须在这些动作之前完成。合并前核实最新提交的必需 CI 已绿。推送 `v*` 标签或手动运行 `release-apk.yml`（默认 release）会发布，验收本身不授权合并、打标签或发布。云端重建的 APK 还要核对对应提交、正式证书和三种签名结果。
