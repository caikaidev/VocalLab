#!/usr/bin/env python3
"""Fetch and verify VocalLab's existing signed-preview artifact on macOS.

Python standard library, GitHub CLI and Android SDK Build Tools only. This tool
never installs an APK, edits credentials, publishes a release, or changes App
Check settings. A verified artifact is not a successful real-device test or a
Play Integrity verdict. See docs/testing/live-acceptance.md.
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import stat
import subprocess
import sys
from datetime import datetime, timezone
import zipfile


REPOSITORY = "caikaidev/VocalLab"
WORKFLOW = ".github/workflows/release-apk.yml"
PACKAGE = "im.kaiye.vocalab"
# Audited at main 2e4fc480ac4432049b9d349ca3113824f7e8bc9e. A workflow change
# needs a fresh review before its preview-step success can prove the mode.
REVIEWED_WORKFLOW_SHA256 = "53b2c0a2278f731b954ebc5eef34bda85150843d9bfbe2a35d1e872356744e5e"
MAX_ARCHIVE_BYTES = 512 * 1024 * 1024


class PreviewError(RuntimeError):
    pass


def utc_now():
    return datetime.now(timezone.utc).isoformat()


def sha256_file(path):
    h = hashlib.sha256()
    with Path(path).open("rb") as f:
        for block in iter(lambda: f.read(1024 * 1024), b""):
            h.update(block)
    return h.hexdigest()


def normalize_certificate(value):
    value = value.replace(":", "").strip().lower()
    if not re.fullmatch(r"[0-9a-f]{64}", value):
        raise PreviewError("Certificate SHA-256 must be 64 hex digits (colon separators allowed).")
    return value


def validate_sha(value):
    if not re.fullmatch(r"[0-9a-fA-F]{40}", value):
        raise PreviewError("--expected-sha must be the full 40-character commit SHA.")
    return value.lower()


def command(argv, timeout=120):
    try:
        result = subprocess.run(argv, capture_output=True, timeout=timeout, check=False)
    except (OSError, subprocess.TimeoutExpired) as exc:
        raise PreviewError("Could not run %s: %s" % (argv[0], exc)) from exc
    if result.returncode:
        # Commands here only request repository/public-certificate metadata.
        detail = result.stderr.decode("utf-8", "replace").strip()[-2000:]
        raise PreviewError("%s exited %s: %s" % (argv[0], result.returncode, detail))
    return result.stdout.decode("utf-8", "replace")


def require_gh():
    value = shutil.which("gh")
    if not value:
        raise PreviewError("GitHub CLI (gh) is required. Install it and run gh auth login on your Mac.")
    return value


def github_api(endpoint):
    try:
        return json.loads(command([require_gh(), "api", "--method", "GET", endpoint]))
    except json.JSONDecodeError as exc:
        raise PreviewError("GitHub returned invalid JSON for " + endpoint) from exc


def github_pages(endpoint, key):
    rows = []
    for page in range(1, 101):
        separator = "&" if "?" in endpoint else "?"
        data = github_api(endpoint + separator + "per_page=100&page=" + str(page))
        batch = data.get(key)
        if not isinstance(batch, list):
            raise PreviewError("GitHub response has no " + key + " list.")
        rows.extend(batch)
        if len(batch) < 100:
            return rows
    raise PreviewError("Pagination limit exceeded for " + endpoint)


def remote_file(path, sha):
    result = github_api("repos/%s/contents/%s?ref=%s" % (REPOSITORY, path, sha))
    if result.get("encoding") != "base64" or not isinstance(result.get("content"), str):
        raise PreviewError("Cannot read pinned repository source " + path)
    try:
        return base64.b64decode(result["content"], validate=False)
    except (ValueError, TypeError) as exc:
        raise PreviewError("Invalid repository content for " + path) from exc


def parse_versions(source):
    code = re.search(r"(?m)^\s*versionCode\s*=\s*(\d+)\s*$", source)
    name = re.search(r'(?m)^\s*versionName\s*=\s*"([^"\r\n]+)"\s*$', source)
    if not code or not name:
        raise PreviewError("Cannot determine literal versionCode/versionName from pinned app/build.gradle.kts.")
    return int(code.group(1)), name.group(1)


def validate_run(run, expected_sha, workflow_id):
    conditions = [
        (run.get("repository", {}).get("full_name") == REPOSITORY, "wrong repository"),
        (run.get("head_repository", {}).get("full_name") == REPOSITORY, "fork/head repository mismatch"),
        (run.get("repository", {}).get("private") is True, "preview workflow requires a private repository"),
        (run.get("event") == "workflow_dispatch", "not a manually dispatched preview run"),
        (run.get("head_branch") == "main", "run is not on main"),
        (run.get("head_sha") == expected_sha, "run SHA does not match --expected-sha"),
        (run.get("status") == "completed" and run.get("conclusion") == "success", "run is not completed successfully"),
        (run.get("workflow_id") == workflow_id, "wrong workflow ID"),
        (str(run.get("path", "")).split("@", 1)[0] == WORKFLOW, "wrong workflow path"),
        (isinstance(run.get("run_attempt"), int) and run["run_attempt"] >= 1, "invalid run attempt"),
    ]
    for ok, reason in conditions:
        if not ok:
            raise PreviewError("Run rejected: " + reason)


def validate_preview_jobs(jobs, run):
    build = [j for j in jobs if j.get("name") == "Build Signed Release APK (1Password)"]
    if len(build) != 1 or build[0].get("conclusion") != "success":
        raise PreviewError("No unique successful signed-build job for this run attempt.")
    job = build[0]
    if job.get("run_attempt", run["run_attempt"]) != run["run_attempt"]:
        raise PreviewError("Build job belongs to a different attempt.")
    if job.get("head_sha", run["head_sha"]) != run["head_sha"]:
        raise PreviewError("Build job has a different source SHA.")
    steps = job.get("steps", [])
    for name in ("Fetch release-signing from 1Password and build signed release", "Upload signed preview APK", "Summarize signed preview"):
        found = [s for s in steps if s.get("name") == name]
        if len(found) != 1 or found[0].get("conclusion") != "success":
            raise PreviewError("Preview mode unproven: successful step missing: " + name)
    formal = [s for s in steps if s.get("name") == "Stage formal release assets"]
    if len(formal) != 1 or formal[0].get("conclusion") != "skipped":
        raise PreviewError("Formal release staging was not skipped; refusing this run.")
    # A skipped publish job is normally returned by Actions; absence is also
    # possible. In either case, a successful/running publish job is forbidden.
    for item in jobs:
        if item.get("name") == "publish" and item.get("conclusion") != "skipped":
            raise PreviewError("Formal publication job was not skipped.")
    return job


def select_artifact(artifacts, run):
    name = "signed-preview-apk-%s-%s" % (run["head_sha"], run["run_attempt"])
    matches = [a for a in artifacts if a.get("name") == name]
    if len(matches) != 1:
        raise PreviewError("Expected exactly one artifact named %s; got %s. Preview artifacts expire after 3 days." % (name, len(matches)))
    artifact = matches[0]
    if artifact.get("expired") is not False:
        raise PreviewError("Signed-preview artifact is expired or expiration state is unavailable.")
    wr = artifact.get("workflow_run")
    if not isinstance(wr, dict) or wr.get("id") != run["id"] or wr.get("head_sha") != run["head_sha"] or wr.get("head_branch") != "main":
        raise PreviewError("Artifact workflow_run does not match the requested run/SHA/main.")
    if not isinstance(artifact.get("size_in_bytes"), int) or not 0 < artifact["size_in_bytes"] <= MAX_ARCHIVE_BYTES:
        raise PreviewError("Unexpected signed-preview artifact size.")
    return artifact


def numeric_version(path):
    name = path.name
    prefix = re.match(r"\d+(?:\.\d+)*", name)
    numbers = tuple(int(v) for v in prefix.group(0).split(".")) if prefix else ()
    stable = not bool(re.search(r"(?:rc|beta|alpha|preview)", name, re.I))
    return numbers, stable, name


def find_tool(name, explicit=None, sdk=None):
    if explicit:
        candidate = Path(explicit).expanduser()
        if not candidate.is_file() or not os.access(candidate, os.X_OK):
            raise PreviewError("Tool is missing or not executable: " + str(candidate))
        return str(candidate.resolve())
    roots = [Path(sdk).expanduser()] if sdk else [
        Path(value).expanduser() for value in [os.environ.get("ANDROID_SDK_ROOT"), os.environ.get("ANDROID_HOME"), str(Path.home() / "Library/Android/sdk"), str(Path.home() / "Android/Sdk")] if value
    ]
    for root in roots:
        dirs = sorted((root / "build-tools").glob("*"), key=numeric_version, reverse=True)
        for directory in dirs:
            candidate = directory / name
            if candidate.is_file() and os.access(candidate, os.X_OK):
                return str(candidate.resolve())
    if not sdk:
        found = shutil.which(name)
        if found:
            return found
    raise PreviewError("Android SDK tool '%s' was not found; use --sdk or --%s." % (name, name))


def apk_metadata(badging, certificates, expected_cert, expected_version_code, expected_version_name):
    package_line = re.search(r"(?m)^package:\s+(.+)$", badging)
    fields = dict(re.findall(r"([A-Za-z]+)='([^']*)'", package_line.group(1))) if package_line else {}
    if fields.get("name") != PACKAGE:
        raise PreviewError("APK package is not " + PACKAGE)
    try:
        version_code = int(fields.get("versionCode", ""))
    except ValueError as exc:
        raise PreviewError("APK has no valid versionCode.") from exc
    if version_code != expected_version_code or fields.get("versionName") != expected_version_name:
        raise PreviewError("APK version does not match the version in the pinned source.")
    debuggable = bool(re.search(r"(?m)^application-debuggable(?:\s|$)", badging))
    if debuggable:
        raise PreviewError("Debuggable APK rejected; PR app-debug cannot validate Play Integrity.")
    signer_count = re.search(r"(?m)^Number of signers:\s*(\d+)\s*$", certificates)
    if not signer_count or int(signer_count.group(1)) != 1:
        raise PreviewError("Expected one current APK signer; inspect signing changes manually.")
    digests = re.findall(r"(?m)^Signer #\d+ certificate SHA-256 digest:\s*([0-9a-fA-F:]+)\s*$", certificates)
    if len(digests) != 1:
        raise PreviewError("Could not identify one APK signing certificate SHA-256.")
    actual_cert = normalize_certificate(digests[0])
    if actual_cert != normalize_certificate(expected_cert):
        raise PreviewError("APK signing certificate differs from the independently trusted --cert-sha256.")
    if re.search(r"(?im)^Signer #\d+ certificate DN:.*CN\s*=\s*Android Debug(?:,|$)", certificates):
        raise PreviewError("Android Debug signing certificate rejected.")
    return {"packageName": PACKAGE, "versionCode": version_code, "versionName": fields["versionName"], "debuggable": False, "certSha256": actual_cert}


def verify_apk(apk, args, version_code, version_name):
    apk = Path(apk).expanduser().resolve()
    if not apk.is_file():
        raise PreviewError("APK file does not exist: " + str(apk))
    signer = find_tool("apksigner", args.apksigner, args.sdk)
    try:
        aapt = find_tool("aapt", args.aapt, args.sdk)
    except PreviewError:
        if args.aapt:
            raise
        aapt = find_tool("aapt2", None, args.sdk)
    certs = command([signer, "verify", "--verbose", "--print-certs", str(apk)])
    badging = command([aapt, "dump", "badging", str(apk)])
    result = apk_metadata(badging, certs, args.cert_sha256, version_code, version_name)
    result.update({"apkPath": str(apk), "apkSha256": sha256_file(apk), "apkSizeBytes": apk.stat().st_size, "verificationTools": {"apksigner": signer, "aapt": aapt}})
    return result


def download_archive(artifact_id, destination):
    try:
        with Path(destination).open("xb") as f:
            process = subprocess.run([require_gh(), "api", "--method", "GET", "repos/%s/actions/artifacts/%s/zip" % (REPOSITORY, artifact_id)], stdout=f, stderr=subprocess.PIPE, timeout=600, check=False)
    except (OSError, subprocess.TimeoutExpired) as exc:
        raise PreviewError("Artifact download failed: " + str(exc)) from exc
    if process.returncode:
        raise PreviewError("GitHub artifact download failed (possibly expired); no APK was accepted.")
    if not 0 < Path(destination).stat().st_size <= MAX_ARCHIVE_BYTES:
        raise PreviewError("Downloaded artifact archive has an unexpected size.")


def verify_archive_digest(archive, artifact):
    actual = sha256_file(archive)
    expected = artifact.get("digest")
    if expected:
        if not re.fullmatch(r"sha256:[0-9a-fA-F]{64}", expected):
            raise PreviewError("Unknown artifact digest format; refusing to ignore it.")
        if actual != expected.split(":", 1)[1].lower():
            raise PreviewError("Downloaded archive does not match the GitHub artifact digest.")
        return actual, "verified"
    return actual, "unavailable_from_github"


def extract_apk(archive, directory):
    try:
        with zipfile.ZipFile(archive) as z:
            files = [entry for entry in z.infolist() if not entry.is_dir()]
            if len(files) != 1:
                raise PreviewError("Signed-preview artifact must contain exactly one APK file.")
            entry = files[0]
            name = entry.filename
            if PurePosixPath(name).name != name or "\\" in name or not name.endswith(".apk") or name.startswith("."):
                raise PreviewError("Unexpected APK path inside artifact archive.")
            if stat.S_ISLNK(entry.external_attr >> 16) or not 0 < entry.file_size <= MAX_ARCHIVE_BYTES:
                raise PreviewError("Unsafe APK entry or excessive uncompressed size.")
            destination = Path(directory) / name
            with z.open(entry) as source, destination.open("xb") as target:
                shutil.copyfileobj(source, target, 1024 * 1024)
            return destination
    except (zipfile.BadZipFile, RuntimeError, OSError) as exc:
        if isinstance(exc, PreviewError):
            raise
        raise PreviewError("Cannot read artifact archive: " + str(exc)) from exc


def write_json(path, value):
    path = Path(path).expanduser().resolve()
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("x", encoding="utf-8") as f:
        json.dump(value, f, indent=2, ensure_ascii=False)
        f.write("\n")


def fetch(args):
    sha = validate_sha(args.expected_sha)
    normalize_certificate(args.cert_sha256)
    # Require tools up front, before spending time downloading a large artifact.
    find_tool("apksigner", args.apksigner, args.sdk)
    try:
        find_tool("aapt", args.aapt, args.sdk)
    except PreviewError:
        if args.aapt:
            raise
        find_tool("aapt2", None, args.sdk)
    prefix = "repos/" + REPOSITORY
    workflow = github_api(prefix + "/actions/workflows/release-apk.yml")
    run = github_api(prefix + "/actions/runs/" + str(args.run_id))
    validate_run(run, sha, workflow["id"])
    if run.get("id") != args.run_id:
        raise PreviewError("GitHub returned another run ID.")
    source_workflow = remote_file(WORKFLOW, sha)
    workflow_hash = hashlib.sha256(source_workflow).hexdigest()
    if workflow_hash != REVIEWED_WORKFLOW_SHA256:
        raise PreviewError("Pinned workflow differs from the reviewed preview workflow. Review its preview/publication conditions before updating this tool's workflow hash.")
    jobs = github_pages(prefix + "/actions/runs/%s/attempts/%s/jobs" % (run["id"], run["run_attempt"]), "jobs")
    job = validate_preview_jobs(jobs, run)
    artifacts = github_pages(prefix + "/actions/runs/%s/artifacts" % run["id"], "artifacts")
    artifact = select_artifact(artifacts, run)
    code, name = parse_versions(remote_file("app/build.gradle.kts", sha).decode("utf-8"))
    out = Path(args.out).expanduser().resolve()
    if out.exists() and (not out.is_dir() or any(out.iterdir())):
        raise PreviewError("--out must be a new or empty directory; existing evidence is never overwritten.")
    out.mkdir(parents=True, exist_ok=True, mode=0o700)
    archive = out / "artifact.zip"
    download_archive(artifact["id"], archive)
    archive_sha, digest_status = verify_archive_digest(archive, artifact)
    apk = extract_apk(archive, out)
    result = verify_apk(apk, args, code, name)
    result.update({
        "schemaVersion": 1,
        "kind": "signed-preview",
        "createdAt": utc_now(),
        "headSha": sha,
        "workflowSha256": workflow_hash,
        "previewModeEvidence": "reviewed immutable workflow + successful conditional preview upload step + formal staging skipped",
        "github": {"repository": REPOSITORY, "runId": run["id"], "runAttempt": run["run_attempt"], "workflowId": run["workflow_id"], "workflowPath": WORKFLOW, "event": run["event"], "headBranch": run["head_branch"], "headSha": sha, "runUrl": run["html_url"], "buildJobId": job["id"], "artifactId": artifact["id"], "artifactName": artifact["name"], "artifactExpiresAt": artifact.get("expires_at")},
        "artifactArchiveSha256": archive_sha,
        "githubArtifactDigestStatus": digest_status,
        "playIntegrity": "not_verified",
        "realDeviceTest": "not_run",
        "limitations": ["Artifact/source linkage relies on GitHub Actions metadata and the audited workflow; this is not reproducible-build or SLSA attestation.", "Matching a trusted release certificate does not establish Firebase App Check registration or a Play Integrity verdict.", "This command does not install or launch the APK."],
    })
    write_json(out / "preview.json", result)
    print(json.dumps({"status": "artifact_verified", "manifest": str(out / "preview.json"), "apk": str(apk), "headSha": sha, "realDeviceTest": "not_run"}, ensure_ascii=False, indent=2))


def verify(args):
    if args.expected_version_code is None or args.expected_version_name is None:
        source = Path(__file__).resolve().parents[1] / "app/build.gradle.kts"
        if not source.is_file():
            raise PreviewError("Supply --expected-version-code and --expected-version-name when outside the repository.")
        local_code, local_name = parse_versions(source.read_text(encoding="utf-8"))
    else:
        local_code, local_name = args.expected_version_code, args.expected_version_name
    code = local_code if args.expected_version_code is None else args.expected_version_code
    name = local_name if args.expected_version_name is None else args.expected_version_name
    result = verify_apk(args.apk, args, code, name)
    result.update({"schemaVersion": 1, "kind": "local-apk-only", "createdAt": utc_now(), "headSha": None, "previewProvenance": "not_verified", "playIntegrity": "not_verified", "realDeviceTest": "not_run"})
    write_json(args.out, result)
    print(json.dumps({"status": "apk_identity_verified_only", "manifest": str(Path(args.out).expanduser().resolve()), "previewProvenance": "not_verified", "realDeviceTest": "not_run"}, indent=2))


def dispatch(args):
    sha = validate_sha(args.expected_sha)
    if not args.confirm_dispatch:
        raise PreviewError("Dispatch starts the existing signed build. Re-run with --confirm-dispatch after reviewing --expected-sha; it never publishes a release.")
    repo = github_api("repos/" + REPOSITORY)
    if repo.get("full_name") != REPOSITORY or repo.get("private") is not True:
        raise PreviewError("Existing preview workflow only runs in the private VocalLab repository.")
    main = github_api("repos/" + REPOSITORY + "/branches/main")
    if main.get("commit", {}).get("sha") != sha:
        raise PreviewError("main moved or --expected-sha is wrong. Refresh the source and expected SHA.")
    if hashlib.sha256(remote_file(WORKFLOW, sha)).hexdigest() != REVIEWED_WORKFLOW_SHA256:
        raise PreviewError("Workflow changed; inspect its preview/publication conditions first.")
    command([require_gh(), "workflow", "run", "release-apk.yml", "--repo", REPOSITORY, "--ref", "main", "-f", "mode=preview", "-f", "build_aab=false"])
    print("Signed preview requested on main. main can advance between the check and dispatch; fetch MUST verify the resulting run's exact head SHA. No run is selected automatically.")
    print("Inspect: gh run list --repo %s --workflow release-apk.yml --event workflow_dispatch --branch main --limit 10 --json databaseId,headSha,status,conclusion,url" % REPOSITORY)


def parser():
    root = argparse.ArgumentParser(description=__doc__)
    subs = root.add_subparsers(dest="action", required=True)
    download = subs.add_parser("fetch", help="Download one completed signed-preview run and verify APK identity")
    download.add_argument("--run-id", type=int, required=True)
    download.add_argument("--expected-sha", required=True)
    download.add_argument("--out", required=True, help="New or empty output directory")
    download.set_defaults(handler=fetch)
    local = subs.add_parser("verify", help="Verify a local APK, without claiming Actions provenance")
    local.add_argument("--apk", required=True)
    local.add_argument("--expected-version-code", type=int)
    local.add_argument("--expected-version-name")
    local.add_argument("--out", required=True, help="New JSON filename")
    local.set_defaults(handler=verify)
    for sub in (download, local):
        sub.add_argument("--cert-sha256", required=True, help="Independently trusted RELEASE certificate SHA-256; not an unverified value copied from this APK")
        sub.add_argument("--sdk", help="Android SDK root; otherwise ANDROID_SDK_ROOT, ANDROID_HOME and normal macOS paths are checked")
        sub.add_argument("--apksigner", help="Explicit executable path")
        sub.add_argument("--aapt", help="Explicit aapt or aapt2 executable path")
    start = subs.add_parser("dispatch", help="Explicitly trigger the existing workflow with mode=preview (no release publication)")
    start.add_argument("--expected-sha", required=True)
    start.add_argument("--confirm-dispatch", action="store_true")
    start.set_defaults(handler=dispatch)
    return root


def main(argv=None):
    args = parser().parse_args(argv)
    try:
        args.handler(args)
        return 0
    except (PreviewError, OSError, KeyError, ValueError) as exc:
        print("BLOCKED: " + str(exc), file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
