#!/usr/bin/env python3
"""PR Policy gate for Aperire (pure stdlib, no checkout of PR code required)."""

from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
from typing import Callable, Iterable

COMMENT_MARKER = "<!-- pr-policy-comment -->"
CHECK_NAME = "PR Policy"
LARGE_PR_LINE_THRESHOLD = 3000

REQUIRED_HEADINGS = (
    "Summary",
    "Related Issues",
    "UI Evidence",
    "Verification",
    "Persistence & Breaking Impact",
    "Checklist",
)
CHECKLIST_ITEM_COUNT = 5

LOCALE_DIRS = ("values-zh-rCN", "values-zh-rTW", "values-ja")
APP_STRINGS_PATTERN = re.compile(r"^(app/src/main/res)/values/(strings[^/]*\.xml)$")

LARGE_PR_EXCLUDE_PATTERNS = (
    "/src/test/",
    "/src/androidTest/",
    ".test.ts",
    ".test.tsx",
    "/icons/symbols/",
    "scripts/icons-manifest.json",
    "bun.lock",
    "bun.lockb",
    "/res/font/",
    "core/data/schemas/",
)
LARGE_PR_EXCLUDE_SUFFIXES = (".lock", ".ttf", ".otf")

IMAGE_MD_RE = re.compile(r"!\[[^\]]*\]\(\s*https?://[^)\s]+\s*\)")
IMG_TAG_RE = re.compile(r"<img\b[^>]*\bsrc=[\"']https?://[^\"']+[\"']", re.IGNORECASE)
IMAGE_URL_RE = re.compile(r"https?://[^\s)]+\.(?:png|jpe?g|webp)(?:\?[^\s)]*)?", re.IGNORECASE)
VIDEO_TAG_RE = re.compile(r"<video\b", re.IGNORECASE)
VIDEO_URL_RE = re.compile(r"https?://[^\s)]+\.(?:mp4|webm|mov|gif)(?:\?[^\s)]*)?", re.IGNORECASE)
BARE_USER_ATTACHMENT_RE = re.compile(
    r"^\s*https://github\.com/user-attachments/assets/[0-9a-fA-F-]{16,}\s*$",
    re.MULTILINE,
)
HTML_COMMENT_RE = re.compile(r"<!--.*?-->", re.DOTALL)

VISUAL_TOKEN_RE = re.compile(
    r"\b(?:Text|Icon|Image|Button|OutlinedButton|FilledTonalButton|Surface|Card|ElevatedCard"
    r"|Switch|Slider|Checkbox|RadioButton)\s*\("
    r"|color\s*=|Color\(0x|containerColor\s*=|contentColor\s*=|\btint\s*=|background\s*\("
    r"|fontSize\s*=|fontFamily\s*=|fontWeight\s*=|lineHeight\s*=|letterSpacing\s*="
    r"|shape\s*=|RoundedCornerShape|\bborder\s*\(|\bshadow\s*\("
)

MOTION_TOKEN_RE = re.compile(
    r"\bAnimatable\b|\banimate\w*AsState\b|\bAnimatedVisibility\b|\bAnimatedContent\b"
    r"|\bspring\s*\(|\btween\s*\(|\banimateTo\s*\(|\bsnapTo\s*\(|\bpointerInput\s*\("
)

ISSUE_REF_RE = re.compile(r"(?:https://github\.com/[^\s)]+/issues/)?#?(\d+)\b")


@dataclass(frozen=True)
class Finding:
    code: str
    severity: str  # "error" (author-fixable) or "needs_approval" (maintainer approves)
    message: str


def strip_html_comments(text: str) -> str:
    return HTML_COMMENT_RE.sub("", text or "")


def extract_section(body: str, heading: str) -> str:
    pattern = re.compile(rf"^##[ \t]+{re.escape(heading)}[ \t]*$", re.IGNORECASE | re.MULTILINE)
    match = pattern.search(body or "")
    if not match:
        return ""
    rest = body[match.end():]
    next_heading = re.search(r"^##[ \t]+\S", rest, re.MULTILINE)
    return rest[: next_heading.start()] if next_heading else rest


def clean_section_text(body: str, heading: str) -> str:
    return strip_html_comments(extract_section(body, heading)).strip()


