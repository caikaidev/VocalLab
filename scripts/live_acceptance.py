#!/usr/bin/env python3
"""VocalLab signed-preview field evidence. Python 3.9+, macOS/Linux, no pip packages.

Collection is not acceptance. No audio is synthesized and no conversation is started
automatically. Human attestations remain human evidence, even when complete.
"""
from __future__ import annotations

import argparse
import contextlib
import datetime as dt
import fcntl
import hashlib
import json
import math
import os
from pathlib import Path
import platform
import re
import shutil
import statistics
import subprocess
import sys
import tempfile
import threading
import time
import uuid
import xml.etree.ElementTree as ET

PACKAGE = "im.kaiye.vocalab"
ROOT = Path(__file__).resolve().parents[1]
MODELS = ("gemini-3.8-live", "gemini-3.1-flash-live-preview")
MANUAL_ITEMS = {
    "audio_continuity": "同一 Gemini 会话超过 5 分钟，持续双向音频，无断线/假 ACTIVE",
    "barge_in": "AI 正在说话时打断至少 3 次，停止旧回复并回应新内容",
    "model_fallback": "真实主模型失败后的回退成功；未触发时保留 blocked",
    "transcript_quality": "用户/模型转写与真实发言一致，中英混说可核对",
    "review_quality": "至少指出一处本次真实表达问题，原句和自然表达可核对",
    "latency": "同一含双向声音的录制上标注首音/打断时延，注明样本和接受标准",
    "cost_accounting": "本次 Live 估算账目与时长/实际模型一致；复盘单独记账",
    "cost_guard": "已有真实花费后设较小正数上限，新 Gemini 会话被拒绝，恢复原值",
    "mic_release": "结束/取消/离页后的麦克风释放，经系统观测和另一录音入口交叉确认",
    "play_integrity": "同一包/签名/时间窗口的 Firebase 有效请求和 enforcement 证据",
}
TEST_CLASSES = (
    "im.kaiye.vocalab.ui.LiveDialogueControllerTest",
    "im.kaiye.vocalab.data.ai.LiveDialogueLogicTest",
    "im.kaiye.vocalab.core.MonthlyCostCapTest",
    "im.kaiye.vocalab.data.firestore.UsageLogRecorderTest",
    "im.kaiye.vocalab.ui.DialogueServiceContractTest",
    "im.kaiye.vocalab.ui.DialogueSubmissionTest",
    "im.kaiye.vocalab.data.ai.DirectGeminiRestClientRelayTest",
)


class CheckError(RuntimeError):
    pass


def utc_now():
    return dt.datetime.now(dt.timezone.utc).isoformat()


