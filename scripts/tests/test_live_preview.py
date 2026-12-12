"""Host-only negative tests; no GitHub, Android device or paid API is used."""
import importlib.util
import io
import json
from pathlib import Path
import stat
import tempfile
import unittest
from unittest.mock import patch
import zipfile


MODULE = Path(__file__).resolve().parents[1] / "live_preview.py"
spec = importlib.util.spec_from_file_location("live_preview", MODULE)
preview = importlib.util.module_from_spec(spec)
spec.loader.exec_module(preview)

SHA = "2e4fc480ac4432049b9d349ca3113824f7e8bc9e"
CERT = "ab" * 32


def run_fixture():
    return {"id": 123, "repository": {"full_name": preview.REPOSITORY, "private": True}, "head_repository": {"full_name": preview.REPOSITORY}, "event": "workflow_dispatch", "head_branch": "main", "head_sha": SHA, "status": "completed", "conclusion": "success", "workflow_id": 25, "path": preview.WORKFLOW, "run_attempt": 2, "html_url": "https://github.com/caikaidev/VocalLab/actions/runs/123"}


def jobs_fixture():
    return [{"id": 32, "name": "Build Signed Release APK (1Password)", "conclusion": "success", "run_attempt": 2, "head_sha": SHA, "steps": [
        {"name": "Fetch release-signing from 1Password and build signed release", "conclusion": "success"},
        {"name": "Upload signed preview APK", "conclusion": "success"},
        {"name": "Summarize signed preview", "conclusion": "success"},
        {"name": "Stage formal release assets", "conclusion": "skipped"},
    ]}, {"name": "publish", "conclusion": "skipped"}]


def artifact_fixture():
    return {"id": 55, "name": "signed-preview-apk-%s-2" % SHA, "expired": False, "size_in_bytes": 1024, "workflow_run": {"id": 123, "head_sha": SHA, "head_branch": "main"}}


BADGING = "package: name='im.kaiye.vocalab' versionCode='32' versionName='3.22.0'\nsdkVersion:'24'\n"
CERTIFICATES = "Verifies\nNumber of signers: 1\nSigner #1 certificate DN: CN=Release\nSigner #1 certificate SHA-256 digest: " + CERT + "\n"


class RunIdentityTest(unittest.TestCase):
    def test_exact_completed_main_dispatch_is_accepted(self):
        preview.validate_run(run_fixture(), SHA, 25)

    def test_wrong_source_workflow_or_nonpreview_run_is_rejected(self):
        for key, value in [("head_sha", "f" * 40), ("head_branch", "feature"), ("event", "pull_request"), ("conclusion", "failure"), ("status", "in_progress"), ("workflow_id", 99), ("path", ".github/workflows/pr-build.yml"), ("run_attempt", 0)]:
            with self.subTest(key=key):
                run = run_fixture()
                run[key] = value
                with self.assertRaises(preview.PreviewError):
                    preview.validate_run(run, SHA, 25)

    def test_foreign_head_repo_and_public_repo_are_rejected(self):
        for member in ("repository", "head_repository"):
            run = run_fixture()
            run[member] = {"full_name": "someone/VocalLab", "private": True}
            with self.assertRaises(preview.PreviewError):
                preview.validate_run(run, SHA, 25)
        run = run_fixture()
        run["repository"]["private"] = False
        with self.assertRaises(preview.PreviewError):
            preview.validate_run(run, SHA, 25)

    def test_preview_step_and_skipped_formal_staging_are_both_required(self):
        preview.validate_preview_jobs(jobs_fixture(), run_fixture())
        for index, replacement in [(1, "skipped"), (3, "success")]:
            with self.subTest(index=index):
                jobs = jobs_fixture()
                jobs[0]["steps"][index]["conclusion"] = replacement
                with self.assertRaises(preview.PreviewError):
                    preview.validate_preview_jobs(jobs, run_fixture())

    def test_old_attempt_or_published_release_is_rejected(self):
        jobs = jobs_fixture()
        jobs[0]["run_attempt"] = 1
        with self.assertRaises(preview.PreviewError):
            preview.validate_preview_jobs(jobs, run_fixture())
        jobs = jobs_fixture()
        jobs[1]["conclusion"] = "success"
        with self.assertRaises(preview.PreviewError):
            preview.validate_preview_jobs(jobs, run_fixture())

    def test_exact_artifact_with_matching_run_and_attempt_only(self):
        artifact = artifact_fixture()
        self.assertEqual(55, preview.select_artifact([artifact], run_fixture())["id"])
        for change in ({"name": "app-debug"}, {"name": "signed-preview-apk-%s-1" % SHA}, {"expired": True}, {"workflow_run": {"id": 999, "head_sha": SHA, "head_branch": "main"}}):
            with self.subTest(change=change):
                wrong = dict(artifact, **change)
                with self.assertRaises(preview.PreviewError):
                    preview.select_artifact([wrong], run_fixture())
        with self.assertRaises(preview.PreviewError):
            preview.select_artifact([artifact, artifact], run_fixture())