def has_image_link(text: str) -> bool:
    return bool(
        IMAGE_MD_RE.search(text)
        or IMG_TAG_RE.search(text)
        or IMAGE_URL_RE.search(text)
        or VIDEO_URL_RE.search(text) and ".gif" in text.lower()
    )


def has_video_link(text: str) -> bool:
    return bool(VIDEO_TAG_RE.search(text) or VIDEO_URL_RE.search(text) or BARE_USER_ATTACHMENT_RE.search(text))


def extract_field(section: str, label: str) -> str:
    pattern = re.compile(rf"^-[ \t]*{re.escape(label)}:[ \t]*(.*)$", re.IGNORECASE | re.MULTILINE)
    match = pattern.search(section)
    return match.group(1).strip() if match else ""


def is_large_pr_excluded(path: str) -> bool:
    if any(marker in path for marker in LARGE_PR_EXCLUDE_PATTERNS):
        return True
    if path.endswith("Test.kt") or path.endswith(LARGE_PR_EXCLUDE_SUFFIXES):
        return True
    return False


def non_test_churn(files: list[dict]) -> int:
    total = 0
    for f in files:
        if is_large_pr_excluded(f["filename"]):
            continue
        total += int(f.get("additions", 0)) + int(f.get("deletions", 0))
    return total


def patch_lines(patch: str | None) -> str:
    if not patch:
        return ""
    out = []
    for line in patch.splitlines():
        if line.startswith(("+++", "---")):
            continue
        if line.startswith(("+", "-")):
            out.append(line[1:])
    return "\n".join(out)


def is_ui_code_file(path: str) -> bool:
    if not path.endswith(".kt"):
        return False
    return "/ui/" in path or "/kit/" in path or "/theme/" in path


def analyze_visual_changes(files: list[dict]) -> tuple[bool, bool]:
    """Return (has_visual_diff, has_motion_diff) from explicit visual/motion tokens."""
    has_visual = False
    has_motion = False
    for f in files:
        path = f["filename"]
        if path.startswith("app/src/main/res/drawable") or path.startswith("app/src/main/res/mipmap"):
            has_visual = True
            continue
        if not is_ui_code_file(path):
            continue
        patch = f.get("patch")
        if patch is None and (f.get("additions", 0) + f.get("deletions", 0)) > 0:
            # Patch omitted for large per-file diffs: treat as needing visual confirmation.
            has_visual = True
            continue
        changed = patch_lines(patch)
        if VISUAL_TOKEN_RE.search(changed):
            has_visual = True
        if MOTION_TOKEN_RE.search(changed):
            has_motion = True
            has_visual = True
    return has_visual, has_motion


def missing_locale_files(files: list[dict]) -> list[str]:
    paths = {f["filename"] for f in files}
    missing: list[str] = []
    for path in sorted(paths):
        m = APP_STRINGS_PATTERN.match(path)
        if not m:
            continue
        base_dir, name = m.group(1), m.group(2)
        for locale in LOCALE_DIRS:
            localized = f"{base_dir}/{locale}/{name}"
            if localized not in paths:
                missing.append(localized)
    return sorted(set(missing))


def find_ghost_ancestor_commits(base_sha: str, head_sha: str, cwd: str = ".") -> list[str]:
    """Find non-merge commits that have zero net contribution over upstream after a sync merge.

    Happens when a contributor keeps pushing new work to a branch that was squash-merged upstream:
    merge syncs the file tree but leaves pre-squash SHAs in `origin/main..head` ancestry.
    """
    try:
        merge_base = subprocess.run(
            ["git", "merge-base", base_sha, head_sha],
            cwd=cwd, capture_output=True, text=True, check=True,
        ).stdout.strip()
        merges = subprocess.run(
            ["git", "rev-list", "--first-parent", "--merges", "--reverse", f"{merge_base}..{head_sha}"],
            cwd=cwd, capture_output=True, text=True, check=True,
        ).stdout.splitlines()
        sync_points = []
        for m in merges:
            parents = subprocess.run(
                ["git", "log", "-1", "--format=%P", m],
                cwd=cwd, capture_output=True, text=True, check=True,
            ).stdout.split()
            for p in parents[1:]:
                anc = subprocess.run(
                    ["git", "merge-base", "--is-ancestor", p, base_sha],
                    cwd=cwd, capture_output=True,
                )
                if anc.returncode == 0:
                    sync_points.append(m)
                    break
        if not sync_points:
            return []
        base_tree = subprocess.run(
            ["git", "rev-parse", f"{base_sha}^{{tree}}"],
            cwd=cwd, capture_output=True, text=True, check=True,
        ).stdout.strip()
        last_reset = None
        for sp in sync_points:
            sp_tree = subprocess.run(
                ["git", "rev-parse", f"{sp}^{{tree}}"],
                cwd=cwd, capture_output=True, text=True, check=True,
            ).stdout.strip()
            if sp_tree == base_tree:
                last_reset = sp
        if not last_reset:
            return []
        return subprocess.run(
            ["git", "rev-list", "--no-merges", f"{merge_base}..{last_reset}"],
            cwd=cwd, capture_output=True, text=True, check=True,
        ).stdout.splitlines()
    except subprocess.CalledProcessError:
        return []