def sha256(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def read_json(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def write_json(path, obj):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + "." + uuid.uuid4().hex + ".tmp")
    tmp.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    tmp.replace(path)


def append_json(path, obj):
    with Path(path).open("a", encoding="utf-8") as stream:
        fcntl.flock(stream, fcntl.LOCK_EX)
        stream.write(json.dumps(obj, ensure_ascii=False) + "\n")
        stream.flush()


def read_jsonl(path):
    if not Path(path).exists():
        return []
    with Path(path).open(encoding="utf-8") as stream:
        fcntl.flock(stream, fcntl.LOCK_SH)
        return [json.loads(line) for line in stream if line.strip()]


def redact(value):
    value = re.sub(r"(?i)(Bearer\s+)[^\s\"']+", r"\1[REDACTED]", value)
    value = re.sub(r"\b(?:AIza[\w-]{20,}|(?:sk|ek)_[A-Za-z0-9_-]{12,})\b", "[REDACTED]", value)
    value = re.sub(r"(?i)([?&](?:key|token|api_key|apikey|access_token|auth)=)[^&\s\"']+", r"\1[REDACTED]", value)
    value = re.sub(r"\beyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\b", "[REDACTED_JWT]", value)
    return value


def command(argv, timeout=30, check=True, binary=False, cwd=None, env=None):
    try:
        result = subprocess.run([str(x) for x in argv], stdout=subprocess.PIPE,
                                stderr=subprocess.PIPE, timeout=timeout, cwd=cwd, env=env)
    except (OSError, subprocess.TimeoutExpired) as error:
        raise CheckError(str(error)) from error
    if check and result.returncode:
        detail = redact(result.stderr.decode(errors="replace") + result.stdout.decode(errors="replace"))
        raise CheckError(f"{Path(str(argv[0])).name} exit {result.returncode}: {detail[:2000]}")
    return result.stdout if binary else result.stdout.decode(errors="replace")


def sdk_root():
    for candidate in (os.getenv("ANDROID_SDK_ROOT"), os.getenv("ANDROID_HOME"),
                      str(Path.home() / "Library/Android/sdk"), str(Path.home() / "Android/Sdk")):
        if candidate and Path(candidate).is_dir():
            return Path(candidate)
    return None


def adb_path(explicit=None):
    found = explicit or shutil.which("adb")
    if not found and sdk_root():
        found = str(sdk_root() / "platform-tools/adb")
    if not found or not Path(found).is_file():
        raise CheckError("未找到 adb；安装 Android SDK Platform-Tools，设置 PATH 或 --adb。")
    return str(Path(found).resolve())


class Device:
    def __init__(self, serial, adb=None):
        if not serial or serial.startswith("-") or any(c.isspace() for c in serial):
            raise CheckError("必须显式指定有效 --serial，禁止默认任选设备。")
        self.serial, self.adb = serial, adb_path(adb)
        self.check_online()

    def call(self, *args, **kwargs):
        return command([self.adb, "-s", self.serial, *args], **kwargs)

    def check_online(self):
        if self.call("get-state").strip() != "device":
            raise CheckError("设备不在线或未授权；请在手机上确认 USB 调试。")

    def metadata(self):
        props = {}
        for name in ("ro.product.manufacturer", "ro.product.model", "ro.build.version.release",
                     "ro.build.version.sdk", "ro.kernel.qemu", "ro.boot.qemu"):
            props[name] = self.call("shell", "getprop", name).strip()
        gms = self.call("shell", "pm", "path", "com.google.android.gms", check=False).strip()
        props["gmsInstalled"] = gms.startswith("package:")
        props["serial"] = self.serial
        props["physicalDevicePrecheck"] = not (
            self.serial.startswith("emulator-") or props["ro.kernel.qemu"] == "1" or props["ro.boot.qemu"] == "1")
        return props

    def pid(self):
        result = self.call("shell", "pidof", PACKAGE, check=False).strip().split()
        if len(result) != 1 or not result[0].isdigit():
            return None
        return int(result[0])

    def package_identity(self):
        paths = self.call("shell", "pm", "path", PACKAGE).strip().splitlines()
        dump = self.call("shell", "dumpsys", "package", PACKAGE)
        fields = [line.strip() for line in dump.splitlines() if re.match(
            r"\s*(versionCode=|versionName=|firstInstallTime=|lastUpdateTime=|userId=)", line)]
        if len(paths) != 1 or not paths[0].startswith("package:/data/app/") or not fields:
            raise CheckError("无法确定当前单 APK 的安装身份。")
        payload = "\n".join(paths + fields)
        return {"path": paths[0][len("package:"):], "fields": fields,
                "fingerprint": hashlib.sha256(payload.encode()).hexdigest()}

    @contextlib.contextmanager
    def ui_lock(self):
        key = hashlib.sha256(self.serial.encode()).hexdigest()[:20]
        with (Path(tempfile.gettempdir()) / f"vocalab-live-ui-{key}.lock").open("a") as stream:
            fcntl.flock(stream, fcntl.LOCK_EX)
            yield

    def ui_xml(self):
        with self.ui_lock():
            return self._ui_xml_locked()

    def _ui_xml_locked(self):
        remote = "/data/local/tmp/vocalab-live-" + uuid.uuid4().hex + ".xml"
        try:
            self.call("shell", "uiautomator", "dump", remote, timeout=20)
            content = self.call("exec-out", "cat", remote, timeout=10)
            ET.fromstring(content)
            return content
        except ET.ParseError as error:
            raise CheckError("UI 树不可读；不能用空树证明通过。") from error
        finally:
            self.call("shell", "rm", "-f", remote, check=False, timeout=5)

    def tap_label(self, label, field):
        with self.ui_lock():
            xml = self._ui_xml_locked()
            x, y = unique_tap_point(xml, label, field)
            self.call("shell", "input", "tap", str(x), str(y))
            return [x, y]


def load_manifest(path):
    manifest = read_json(path)
    if manifest.get("schemaVersion") != 1:
        raise CheckError("preview manifest schemaVersion 不受支持。")
    required = ("apkPath", "apkSha256", "certSha256", "headSha", "versionName", "versionCode")
    if manifest.get("kind") != "signed-preview" or manifest.get("packageName") != PACKAGE:
        raise CheckError("需要 live_preview.py fetch 生成的 signed-preview manifest。local-apk-only 不可替代。")
    if any(not manifest.get(k) for k in required) or manifest.get("debuggable") is not False:
        raise CheckError("preview manifest 不完整或 APK 为 debuggable。")
    if not re.fullmatch(r"[0-9a-f]{40}", manifest["headSha"]):
        raise CheckError("manifest 必须绑定完整 Git SHA。")
    for name in ("apkSha256", "certSha256"):
        if not re.fullmatch(r"[0-9a-f]{64}", manifest[name]):
            raise CheckError(f"manifest {name} 无效。")
    github = manifest.get("github", {})
    consistent = (github.get("repository") == "caikaidev/VocalLab" and github.get("headSha") == manifest["headSha"] and
                  github.get("event") == "workflow_dispatch" and github.get("headBranch") == "main" and
                  github.get("workflowPath") == ".github/workflows/release-apk.yml")
    for key in ("runId", "runAttempt"):
        consistent = consistent and type(github.get(key)) is int and github[key] > 0
    expected_artifact = f"signed-preview-apk-{manifest['headSha']}-{github.get('runAttempt')}"
    consistent = consistent and github.get("artifactName") == expected_artifact
    if not consistent:
        raise CheckError("manifest 的仓库、head、workflow、run attempt 或 artifact 来源不一致。")
    workflow = ROOT / ".github/workflows/release-apk.yml"
    if not workflow.is_file() or manifest.get("workflowSha256") != sha256(workflow):
        raise CheckError("manifest 工作流摘要与此 checkout 不一致；按最新源码复核并重新 fetch。")
    if (not re.fullmatch(r"[0-9a-f]{64}", manifest.get("artifactArchiveSha256", "")) or
            manifest.get("githubArtifactDigestStatus") not in ("verified", "unavailable_from_github")):
        raise CheckError("manifest 缺少 artifact archive 的可核验摘要/状态。")
    apk = Path(manifest["apkPath"])
    if not apk.is_file() or sha256(apk) != manifest["apkSha256"]:
        raise CheckError("本地 APK 不存在或哈希已改变；重新 fetch，勿手工改 manifest。")
    return manifest


def verify_installed(device, manifest, destination):
    identity = device.package_identity()
    dest = Path(destination)
    dest.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="vocalab-installed-") as tmp:
        pulled = Path(tmp) / "base.apk"
        device.call("pull", identity["path"], str(pulled), timeout=120)
        actual = sha256(pulled)
    after = device.package_identity()
    if identity != after:
        raise CheckError("读取 APK 时安装身份发生变化，停止验收。")
    result = {"observedAt": utc_now(), "serial": device.serial, "packageName": PACKAGE,
              "installedApkSha256": actual, "expectedApkSha256": manifest["apkSha256"],
              "matchesPreview": actual == manifest["apkSha256"],
              "packageIdentityFingerprint": identity["fingerprint"], "packageIdentity": identity}
    write_json(dest / "installed-apk.json", result)
    if not result["matchesPreview"]:
        raise CheckError("设备中的 APK 与签名 preview 不同；未执行卸载、降级或清数据。")
    return result


def parse_ui(xml):
    root = ET.fromstring(xml)
    nodes = [node for node in root.iter("node") if node.get("package") == PACKAGE]
    texts = [n.get("text", "").strip() for n in nodes if n.get("text", "").strip()]
    descs = [n.get("content-desc", "").strip() for n in nodes if n.get("content-desc", "").strip()]
    all_values = texts + descs
    live = "实时对话" in texts and any("/ 10:00" in x for x in texts)
    state = None
    if live:
        if "结束实时对话" in descs or "实时对话中 · 点击结束并生成复盘" in texts:
            state = "ACTIVE"
        elif "取消连接" in descs:
            state = "CONNECTING"
        elif "会话已结束 · 可随时再次开始" in texts or "已结束" in texts:
            state = "ENDED"
        elif "连接未成功 · 可重试开始" in texts or "出错" in texts:
            state = "ERROR"
        elif "点击右侧按钮开始实时对话" in texts or "未开始" in texts:
            state = "IDLE"
    durations = []
    for text in texts:
        match = re.fullmatch(r"(?:已用 )?(\d{2}):(\d{2}) / 10:00", text)
        if match and int(match[2]) < 60:
            durations.append(60 * int(match[1]) + int(match[2]))
    models = [x for x in all_values if x in MODELS or x == "gpt-realtime-2.1"]
    return {"liveScreenVisible": live, "state": state,
            "durationSeconds": max(durations) if durations else None,
            "models": sorted(set(models)), "userTranscriptVisible": "我" in texts,
            "modelTranscriptVisible": "搭档" in texts,
            "reviewVisible": "本次对话复盘" in texts,
            "costEstimateVisible": any(x.startswith("估算用量：") for x in texts),
            "capEndVisible": any("已达到 10 分钟单次时长上限" in x for x in texts)}


