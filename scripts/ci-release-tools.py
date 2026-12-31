#!/usr/bin/env python3
"""Shared CI/CD release, metadata, artifact staging, notes, and cache-pruning CLI."""

from __future__ import annotations

import argparse
import base64
import hashlib
import html
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request
from collections import defaultdict
from datetime import datetime, timezone
from pathlib import Path

FOOTER_MARKER = "<!-- aperire-release-footer -->"
SEMVER_RE = re.compile(r"^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-[0-9A-Za-z.-]+)?$")
BASE_VERSION_RE = re.compile(r'versionName\s*=[^\n]*(?:\n\s*\?:)?\s*"([0-9]+\.[0-9]+\.[0-9]+)"')


def write_github_output(values: dict[str, str]) -> None:
    out_path = os.environ.get("GITHUB_OUTPUT")
    if not out_path:
        for key, value in values.items():
            print(f"{key}={value}")
        return
    with open(out_path, "a", encoding="utf-8") as fh:
        for key, value in values.items():
            fh.write(f"{key}={value}\n")


def run_cmd(cmd: list[str], *, check: bool = True, env: dict[str, str] | None = None) -> str:
    proc = subprocess.run(cmd, capture_output=True, text=True, check=False, env=env)
    if check and proc.returncode != 0:
        raise RuntimeError(f"Command failed ({proc.returncode}): {' '.join(cmd)}\n{proc.stderr.strip()}")
    return proc.stdout.strip()


def read_base_version(gradle_file: Path = Path("app/build.gradle.kts")) -> str:
    if gradle_file.is_file():
        match = BASE_VERSION_RE.search(gradle_file.read_text(encoding="utf-8"))
        if match:
            return match.group(1)
    return "0.1.0"


def extract_changelog_section(version: str, changelog_path: Path = Path("CHANGELOG.md")) -> str:
    if not changelog_path.is_file():
        return ""
    lines = changelog_path.read_text(encoding="utf-8").splitlines()
    candidates = [version]
    if "-" in version:
        candidates.append(version.split("-", 1)[0])
    start: int | None = None
    for candidate in candidates:
        header_re = re.compile(r"^##\s+\[?v?" + re.escape(candidate) + r"\]?(?:\s|$|\()")
        for idx, line in enumerate(lines):
            if header_re.match(line):
                start = idx + 1
                break
        if start is not None:
            break
    if start is None:
        return ""
    collected: list[str] = []
    for line in lines[start:]:
        if line.startswith("## "):
            break
        collected.append(line)
    return "\n".join(collected).strip()


def compute_semver_version_code(version_name: str) -> tuple[int, bool]:
    match = SEMVER_RE.match(version_name)
    if not match:
        raise ValueError(f"Invalid SemVer version: {version_name} (expected MAJOR.MINOR.PATCH[-prerelease])")
    major, minor, patch = int(match.group(1)), int(match.group(2)), int(match.group(3))
    base_code = major * 10000 + minor * 100 + patch
    prerelease = match.group(4)
    if not prerelease:
        return max(1, base_code * 100 + 99), False

    lower = prerelease[1:].lower()
    num_match = re.search(r"(\d+)$", lower)
    num = int(num_match.group(1)) if num_match else 0
    if lower.startswith("alpha"):
        offset = min(29, max(1, num))
    elif lower.startswith("beta"):
        offset = 30 + min(29, num)
    elif lower.startswith("rc"):
        offset = 60 + min(38, num)
    else:
        offset = 0
    return max(1, base_code * 100 + offset), True


def resolve_monotonic_timestamp_code(target_repo: str, tag: str | None, query_token: str | None) -> int:
    code = int(datetime.now(timezone.utc).strftime("%y%m%d%H"))
    if not query_token:
        return code
    env = {**os.environ, "GH_TOKEN": query_token}
    endpoint = f"repos/{target_repo}/releases/tags/{tag}" if tag else f"repos/{target_repo}/releases?per_page=10"
    jq = '.body // ""' if tag else '[.[].body // ""] | join("\\n")'
    proc = subprocess.run(["gh", "api", endpoint, "--jq", jq], capture_output=True, text=True, check=False, env=env)
    if proc.returncode == 0 and proc.stdout:
        prev_codes = [int(m) for m in re.findall(r"versionCode=(\d+)", proc.stdout)]
        if prev_codes and code <= max(prev_codes):
            code = max(prev_codes) + 1
    return code