def is_feature_title(title: str) -> bool:
    return bool(re.match(r"^feat(?:\([^)]*\))?!?:", title or ""))


def extract_issue_number(section_text: str) -> int | None:
    text = strip_html_comments(section_text).strip()
    if not text or text.upper().startswith("N/A"):
        return None
    match = re.search(r"(?:issues/)#?(\d{1,9})\b", text)
    if not match:
        match = re.search(r"\b(?:Closes|Fixes|Resolves|Related to|Refs?)\s*#?(\d+)\b", text, re.IGNORECASE)
    if not match:
        match = re.search(r"#(\d+)\b", text)
    return int(match.group(1)) if match else None


def has_maintainer_approval_at_head(reviews: list[dict], maintainer_logins: set[str], head_sha: str) -> bool:
    latest_by_user: dict[str, dict] = {}
    for review in sorted(reviews, key=lambda r: (r.get("submitted_at") or "", r.get("id", 0))):
        user = (review.get("user") or {}).get("login", "")
        state = review.get("state", "")
        if state in ("APPROVED", "CHANGES_REQUESTED", "DISMISSED"):
            latest_by_user[user] = review
    for login, review in latest_by_user.items():
        if login in maintainer_logins and review.get("state") == "APPROVED" and review.get("commit_id") == head_sha:
            return True
    return False