def unique_tap_point(xml, label, field):
    root = ET.fromstring(xml)
    parents = {child: node for node in root.iter() for child in node}
    candidates = {}
    for node in root.iter("node"):
        if node.get("package") != PACKAGE or node.get(field) != label:
            continue
        target = node
        while target is not None and target.get("clickable") != "true":
            target = parents.get(target)
        if target is None or target.get("package") != PACKAGE or target.get("enabled") != "true":
            continue
        match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", target.get("bounds", ""))
        if not match:
            continue
        left, top, right, bottom = map(int, match.groups())
        if right > left and bottom > top:
            candidates[id(target)] = ((left + right) // 2, (top + bottom) // 2)
    points = list(candidates.values())
    if len(points) != 1:
        raise CheckError(f"标签 {label!r} 未唯一命中可点击节点（{len(points)} 个）；查看截图/树后重试。")
    return points[0]


def snapshot(device, run, audio=True, screenshot=True, scope="supplemental"):
    run = Path(run)
    meta = read_json(run / "run.json")
    stamp = f"{time.time_ns()}-{uuid.uuid4().hex[:6]}"
    folder = run / "snapshots" / stamp
    folder.mkdir(parents=True)
    observation = {"at": utc_now(), "monotonicNs": time.monotonic_ns(), "pid": device.pid(),
                   "evidenceDir": str(folder.relative_to(run)), "captureScope": scope, "errors": []}
    try:
        identity = device.package_identity()
        observation["packageIdentityFingerprint"] = identity["fingerprint"]
        observation["packageIdentityMatches"] = identity["fingerprint"] == meta["installedBefore"]["packageIdentityFingerprint"]
        if not observation["packageIdentityMatches"]:
            raise CheckError("采样时已安装 APK 身份变化；本次 UI 不计入主验收。")
        xml = device.ui_xml()
        ui_path = folder / "ui.xml"
        ui_path.write_text(redact(xml), encoding="utf-8")
        observation["uiEvidence"] = {"path": str(ui_path.relative_to(run)), "sha256": sha256(ui_path),
                                     "bytes": ui_path.stat().st_size}
        observation["ui"] = parse_ui(xml)
    except (CheckError, ET.ParseError) as error:
        observation["errors"].append(str(error))
    if screenshot:
        try:
            data = device.call("exec-out", "screencap", "-p", binary=True, timeout=15)
            if not data.startswith(b"\x89PNG\r\n\x1a\n"):
                raise CheckError("screencap 未返回 PNG。")
            (folder / "screen.png").write_bytes(data)
        except CheckError as error:
            observation["errors"].append(str(error))
    if audio:
        for filename, args in (("audio.txt", ("shell", "dumpsys", "audio")),
                               ("record-audio-appops.txt", ("shell", "cmd", "appops", "get", PACKAGE, "RECORD_AUDIO"))):
            try:
                content = device.call(*args, timeout=20)
                if not content.strip():
                    raise CheckError(filename + " 为空；音频占用状态未验证。")
                (folder / filename).write_text(redact(content), encoding="utf-8")
            except CheckError as error:
                observation["errors"].append(str(error))
    observation["captureFinishedAt"] = utc_now()
    observation["runId"] = meta["id"]
    append_json(run / "observations.jsonl", observation)
    return observation


def collect(args):
    manifest = load_manifest(args.manifest)
    run = Path(args.out).resolve()
    if run.exists():
        raise CheckError("输出目录已存在；每次会话/设备创建新目录，禁止覆盖证据。")
    if args.seconds < 1 or args.seconds > 1800 or not 3 <= args.interval <= 60:
        raise CheckError("seconds 范围 1..1800，interval 范围 3..60 秒。")
    device = Device(args.serial, args.adb)
    info = device.metadata()
    if not info["physicalDevicePrecheck"]:
        raise CheckError("这是模拟器，不能满足本套真机验收；请连接实体 Android 设备。")
    if device.pid() is None:
        raise CheckError("请先手动启动 VocaLab 并完成登录/设置，在开始实时对话前启动采集。")
    run.mkdir(parents=True, mode=0o700)
    manifest_copy = dict(manifest)
    write_json(run / "preview.json", manifest_copy)
    installation = verify_installed(device, manifest, run / "before")
    meta = {"schemaVersion": 1, "id": uuid.uuid4().hex, "startedAt": utc_now(),
            "serial": args.serial, "adb": device.adb, "device": info,
            "headSha": manifest["headSha"], "apkSha256": manifest["apkSha256"],
            "packageName": PACKAGE, "host": platform.platform(), "case": args.case,
            "secondsRequested": args.seconds, "intervalSeconds": args.interval,
            "installedBefore": installation, "collectionComplete": False,
            "realDeviceExecuted": True, "collectorSuccessIsAcceptance": False}
    write_json(run / "run.json", meta)
    pid = device.pid()
    if pid is None:
        raise CheckError("开始采集前目标进程已退出；请检查设备后创建新 run。")
    start = time.monotonic()
    meta["collectionStartedMonotonicNs"] = time.monotonic_ns()
    meta["initialPid"] = pid
    # Device time, not host time, bounds Logcat lines. No global logcat -c.
    device_log_start = device.call("shell", "date", "+%m-%d_%H:%M:%S.000").strip().replace("_", " ")
    if not re.fullmatch(r"\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.000", device_log_start):
        raise CheckError("设备时间不可读，无法限制 Logcat 窗口。")
    meta["logcatSinceDeviceTime"] = device_log_start
    write_json(run / "run.json", meta)
    process = subprocess.Popen([device.adb, "-s", device.serial, "logcat", "-v", "epoch", "-T", device_log_start,
                                f"--pid={pid}", "LiveDialogueController:V", "AppCheckInit:V",
                                "FirebaseAppCheck:W", "AndroidRuntime:E", "*:S"],
                               stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                               encoding="utf-8", errors="replace", bufsize=1)
    def log_reader():
        with (run / "logcat.txt").open("w", encoding="utf-8") as log:
            for line in process.stdout:
                log.write(redact(line))
                log.flush()
    thread = threading.Thread(target=log_reader, daemon=True)
    thread.start()
    print(f"采集目录：{run}\n现在可在手机上开始会话。采集完成不等于验收通过。", flush=True)
    next_sample, previous_audio, errors = start, start - 60, 0
    try:
        while time.monotonic() - start < args.seconds:
            if process.poll() is not None:
                meta["logcatExitedEarly"] = True
                raise CheckError("Logcat 提前退出；保留现有证据，不把缺日志视为通过。")
            now = time.monotonic()
            if now < next_sample:
                time.sleep(min(0.5, next_sample - now))
                continue
            audio = now - previous_audio >= 30
            item = snapshot(device, run, audio=audio, screenshot=audio, scope="collection")
            if audio:
                previous_audio = now
            errors = errors + 1 if not item.get("ui") else 0
            print(f"{int(now-start):>4}s pid={item['pid']} ui={item.get('ui', {}).get('state')} "
                  f"timer={item.get('ui', {}).get('durationSeconds')} errors={len(item['errors'])}", flush=True)
            if item["pid"] != pid:
                meta["processChanged"] = True
            if errors >= 3:
                raise CheckError("连续 3 次无法取得 UI 树；保留部分证据，采集已停止。")
            next_sample = max(next_sample + args.interval, time.monotonic())
        meta["collectionComplete"] = True
    except KeyboardInterrupt:
        meta["interrupted"] = True
        print("已中断采集，保留现有证据；不会强停 App。", flush=True)
    except CheckError as error:
        meta["collectorError"] = str(error)
    finally:
        meta["logcatWasRunningAtStop"] = process.poll() is None
        process.terminate()
        try:
            process.wait(timeout=5)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=5)
        thread.join(timeout=5)
        meta["logcatExitCode"] = process.returncode
        meta["finishedAt"] = utc_now()
        meta["collectedSeconds"] = round(time.monotonic() - start, 3)
        try:
            final = snapshot(device, run, audio=True, screenshot=True, scope="collection")
            if final.get("pid") != pid:
                meta["processChanged"] = True
            meta["installedAfter"] = verify_installed(device, manifest, run / "after")
        except CheckError as error:
            meta["finalEvidenceError"] = str(error)
        meta["collectionEndedMonotonicNs"] = time.monotonic_ns()
        write_json(run / "run.json", meta)
    generate_report(run)
    print("已生成 report.json / report.md。请按用例结束会话并检查麦克风；本工具不会自动结束通话。")
    return 0 if meta["collectionComplete"] and not meta.get("finalEvidenceError") and not meta.get("collectorError") else 2