def cmd_resolve_release(args: argparse.Namespace) -> None:
    event_name = os.environ.get("EVENT_NAME", "")
    input_tag = args.tag or os.environ.get("INPUT_TAG") or ""
    head_sha = os.environ.get("HEAD_SHA", "")
    repo = os.environ.get("REPO", "")
    gh_token = os.environ.get("GH_TOKEN", "")
    gh_env = {**os.environ, "GH_TOKEN": gh_token} if gh_token else None

    def gh_api(endpoint: str, jq: str) -> str:
        return run_cmd(["gh", "api", endpoint, "--jq", jq], env=gh_env)

    def tag_exists(tag: str) -> bool:
        if not repo or not gh_token:
            return False
        proc = subprocess.run(
            ["gh", "api", f"repos/{repo}/git/ref/tags/{tag}"],
            capture_output=True,
            text=True,
            env=gh_env,
        )
        return proc.returncode == 0

    if input_tag:
        raw_tag = input_tag if input_tag.startswith("v") else f"v{input_tag}"
        sha = head_sha
        if repo and gh_token:
            sha = gh_api(f"repos/{repo}/commits/{raw_tag}", ".sha")
        should_release = "true"
        exists = "true"
    else:
        subject = run_cmd(["git", "log", "-1", "--format=%s", "HEAD"], check=False)
        release_match = re.match(r"^chore\(release\):\s*v?([0-9]+\.[0-9]+\.[0-9]+(?:-[0-9A-Za-z.-]+)?)\s*$", subject)
        if not release_match:
            write_github_output({"should_release": "false"})
            print(f"Commit subject is not a release commit ({subject!r}); skipping release.")
            return
        version_name = release_match.group(1)
        gradle_path = Path("app/build.gradle.kts")
        if gradle_path.is_file():
            gradle_version = read_base_version(gradle_path)
            if gradle_version != version_name:
                raise ValueError(
                    f"Release commit version {version_name} does not match app/build.gradle.kts versionName {gradle_version}"
                )
        raw_tag = f"v{version_name}"
        sha = head_sha
        exists = "true" if tag_exists(raw_tag) else "false"
        should_release = "true"

    version_name = raw_tag[1:] if raw_tag.startswith("v") else raw_tag
    version_code, is_prerelease = compute_semver_version_code(version_name)
    write_github_output(
        {
            "should_release": should_release,
            "tag": raw_tag,
            "name": version_name,
            "code": str(version_code),
            "prerelease": "true" if is_prerelease else "false",
            "sha": sha,
            "tag_exists": exists,
        }
    )


def cmd_resolve_personal(args: argparse.Namespace) -> None:
    current_repo = os.environ["CURRENT_REPO"]
    target_repo = os.environ.get("PERSONAL_RELEASE_REPO") or current_repo
    if target_repo == "sayakaho/Aperire":
        raise ValueError(
            "Refusing to publish a personal drive.readonly APK to sayakaho/Aperire. "
            "Configure repository variable PERSONAL_RELEASE_REPO first."
        )
    event_name = os.environ.get("EVENT_NAME", "")
    input_tag = os.environ.get("INPUT_TAG", "")
    ref_name = os.environ.get("REF_NAME", "")
    run_number = os.environ.get("RUN_NUMBER", "1")
    if input_tag:
        raw_tag = input_tag
    elif event_name == "push":
        raw_tag = ref_name
    else:
        raw_tag = f"v{read_base_version()}-personal.{run_number}"

    version_name = raw_tag[1:] if raw_tag.startswith("v") else raw_tag
    _, is_prerelease = compute_semver_version_code(version_name)
    cross_repo = target_repo != current_repo
    query_token = os.environ.get("RELEASE_TOKEN") if cross_repo else os.environ.get("DEFAULT_TOKEN")
    if not query_token:
        query_token = os.environ.get("DEFAULT_TOKEN", "")
    version_code = resolve_monotonic_timestamp_code(target_repo, None, query_token)
    write_github_output(
        {
            "tag": raw_tag,
            "name": version_name,
            "code": str(version_code),
            "prerelease": "true" if is_prerelease else "false",
            "target_repo": target_repo,
            "cross_repo": "true" if cross_repo else "false",
        }
    )


def cmd_resolve_nightly(_args: argparse.Namespace) -> None:
    now = datetime.now(timezone.utc)
    base_ver = read_base_version()
    short_sha = run_cmd(["git", "rev-parse", "--short=7", "HEAD"])
    version_name = f"{base_ver}-nightly.{now.strftime('%Y%m%d')}.{short_sha}"
    repo = os.environ["REPO"]
    token = os.environ.get("GH_TOKEN", "")
    version_code = resolve_monotonic_timestamp_code(repo, "nightly", token)
    write_github_output(
        {
            "name": version_name,
            "code": str(version_code),
            "date_display": now.strftime("%Y-%m-%d"),
            "short_sha": short_sha,
        }
    )


def cmd_decode_keystore(args: argparse.Namespace) -> None:
    required_vars = args.require_env or []
    missing = [name for name in required_vars if not os.environ.get(name)]
    if missing:
        if args.optional:
            print(f"::warning::Optional signing secrets missing ({', '.join(missing)}); skipping signing.")
            write_github_output({"keystore_path": "", "has_signing": "false"})
            return
        raise ValueError(f"Missing required secret(s): {', '.join(missing)}")

    raw_b64 = os.environ.get(args.keystore_env, "")
    runner_temp = Path(os.environ.get("RUNNER_TEMP", "/tmp"))
    keystore_file = runner_temp / args.filename
    keystore_file.write_bytes(base64.b64decode(raw_b64))
    write_github_output({"keystore_path": str(keystore_file), "has_signing": "true"})