def evaluate_policy(
    pr: dict,
    files: list[dict],
    issue_exists: Callable[[int], bool],
    reviews: list[dict],
    maintainer_logins: set[str],
    ghost_commits: list[str] | None = None,
) -> tuple[str, list[Finding]]:
    body = pr.get("body") or ""
    title = pr.get("title") or ""
    head_sha = pr["head"]["sha"]

    errors: list[Finding] = []
    needs_approval: list[Finding] = []

    # 1. Ghost commits from already-squash-merged PRs (author-fixable via reset --soft)
    if ghost_commits:
        errors.append(Finding(
            "ghost_ancestors",
            "error",
            f"Branch ancestry carries {len(ghost_commits)} already-merged commit(s) with zero net diff contribution (from a previous squash-merged PR). "
            "Clean history without losing any code or this PR discussion:\n"
            "  ```bash\n"
            "  git fetch origin main\n"
            "  git reset --soft $(git merge-base origin/main HEAD)\n"
            "  git commit -m \"<accurate commit message for net change>\"\n"
            "  git push <your-remote> <your-branch> --force-with-lease\n"
            "  ```\n"
            "This keeps your final file tree identical while cutting off the old commit lineage.",
        ))

    # 1. Template headings & required sections
    missing_headings = [
        h for h in REQUIRED_HEADINGS
        if not re.search(rf"^##[ \t]+{re.escape(h)}[ \t]*$", body, re.IGNORECASE | re.MULTILINE)
    ]
    if missing_headings:
        errors.append(Finding(
            "template_headings",
            "error",
            f"Missing required PR headings (keep the full template): {', '.join(missing_headings)}.",
        ))

    summary_text = clean_section_text(body, "Summary")
    if "summary" not in {h.lower() for h in missing_headings} and len(summary_text) < 20:
        errors.append(Finding(
            "summary_empty",
            "error",
            "`## Summary` is empty or still contains only template comments. Describe what changed and why.",
        ))

    checklist_section = extract_section(body, "Checklist")
    checked = len(re.findall(r"-\s*\[[xX]\]", checklist_section))
    unchecked = len(re.findall(r"-\s*\[ \]", checklist_section))
    if "checklist" not in {h.lower() for h in missing_headings} and (unchecked > 0 or checked < CHECKLIST_ITEM_COUNT):
        errors.append(Finding(
            "checklist_incomplete",
            "error",
            f"`## Checklist` must keep all {CHECKLIST_ITEM_COUNT} items and mark each `[x]` once confirmed.",
        ))

    verification_raw = extract_section(body, "Verification")
    verification_clean = strip_html_comments(verification_raw)
    if "verification" not in {h.lower() for h in missing_headings}:
        if not verification_clean.strip():
            errors.append(Finding(
                "verification_empty",
                "error",
                "`## Verification` is empty—fill in the commands, device/emulator, and manual steps you ran.",
            ))
        else:
            for label in ("Local commands run", "Device / emulator & Android version", "Manual steps tested"):
                if not extract_field(verification_clean, label):
                    errors.append(Finding(
                        "verification_field_missing",
                        "error",
                        f"`## Verification` is missing a filled `{label}:` value (do not leave it blank).",
                    ))

    # 2. i18n parity
    missing_locales = missing_locale_files(files)
    if missing_locales:
        preview = ", ".join(f"`{p}`" for p in missing_locales[:8])
        suffix = f" (+{len(missing_locales) - 8} more)" if len(missing_locales) > 8 else ""
        errors.append(Finding(
            "i18n_parity",
            "error",
            f"String resource locale parity broken—missing modified locale file(s): {preview}{suffix}.",
        ))

    # 3. Feature issue reference
    if is_feature_title(title):
        issue_num = extract_issue_number(extract_section(body, "Related Issues"))
        if issue_num is None:
            errors.append(Finding(
                "feature_issue_link",
                "error",
                "PR title starts with `feat`, so `## Related Issues` must link an issue (e.g. `Closes #123`).",
            ))
        elif not issue_exists(issue_num):
            errors.append(Finding(
                "feature_issue_link",
                "error",
                f"`Related Issues` references `#{issue_num}`, which does not exist in this repository.",
            ))

    # 4. UI evidence
    evidence_section = extract_section(body, "UI Evidence")
    evidence_text = strip_html_comments(evidence_section).strip()
    has_image = has_image_link(evidence_section)
    has_video = has_video_link(evidence_section)
    is_na = evidence_text.upper().startswith("N/A")

    if not evidence_text and "ui evidence" not in {h.lower() for h in missing_headings}:
        errors.append(Finding(
            "ui_evidence_empty",
            "error",
            "`## UI Evidence` is empty. Provide Before/After screenshots/recordings or `N/A` for non-visual changes.",
        ))
    else:
        has_visual, has_motion = analyze_visual_changes(files)
        if has_motion and not has_video:
            needs_approval.append(Finding(
                "ui_motion_evidence",
                "needs_approval",
                "Motion/gesture tokens changed but `UI Evidence` has no video/GIF link. Attach a screen recording, or maintainer approves if static evidence/testing is sufficient.",
            ))
        elif has_visual and not has_image and not has_video:
            needs_approval.append(Finding(
                "ui_visual_evidence",
                "needs_approval",
                "Visual UI changes detected without screenshots in `UI Evidence`. Attach Before/After screenshots, or maintainer approves `N/A` if impact is non-visual.",
            ))
        elif is_na and (has_visual or has_motion):
            needs_approval.append(Finding(
                "ui_na_claim",
                "needs_approval",
                "`UI Evidence` declares `N/A` on a visual/motion diff. Maintainer approval confirms it has no visible impact.",
            ))

    # 5. Large PR guard (> 3000 non-test lines)
    churn = non_test_churn(files)
    if churn > LARGE_PR_LINE_THRESHOLD:
        needs_approval.append(Finding(
            "large_pr",
            "needs_approval",
            f"Non-test diff size is {churn} lines (threshold {LARGE_PR_LINE_THRESHOLD}). Maintainer approval confirms the large scope is understood before detailed review.",
        ))

    if errors:
        conclusion = "failure"
    elif needs_approval and not has_maintainer_approval_at_head(reviews, maintainer_logins, head_sha):
        conclusion = "action_required"
    else:
        conclusion = "success"

    return conclusion, errors + needs_approval