def longest_active_span(observations, interval):
    segments, current = [], []
    for item in sorted(observations, key=lambda r: r.get("monotonicNs", 0)):
        ui = item.get("ui", {})
        valid = ui.get("state") == "ACTIVE" and isinstance(ui.get("durationSeconds"), int) and item.get("pid")
        if valid and current:
            previous = current[-1]
            gap = (item["monotonicNs"] - previous["monotonicNs"]) / 1e9
            valid_continuation = (0 <= gap <= max(45, interval * 3) and item["pid"] == previous["pid"] and
                                  ui["durationSeconds"] >= previous["ui"]["durationSeconds"])
            if not valid_continuation:
                segments.append(current)
                current = []
        if valid:
            current.append(item)
        elif current:
            segments.append(current)
            current = []
    if current:
        segments.append(current)
    spans = []
    for values in segments:
        wall = (values[-1]["monotonicNs"] - values[0]["monotonicNs"]) / 1e9
        timer = values[-1]["ui"]["durationSeconds"] - values[0]["ui"]["durationSeconds"]
        spans.append({"sampleCount": len(values), "wallSeconds": wall, "uiTimerAdvanceSeconds": timer,
                      "spanSeconds": min(wall, timer), "firstEvidence": values[0]["evidenceDir"],
                      "lastEvidence": values[-1]["evidenceDir"]})
    return max(spans, key=lambda x: x["spanSeconds"], default={"spanSeconds": 0, "sampleCount": 0})


def store_evidence(run, source):
    source = Path(source).resolve()
    if not source.is_file() or source.stat().st_size == 0:
        raise CheckError("人工确认必须引用存在且非空的真实证据文件。")
    digest = sha256(source)
    suffix = source.suffix if re.fullmatch(r"\.[A-Za-z0-9]{1,12}", source.suffix) else ".bin"
    target = Path(run) / "attachments" / (digest + suffix)
    target.parent.mkdir(exist_ok=True)
    if not target.exists():
        shutil.copyfile(source, target)
    return {"path": str(target.relative_to(run)), "sha256": digest, "bytes": target.stat().st_size}


def evidence_valid(run, evidence):
    try:
        root = Path(run).resolve()
        path = (root / evidence["path"]).resolve()
        path.relative_to(root)
        return path.is_file() and path.stat().st_size > 0 and sha256(path) == evidence["sha256"]
    except (KeyError, ValueError, OSError):
        return False


@contextlib.contextmanager
def run_lock(run, name="report"):
    with (Path(run) / ("." + name + ".lock")).open("a") as stream:
        fcntl.flock(stream, fcntl.LOCK_EX)
        yield


def confirm(args):
    run = Path(args.run).resolve()
    meta = read_json(run / "run.json")
    if not args.note.strip() or not args.observer.strip():
        raise CheckError("人工确认需要 --observer 和非空 --note。")
    if args.status == "passed" and not args.evidence:
        raise CheckError("passed 必须提供 --evidence；没有证据使用 blocked。")
    evidence = [store_evidence(run, source) for source in args.evidence or []]
    row = {"item": args.item, "status": args.status, "kind": "human-attested", "runId": meta["id"],
           "serial": meta["serial"], "apkSha256": meta["apkSha256"], "at": utc_now(),
           "observer": args.observer, "note": args.note, "evidence": evidence}
    append_json(run / "confirmations.jsonl", row)
    generate_report(run)
    print(f"已保存人工确认 {args.item}: {args.status}；此项不会被标成自动验证。")
    return 0