RELEASE_ABI_VARIANTS: list[tuple[str, str]] = [
    ("arm64-v8a", "Recommended (most phones)"),
    ("armeabi-v7a", "Older 32-bit ARM"),
    ("x86_64", "Emulators / Intel"),
    ("universal", "Universal (all ABIs)"),
]


def cmd_stage_apk(args: argparse.Namespace) -> None:
    apk_dir = Path(args.apk_dir)
    if args.release_splits:
        stage_release_split_apks(apk_dir, args)
        return

    candidates = sorted(
        p for p in apk_dir.glob("*.apk") if (args.allow_unsigned or not p.name.endswith("-unsigned.apk"))
    )
    if args.abi:
        candidates = [p for p in candidates if args.abi in p.name]
    if not candidates:
        raise FileNotFoundError(f"Expected APK in {apk_dir} (allow_unsigned={args.allow_unsigned}), found none.")
    apk_src = candidates[0]

    if args.size_report_title:
        report = run_cmd(
            [
                sys.executable,
                "scripts/apk-size-report.py",
                str(apk_src),
                "--title",
                args.size_report_title,
                "--require-16kb",
            ]
        )
        print(report)
        summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
        if summary_path:
            with open(summary_path, "a", encoding="utf-8") as fh:
                fh.write(report + "\n")

    if args.skip_dist:
        return

    dist_dir = Path(args.dist_dir)
    dist_dir.mkdir(parents=True, exist_ok=True)
    apk_dst = dist_dir / args.apk_name
    shutil.copy2(apk_src, apk_dst)

    digest = hashlib.sha256(apk_dst.read_bytes()).hexdigest()
    (dist_dir / "SHA256SUMS.txt").write_text(f"{digest}  {args.apk_name}\n", encoding="utf-8")
    size_mb = f"{apk_dst.stat().st_size / 1048576:.1f} MB"
    write_github_output({"apk_name": args.apk_name, "apk_size": size_mb, "apk_sha256": digest})


def stage_release_split_apks(apk_dir: Path, args: argparse.Namespace) -> None:
    stem = args.apk_name.removesuffix(".apk")
    staged: list[tuple[str, Path]] = []
    for abi, _label in RELEASE_ABI_VARIANTS:
        matches = sorted(
            p for p in apk_dir.glob(f"*{abi}*.apk")
            if (args.allow_unsigned or not p.name.endswith("-unsigned.apk"))
        )
        if not matches:
            raise FileNotFoundError(f"Missing {abi} split APK in {apk_dir}")
        staged.append((f"{stem}-{abi}.apk", matches[0]))

    # Keep the legacy unsuffixed asset name as universal so CDN mirrors, browser UA-agnostic downloads & old links work on any ABI.
    alias_name = args.apk_name
    staged.append((alias_name, next(src for name, src in staged if name == f"{stem}-universal.apk")))

    summary_lines: list[str] = []
    for index, (target_name, apk_src) in enumerate(staged):
        title = f"{args.size_report_title} ({target_name})" if args.size_report_title else ""
        if title:
            report = run_cmd(
                [
                    sys.executable,
                    "scripts/apk-size-report.py",
                    str(apk_src),
                    "--title",
                    title,
                    "--require-16kb",
                ]
            )
            print(report)
            if index < len(RELEASE_ABI_VARIANTS):
                summary_lines.append(report + "\n")

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path and summary_lines:
        with open(summary_path, "a", encoding="utf-8") as fh:
            fh.writelines(summary_lines)

    if args.skip_dist:
        return

    dist_dir = Path(args.dist_dir)
    dist_dir.mkdir(parents=True, exist_ok=True)
    checksums: list[str] = []
    manifest: list[dict[str, str]] = []
    for target_name, apk_src in staged:
        apk_dst = dist_dir / target_name
        shutil.copy2(apk_src, apk_dst)
        digest = hashlib.sha256(apk_dst.read_bytes()).hexdigest()
        size_mb = f"{apk_dst.stat().st_size / 1048576:.1f} MB"
        checksums.append(f"{digest}  {target_name}\n")
        if target_name != alias_name:
            manifest.append({"name": target_name, "size": size_mb, "sha256": digest})

    (dist_dir / "SHA256SUMS.txt").write_text("".join(checksums), encoding="utf-8")
    primary = manifest[0]
    write_github_output({
        "apk_name": alias_name,
        "apk_size": primary["size"],
        "apk_sha256": primary["sha256"],
        "apk_manifest": json.dumps(manifest, separators=(",", ":")),
    })