class GitHubClient:
    def __init__(self, repo: str, token: str, api_url: str = "https://api.github.com"):
        self.repo = repo
        self.token = token
        self.api_url = api_url.rstrip("/")

    def request(self, method: str, path: str, payload: dict | None = None, params: dict | None = None):
        url = f"{self.api_url}{path}"
        if params:
            url = f"{url}?{urllib.parse.urlencode(params)}"
        data = json.dumps(payload).encode("utf-8") if payload is not None else None
        req = urllib.request.Request(url, data=data, method=method)
        req.add_header("Accept", "application/vnd.github+json")
        req.add_header("Authorization", f"Bearer {self.token}")
        req.add_header("X-GitHub-Api-Version", "2022-11-28")
        if data is not None:
            req.add_header("Content-Type", "application/json")
        try:
            with urllib.request.urlopen(req, timeout=30) as resp:
                raw = resp.read().decode("utf-8")
                return json.loads(raw) if raw else None
        except urllib.error.HTTPError as exc:
            detail = exc.read().decode("utf-8", errors="replace")[:300]
            raise RuntimeError(f"GitHub API {method} {path} failed ({exc.code}): {detail}") from exc

    def paginate(self, path: str) -> list[dict]:
        items: list[dict] = []
        page = 1
        while True:
            batch = self.request("GET", path, params={"per_page": 100, "page": page})
            if not batch:
                break
            items.extend(batch)
            if len(batch) < 100:
                break
            page += 1
        return items

    def issue_exists(self, number: int) -> bool:
        try:
            self.request("GET", f"/repos/{self.repo}/issues/{number}")
            return True
        except RuntimeError as exc:
            if "(404)" in str(exc):
                return False
            raise

    def publish_check_run(self, head_sha: str, conclusion: str, findings: list[Finding], details_url: str) -> None:
        if conclusion == "success":
            title = "PR policy passed"
        elif conclusion == "action_required":
            title = "Maintainer approval required"
        else:
            title = "PR policy requirements not met"
        summary = render_summary(findings, conclusion, details_url)
        self.request(
            "POST",
            f"/repos/{self.repo}/check-runs",
            payload={
                "name": CHECK_NAME,
                "head_sha": head_sha,
                "status": "completed",
                "conclusion": conclusion,
                "details_url": details_url,
                "output": {"title": title, "summary": summary},
            },
        )

    def upsert_comment(self, pr_number: int, conclusion: str, findings: list[Finding], details_url: str) -> None:
        body = render_comment(conclusion, findings, details_url)
        try:
            comments = self.paginate(f"/repos/{self.repo}/issues/{pr_number}/comments")
            existing = next((c for c in comments if COMMENT_MARKER in (c.get("body") or "")), None)
            if existing:
                if (existing.get("body") or "") != body:
                    self.request("PATCH", f"/repos/{self.repo}/issues/comments/{existing['id']}", payload={"body": body})
            elif conclusion != "success":
                self.request("POST", f"/repos/{self.repo}/issues/{pr_number}/comments", payload={"body": body})
        except RuntimeError as exc:
            print(f"Warning: failed to upsert PR policy comment: {exc}", file=sys.stderr)


def render_summary(findings: list[Finding], conclusion: str, details_url: str) -> str:
    lines = [f"See full run log: {details_url}", ""]
    if not findings:
        lines.append("All PR policy checks passed.")
        return "\n".join(lines)
    errors = [f for f in findings if f.severity == "error"]
    approvals = [f for f in findings if f.severity == "needs_approval"]
    if errors:
        lines.append("**Fix these items to make `PR Policy` pass (no maintainer label needed):**")
        lines.extend(f"- {f.message}" for f in errors)
        lines.append("")
    if approvals:
        lines.append("**Items requiring maintainer review approval on the latest commit:**")
        lines.extend(f"- {f.message}" for f in approvals)
        lines.append("")
        lines.append("Once a maintainer submits an `Approve` review on the latest commit, `PR Policy` re-runs automatically and passes (provided there are no author-fixable errors above).")
    return "\n".join(lines)


