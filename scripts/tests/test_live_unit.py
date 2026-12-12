"""Host-only unit-wrapper checks. JUnit XML here is synthetic, never device evidence."""
import argparse
import contextlib
import importlib.util
import io
import json
import os
from pathlib import Path
import subprocess
import tempfile
import time
import unittest
from unittest.mock import patch


MODULE = Path(__file__).resolve().parents[1] / "live_acceptance.py"
SPEC = importlib.util.spec_from_file_location("live_acceptance_unit_test", MODULE)
live = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(live)

CLASSES = ("example.FirstTest", "example.SecondTest")
FINGERPRINT = {"headSha": "a" * 40, "dirty": False, "fingerprintSha256": "b" * 64}


def junit(name, outcome="passed", declared_name=None):
    if outcome == "zero":
        return '<testsuite name="%s" tests="0" failures="0" errors="0" skipped="0" />' % name
    failure = '<failure message="synthetic failing assertion" />' if outcome in ("failed", "bad-count") else ""
    skipped = "<skipped />" if outcome == "skipped" else ""
    return ('<testsuite name="%s" tests="1" failures="%s" errors="0" skipped="%s">'
            '<testcase classname="%s" name="synthetic">%s%s</testcase></testsuite>') % (
                declared_name or name, int(outcome == "failed"), int(outcome == "skipped"),
                name, failure, skipped)


