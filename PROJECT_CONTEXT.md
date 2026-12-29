# brrBoard — canonical active project context

> **AI handover quick-start (read order):**
> 1. Read [AGENTS.md](AGENTS.md) and this file in full. These are the only default handover files.
> 2. Inspect live `main`, `git status`, latest GitHub Actions runs, and published GitHub Releases before making status claims or editing.
> 3. Follow permanent product/privacy/signing rules in `AGENTS.md` (single `main` branch, exact-parent non-force pushes, `bundle_fluid_pro=false` on default pushes, cumulative `docs/releases/notes.json`, original signer `com.mangoloads.board`, plain-English 5–8 line owner replies).
>
> **Full immutable history archives (never preload; consult on demand):**
> - Pre-compaction context through v1.0.640: [`ceb2a46f:PROJECT_CONTEXT.md`](https://github.com/Batmancpu/brrrBoard/blob/ceb2a46f37cc1375b3147287400dec660c4efd78/PROJECT_CONTEXT.md)
> - Pre-compaction agent rules (2026-11-25): [`97ab9e24:AGENTS.md`](https://github.com/Batmancpu/brrrBoard/blob/97ab9e247c2cd4ac8acbec696f2d4735782a631b/AGENTS.md)

---

## Live baseline & current batch (2026-12-29)

- **Last verified signed release before this batch:** [`v1.0.640`](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.640), source `ceb2a46f37cc1375b3147287400dec660c4efd78`, [run 52104687917](https://github.com/Batmancpu/brrrBoard/actions/runs/52104687917) (32m23s).
- **This batch (in progress / pending exact-source CI & signed publication):**
  1. **CI speed overhaul** (`.github/workflows/obtainium-release.yml`, `tools/build-emulator-inputs.sh`, `tools/run-gesture-performance-pair.sh`, `tools/tests/test_ci_workflow_contract.py`):
     - Added `build_perf_inputs` job that caches the immutable baseline APK (`245048fbe42aafd8e3fc71b74e9f6fd80bf20521`) and builds candidate debug/androidTest APKs once per run instead of 5× inside `performance_pair`.
     - Switched `build`, `build_universal`, `publish`, `publish_universal`, and `verify (false)` to `fetch-depth: 1` and shallow submodules (`full-history: "false"`), eliminating the 25m+ `actions/checkout@v4` stall seen on `build` in run `52104687917`. Only `preflight` and `verify (true)` keep full history.
     - All security, test, privacy, model, dictionary, native, provenance, and signing gates remain unchanged.
  2. **Secret gesture enrollment & feedback** (`VaultGestureTrace.kt`, `VaultStrokeCapture.kt`, `VaultFooterGestureView.kt`, `VaultSetupScreen.kt`, `VaultGestureTraceTest.kt`):
     - Added transient live stroke trail (wiped on lift/cancel/detach, never stored).
     - Raised view-bounds slack from `6dp` to `16dp` to stop accidental edge cancellations.
     - Added content-free `RejectReason` enum (including `MULTI_TOUCH`, `OUTSIDE_FOOTER`, `LEFT_AREA`, `TOO_FAST`, `TOO_SLOW`, `TOO_SMALL`, `TOO_FLAT`, `TOO_STRAIGHT`) with clear actionable UI messages and `vault_last_reject_reason` in diagnostics.
     - Used bounded rigid-rotation alignment (`matchesAligned`) during enrollment sample checks and surfaced safe save-failure categories (auth expired / Keystore / storage) without exposing secrets.
  3. **Light-mode recording discard contrast** (`FooterMicSurfaceEffectsView.kt`, `BoardFooterView.kt`):
     - Replaced hardcoded `Color.WHITE` on the trash morph icon and armed hold-to-cancel label with theme-aware ink in light mode.
  4. **Long-press alternate popups & Q-row preview guard** (`PointerTracker.java`, `MainKeyboardView.java`, `GestureDeviceTest.java`, `tools/run-gesture-emulator.sh`):
     - Restored normal long-press alternate-character/symbol popup panel (reversing removal from `62254de`) while keeping the compact `0.8x` key preview style/animation and `KeyPreviewPlacementPolicy` unclipped vertical fit.
     - Ensured `mDrawingPreviewPlacerView` stays attached inside `showKeyPreview()` so Shift+drag onto Q-row always shows an unclipped preview.
     - Updated emulator test to verify both the compact unclipped top-row preview on press AND the restored long-press alternate panel cancel/commit flow.
  5. **Contextual Select All priority** (`LatinIME.java`):
     - Prioritized `showContextualSelectAll()` (`R.drawable.ic_select_all`) in `updateSelectionToolsAccessory()` over `ic_board_context_clean` ("Edit selection") when partial text is selected or awaiting probe.
  6. **Smart Snippets UX** (`SnippetIcons.kt`, `SmartSnippetPolicy.kt`, `SmartSnippetStore.kt`, `SmartSnippetController.kt`, `ClipboardAccessoryView.kt`, `SmartSnippetSettingsScreen.kt`, `SmartSnippetPolicyTest.kt`):
     - Removed the `×` dismiss button (`clipboardSuggestionChrome`) while keeping `hasLiveChrome` true for active Smart Snippets.
     - Added smooth 1:1 finger-follow horizontal swipe-to-dismiss with `60_000L` ms (1-minute) snooze cooldown that never closes the keyboard, plus an accessibility dismiss action.
     - Added 24 curated Shortcuts-style outline vector glyphs (`SnippetIcons`) persisted via optional backwards-compatible `"icon"` JSON field (default `"pencil"`), selectable in both the in-IME editor and Settings.
  7. **Light-mode emoji icon** (`FooterIncognitoEmojiDrawable.kt`, `res/drawable/ic_board_emoji.xml`):
     - Refined light-mode smile to match iPad reference photo (crisp outline ring, round dot eyes, wide open D-shaped grin). Dark mode and sunglasses privacy animation unchanged.
  8. **Diagnostics & hidden CPU optimization** (`DiagnosticExportFormat.kt`, `CompatibilityDiagnostics.kt`, `TransitionDiagnostics.kt`, `FoldableUtils.kt`, `LatinIME.java`, `DiagnosticExportFormatTest.kt`):
     - Reported `INSTALLED_VERIFIED percent=100` when verified Fluid Pro files exist and the volatile installer is idle (fixing contradictory `NOT_INSTALLED percent=0`).
     - Mapped API 33–35 exit reason codes (`14=freezer`, `15=package_state_change`, `16=package_updated`).
     - Emitted `crash_details=none` instead of `crash_details=unavailable` when crash-free, fixing the false `report_complete=false`.
     - Added `battery_restriction_note=restricted_may_kill_ime`, `vault_last_reject_reason`, and `model_health_state` alias.
     - Paused `FoldableObserver`'s `Sensor.TYPE_HINGE_ANGLE` listener in `onWindowHidden()` and resumed in `onWindowShown()`.

---

## Diagnostic report findings from v1.0.640 (2026-12-29)

- `app_battery_restricted=true` on owner's device — OS background restriction may explain historical `reason=other` / `reason=signaled` exits (recommend setting brrBoard to **Unrestricted** battery in Android settings).
- `crash_build=1.0.444` (`crash_age_minutes=37705` ≈ 26 days old) — no recent crashes.
- `voice_fluid_pro_verified=true` (`fluid-speech-pro-int8-v1`), `voice_recovery=REVOKED available=1 checkpoints=26 duration_ms=25940`.
- `prediction_observation=no_eligible_outcome` across 5 sessions (`COMBINED_ADDRESS_SEARCH` expectedly ineligible; `SEARCH` emitted `REQUESTED`/`COMPUTED`/`DELIVERED`).
- Key dispatch (`645` samples): `mean=4083us`, `over8ms=77` (11.9%), `over16ms=56` (8.7%), `over32ms=17` (2.6%), process histogram `p50<=1ms`, `p95<=32ms`, `p99<=256ms`.
- Outer keyboard top corner radius default: `26dp` (`78px` at `density=3.0`). Native Android blur uses uniform 4-corner radius due to `BackgroundBlurDrawable` API; `RoundedKeyboardFrameView` clips top corners only.

---

## Open / pending physical-device verification

CI passing and signed APK publication are **not** physical device acceptance. Owner checks pending on the installed build:
1. Secret gesture enrollment in WhatsApp Secret Code vault (single-thumb continuous symmetrical shape, live trail, clear rejection messages).
2. Restored long-press alternate popups (`H`, `Z`, `M`, accented letters) and unclipped Q-row previews (both tap and Shift+drag).
3. Light-mode recording discard trash icon + Cancel label contrast.
4. Contextual Select All icon when selecting a word vs full text.
5. Smart Snippets: no `×` button, horizontal finger-follow swipe dismiss (1-min cooldown, keyboard stays open), Shortcuts-style icon picker in IME and Settings.
6. Light-mode emoji icon parity vs iPad reference.
7. Optional: Android app battery setting → **Unrestricted**; verify hidden CPU and `report_complete=true` in next diagnostic report.
8. Prior ongoing device checks: messaging-app suggestions trace capture (`prediction_next_action=capture_next_typing_problem`), Proton Pass inline autofill, offline dictation recovery, and ARM64/universal upgrade continuity.

---

## Topic docs & authoritative contracts

| Domain | Doc |
|---|---|
| Permanent agent rules & product invariants | [AGENTS.md](AGENTS.md) |
| Documentation index | [docs/README.md](docs/README.md) |
| Engineering handoff index | [docs/ENGINEERING_HANDOFF.md](docs/ENGINEERING_HANDOFF.md) |
| ARM64 + universal distribution | [docs/ARM64_DISTRIBUTION.md](docs/ARM64_DISTRIBUTION.md) |
| Runtime CPU & adaptive voice retention | [docs/BRR_ARM64_RUNTIME_PERFORMANCE_2026_12_12.md](docs/BRR_ARM64_RUNTIME_PERFORMANCE_2026_12_12.md) |
| WhatsApp Secret Code vault gesture | [docs/VAULT_GESTURE_2026_11_24.md](docs/VAULT_GESTURE_2026_11_24.md) |
| Voice audio recovery | [docs/BR_VOICE_RECOVERY_2026_12_01.md](docs/BR_VOICE_RECOVERY_2026_12_01.md) |
| Version History & release notes policy | [docs/VERSION_HISTORY_POLICY_2026_11_20.md](docs/VERSION_HISTORY_POLICY_2026_11_20.md) |
| Offline model review / updates | [docs/OFFLINE_MODEL_REVIEW.md](docs/OFFLINE_MODEL_REVIEW.md) · [docs/OFFLINE_MODEL_UPDATES.md](docs/OFFLINE_MODEL_UPDATES.md) |
| Historical BR Brain ledger (v1.0.511–v1.0.532) | [docs/br-brain-2026-12-17/PROGRESS.md](docs/br-brain-2026-12-17/PROGRESS.md) |
| Historical suggestions ledger (v1.0.566–v1.0.602) | [docs/board-suggestions-2026-12-21/STATUS.md](docs/board-suggestions-2026-12-21/STATUS.md) |
| Historical iOS visual alignment plan | [docs/ios27-visual-alignment-2026-12-25/IMPLEMENTATION_PLAN.md](docs/ios27-visual-alignment-2026-12-25/IMPLEMENTATION_PLAN.md) |

---

## Key durable regression lessons

- **Do not disable ordinary long-press popups** (`62254de` caused missing letter/symbol alternates); keep compact `KeyPreviewView` + `PopupKeysKeyboardView` together and test both in `GestureDeviceTest`.
- **Keep `hasLiveChrome` true for active Smart Snippets** even when the `×` button is hidden, or `SuggestionStripView` treats the strip as empty and overwrites it.
- **`updateSelectionToolsAccessory` shadows `showContextualSelectAll()`** if it draws `ic_board_context_clean` before checking Select All eligibility.
- **Avoid `fetch-depth: 0` on build/publish CI jobs** — caused 25m+ clone stalls on GitHub runners; keep full history only in `preflight` and `verify (true)`.
- **Check `crash_details=none` vs `unavailable`** — `ReportSnapshot` treats `^[a-z_]+=(timed_out|unavailable|invalid)$` as an incomplete report.
- **Never hardcode `bundle_fluid_pro=true`** on default pushes; routine updates remain unbundled (~85 MB ARM64 / ~106 MB universal).