class ApkIdentityTest(unittest.TestCase):
    def test_trusted_certificate_and_pinned_source_versions(self):
        colon = ":".join(["AB"] * 32)
        result = preview.apk_metadata(BADGING, CERTIFICATES, colon, 32, "3.22.0")
        self.assertEqual(CERT, result["certSha256"])
        self.assertFalse(result["debuggable"])

    def test_debuggable_wrong_package_version_or_certificate_never_pass(self):
        for badging, cert, code, name in [(BADGING + "application-debuggable\n", CERT, 32, "3.22.0"), (BADGING.replace("im.kaiye.vocalab", "other.app"), CERT, 32, "3.22.0"), (BADGING, CERT, 33, "3.22.0"), (BADGING, CERT, 32, "3.23.0"), (BADGING, "cd" * 32, 32, "3.22.0")]:
            with self.subTest(badging=badging, code=code, name=name):
                with self.assertRaises(preview.PreviewError):
                    preview.apk_metadata(badging, CERTIFICATES, cert, code, name)

    def test_debug_certificate_even_without_debuggable_flag_is_rejected(self):
        certificates = CERTIFICATES.replace("CN=Release", "CN=Android Debug, O=Android, C=US")
        with self.assertRaises(preview.PreviewError):
            preview.apk_metadata(BADGING, certificates, CERT, 32, "3.22.0")

    def test_multiple_signers_require_manual_review(self):
        with self.assertRaises(preview.PreviewError):
            preview.apk_metadata(BADGING, CERTIFICATES.replace("Number of signers: 1", "Number of signers: 2"), CERT, 32, "3.22.0")

    def test_version_is_read_from_source_not_hardcoded(self):
        self.assertEqual((79, "4.0.2"), preview.parse_versions('  versionCode = 79\n  versionName = "4.0.2"\n'))
        with self.assertRaises(preview.PreviewError):
            preview.parse_versions('versionCode = project.versionCode\nversionName = "4.0.2"')

    def test_missing_digest_is_explicit_unknown_not_verified(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "artifact.zip"
            path.write_bytes(b"download")
            digest, status = preview.verify_archive_digest(path, {})
            self.assertEqual("unavailable_from_github", status)
            self.assertEqual(preview.sha256_file(path), digest)
            with self.assertRaises(preview.PreviewError):
                preview.verify_archive_digest(path, {"digest": "sha256:" + "0" * 64})
            self.assertEqual("verified", preview.verify_archive_digest(path, {"digest": "sha256:" + digest})[1])


class ArchiveAndCliTest(unittest.TestCase):
    def test_one_apk_is_extracted_without_overwriting_evidence(self):
        with tempfile.TemporaryDirectory() as directory:
            archive = Path(directory) / "artifact.zip"
            with zipfile.ZipFile(archive, "w") as z:
                z.writestr("VocaLab-v3.22.0.apk", b"APK")
            apk = preview.extract_apk(archive, directory)
            self.assertEqual(b"APK", apk.read_bytes())
            with self.assertRaises(preview.PreviewError):
                preview.extract_apk(archive, directory)

    def test_paths_duplicates_symlinks_and_non_apks_are_rejected(self):
        for names in [["../escape.apk"], ["/absolute.apk"], ["dir/file.apk"], ["dir\\file.apk"], ["a.apk", "b.apk"], ["a.aab"]]:
            with self.subTest(names=names), tempfile.TemporaryDirectory() as directory:
                archive = Path(directory) / "artifact.zip"
                with zipfile.ZipFile(archive, "w") as z:
                    for name in names:
                        z.writestr(name, b"data")
                with self.assertRaises(preview.PreviewError):
                    preview.extract_apk(archive, directory)
        with tempfile.TemporaryDirectory() as directory:
            archive = Path(directory) / "artifact.zip"
            entry = zipfile.ZipInfo("link.apk")
            entry.external_attr = (stat.S_IFLNK | 0o777) << 16
            with zipfile.ZipFile(archive, "w") as z:
                z.writestr(entry, "target.apk")
            with self.assertRaises(preview.PreviewError):
                preview.extract_apk(archive, directory)

    def test_dispatch_requires_explicit_flag_before_any_network(self):
        with patch.object(preview, "github_api") as network, patch("sys.stderr", new_callable=io.StringIO):
            status = preview.main(["dispatch", "--expected-sha", SHA])
        self.assertEqual(2, status)
        network.assert_not_called()

    def test_future_numeric_sdk_version_beats_lexical_order(self):
        self.assertGreater(preview.numeric_version(Path("40.0.0")), preview.numeric_version(Path("9.0.0")))
        self.assertGreater(preview.numeric_version(Path("37.0.0")), preview.numeric_version(Path("37.0.0-rc2")))

    def test_json_evidence_is_not_overwritten(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "preview.json"
            preview.write_json(path, {"headSha": SHA})
            with self.assertRaises(FileExistsError):
                preview.write_json(path, {"headSha": "replacement"})
            self.assertEqual(SHA, json.loads(path.read_text())["headSha"])


if __name__ == "__main__":
    unittest.main()