def build_verification_details(entries: list[dict[str, str]], repo: str) -> str:
    sha_lines = "\n".join(f"{e['sha256']}  {e['name']}" for e in entries)
    verify_target = entries[0]["name"] if len(entries) == 1 else "<apk_file>"
    return (
        "<details>\n"
        "<summary>Verify APK integrity (SHA-256 &amp; SLSA Provenance)</summary>\n\n"
        "**SHA-256** (also in `SHA256SUMS.txt`)\n"
        "```text\n"
        f"{sha_lines}\n"
        "```\n\n"
        "**Verify checksum**\n"
        "```bash\n"
        "sha256sum -c --ignore-missing SHA256SUMS.txt\n"
        "```\n\n"
        "**Verify GitHub SLSA build provenance**\n"
        "```bash\n"
        f"gh attestation verify {verify_target} -R {repo}\n"
        "```\n\n"
        "</details>\n"
    )


def cmd_render_release_notes(_args: argparse.Namespace) -> None:
    repo = os.environ["REPO"]
    release_tag = os.environ["RELEASE_TAG"]
    version = os.environ["VERSION"]
    is_prerelease = os.environ.get("IS_PRERELEASE") == "true"
    apk_name = os.environ["APK_NAME"]
    apk_size = os.environ["APK_SIZE"]
    apk_sha256 = os.environ["APK_SHA256"]
    apk_manifest_raw = os.environ.get("APK_MANIFEST", "").strip()

    proc = subprocess.run(
        ["gh", "api", f"repos/{repo}/releases/tags/{release_tag}", "--jq", '.body // ""'],
        capture_output=True,
        text=True,
        check=False,
    )
    existing_body = proc.stdout if proc.returncode == 0 else ""
    marker_idx = existing_body.find(FOOTER_MARKER)
    base_body = (existing_body[:marker_idx] if marker_idx != -1 else existing_body).strip()
    if not base_body:
        base_body = extract_changelog_section(version)

    if not base_body:
        write_github_output({"body_path": "", "generate_notes": "true"})
        return

    nightly_url = f"https://github.com/{repo}/releases/tag/nightly"
    tip_line = (
        "This is a pre-release build and is not synced to the stable CDN at "
        "[aperire.dollchestra.com](https://aperire.dollchestra.com)."
        if is_prerelease
        else "You can also download directly from [aperire.dollchestra.com](https://aperire.dollchestra.com) "
        "or update in-app via **Settings → About → Check for updates** (picks your device's ABI automatically)."
    )

    download_rows: list[str] = []
    verification_entries: list[dict[str, str]] = []
    if apk_manifest_raw:
        label_by_abi = dict(RELEASE_ABI_VARIANTS)
        for item in json.loads(apk_manifest_raw):
            name = item["name"]
            label = next((v for k, v in label_by_abi.items() if f"-{k}.apk" in name), "Android")
            url = f"https://github.com/{repo}/releases/download/{release_tag}/{name}"
            download_rows.append(
                f"| {label} | [`{name}`]({url}) | `{item['size']}` | Android 9 (`API 28`)+ |"
            )
            verification_entries.append({"name": name, "sha256": item["sha256"]})
        header = "| Target | File | Size | Min Android |\n| :--- | :--- | :--- | :--- |\n"
        footer_hint = "\n"
    else:
        apk_url = f"https://github.com/{repo}/releases/download/{release_tag}/{apk_name}"
        download_rows.append(
            f"| Android | [`{apk_name}`]({apk_url}) | `{apk_size}` | Android 9 (`API 28`)+ |"
        )
        verification_entries.append({"name": apk_name, "sha256": apk_sha256})
        header = "| Target | File | Size | Min Android |\n| :--- | :--- | :--- | :--- |\n"
        footer_hint = "\n"

    notes = (
        f"{base_body}\n\n"
        f"{FOOTER_MARKER}\n"
        "---\n\n"
        "### Download & Verification\n\n"
        f"{header}{'\n'.join(download_rows)}\n\n"
        "All APKs: Release Key signed + SLSA Provenance."
        f"{footer_hint}\n"
        "> [!TIP]\n"
        f"> {tip_line}\n\n"
        f"[![Nightly](https://img.shields.io/badge/Nightly-Pre--release-0F766E?logo=github)]({nightly_url})\n\n"
        f"{build_verification_details(verification_entries, repo)}"
    )
    notes_file = Path("release-dist/RELEASE_NOTES.md")
    notes_file.parent.mkdir(parents=True, exist_ok=True)
    notes_file.write_text(notes, encoding="utf-8")
    write_github_output({"body_path": str(notes_file), "generate_notes": "false"})