def timing_summary(rows, run):
    output = {}
    meta = read_json(Path(run) / "run.json")
    for kind in ("first_audio", "barge_in"):
        accepted, seen = [], set()
        for row in rows:
            key = row.get("sample")
            numbers = [row.get(k) for k in ("startMs", "endMs", "durationMs")]
            valid_numbers = all(isinstance(v, (int, float)) and not isinstance(v, bool) and math.isfinite(v) for v in numbers)
            if (row.get("kind") != kind or row.get("runId") != meta["id"] or not key or key in seen or
                    not valid_numbers or not 0 <= numbers[0] < numbers[1] or
                    not math.isclose(numbers[2], numbers[1] - numbers[0], abs_tol=1e-6) or
                    not evidence_valid(run, row.get("evidence", {}))):
                continue
            seen.add(key)
            accepted.append(row)
        values = sorted(r["durationMs"] for r in accepted)
        output[kind] = {"source": "human-annotated recording, not device telemetry", "samples": len(values),
                        "medianMs": statistics.median(values) if values else None,
                        "p95Ms": values[max(0, math.ceil(len(values) * .95) - 1)] if values else None,
                        "maxMs": max(values) if values else None}
    return output


def validated_observations(run, meta):
    start = meta.get("collectionStartedMonotonicNs")
    end = meta.get("collectionEndedMonotonicNs")
    if not isinstance(start, int) or not isinstance(end, int) or end < start:
        return [], ["采集窗口尚未完整关闭"]
    rows, rejected = [], []
    for item in read_jsonl(Path(run) / "observations.jsonl"):
        if item.get("captureScope") != "collection":
            continue
        timestamp = item.get("monotonicNs")
        valid = (item.get("runId") == meta["id"] and isinstance(timestamp, int) and start <= timestamp <= end and
                 item.get("packageIdentityFingerprint") == meta["installedBefore"].get("packageIdentityFingerprint") and
                 item.get("packageIdentityMatches") is True and evidence_valid(run, item.get("uiEvidence", {})))
        if not valid:
            rejected.append(item.get("evidenceDir", "unknown"))
            continue
        try:
            item = dict(item)
            item["ui"] = parse_ui((Path(run) / item["uiEvidence"]["path"]).read_text(encoding="utf-8"))
        except (OSError, ET.ParseError):
            rejected.append(item.get("evidenceDir", "unknown"))
            continue
        rows.append(item)
    return sorted(rows, key=lambda r: r["monotonicNs"]), rejected


def core_session(rows):
    """Bind evidence to one observed ACTIVE session; never combine two sessions."""
    active = [i for i, row in enumerate(rows) if row.get("ui", {}).get("state") == "ACTIVE"]
    if not active:
        return [], False
    first, last = active[0], active[-1]
    previous_timer = -1
    for row in rows[first:last+1]:
        ui = row.get("ui", {})
        timer = ui.get("durationSeconds")
        if ui.get("state") != "ACTIVE" or not isinstance(timer, int) or timer < previous_timer:
            return rows[first:], False
        previous_timer = timer
    # Old ENDED/review before first ACTIVE is excluded. A new connecting/start
    # after the session also blocks core completeness (use a new run).
    later = rows[last+1:]
    if any(r.get("ui", {}).get("state") in ("ACTIVE", "CONNECTING", "IDLE") for r in later):
        return rows[first:], False
    return rows[first:], True


def generate_report(run):
    with run_lock(run):
        return _generate_report_locked(run)


def _generate_report_locked(run):
    run = Path(run).resolve()
    meta = read_json(run / "run.json")
    rows, rejected = validated_observations(run, meta)
    session_rows, single_session = core_session(rows)
    span = longest_active_span(session_rows, meta["intervalSeconds"])
    observed_models = sorted({model for row in session_rows for model in row.get("ui", {}).get("models", [])})
    timings = timing_summary(read_jsonl(run / "timings.jsonl"), run)
    active_pids = {row.get("pid") for row in rows}
    automatic = {
        "same_preview_before_after": bool(meta.get("installedBefore", {}).get("matchesPreview") and
                                          meta.get("installedAfter", {}).get("matchesPreview")),
        "physical_device_precheck": meta["device"]["physicalDevicePrecheck"],
        "one_session_evidence": single_session,
        "capture_evidence_intact": bool(rows) and not rejected,
        "same_process_in_all_samples": bool(active_pids) and active_pids == {meta.get("initialPid")},
        "logcat_capture_completed": meta.get("logcatWasRunningAtStop") is True and not meta.get("logcatExitedEarly", False),
        "gemini_model_visible": bool(set(observed_models) & set(MODELS)) and "gpt-realtime-2.1" not in observed_models,
        "active_ui_span_at_least_330s": span["spanSeconds"] >= 330,
        "ended_ui_observed": any(r.get("ui", {}).get("state") == "ENDED" for r in session_rows),
        "user_and_model_transcript_labels_observed": any(r.get("ui", {}).get("userTranscriptVisible") for r in session_rows) and
                                                   any(r.get("ui", {}).get("modelTranscriptVisible") for r in session_rows),
        "review_card_observed": any(r.get("ui", {}).get("state") == "ENDED" and r.get("ui", {}).get("reviewVisible") for r in session_rows),
        "human_annotated_timing_sample_count": timings["first_audio"]["samples"] >= 5 and timings["barge_in"]["samples"] >= 3,
    }
    manual = {key: {"status": "blocked", "kind": "human-attested", "requirement": text,
                    "note": "未提供本次真机的人工确认与证据"} for key, text in MANUAL_ITEMS.items()}
    for row in read_jsonl(run / "confirmations.jsonl"):
        if row.get("item") not in manual:
            continue
        valid = (row.get("runId") == meta["id"] and row.get("serial") == meta["serial"] and
                 row.get("apkSha256") == meta["apkSha256"] and row.get("observer") and row.get("note"))
        if row.get("status") == "passed":
            valid = valid and bool(row.get("evidence")) and all(evidence_valid(run, e) for e in row["evidence"])
        manual[row["item"]] = row if valid else {"status": "blocked", "kind": "human-attested",
                                                "note": "证据缺失/被更改或不属于同一 run"}
    # A checked box cannot turn absent device data into a successful field run.
    has_failure = any(row["status"] == "failed" for row in manual.values())
    full = bool(rows) and all(automatic.values()) and all(row["status"] == "passed" for row in manual.values())
    full = (full and meta.get("realDeviceExecuted") is True and meta.get("collectionComplete", False) and
            not meta.get("processChanged") and not meta.get("collectorError") and not meta.get("finalEvidenceError"))
    status = "failed" if has_failure else "complete_with_human_attestations" if full else "incomplete"
    report = {"schemaVersion": 1, "generatedAt": utc_now(), "runId": meta["id"], "serial": meta["serial"],
              "headSha": meta["headSha"], "apkSha256": meta["apkSha256"], "case": meta["case"],
              "status": status, "automaticAcceptancePass": False, "realDeviceExecuted": meta.get("realDeviceExecuted", False),
              "automaticChecks": {k: {"status": "observed" if v else "unverified", "value": bool(v)} for k, v in automatic.items()},
              "activeUiSpan": span, "modelsObserved": observed_models, "sampleCount": len(rows),
              "manualConfirmations": manual, "latency": timings, "rejectedCollectionEvidence": rejected,
              "limitations": ["UI ACTIVE/计时不证明音频连续；UI ENDED 不证明麦克风释放。",
                              "采样窗口外的状态/断线无法由脚本排除；缺日志不是成功。",
                              "client 费用是估算；实际账单需服务端证据。",
                              "报告完整仍包含人工 attestations，不是无人值守验收通过。",
                              "此报告不是 TapHound check-result.json，不自动 gate/finish。"]}
    write_json(run / "report.json", report)
    lines = ["# VocalLab Live 真机采集报告", "", f"状态：**{status}**（不等于自动验收 PASS）", "",
             f"- Run: `{meta['id']}`", f"- 设备: `{meta['serial']}`", f"- 源码: `{meta['headSha']}`",
             f"- APK SHA-256: `{meta['apkSha256']}`", f"- UI 采样数: {len(rows)}",
             f"- 最长连续可见 ACTIVE 观测: {span['spanSeconds']:.1f}s（不能证明音频持续）", "",
             "## 自动观测", "", "| 项目 | 结果 |", "|---|---|"]
    lines += [f"| {k} | {'已观测' if v else '未验证'} |" for k, v in automatic.items()]
    lines += ["", "## 人工确认", "", "| 项目 | 状态 |", "|---|---|"]
    lines += [f"| {k} | {v['status']} |" for k, v in manual.items()]
    lines += ["", "## 延迟", "", "延迟来自人对同一录制的标注。键盘 mark 只作操作日志，不参与统计。", "",
              "```json", json.dumps(report["latency"], ensure_ascii=False, indent=2), "```", ""]
    lines += ["## 结论边界", ""] + [f"- {x}" for x in report["limitations"]]
    report_path = run / "report.md"
    temp_path = run / ("report." + uuid.uuid4().hex + ".md.tmp")
    temp_path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    temp_path.replace(report_path)
    return report


