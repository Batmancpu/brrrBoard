---
name: brrrboard-release-and-verify
description: >-
  Run pre-push verification, review and refresh offline consumer/model-graph
  fingerprints, validate cumulative release notes, and monitor the brrBoard
  Obtainium Release GitHub Actions workflow through verified signed APK
  publication. Use whenever editing brrBoard source, resources, tests,
  workflows, or preparing a release.
---

# brrBoard Release & Verification Runbook

## 1. Local pre-push checks (run before committing app/workflow edits)

```bash
# Python contracts (note: test_futo_model_manifest.py needs hydrated LFS submodules)
python3 -m unittest discover -s tools/tests -v
python3 tools/check_premium_settings_contract.py
python3 -m unittest discover -s tools -p 'test_generate_version_history.py' -v

# Release notes delta (required on every push touching shipped app/infra files)
python3 -c "import json; d=json.load(open('docs/releases/notes.json')); assert d['schema']==1 and d['summary'] and d['changes']; print('notes OK:', len(d['changes']))"

# Offline consumer & model-graph gates
python3 tools/verify_offline_consumers.py
python3 tools/offline_model_graph.py --base <LAST_SIGNED_RELEASE_SHA>

# Whitespace/conflict hygiene & active workflow queue
git diff --check
gh run list --limit 5 --json databaseId,status,conclusion,displayTitle
```

Do not start a new batch on `main` while a previous release workflow is active. Never force-push or create unapproved branches.

## 2. Reviewing `offline-consumers.json` / `offline-model-graph.json` diffs

If `verify_offline_consumers.py` or `offline_model_graph.py` exits with a change message:
1. Inspect which exact files changed and why (regex rules scan for `AssetManager`, `assets.`, `noBackupFilesDir`, `cacheDir`, `System.loadLibrary`, `R.raw.`, `R.font.`, `R.xml.`).
2. Confirm no model bytes, AAD/key aliases, or storage contracts were broken. Fix accidental comment triggers (e.g., avoid `"assets."` in KDoc comments).
3. Only after review, refresh and re-test:
   ```bash
   python3 tools/verify_offline_consumers.py --refresh
   python3 tools/offline_model_graph.py --refresh
   python3 tools/verify_offline_consumers.py
   python3 tools/offline_model_graph.py --base <LAST_SIGNED_RELEASE_SHA>
   python3 -m unittest discover -s tools/tests -p 'test_offline_model_graph.py' -v
   ```

## 3. Single CI workflow topology (`.github/workflows/obtainium-release.yml`)

- `preflight` (full history `fetch-depth: 0`) → enforces `notes.json`, `verify_offline_consumers.py`, `offline_model_graph.py`, `bundle_fluid_pro=false` on default pushes.
- Parallel fan-out after `preflight`:
  - `verify (true)` & `verify (false)` (`fetch-depth: 1`; `brr_context_rebuild` fetches only `$PREVIOUS_SHA` on demand)
  - `build` (`arm64-v8a`, `fetch-depth: 1`) & `build_universal` (`universal`, `fetch-depth: 1`)
  - `emulator (functional)` (Android 15 gesture, brain, upgrade tests)
  - `build_perf_inputs` (caches immutable baseline APK `245048fbe42aafd8e3fc71b74e9f6fd80bf20521`, builds candidate once) → `performance_pair (1..5)` → `emulator (performance)`
- `shared_verdict` → `publish` (`arm64-v8a`) & `publish_universal` (`universal`).
- Docs-only commits (not matching `paths:` in `obtainium-release.yml`) skip CI without triggering an APK build.

## 4. Known pitfalls to avoid

| Pitfall | Fix |
|---|---|
| `fetch-depth: ${{ cond && 0 || 1 }}` | In GitHub Actions expressions, `0` is falsy and always returns `1`. Use `fetch-depth: 1` and fetch `$PREVIOUS_SHA` on demand. |
| `fetch-depth: 0` on build/publish jobs | Causes 25m+ clone stalls. Keep full history in `preflight` only. |
| Kotlin method with default args called from Java | Always annotate with `@JvmOverloads` (e.g., `VaultStrokeCapture.invalidateStroke`). |
| Software emulator `screencap` (~500ms) | Can cross long-press timeout during preview checks; use `ACTION_CANCEL` for pure preview checks before testing popup cancel/commit. |
| `crash_details=unavailable` | Triggers `report_complete=false` in `ReportSnapshot`; emit `crash_details=none` when crash-free. |
| Smart Snippet `×` button removed | Keep `hasLiveChrome = true` for active `isSmartSnippet` views in `ClipboardAccessoryView.kt`. |
| `updateSelectionToolsAccessory` | Check `showContextualSelectAll()` before showing `ic_board_context_clean` ("Edit selection"). |
| Disabling ordinary long-press popups | Never remove `showPopupKeysKeyboard` in `PointerTracker.onLongPressed()`; test both preview and alternate popup in `GestureDeviceTest`. |

## 5. Post-push monitoring & release verification

Watch the exact commit's workflow run until completion (repair genuine failures; never weaken gates):
```bash
run_id=$(gh run list --commit <FULL_SHA> --limit 1 --json databaseId --jq '.[0].databaseId')
gh run watch "$run_id" --interval 30 --exit-status
gh release view --json tagName,name,publishedAt,url,assets --jq '{tag: .tagName, publishedAt: .publishedAt, url: .url, assets: [.assets[] | {name, size, digest}]}'
```
Only report a release as live once **both** `brrBoard_arm64-v8a_1.0.<N>.apk` and `brrBoard_universal_1.0.<N>.apk` exist with SHA-256 digests on GitHub Releases and all mandatory jobs succeeded.