def cmd_render_personal_notes(_args: argparse.Namespace) -> None:
    version = os.environ["VERSION"]
    version_code = os.environ["VERSION_CODE"]
    meta_header = f"<!-- aperire-personal-meta: versionName={version} versionCode={version_code} -->"
    extracted = extract_changelog_section(version)
    body = extracted or (
        "Personal build with Google Drive full read-only browsing enabled "
        "(`GOOGLE_DRIVE_READONLY_ENABLED=true`)."
    )
    notes_file = Path("release-dist/PERSONAL_NOTES.md")
    notes_file.parent.mkdir(parents=True, exist_ok=True)
    notes_file.write_text(f"{meta_header}\n{body}\n", encoding="utf-8")
    write_github_output({"body_path": str(notes_file)})


def cmd_render_nightly_notes(_args: argparse.Namespace) -> None:
    repo = os.environ["REPO"]
    version_name = os.environ["VERSION_NAME"]
    version_code = os.environ["VERSION_CODE"]
    date_display = os.environ["DATE_DISPLAY"]
    short_sha = os.environ["SHORT_SHA"]
    apk_name = os.environ["APK_NAME"]
    apk_size = os.environ["APK_SIZE"]
    apk_sha256 = os.environ["APK_SHA256"]

    tags = run_cmd(["git", "tag", "--list", "v*", "--sort=-v:refname"], check=False).splitlines()
    last_tag = tags[0].strip() if tags else ""
    if last_tag:
        commit_list = run_cmd(
            ["git", "log", f"{last_tag}..HEAD", "--no-merges", "--max-count=30", "--format=- %s (`%h`)"],
            check=False,
        )
        range_heading = f"### Changes since `{last_tag}`"
        if not commit_list:
            commit_list = f"- No new code commits since `{last_tag}`."
    else:
        commit_list = run_cmd(["git", "log", "-n", "20", "--no-merges", "--format=- %s (`%h`)"], check=False)
        range_heading = "### Recent commits"

    apk_url = f"https://github.com/{repo}/releases/download/nightly/{apk_name}"
    notes = (
        f"<!-- aperire-nightly-meta: versionName={version_name} versionCode={version_code} -->\n"
        f"Automated nightly build from `main` (`{short_sha}`) on **{date_display}**.\n\n"
        "> [!NOTE]\n"
        "> **Aperire Nightly** uses a separate package ID (`com.dollchestra.aperire.nightly`) and signing key, "
        "so it installs alongside the Stable release without overwriting your reading library. "
        "Expect experimental changes and occasional database resets.\n\n"
        f"{range_heading}\n\n"
        f"{commit_list}\n\n"
        f"{FOOTER_MARKER}\n"
        "---\n\n"
        "### Download & Verification\n\n"
        "| File | Version | Size | Min Android | Signed |\n"
        "| :--- | :--- | :--- | :--- | :--- |\n"
        f"| [`{apk_name}`]({apk_url}) | `{version_name}` (`{version_code}`) | `{apk_size}` | "
        "Android 9 (`API 28`)+ | Nightly Key + SLSA Provenance |\n\n"
        f"{build_verification_details([{'name': apk_name, 'sha256': apk_sha256}], repo)}"
    )
    notes_file = Path("release-dist/NIGHTLY_NOTES.md")
    notes_file.parent.mkdir(parents=True, exist_ok=True)
    notes_file.write_text(notes, encoding="utf-8")
    write_github_output({"body_path": str(notes_file)})


def cmd_prune_caches(args: argparse.Namespace) -> None:
    repo = os.environ["REPO"]
    prefix_re = re.compile(r"^((?:gradle|bun|rust)-[a-z0-9-]+-v\d+)")
    raw = run_cmd(["gh", "api", "--paginate", f"repos/{repo}/actions/caches?per_page=100", "--jq", ".actions_caches[]"])
    caches = [json.loads(line) for line in raw.splitlines() if line.strip()]
    now = datetime.now(timezone.utc)
    groups: dict[str, list[dict]] = defaultdict(list)
    for entry in caches:
        if entry.get("ref") != "refs/heads/main":
            continue
        match = prefix_re.match(entry.get("key", ""))
        if match:
            groups[match.group(1)].append(entry)

    def parse_ts(val: str | None) -> datetime:
        if not val:
            return datetime.min.replace(tzinfo=timezone.utc)
        return datetime.fromisoformat(val.replace("Z", "+00:00"))

    deleted = 0
    reclaimed = 0
    for prefix, entries in sorted(groups.items()):
        entries.sort(
            key=lambda e: max(parse_ts(e.get("last_accessed_at")), parse_ts(e.get("created_at"))),
            reverse=True,
        )
        for entry in entries[args.keep_per_prefix :]:
            last_touch = max(parse_ts(entry.get("last_accessed_at")), parse_ts(entry.get("created_at")))
            if (now - last_touch).total_seconds() < args.min_idle_seconds:
                continue
            cache_id = entry["id"]
            proc = subprocess.run(
                ["gh", "api", "-X", "DELETE", f"repos/{repo}/actions/caches/{cache_id}"],
                capture_output=True,
                text=True,
                check=False,
            )
            if proc.returncode == 0:
                deleted += 1
                reclaimed += int(entry.get("size_in_bytes", 0))
            else:
                print(f"Skipping cache {cache_id} ({prefix}): {proc.stderr.strip()}")
    print(f"Pruned {deleted} superseded main caches ({reclaimed / 1048576:.1f} MB reclaimed).")