def source_fingerprint(root, excluded_output=None):
    """Bind local tests to HEAD and exact non-ignored working files, without exposing their contents.

    The new evidence directory is excluded explicitly. Git-ignored build outputs,
    local credentials and SDK files are not source provenance or runtime proof.
    """
    import stat

    root = Path(root).resolve()
    output = Path(excluded_output).resolve() if excluded_output else None
    pathspec = ["--", "."]
    excluded = None
    if output:
        try:
            excluded = output.relative_to(root).as_posix()
            pathspec.append(":(exclude,literal)" + excluded)
        except ValueError:
            pass

    def git(*arguments, binary=False):
        return command(["git", "-C", str(root), *arguments], binary=binary)

    def state():
        return (git("rev-parse", "HEAD").strip(),
                git("status", "--porcelain=v1", "-z", "--untracked-files=all", *pathspec, binary=True),
                git("diff", "--binary", "HEAD", *pathspec, binary=True),
                git("diff", "--cached", "--binary", "HEAD", *pathspec, binary=True),
                git("ls-files", "--cached", "--others", "--exclude-standard", "-z", *pathspec, binary=True))

    before = state()
    if not re.fullmatch(r"[0-9a-f]{40}", before[0]):
        raise CheckError("无法把单测绑定到完整 Git HEAD。")
    digest = hashlib.sha256()
    count = 0
    for raw in sorted(set(before[4].split(b"\0")) - {b""}):
        path = root / os.fsdecode(raw)
        digest.update(raw + b"\0")
        try:
            initial = path.lstat()
        except FileNotFoundError:
            digest.update(b"deleted\0")
            continue
        digest.update(str(stat.S_IMODE(initial.st_mode)).encode() + b"\0")
        if path.is_symlink():
            digest.update(b"symlink\0" + os.fsencode(os.readlink(path)) + b"\0")
        elif path.is_file():
            digest.update(b"file\0" + sha256(path).encode() + b"\0")
        else:
            raise CheckError("单测源码指纹遇到不支持的文件类型：" + os.fsdecode(raw))
        final = path.lstat()
        if (initial.st_size, initial.st_mtime_ns, initial.st_mode) != (final.st_size, final.st_mtime_ns, final.st_mode):
            raise CheckError("生成源码指纹期间文件改变；请稳定工作区后重新运行单测。")
        count += 1
    if state() != before:
        raise CheckError("生成源码指纹期间 Git 状态改变；请稳定工作区后重新运行单测。")
    parts = {"headSha": before[0], "dirty": bool(before[1]),
             "statusSha256": hashlib.sha256(before[1]).hexdigest(),
             "diffSha256": hashlib.sha256(before[2]).hexdigest(),
             "indexDiffSha256": hashlib.sha256(before[3]).hexdigest(),
             "workingFilesSha256": digest.hexdigest(), "workingFileCount": count,
             "excludedOutputDirectory": excluded,
             "scope": "tracked plus non-ignored untracked files; ignored local configuration is not attested"}
    parts["fingerprintSha256"] = hashlib.sha256(json.dumps(parts, sort_keys=True).encode()).hexdigest()
    return parts


def stop_unit_process(process):
    """Stop only the process group created by unit(); keep interrupted evidence."""
    import signal

    if process.poll() is not None:
        return
    try:
        os.killpg(process.pid, signal.SIGTERM)
    except ProcessLookupError:
        return
    try:
        process.wait(timeout=5)
    except subprocess.TimeoutExpired:
        try:
            os.killpg(process.pid, signal.SIGKILL)
        except ProcessLookupError:
            pass
        process.wait(timeout=5)