class UnitWrapperTest(unittest.TestCase):
    def run_wrapper(self, *, exit_code=0, outcomes=None, stale=False, sdk=True,
                    after=None, wait_error=None, wrong_class=False):
        outcomes = outcomes if outcomes is not None else {name: "passed" for name in CLASSES}
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory) / "repo"
            root.mkdir()
            out = Path(directory) / "evidence"
            captures = {}

            class FakeProcess:
                returncode = None
                pid = 987654321  # Never signalled: stop_unit_process is mocked below.

                def wait(self, timeout=None):
                    captures["timeout"] = timeout
                    if wait_error:
                        raise wait_error
                    for name, outcome in outcomes.items():
                        path = root / "app/build/test-results/testDebugUnitTest" / ("TEST-" + name + ".xml")
                        path.parent.mkdir(parents=True, exist_ok=True)
                        path.write_text(junit(name, outcome, "different.Test" if wrong_class else None))
                        timestamp = 1 if stale else time.time() + 1
                        os.utime(path, (timestamp, timestamp))
                    self.returncode = exit_code
                    return exit_code

                def poll(self):
                    return self.returncode

            def popen(argv, **kwargs):
                captures["argv"] = argv
                captures["popen"] = kwargs
                return FakeProcess()

            def stop(process):
                process.returncode = -15

            fingerprints = [FINGERPRINT, after or FINGERPRINT]
            with contextlib.ExitStack() as stack:
                stack.enter_context(patch.object(live, "ROOT", root))
                stack.enter_context(patch.object(live, "TEST_CLASSES", CLASSES))
                stack.enter_context(patch.object(live, "source_fingerprint", side_effect=fingerprints))
                stack.enter_context(patch.object(live, "sdk_root", return_value=root if sdk else None))
                stack.enter_context(patch.object(live, "command", return_value="OpenJDK 21"))
                spawn = stack.enter_context(patch.object(live.subprocess, "Popen", side_effect=popen))
                stop_call = stack.enter_context(patch.object(live, "stop_unit_process", side_effect=stop))
                stack.enter_context(patch("sys.stdout", new_callable=io.StringIO))
                code = live.unit(argparse.Namespace(out=str(out), timeout_seconds=120))
            result = json.loads((out / "unit-result.json").read_text())
            return code, result, captures, spawn.call_count, stop_call.call_count

    def test_fresh_successful_suites_are_bound_to_source_and_not_device_results(self):
        code, result, captures, _, _ = self.run_wrapper()
        self.assertEqual(0, code)
        self.assertEqual("passed", result["status"])
        self.assertTrue(result["sourceUnchanged"])
        self.assertFalse(result["realDeviceExecuted"])
        self.assertEqual(FINGERPRINT, result["sourceBefore"])
        self.assertTrue(all(len(row["evidenceSha256"]) == 64 for row in result["suites"]))
        self.assertIn("--no-daemon", captures["argv"])
        self.assertTrue(captures["popen"]["start_new_session"])
        self.assertIn("--add-opens=java.base/java.io=ALL-UNNAMED", captures["popen"]["env"]["JAVA_TOOL_OPTIONS"])

    def test_missing_sdk_is_blocked_without_launching_gradle(self):
        code, result, _, launches, _ = self.run_wrapper(sdk=False)
        self.assertEqual(2, code)
        self.assertEqual("blocked", result["status"])
        self.assertEqual(0, launches)
        self.assertIn("Android SDK", result["reason"])

    def test_exit_zero_with_missing_or_stale_xml_never_passes(self):
        for kwargs in ({"outcomes": {}}, {"stale": True}):
            with self.subTest(kwargs=kwargs):
                code, result, _, _, _ = self.run_wrapper(**kwargs)
                self.assertEqual(2, code)
                self.assertEqual("blocked", result["status"])
                self.assertTrue(all(row["status"] == "blocked" for row in result["suites"]))

    def test_dependency_or_compile_failure_without_junit_is_infrastructure_blocked(self):
        _, result, _, _, _ = self.run_wrapper(exit_code=1, outcomes={})
        self.assertEqual("blocked", result["status"])
        self.assertNotEqual("failed", result["status"])

    def test_actual_fresh_junit_assertion_failure_is_failed(self):
        _, result, _, _, _ = self.run_wrapper(exit_code=1, outcomes={CLASSES[0]: "failed", CLASSES[1]: "passed"})
        self.assertEqual("failed", result["status"])
        self.assertEqual("failed", result["suites"][0]["status"])

    def test_skipped_zero_or_inconsistent_junit_cannot_turn_green(self):
        for outcome in ("skipped", "zero", "bad-count"):
            with self.subTest(outcome=outcome):
                _, result, _, _, _ = self.run_wrapper(outcomes={name: outcome for name in CLASSES})
                self.assertEqual("blocked", result["status"])

    def test_xml_from_different_test_class_is_blocked(self):
        _, result, _, _, _ = self.run_wrapper(wrong_class=True)
        self.assertEqual("blocked", result["status"])
        self.assertIn("does not match", result["suites"][0]["reason"])

    def test_source_change_blocks_otherwise_passing_test_run(self):
        changed = dict(FINGERPRINT, fingerprintSha256="c" * 64)
        _, result, _, _, _ = self.run_wrapper(after=changed)
        self.assertEqual("blocked", result["status"])
        self.assertFalse(result["sourceUnchanged"])
        self.assertTrue(all(row["status"] == "passed" for row in result["suites"]))

    def test_keyboard_interrupt_and_timeout_preserve_blocked_result_and_cleanup(self):
        for error in (KeyboardInterrupt(), subprocess.TimeoutExpired(["gradlew"], 120)):
            with self.subTest(error=type(error).__name__):
                code, result, _, _, stopped = self.run_wrapper(wait_error=error)
                self.assertEqual(2, code)
                self.assertEqual("blocked", result["status"])
                self.assertGreaterEqual(stopped, 1)
                self.assertEqual(-15, result["exitCode"])
                self.assertEqual(isinstance(error, KeyboardInterrupt), result["interrupted"])


class SourceFingerprintTest(unittest.TestCase):
    def test_tracks_head_dirty_content_and_untracked_source_but_excludes_evidence(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            def git(*args):
                return subprocess.run(["git", "-C", str(root), *args], check=True,
                                      stdout=subprocess.PIPE, stderr=subprocess.PIPE)
            git("init", "-q")
            (root / "logic.kt").write_text("original\n")
            git("add", "logic.kt")
            git("-c", "user.name=Host Fixture", "-c", "user.email=fixture@example.invalid", "commit", "-qm", "synthetic fixture")
            output = root / "evidence space" / "unit"
            output.mkdir(parents=True)
            baseline = live.source_fingerprint(root, output)
            self.assertFalse(baseline["dirty"])
            (output / "gradle.log").write_text("a new local evidence file")
            self.assertEqual(baseline, live.source_fingerprint(root, output))
            (root / "logic.kt").write_text("changed\n")
            changed = live.source_fingerprint(root, output)
            self.assertTrue(changed["dirty"])
            self.assertNotEqual(baseline["fingerprintSha256"], changed["fingerprintSha256"])
            (root / "new-source.kt").write_text("new source\n")
            self.assertNotEqual(changed["fingerprintSha256"], live.source_fingerprint(root, output)["fingerprintSha256"])


if __name__ == "__main__":
    unittest.main()