def format_markdown_for_telegram_html(markdown: str) -> str:
    """Convert GitHub release markdown (including bilingual sections) into compact Telegram HTML."""
    lines_out: list[str] = []
    commit_link_re = re.compile(r"\s*\(\[([0-9a-f]{7,40})\]\(https://github\.com/[^)]+/commit/[^)]+\)\)")
    md_link_re = re.compile(r"\[([^\]]+)\]\((https?://[^)\s]+)\)")
    inline_code_re = re.compile(r"`([^`]+)`")
    bold_re = re.compile(r"\*\*([^*]+)\*\*")
    html_comment_re = re.compile(r"^<!--.*-->$")
    lang_open_re = re.compile(r"^<!--\s*lang:([A-Za-z0-9_-]+)\s*-->$")
    details_tag_re = re.compile(r"^</?(?:details|summary)(?:\s[^>]*)?>$", re.IGNORECASE)
    summary_line_re = re.compile(r"^<summary>.*</summary>$", re.IGNORECASE)
    divider_re = re.compile(r"^(?:---+|\*\*\*+)$")
    divider_token = "———"

    def append_divider() -> None:
        non_empty = [line for line in lines_out if line]
        if not non_empty or non_empty[-1] == divider_token:
            return
        if lines_out and lines_out[-1] != "":
            lines_out.append("")
        lines_out.append(divider_token)
        lines_out.append("")

    def format_inline(raw: str) -> str:
        cleaned = commit_link_re.sub("", raw).strip()
        placeholders: list[str] = []

        def stash(rendered: str) -> str:
            idx = len(placeholders)
            placeholders.append(rendered)
            return f"\x00PH{idx}\x00"

        def repl_code(m: re.Match[str]) -> str:
            return stash(f"<code>{html.escape(m.group(1))}</code>")

        def repl_link(m: re.Match[str]) -> str:
            label = html.escape(m.group(1))
            href = html.escape(m.group(2), quote=True)
            return stash(f'<a href="{href}">{label}</a>')

        tmp = inline_code_re.sub(repl_code, cleaned)
        tmp = md_link_re.sub(repl_link, tmp)
        tmp = html.escape(tmp)
        tmp = bold_re.sub(r"<b>\1</b>", tmp)
        for idx in range(len(placeholders) - 1, -1, -1):
            tmp = tmp.replace(f"\x00PH{idx}\x00", placeholders[idx])
        return tmp

    for raw_line in markdown.splitlines():
        stripped = raw_line.strip()
        if not stripped:
            if lines_out and lines_out[-1] != "":
                lines_out.append("")
            continue
        if lang_open_re.match(stripped):
            append_divider()
            continue
        if html_comment_re.match(stripped) or details_tag_re.match(stripped) or summary_line_re.match(stripped):
            continue
        if divider_re.match(stripped):
            append_divider()
            continue
        if stripped.startswith("#"):
            heading = stripped.lstrip("#").strip()
            if heading:
                if lines_out and lines_out[-1] != "":
                    lines_out.append("")
                lines_out.append(f"<b>{format_inline(heading)}</b>")
            continue
        if stripped.startswith(("- ", "* ")):
            lines_out.append(f"• {format_inline(stripped[2:])}")
            continue
        lines_out.append(format_inline(stripped))

    return "\n".join(lines_out).strip()


TELEGRAM_UTF16_LIMIT = 4096
TELEGRAM_CHUNK_BUDGET = 3700

_HTML_TAG_RE = re.compile(r"<(/?)([a-zA-Z][a-zA-Z0-9]*)([^>]*)>")


def _utf16_len(text: str) -> int:
    return len(text.encode("utf-16-le")) // 2


def _merge_stack(carried: list[tuple[str, str]], content: str) -> list[tuple[str, str]]:
    """Apply HTML tags in `content` on top of carried open tags as (name, opening markup) pairs."""
    stack = list(carried)
    for match in _HTML_TAG_RE.finditer(content):
        closing, name = match.group(1), match.group(2)
        if closing:
            for idx in range(len(stack) - 1, -1, -1):
                if stack[idx][0] == name:
                    del stack[idx:]
                    break
        else:
            stack.append((name, match.group(0)))
    return stack


def _closing_len(stack: list[tuple[str, str]]) -> int:
    return sum(_utf16_len(f"</{name}>") for name, _ in stack)


def _suffix(stack: list[tuple[str, str]]) -> str:
    return "".join(f"</{name}>" for name, _ in reversed(stack))