def render_comment(conclusion: str, findings: list[Finding], details_url: str) -> str:
    lines = [COMMENT_MARKER, "### PR Policy check", ""]
    if conclusion == "success":
        lines.append("✅ All PR policy checks are passing. See [workflow run](" + details_url + ") for details.")
        return "\n".join(lines)
    errors = [f for f in findings if f.severity == "error"]
    approvals = [f for f in findings if f.severity == "needs_approval"]
    if errors:
        lines.append("**Please fix the following items (edit PR description or push changes to re-run):**")
        for f in errors:
            lines.append(f"- {f.message}")
        lines.append("")
    if approvals:
        lines.append("**Maintainer review required (CI will turn green automatically after approval):**")
        for f in approvals:
            lines.append(f"- {f.message}")
        lines.append("")
        lines.append("A maintainer `Approve` review on the current latest commit satisfies these items (see [.github/CONTRIBUTING.md](../CONTRIBUTING.md) for policy details).")
    return "\n".join(lines)


def run_self_tests() -> None:
    valid_body = f"""## Summary

This fixes a real parser bug and adds a regression test.

## Related Issues

N/A — self-contained fix

## UI Evidence

N/A

## Verification

- Local commands run: `./scripts/gradlew-serial.sh compileAllDebugKotlin`
- Device / emulator & Android version: Pixel 9, Android 16
- Manual steps tested: Opened EPUB sample and turned pages rapidly 20 times.

## Persistence & Breaking Impact

None

## Checklist

- [x] item 1
- [x] item 2
- [x] item 3
- [x] item 4
- [x] item 5
"""
    head = "abc123"
    pr = {"title": "fix(reader): handle crash", "body": valid_body, "head": {"sha": head}}

    def assert_case(name: str, cond: bool) -> None:
        if not cond:
            raise AssertionError(f"SELF-TEST FAILED: {name}")
        print(f"  ok - {name}")

    # 1. Valid pure logic PR passes automatically
    conclusion, findings = evaluate_policy(pr, [], lambda n: True, [], {"owner"})
    assert_case("pure logic PR with N/A passes", conclusion == "success" and not findings)

    # PRs from fork `main` branches are allowed (squash merge keeps main history clean)
    main_src_pr = {
        "title": "fix: x",
        "body": valid_body,
        "head": {"sha": head, "ref": "main"},
        "base": {"ref": "main"},
    }
    conclusion, _ = evaluate_policy(main_src_pr, [], lambda n: True, [], {"owner"})
    assert_case("PR from `main` branch is allowed", conclusion == "success")

    # Ghost commits from prior squash-merged PRs are flagged (author-fixable even without approval)
    conclusion, findings = evaluate_policy(pr, [], lambda n: True, [], {"owner"}, ghost_commits=["abc", "def"])
    assert_case("ghost commits from old squash PR fail cleanly", conclusion == "failure" and findings[0].code == "ghost_ancestors")

    # 2. PR #53 style: template left as comments + small update -> failure
    bad_pr = {"title": "fix(sloppy): fixup", "body": "## Summary\n<!-- Briefly describe -->\n## UI Evidence\n", "head": {"sha": head}}
    conclusion, _ = evaluate_policy(bad_pr, [], lambda n: True, [], {"owner"})
    assert_case("stripped template fails", conclusion == "failure")

    # 3. i18n missing locale fails
    files_i18n = [{"filename": "app/src/main/res/values/strings_reader.xml", "additions": 2, "deletions": 1, "patch": "+<string name=\"a\">Hi</string>"}]
    conclusion, findings = evaluate_policy(pr, files_i18n, lambda n: True, [], {"owner"})
    assert_case("missing i18n locales fails", conclusion == "failure" and any(f.code == "i18n_parity" for f in findings))

    # 4. Complete i18n passes (strings-only change -> N/A stays fine, no screenshot demanded!)
    files_i18n_full = files_i18n + [
        {"filename": f"app/src/main/res/{loc}/strings_reader.xml", "additions": 1, "deletions": 1, "patch": "+1"}
        for loc in ("values-zh-rCN", "values-zh-rTW", "values-ja")
    ]
    conclusion, _ = evaluate_policy(pr, files_i18n_full, lambda n: True, [], {"owner"})
    assert_case("full i18n strings change passes with N/A", conclusion == "success")

    # 5. feat title requires existing issue
    feat_pr = dict(pr, title="feat(ui): add new theme")
    conclusion, _ = evaluate_policy(feat_pr, [], lambda n: False, [], {"owner"})
    assert_case("feat without issue fails", conclusion == "failure")
    conclusion, _ = evaluate_policy(feat_pr, [], lambda n: True, [], {"owner"})
    assert_case("feat with valid N/A link fails (not linked)", conclusion == "failure")
    pr_issue = dict(feat_pr, body=valid_body.replace("N/A — self-contained fix", "Closes #123"))
    conclusion, _ = evaluate_policy(pr_issue, [], lambda n: n == 123, [], {"owner"})
    assert_case("feat with existing Closes #123 passes", conclusion == "success")

    # 6. Visual change with N/A -> action_required until maintainer approves latest commit
    files_visual = [{"filename": "app/src/main/java/com/dollchestra/aperire/ui/settings/Foo.kt", "additions": 1, "deletions": 1, "patch": "-fontSize = 14.sp\n+fontSize = 16.sp"}]
    conclusion, _ = evaluate_policy(pr, files_visual, lambda n: True, [], {"owner"})
    assert_case("visual change with N/A needs approval", conclusion == "action_required")

    review_old = [{"user": {"login": "owner"}, "state": "APPROVED", "commit_id": "old_sha", "id": 1, "submitted_at": "2026-01-01T00:00:00Z"}]
    conclusion, _ = evaluate_policy(pr, files_visual, lambda n: True, review_old, {"owner"})
    assert_case("approval on old commit does not unblock", conclusion == "action_required")

    review_cur = review_old + [{"user": {"login": "owner"}, "state": "APPROVED", "commit_id": head, "id": 2, "submitted_at": "2026-01-02T00:00:00Z"}]
    conclusion, _ = evaluate_policy(pr, files_visual, lambda n: True, review_cur, {"owner"})
    assert_case("approval on head commit unblocks", conclusion == "success")

    # Approval cannot override author-fixable template/i18n errors
    conclusion, _ = evaluate_policy(bad_pr, files_visual, lambda n: True, review_cur, {"owner"})
    assert_case("approval cannot override template errors", conclusion == "failure")

    # Random contributor approval does not count
    review_stranger = [{"user": {"login": "stranger"}, "state": "APPROVED", "commit_id": head, "id": 3, "submitted_at": "2026-01-02T00:00:00Z"}]
    conclusion, _ = evaluate_policy(pr, files_visual, lambda n: True, review_stranger, {"owner"})
    assert_case("non-maintainer approval does not count", conclusion == "action_required")

    # 7. Visual change with screenshot passes automatically
    pr_img = dict(pr, body=valid_body.replace("## UI Evidence\n\nN/A", "## UI Evidence\n\nBefore/After:\n\n![after](https://github.com/user-attachments/assets/123e4567-e89b-12d3-a456-426614174000)"))
    conclusion, _ = evaluate_policy(pr_img, files_visual, lambda n: True, [], {"owner"})
    assert_case("visual change with screenshot link passes", conclusion == "success")

    # 8. Motion change with static screenshot only -> needs approval; with video -> passes
    files_motion = [{"filename": "app/src/main/java/com/dollchestra/aperire/ui/menu/Menu.kt", "additions": 2, "deletions": 2, "patch": "+val scale by animateFloatAsState(target)\n+scaleAnim.animateTo(1f, spring())"}]
    conclusion, _ = evaluate_policy(pr_img, files_motion, lambda n: True, [], {"owner"})
    assert_case("motion change with static screenshot needs approval", conclusion == "action_required")
    pr_vid = dict(pr, body=valid_body.replace("## UI Evidence\n\nN/A", "## UI Evidence\n\n<video src=\"https://github.com/user-attachments/assets/123e4567-e89b-12d3-a456-426614174000\" />"))
    conclusion, _ = evaluate_policy(pr_vid, files_motion, lambda n: True, [], {"owner"})
    assert_case("motion change with video tag passes", conclusion == "success")

    # 9. Pure ViewModel change under ui/ with N/A passes automatically (no false positive!)
    files_vm = [{"filename": "app/src/main/java/com/dollchestra/aperire/ui/history/HistoryViewModel.kt", "additions": 5, "deletions": 5, "patch": "-combine(a, b) { x, y -> f(x, y) }\n+combineTransform(a, b) { x, y -> emit(f(x, y)) }"}]
    conclusion, _ = evaluate_policy(pr, files_vm, lambda n: True, [], {"owner"})
    assert_case("pure ViewModel change under ui/ passes with N/A", conclusion == "success")

    # 10. Large PR threshold (> 3000 non-test lines, excluding tests/icons/schemas)
    files_large = [{"filename": "app/src/main/java/com/dollchestra/aperire/data/Foo.kt", "additions": 2000, "deletions": 1100, "patch": None}]
    conclusion, _ = evaluate_policy(pr, files_large, lambda n: True, [], {"owner"})
    assert_case(">3000 non-test lines requires approval", conclusion == "action_required")
    files_mixed = files_large + [
        {"filename": "app/src/test/java/com/dollchestra/aperire/data/FooTest.kt", "additions": 5000, "deletions": 0, "patch": None},
        {"filename": "core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/icons/symbols/New.kt", "additions": 4000, "deletions": 0, "patch": None},
    ]
    conclusion, _ = evaluate_policy(pr, files_mixed, lambda n: True, [], {"owner"})
    assert_case("excluded test/icon lines do not count toward 3000", conclusion == "action_required")
    files_large_ok = [{"filename": "app/src/main/java/com/dollchestra/aperire/data/Foo.kt", "additions": 2000, "deletions": 500, "patch": None}]
    conclusion, _ = evaluate_policy(pr, files_large_ok, lambda n: True, [], {"owner"})
    assert_case("<=3000 non-test lines does not trigger size gate", conclusion == "success")

    # 11. Missing checklist item fails
    pr_unchecked = dict(pr, body=valid_body.replace("- [x] item 5", "- [ ] item 5"))
    conclusion, _ = evaluate_policy(pr_unchecked, [], lambda n: True, [], {"owner"})
    assert_case("unchecked checklist item fails", conclusion == "failure")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test", action="store_true", help="Run offline unit tests and exit")
    args = parser.parse_args()

    if args.self_test:
        run_self_tests()
        print("All pr_policy.py self-tests passed.")
        return 0

    token = os.environ["GITHUB_TOKEN"]
    repo = os.environ["REPO"]
    pr_number = int(os.environ["PR_NUMBER"])
    details_url = os.environ.get("PR_RUN_URL", "")
    owner_login = os.environ.get("MAINTAINER_LOGIN", repo.split("/")[0])

    client = GitHubClient(repo, token)
    pr = client.request("GET", f"/repos/{repo}/pulls/{pr_number}")
    files = client.paginate(f"/repos/{repo}/pulls/{pr_number}/files")
    reviews = client.paginate(f"/repos/{repo}/pulls/{pr_number}/reviews")

    maintainer_logins = {owner_login}

    # Fetch commit graph objects only (never checkout or run PR code)
    base_sha = pr["base"]["sha"]
    head_sha = pr["head"]["sha"]
    fetch_ref = pr["head"]["repo"]["full_name"]
    subprocess.run(["git", "fetch", "--no-tags", "origin", base_sha], check=False, capture_output=True)
    subprocess.run(
        ["git", "fetch", "--no-tags", f"https://github.com/{fetch_ref}.git", head_sha],
        check=False, capture_output=True,
    )
    subprocess.run(["git", "fetch", "--no-tags", "--deepen=500", "origin"], check=False, capture_output=True)
    ghosts = find_ghost_ancestor_commits(base_sha, head_sha)

    conclusion, findings = evaluate_policy(pr, files, client.issue_exists, reviews, maintainer_logins, ghost_commits=ghosts)

    client.publish_check_run(pr["head"]["sha"], conclusion, findings, details_url)
    client.upsert_comment(pr_number, conclusion, findings, details_url)

    print(f"PR Policy conclusion: {conclusion} ({len(findings)} finding(s))")
    for f in findings:
        print(f"- [{f.severity}] {f.message}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