def unit(args):
    out = Path(args.out).resolve()
    if out.exists():
        raise CheckError("单测输出目录已存在；使用新目录，避免复用旧 XML。")
    out.mkdir(parents=True)
    result = {"schemaVersion": 1, "kind": "existing-jvm-tests", "realDeviceExecuted": False,
              "startedAt": utc_now(), "status": "blocked", "requestedClasses": TEST_CLASSES,
              "limitations": ["JVM/Robolectric checks are not Android physical-device, audio, billing-provider or Play Integrity results.",
                              "Source provenance covers Git working files; ignored SDK, credentials and local configuration are not attested."]}
    started = time.time()
    process = None
    aborted = False
    unit_lock = None
    try:
        lock_name = "vocalab-live-unit-" + hashlib.sha256(str(ROOT.resolve()).encode()).hexdigest()[:20] + ".lock"
        unit_lock = (Path(tempfile.gettempdir()) / lock_name).open("a")
        try:
            fcntl.flock(unit_lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError as error:
            raise CheckError("另一个本仓库的 unit 采集正在运行；避免混用同一 Gradle JUnit 输出，请等待结束。") from error
        result["sourceBefore"] = source_fingerprint(ROOT, out)
        if not sdk_root():
            raise CheckError("缺少 Android SDK；未运行既有 JVM/Robolectric 测试。按仓库 compileSdk 安装 SDK。")
        command(["java", "-version"])
        env = os.environ.copy()
        extra = "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED --add-opens=java.base/java.io=ALL-UNNAMED"
        env["JAVA_TOOL_OPTIONS"] = (env.get("JAVA_TOOL_OPTIONS", "") + " " + extra).strip()
        argv = [str(ROOT / "gradlew"), ":app:testDebugUnitTest", "--rerun-tasks", "--no-build-cache", "--no-daemon", "--console=plain"]
        for name in TEST_CLASSES:
            argv.extend(["--tests", name])
        result["command"] = argv
        result["timeoutSeconds"] = int(getattr(args, "timeout_seconds", 1200))
        if result["timeoutSeconds"] <= 0:
            raise CheckError("单测 timeout 必须大于 0 秒。")
        with (out / "gradle.log").open("w", encoding="utf-8") as log:
            process = subprocess.Popen(argv, cwd=ROOT, env=env, stdout=log,
                                       stderr=subprocess.STDOUT, start_new_session=True)
            try:
                result["exitCode"] = process.wait(timeout=result["timeoutSeconds"])
            except (KeyboardInterrupt, subprocess.TimeoutExpired) as error:
                aborted = True
                result["interrupted"] = isinstance(error, KeyboardInterrupt)
                result["reason"] = "单测被人工中断。" if result["interrupted"] else "单测超时；已停止本次 Gradle 进程组。"
                stop_unit_process(process)
                result["exitCode"] = process.returncode
        suites = []
        for name in TEST_CLASSES:
            source = ROOT / "app/build/test-results/testDebugUnitTest" / f"TEST-{name}.xml"
            row = {"class": name, "status": "blocked"}
            if not source.is_file() or source.stat().st_mtime < started:
                row["reason"] = "missing/fresh XML unavailable; infrastructure or incomplete test execution"
            else:
                contents = source.read_bytes()
                try:
                    xml = ET.fromstring(contents)
                    if xml.tag != "testsuite" or xml.get("name") != name:
                        raise ValueError("XML testsuite does not match requested class")
                    counts = {key: int(xml.get(key, "0")) for key in ("tests", "failures", "errors", "skipped")}
                    cases = xml.findall("testcase")
                    if any(n < 0 for n in counts.values()) or len(cases) != counts["tests"]:
                        raise ValueError("XML testcase count does not match suite totals")
                    failures = sum(len(case.findall("failure")) for case in cases)
                    errors = sum(len(case.findall("error")) for case in cases)
                    skipped = sum(len(case.findall("skipped")) for case in cases)
                    if (failures, errors, skipped) != (counts["failures"], counts["errors"], counts["skipped"]):
                        raise ValueError("XML outcome elements do not match suite totals")
                    row.update(counts)
                    if failures or errors:
                        row["status"] = "failed"
                    elif not cases or skipped:
                        row["reason"] = "no test executed or at least one requested test skipped"
                    else:
                        row["status"] = "passed"
                except (ValueError, ET.ParseError) as error:
                    row["reason"] = "unusable JUnit XML: " + str(error)
                (out / source.name).write_bytes(contents)
                row.update({"evidence": source.name, "evidenceSha256": sha256(out / source.name)})
            suites.append(row)
        result["suites"] = suites
        if not aborted:
            if any(x["status"] == "failed" for x in suites):
                result["status"] = "failed"
            elif result.get("exitCode") == 0 and suites and all(x["status"] == "passed" for x in suites):
                result["status"] = "passed"
            else:
                result["reason"] = "Gradle/infrastructure did not produce successful fresh results for every requested class."
    except (CheckError, OSError, ET.ParseError, ValueError) as error:
        result["reason"] = str(error)
    except KeyboardInterrupt:
        aborted = True
        result.update({"interrupted": True, "reason": "单测准备/取证被人工中断。"})
    finally:
        if process is not None and process.poll() is None:
            try:
                stop_unit_process(process)
            except (OSError, subprocess.TimeoutExpired) as error:
                aborted = True
                result["processCleanupError"] = str(error)
        try:
            result["sourceAfter"] = source_fingerprint(ROOT, out)
            result["sourceUnchanged"] = bool(result.get("sourceBefore")) and (
                result["sourceBefore"]["fingerprintSha256"] == result["sourceAfter"]["fingerprintSha256"])
        except (CheckError, OSError, ValueError) as error:
            result["sourceUnchanged"] = False
            result["sourceAfterError"] = str(error)
        if not result["sourceUnchanged"]:
            result["status"] = "blocked"
            if result.get("sourceBefore") or not result.get("reason"):
                result["reason"] = "无法将结果绑定到稳定的同一源码：测试前后 HEAD、diff、索引或工作文件改变/不可读。"
        if aborted:
            result["status"] = "blocked"
        result["finishedAt"] = utc_now()
        write_json(out / "unit-result.json", result)
        if unit_lock is not None:
            unit_lock.close()
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0 if result["status"] == "passed" else 2


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="cmd", required=True)
    p = sub.add_parser("doctor", help="只读检查 Mac/ADB/指定设备")
    p.add_argument("--serial", required=True)
    p.add_argument("--adb")
    p = sub.add_parser("install", help="显式安装已核验 preview；不卸载/清数据/降级")
    p.add_argument("--serial", required=True)
    p.add_argument("--adb")
    p.add_argument("--manifest", required=True)
    p.add_argument("--out", required=True)
    p = sub.add_parser("collect", help="采集 UI/截图/音频占用/日志，不自动开启通话")
    p.add_argument("--serial", required=True)
    p.add_argument("--adb")
    p.add_argument("--manifest", required=True)
    p.add_argument("--out", required=True)
    p.add_argument("--seconds", type=int, default=480)
    p.add_argument("--interval", type=int, default=10)
    p.add_argument("--case", default="core")
    for name in ("snapshot", "tap", "key", "mark", "timing", "confirm", "report"):
        p = sub.add_parser(name)
        p.add_argument("--run", required=True)
        if name == "tap":
            p.add_argument("--label", required=True)
            p.add_argument("--field", choices=("text", "content-desc"), default="content-desc")
        elif name == "key":
            p.add_argument("--key", choices=("back", "home", "lock"), required=True)
        elif name == "mark":
            p.add_argument("--event", required=True)
            p.add_argument("--pair", default="")
            p.add_argument("--note", default="")
        elif name == "timing":
            p.add_argument("--kind", choices=("first_audio", "barge_in"), required=True)
            p.add_argument("--sample", required=True)
            p.add_argument("--start-ms", required=True, type=float)
            p.add_argument("--end-ms", required=True, type=float)
            p.add_argument("--evidence", required=True)
            p.add_argument("--note", required=True)
        elif name == "confirm":
            p.add_argument("--item", choices=tuple(MANUAL_ITEMS), required=True)
            p.add_argument("--status", choices=("passed", "failed", "blocked"), required=True)
            p.add_argument("--observer", required=True)
            p.add_argument("--note", required=True)
            p.add_argument("--evidence", action="append")
        elif name == "report":
            p.add_argument("--require-complete", action="store_true")
    p = sub.add_parser("unit", help="复用已有 7 类 JVM/Robolectric 单测；不等于真机测试")
    p.add_argument("--out", required=True)
    args = parser.parse_args(argv)
    if args.cmd == "doctor":
        device = Device(args.serial, args.adb)
        print(json.dumps({"host": platform.platform(), "python": platform.python_version(), "adb": device.adb,
                          "sdk": str(sdk_root()), "device": device.metadata(), "packagePid": device.pid()},
                         ensure_ascii=False, indent=2))
        return 0
    if args.cmd == "install":
        manifest = load_manifest(args.manifest)
        device = Device(args.serial, args.adb)
        out = Path(args.out).resolve()
        if out.exists():
            raise CheckError("install 输出目录已存在；请使用新目录。")
        out.mkdir(parents=True)
        # -r preserves data; intentionally no -d, uninstall, pm clear or pm grant.
        text = device.call("install", "-r", manifest["apkPath"], timeout=180)
        (out / "install.txt").write_text(redact(text), encoding="utf-8")
        if not re.search(r"^Success\s*$", text, re.M):
            raise CheckError("安装未返回 Success；保持原安装与数据。")
        verify_installed(device, manifest, out)
        print("安装完成，设备 APK 哈希与签名 preview 一致。")
        return 0
    if args.cmd == "collect":
        return collect(args)
    if args.cmd == "unit":
        return unit(args)
    run = Path(args.run).resolve()
    meta = read_json(run / "run.json")
    if args.cmd == "confirm":
        return confirm(args)
    if args.cmd == "report":
        report = generate_report(run)
        print(json.dumps({"status": report["status"], "report": str(run / "report.md"),
                          "automaticAcceptancePass": False}, ensure_ascii=False, indent=2))
        return 2 if args.require_complete and report["status"] != "complete_with_human_attestations" else 0
    if args.cmd == "mark":
        append_json(run / "marks.jsonl", {"at": utc_now(), "monotonicNs": time.monotonic_ns(),
                                          "runId": meta["id"], "event": args.event, "pair": args.pair,
                                          "note": args.note, "source": "human-keypress, not acoustic timing"})
        return 0
    if args.cmd == "timing":
        if not all(math.isfinite(v) for v in (args.start_ms, args.end_ms)) or not 0 <= args.start_ms < args.end_ms:
            raise CheckError("时间点必须是同一录制中有限、非负且递增的毫秒数。")
        if not args.sample.strip() or not args.note.strip():
            raise CheckError("需要独立 sample ID 与录制/标注方法说明。")
        with run_lock(run, "timings"):
            rows = read_jsonl(run / "timings.jsonl")
            if any(r["kind"] == args.kind and r["sample"] == args.sample for r in rows):
                raise CheckError("sample ID 已存在；避免重复计入样本。")
            evidence = store_evidence(run, args.evidence)
            append_json(run / "timings.jsonl", {"kind": args.kind, "sample": args.sample, "runId": meta["id"],
                                            "startMs": args.start_ms, "endMs": args.end_ms,
                                            "durationMs": args.end_ms-args.start_ms, "at": utc_now(),
                                            "note": args.note, "evidence": evidence})
        generate_report(run)
        return 0
    device = Device(meta["serial"], meta["adb"])
    if args.cmd == "snapshot":
        manifest = load_manifest(run / "preview.json")
        verify_installed(device, manifest, run / "supplemental-checks" / uuid.uuid4().hex)
        snapshot(device, run)
        generate_report(run)
        return 0
    before = snapshot(device, run)
    if before.get("packageIdentityMatches") is not True:
        raise CheckError("本次安装身份未核验，拒绝对旧 run 继续操作设备。")
    if args.cmd == "tap":
        # Re-read live hierarchy immediately before touching; never replay saved bounds.
        point = device.tap_label(args.label, args.field)
        action = {"type": "tap", "label": args.label, "field": args.field, "point": point}
    else:
        key = {"back": "KEYCODE_BACK", "home": "KEYCODE_HOME", "lock": "KEYCODE_SLEEP"}[args.key]
        device.call("shell", "input", "keyevent", key)
        action = {"type": "key", "key": args.key}
    action.update({"at": utc_now(), "runId": meta["id"], "beforeEvidence": before["evidenceDir"]})
    append_json(run / "actions.jsonl", action)
    time.sleep(0.5)
    snapshot(device, run)
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (CheckError, OSError, ValueError, KeyError) as error:
        print("BLOCKED: " + redact(str(error)), file=sys.stderr)
        sys.exit(2)