def _split_long_line(line: str, budget: int) -> list[str]:
    """Split a single over-budget line while keeping Telegram HTML tags balanced."""
    pieces: list[str] = []
    current = ""
    open_stack: list[tuple[str, str]] = []
    i = 0
    while i < len(line):
        if line[i] == "<":
            match = _HTML_TAG_RE.match(line, i)
            if match:
                token = match.group(0)
                closing = match.group(1) == "/"
                next_stack = list(open_stack)
                if closing:
                    for idx in range(len(next_stack) - 1, -1, -1):
                        if next_stack[idx][0] == match.group(2):
                            del next_stack[idx:]
                            break
                else:
                    next_stack.append((match.group(2), token))
                projected_stack = next_stack
                if current and _utf16_len(current + token) + _closing_len(projected_stack) > budget:
                    pieces.append(current + _suffix(open_stack))
                    current = "".join(opening for _, opening in open_stack)
                    continue
                current += token
                open_stack = next_stack
                i = match.end()
                continue
        char = line[i]
        if current and _utf16_len(current + char) + _closing_len(open_stack) > budget:
            pieces.append(current + _suffix(open_stack))
            current = "".join(opening for _, opening in open_stack)
            continue
        current += char
        i += 1
    if current:
        pieces.append(current + _suffix(open_stack))
    return pieces


def split_telegram_html(body: str, budget: int = TELEGRAM_CHUNK_BUDGET) -> list[str]:
    """Split Telegram HTML into <= budget UTF-16-unit chunks on line boundaries, keeping tags balanced."""
    if _utf16_len(body) <= budget:
        return [body] if body else []

    chunks: list[str] = []
    buf_lines: list[str] = []
    carried_open: list[tuple[str, str]] = []

    def render_chunk(lines: list[str]) -> tuple[str, list[tuple[str, str]]]:
        content = "\n".join(lines)
        end_stack = _merge_stack(carried_open, content)
        prefix = "".join(opening for _, opening in carried_open)
        closing = "".join(f"</{name}>" for name, _ in reversed(end_stack))
        return prefix + content + closing, end_stack

    def flush() -> None:
        nonlocal buf_lines, carried_open
        if not buf_lines:
            return
        text, end_stack = render_chunk(buf_lines)
        chunks.append(text)
        carried_open = end_stack
        buf_lines = []

    for line in body.split("\n"):
        if buf_lines:
            candidate, _ = render_chunk(buf_lines + [line])
            if _utf16_len(candidate) <= budget:
                buf_lines.append(line)
                continue
            flush()
        rendered_line, _ = render_chunk([line])
        if _utf16_len(rendered_line) > budget:
            overhead = sum(_utf16_len(opening) for _, opening in carried_open) + _closing_len(carried_open)
            for piece in _split_long_line(line, max(1, budget - overhead)):
                buf_lines.append(piece)
                flush()
            continue
        buf_lines.append(line)
    flush()
    return chunks


def cmd_notify_telegram(args: argparse.Namespace) -> None:
    bot_token = os.environ.get("TELEGRAM_BOT_TOKEN", "").strip()
    chat_id = os.environ.get("TELEGRAM_CHAT_ID", "").strip()
    thread_id = os.environ.get("TELEGRAM_THREAD_ID", "").strip()

    if not args.dry_run and (not bot_token or not chat_id):
        print("::warning::TELEGRAM_BOT_TOKEN or TELEGRAM_CHAT_ID is not configured; skipping Telegram notification.")
        return

    repo = os.environ["REPO"]
    release_tag = os.environ["RELEASE_TAG"]
    version = os.environ["VERSION"]
    is_prerelease = os.environ.get("IS_PRERELEASE") == "true"
    apk_name = os.environ["APK_NAME"]
    apk_size = os.environ["APK_SIZE"]
    notes_path = Path(os.environ.get("RELEASE_NOTES_PATH", "release-dist/RELEASE_NOTES.md"))

    raw_body = ""
    if notes_path.is_file():
        full_notes = notes_path.read_text(encoding="utf-8")
        marker_idx = full_notes.find(FOOTER_MARKER)
        raw_body = (full_notes[:marker_idx] if marker_idx != -1 else full_notes).strip()
    if not raw_body:
        raw_body = extract_changelog_section(version)

    release_url = f"https://github.com/{repo}/releases/tag/{release_tag}"
    gh_apk_url = f"https://github.com/{repo}/releases/download/{release_tag}/{apk_name}"
    title = (
        f"🧪 <b>Aperire {html.escape(release_tag)} (Pre-release)</b>"
        if is_prerelease
        else f"🎉 <b>Aperire {html.escape(release_tag)}</b>"
    )
    meta = f"<code>{html.escape(apk_name)}</code> · <code>{html.escape(apk_size)}</code> · Android 9+"
    formatted_body = format_markdown_for_telegram_html(raw_body) if raw_body else ""

    parts = [title, meta]
    if formatted_body:
        parts.extend(["", formatted_body])
    full_text = "\n".join(parts)
    chunks = split_telegram_html(full_text)
    if not chunks:
        chunks = [full_text]

    if is_prerelease:
        keyboard = [
            [
                {"text": "⬇️ Download APK", "url": gh_apk_url},
                {"text": "📋 GitHub Release", "url": release_url},
            ]
        ]
    else:
        keyboard = [
            [
                {"text": "⬇️ Download APK", "url": "https://dl.aperire.dollchestra.com/latest"},
                {"text": "📋 GitHub Release", "url": release_url},
            ],
            [
                {"text": "🔐 SHA-256", "url": "https://dl.aperire.dollchestra.com/latest/sha256"},
            ],
        ]

    total = len(chunks)
    payloads: list[dict[str, object]] = []
    for index, chunk in enumerate(chunks, start=1):
        text = chunk
        if total > 1:
            text = f"{chunk}\n<i>({index}/{total})</i>"
        payload: dict[str, object] = {
            "chat_id": int(chat_id) if re.fullmatch(r"-?\d+", chat_id) else chat_id,
            "text": text,
            "parse_mode": "HTML",
            "link_preview_options": {"is_disabled": True},
        }
        if index == total:
            payload["reply_markup"] = {"inline_keyboard": keyboard}
        if thread_id:
            payload["message_thread_id"] = int(thread_id)
        payloads.append(payload)

    if args.dry_run:
        print(json.dumps(payloads, ensure_ascii=False, indent=2))
        return

    endpoint = f"https://api.telegram.org/bot{bot_token}/sendMessage"
    for payload in payloads:
        body_bytes = json.dumps(payload).encode("utf-8")
        req = urllib.request.Request(
            endpoint,
            data=body_bytes,
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        last_err = ""
        for attempt in range(1, 4):
            try:
                with urllib.request.urlopen(req, timeout=20) as resp:
                    resp_data = json.loads(resp.read().decode("utf-8"))
                    if resp_data.get("ok"):
                        msg_id = resp_data.get("result", {}).get("message_id")
                        print(f"Sent Telegram release notification chunk (message_id={msg_id}).")
                        break
                    last_err = f"Telegram API returned ok=false: {resp_data.get('description', 'unknown error')}"
            except urllib.error.HTTPError as err:
                err_body = err.read().decode("utf-8", errors="replace")
                last_err = f"HTTP {err.code}: {err_body}"
            except urllib.error.URLError as err:
                last_err = f"Network error: {err.reason}"
            if attempt < 3:
                time.sleep(3 * attempt)
        else:
            raise RuntimeError(f"Failed to send Telegram release notification: {last_err}")
    print(f"Sent {total} Telegram release notification message(s).")


def main() -> int:
    parser = argparse.ArgumentParser(description="Shared CI/CD release helper")
    sub = parser.add_subparsers(dest="command", required=True)

    p_rel = sub.add_parser("resolve-release")
    p_rel.add_argument("--tag", default="")
    p_rel.set_defaults(func=cmd_resolve_release)

    p_pers = sub.add_parser("resolve-personal")
    p_pers.set_defaults(func=cmd_resolve_personal)

    p_night = sub.add_parser("resolve-nightly")
    p_night.set_defaults(func=cmd_resolve_nightly)

    p_ks = sub.add_parser("decode-keystore")
    p_ks.add_argument("--keystore-env", required=True)
    p_ks.add_argument("--require-env", action="append", default=[])
    p_ks.add_argument("--filename", required=True)
    p_ks.add_argument("--optional", action="store_true")
    p_ks.set_defaults(func=cmd_decode_keystore)

    p_stage = sub.add_parser("stage-apk")
    p_stage.add_argument("--apk-dir", required=True)
    p_stage.add_argument("--apk-name", required=True)
    p_stage.add_argument("--dist-dir", default="release-dist")
    p_stage.add_argument("--release-splits", action="store_true")
    p_stage.add_argument("--abi", default="")
    p_stage.add_argument("--allow-unsigned", action="store_true")
    p_stage.add_argument("--skip-dist", action="store_true")
    p_stage.add_argument("--size-report-title", default="")
    p_stage.set_defaults(func=cmd_stage_apk)

    sub.add_parser("render-release-notes").set_defaults(func=cmd_render_release_notes)
    sub.add_parser("render-personal-notes").set_defaults(func=cmd_render_personal_notes)
    sub.add_parser("render-nightly-notes").set_defaults(func=cmd_render_nightly_notes)

    p_tg = sub.add_parser("notify-telegram")
    p_tg.add_argument("--dry-run", action="store_true")
    p_tg.set_defaults(func=cmd_notify_telegram)

    p_prune = sub.add_parser("prune-caches")
    p_prune.add_argument("--keep-per-prefix", type=int, default=2)
    p_prune.add_argument("--min-idle-seconds", type=int, default=7200)
    p_prune.set_defaults(func=cmd_prune_caches)

    args = parser.parse_args()
    args.func(args)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
