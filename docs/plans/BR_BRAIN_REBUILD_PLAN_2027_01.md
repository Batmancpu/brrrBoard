# brrBoard Ground-Up Rebuild Plan (10-Batch Clubbed Execution Manual)

> **Purpose:** Complete, step-by-step, brick-by-brick implementation manual derived from the live `Batmancpu/brrrBoard` audit (`v1.0.647` / `ce7d2e5`), 7-agent verified research investigation, live WhatsApp Vault inspection, and live upstream ASR compatibility check. Changes are **clubbed by file/subsystem** into **10 sequential releases** so major files (`build.gradle.kts`, `SuggestionStripView.kt`, `InputLogic.java`, `ClipboardDao.kt`, `VaultGestureStore.kt`, `OfflineVoiceEngine.kt`) are refactored cleanly **once** instead of patched repeatedly.
>
> **Target profile (public neutral description):** Modern ARM64 Android 15+ device (8-core `2× Cortex-A78 + 6× Cortex-A55`, ARMv8.2-A with `asimddp` + `asimdhp`, no `i8mm`/`BF16`/`SVE`, 8 GB RAM, aggressive OEM background-process management).
>
> **First step before editing anything:** Read `AGENTS.md` and `PROJECT_CONTEXT.md` in full, and activate `.agents/skills/brrrboard-release-and-verify/SKILL.md`.

---

## 0. Non-Negotiable Rules (Read Before Every Batch)

1. **One batch at a time on `main`.**
   - Do **NOT** create branches, force-push, rebase shared history, or start Batch `N+1` while Batch `N`'s GitHub Actions workflow is still running.
   - Do **NOT** mark a batch complete until **both** signed APK assets (`brrBoard_arm64-v8a_1.0.<RUN>.apk` and `brrBoard_universal_1.0.<RUN>.apk`) exist on GitHub Releases with matching SHA-256 digests and all CI jobs succeeded.
2. **Never break permanent brrBoard invariants (`AGENTS.md`).**
   - App identity: **brrBoard** (exact casing), package `com.mangoloads.board`, original signer, monotonic `GITHUB_RUN_NUMBER` versioning, single Android IME entry (`brrboard_system_method.xml`).
   - **Zero network at runtime:** `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` stay `tools:node="remove"`. Zero telemetry, zero runtime model downloads, zero new SMS/notification access.
   - **Default pushes stay `bundle_fluid_pro=false`** (unbundled ~80–105 MB APK). Keep **Fluid Speech Pro** (`fluid-speech-pro-int8-v1`) as the active ASR model — do **NOT** switch to Cohere Transcribe 2.0 Nano (skipped due to ARM64 `MatMulNBits` garbage-output reports and `sherpa-onnx` prompt-format split until a stable `v2.0.5+` AAR exists and passes matched Indian-English checks).
   - **Visual invariants:** Original Lift is the ONLY frame highlight (`0x52` dark / `0x62` graphite light reflection). **3-slot suggestion strip only** (5-word chip bar permanently retired). Keep ordinary long-press alternate-character popups working (`PointerTracker.showPopupKeysKeyboard`). Keep Smart Snippet swipe-to-snooze (60 s cooldown, keyboard stays open).
   - **Privacy & public-repo safety:** Never commit personal paths, emails, phone numbers, real text, device serials/models, accessory IDs, or credentials. Keep `allowBackup="false"`, `fullBackupContent="false"`, CE/no-backup authenticated encryption, fail-closed on errors, zero plaintext fallbacks when ciphertext exists.
   - **Keep `VaultGestureStore.kt` separate from `BrrKeyEnvelope`:** Batch 03 owns all WhatsApp Vault / Secret Code changes (converting it cleanly to Instant-only `mode == 2`); Batch 02 must **not** merge `VaultGestureStore.kt` into `BrrKeyEnvelope`.
   - **Keep all legal attributions & SPDX headers** (`helium314.keyboard.*` package names, `app/src/main/assets/licenses/`, `docs/licenses/footer-icons/`, `voice-model-attribution.txt`, `brr_futo_swipe_attribution`, `AppUpgrade.kt` one-time brand migrations, `res/xml/method.xml` internal subtype catalogue).
3. **Every commit touching shipped files (`app/`, `tools/`, `gradle/`, `*.gradle.kts`, `.github/workflows/`) MUST:**
   - Update `docs/releases/notes.json` (`schema: 1`, `summary`, `changes`) with the cumulative NEW user-facing delta since the previous signed release.
   - Pass local Python checks before push:
     ```bash
     python3 -m unittest discover -s tools/tests -v   # test_futo_model_manifest.py needs LFS submodules (runs in CI)
     python3 -m unittest discover -s tools -p 'test_verify_distribution_abi.py' -v
     python3 -m unittest discover -s tools -p 'test_generate_version_history.py' -v
     python3 tools/check_premium_settings_contract.py
     python3 tools/verify_offline_consumers.py
     python3 tools/offline_model_graph.py --base <LAST_SIGNED_RELEASE_SHA>
     git diff --check
     ```
   - Avoid writing literal regex trigger words like `assets.` inside KDoc comments of `.kt`/`.java` files (or `verify_offline_consumers.py` will flag them). When intentionally changing an offline consumer or model reader, inspect the diff carefully and refresh fingerprints only after verifying compatibility:
     ```bash
     python3 tools/verify_offline_consumers.py --refresh
     python3 tools/offline_model_graph.py --refresh
     ```
   - **Kotlin → Java interop:** Any Kotlin method with default arguments called from Java **MUST** have `@JvmOverloads`.
4. **If CI fails:**
   - Read the failed job log: `gh run view <RUN_ID> --log-failed`.
   - Fix the **real root cause** — never weaken tests, skip gates, delete assertions, or add `continue-on-error`.
   - Re-run local checks, commit, push, and watch the new run to completion:
     ```bash
     run_id=$(gh run list --commit "$(git rev-parse HEAD)" --limit 1 --json databaseId --jq '.[0].databaseId')
     gh run watch "$run_id" --interval 30 --exit-status
     ```
5. **STOP & ASK THE OWNER (do not guess!) if:**
   - A change would overwrite/purge existing user data (dictionaries, clipboard, snippets, voice models, saved WhatsApp secret code, learned choices) without a verified lossless migration.
   - You want to replace **Fluid Speech Pro** weights (~728 MB) with a challenger model.
   - You need any download `>100 MB`, paid API, personal audio recording, or physical-device interaction.
   - Tier-1 LM assets would grow the APK by more than ~45 MB.
   - A CI check fails twice on the same external upstream URL/service outage.
6. **Communication rule:** After each completed signed batch, post a concise plain-English update (5–8 lines max: what changed for the user, any real risk/gap, exact verified release tag & APK assets), update `PROJECT_CONTEXT.md`, and move directly to the next batch. Never invent local Gradle test results if no SDK/Gradle exists locally.

---

## 1. Locked Product Decisions (Owner Approved — Do Not Re-Ask)

| Decision | Locked Rule |
|---|---|
| **Minimum Android version** | **`minSdk = 35` (Android 15+)** in `app/build.gradle.kts`. Remove pre-API-35 branches and broken `coreLibraryDesugaring` dependency. |
| **Voice recognition model** | **Keep `Fluid Speech Pro` (`fluid-speech-pro-int8-v1`).** Do **NOT** switch to `Cohere Transcribe 2.0 Nano` now (ARM64 `MatMulNBits` garbage-output reports + `sherpa-onnx` `v2.0.2–v2.0.4` vs `master` prompt mismatch). Make the ASR slot cleanly pluggable for future verified upgrades, fix `THREAD_PRIORITY_BACKGROUND` core pinning, tune chunking/beam/denoising, and add model-agnostic voice edit/vocabulary learning + Indian-English ITN. |
| **WhatsApp Secret Code / Vault** | **Remove Smart mode (5-min timer) completely → Instant mode (`mode == 2`, `setUnlockedDeviceRequired(true)`) ONLY.** Lossless one-time migration after Settings `BiometricPrompt`. Keep **stealth invisible footer zone** (forgiving vertical/edge slack `24dp`, soft palm filter). Upgrade to **true shape-first matching** (Procrustes + banded DTW + averaged consensus template, not key/grid-based). Fix all blind spots (`"*"` WhatsApp-wide lockout, `SearchScreen` 120 ms lockout, non-atomic save, destructive retry, delete state reset, `OUTSIDE_FOOTER` logging). **Keep `com.whatsapp` only** (no WhatsApp Business). |
| **Clipboard & Smart Snippets UX** | **1st (top):** unpinned recent clipboard items. **2nd (bottom):** ordinary manually pinned items. **3rd (very end):** dedicated `VIEW_TYPE_SNIPPETS` button/row to open Smart Snippets. Retire hidden `"Clipboard"` header long-press & stale TalkBack hint. Protect snippet source clips via `SNIPPET_RETAINED = 1` (not stuck at top). Do **not** redesign the rest of the clipboard unnecessarily. |
| **3-slot strip & emoji placement** | **Right slot (`slot 2` LTR)** fixed anchor (never jump left↔right per app — protects muscle memory). Show **1, 2, or 3 emojis** naturally based on relevance (never force 3!). Never steal autocorrection, typed literal, or active high-priority actions. |
| **Live theme switching** | Light ↔ dark switches while the keyboard is open must **never** leave a black background behind light keys or hide suggestion strip text, dividers, footer, emoji, or clipboard content. |
| **Ground-up BR Brain ambition** | Unified English + Hinglish with **no hardcoded global ratio**; cross-sentence context from already-cached RAM; two-stage precompute-and-filter (`PrefixLattice` at word boundary + `<1–3 ms` per-keystroke core + `wordBindingEpoch` touch-lock = zero flicker, zero mis-taps); encrypted cumulative months-long personal learning (no raw message logs); **one** shared semantic emoji engine (typing + search, CLDR 49 + Emoji 18.0 + `Paint.hasGlyph()`); reproducible off-device dictionary refreshes delivered via Obtainium. |
| **Contextual top-right buttons** | One canonical priority table in `AccessoryPriorityPolicy`; zero conflicts among Select All, Copy, Paste, OTP, Undo/Redo, Repaste, Audio Recovery, Smart Snippet, Proton Pass, Personal Field, Draft Fix, and right-side 1–3 emojis. |
| **Legacy cleanup** | Remove daily-visible dead/conflicting HeliBoard & Frost Keys leftovers while preserving all legal licenses, attributions, package names, and upgrade migrations. |
| **CI baseline (live at `v1.0.647` / `ce7d2e5`)** | Streamlined ~11–12 min / ~28.5 runner-min pipeline (single `verify` job, 5-pair perf suite removed, bloated emulator loops trimmed, non-blocking `--report-pt-load` active — flipped to `--strict-pt-load` in Batch 02!). |

---

## 2. Clubbed 10-Batch Execution Map (Grouped by File/Subsystem)

| Batch | Primary Files Owned | User-Visible Outcome | Risk |
|---|---|---|---|
| **01** | `build.gradle.kts`, `AndroidManifest.xml`, `Settings*`, `res/xml`, `res/values`, `main_keyboard_frame.xml`, `offline-futo-manifest.json`, `PROJECT_CONTEXT.md` | Android 15+ baseline, dead Cloud/Gemini/Klipy/5-chip/GestureFileProvider removed, all misleading Settings copy & guides fixed, FUTO license fixed | Low–Med |
| **02** | `security/BrrKeyEnvelope.kt`, `BrrExecutors.kt`, 5 latch stores, `jniLibs/` WebP libs, `verify_distribution_abi.py --strict-pt-load` | Fast hardware-wrapped encryption (zero per-row TEE lag), 5 permanent error latches fixed, ~8 clean pools, **true 16 KB ELF compliance** | High |
| **03** | `VaultGestureStore.kt`, `VaultGestureTrace.kt`, `VaultStrokeCapture.kt`, `VaultSetupScreen.kt`, `WhatsAppVaultPolicy.kt`, `SearchScreen.kt`, `InputView.java` | Zero 5-min timer (Instant-only + lossless migration), 1st-try forgiving shape matching, all vault blind spots fixed | Medium |
| **04** | `FrostedGlassHelper.kt`, `Colors.kt`, `KeyboardTheme.kt`, `KeyboardSwitcher.java`, `RoundedKeyboardFrameView.kt`, `BoardGlassLighting.kt`, `InlineAutofillUtils.java`, `ClipboardRainbowGlowDrawable.kt`, `StaticSparkleDustOverlay.kt`, `FutoModelStore.kt`, `onTrimMemory`, `mallopt` | Fixes live light↔dark black-background bug, fixes dead API 35 memory trim, eliminates FUTO restart spawning, cuts render/frame jank | Medium |
| **05** | `AccessoryPriorityPolicy.kt`, `ClipboardAccessoryView.kt`, `SuggestionStripView.kt`, `SuggestionStripLayoutHelper.java`, `LatinIME.java` strip hooks, `InputLogic.java`, `RichInputConnection.java`, `EditorEditJournal.java`, `BrContextPolicy.kt`, `BrContextActions.kt`, `AdaptiveTouch*`, `SwipeGeometryRescue.kt`, `FutoSwipeRuntime.kt` | Fixes all 19 top-right button/emoji conflicts + `wordBindingEpoch` touch-lock + silent learning drops + safe 1,024-char snapshot + Adaptive Touch in native decoder + UPI/Indian formats | High |
| **06** | `Database.kt` (`v6→v7`), `ClipboardDao.kt`, `ClipboardHistoryView.kt`, `ClipboardAdapter.kt`, `ClipboardHistoryRecyclerView.kt`, `ClipboardImageVault.kt`, `ClipboardEntityExtractor.kt`, `SmartSnippetStore.kt`/`Controller.kt`, `SmartPastePolicy.kt`/`Learning.kt`, `Parcel*`, `Calendar*` | Recents first → manual pins bottom → Smart Snippets button at end, swipe-by-`clipId` fix, instant async search, no 48 MB image spike, UPI/Indian tracking/addresses, off-UI snippets + backup | Medium |
| **07** | `tools/generate_emoji_context_index.py`, `tools/dictionary/`, `tools/contextlm/`, `Emoji*`, `BrrSmartEmojiEngine.java`, `BrrEmojiPatternModel.java`, `EmojiPalettesView.java`, `DictionaryFacilitatorImpl.kt`, `Defaults.kt` | Fixes all 8 emoji bugs, upgrades Emoji 18.0 + CLDR 49 (`en`, `en_IN`, `hi_Latn`) + `hasGlyph()`, ONE shared semantic emoji engine (typing + search + anti-recency + adaptive policy), fixes `en-GB` 0 bigrams & pipeline drift | Med–High |
| **08** | `VoiceModelManifest.kt`, `VoiceModelChoice.kt`, `VoiceModelInstaller.kt`, `OfflineVoiceEngine.kt`, `VoiceModelSmoke.kt`, `VoiceStageProbe.kt`, `FullApkModelImport.kt`, `BoardModelRecovery.kt`, `VoiceTranscriptFormatter.kt`, `PrivateVoiceStreamingPipeline.kt` | Fixes `BACKGROUND` core pinning (5–10 s wait!), pluggable ASR slot (Fluid Pro stays default!), voice learns your edits/vocab (`A+Undo`), Indian ITN, chunk/beam/`GTCRN` readiness | Medium |
| **09** | `app/proguard-rules.pro`, `app/build.gradle.kts`, `Android.mk`, `verify_contextlm_experiment_packaging.py`, `fetch-board-gtcrn.sh` | R8 + `shrinkResources` (with Sherpa/FUTO keep rules!), Baseline Profiles, dead `contextlm/experimental/` & `gtcrn_simple.onnx` cleanup, narrow `<queries>`, `-fno-vectorize` & ORT `v1.32.0` test | High |
| **10** | `tools/brain_eval/`, `brain/`, `DraftFixPolicy.kt`, `UserHistoryDictionary` encrypted migration | Ground-up BR Brain Tier-1 EN+Hinglish LM (`PrefixLattice` two-stage), encrypted `kNN-LM`, Bayesian EN/Hinglish posterior, rejection bandit, upgraded Draft Fix (preview+Undo), encrypted legacy history | High |

---

## 3. Detailed Brick-by-Brick Batch Specifications

### Batch 01 — `minSdk = 35`, Dead HeliBoard/Frost Keys Cleanup & License Hygiene

**Goal:** Club all `build.gradle.kts`, `AndroidManifest.xml`, `Settings*`, `res/xml`, `res/values`, and `main_keyboard_frame.xml` cleanups into one pass (plus `offline-futo-manifest.json` license fix and `PROJECT_CONTEXT.md` sync).

**Exact steps:**
1. **`app/build.gradle.kts`:**
   - Line ~85: set `minSdk = 35`.
   - Line ~292: remove `coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")` (native on API 35).
   - Line ~304: remove `com.squareup.okhttp3:okhttp:4.12.0` (verify zero remaining imports in `app/src/main`).
   - Check `AndroidManifest.xml` for any conflicting `uses-sdk` or `maxSdkVersion`.
2. **Fix license & provenance:**
   - `app/src/main/assets/offline-futo-manifest.json:6`: change `"license": "Apache-2.0"` → `"license": "FUTO-Model-Weights-1.0"`. Check `tools/offline-model-graph.json:250`, `tools/tests/test_futo_model_manifest.py`, `tools/verify_futo_swipe_packaging.py`, and `FutoModelStore.kt` so all agree (refresh graph if modified). Confirm `brr_futo_swipe_attribution` (`strings.xml:1493`) and About/Licenses visibly display `"FUTO Swipe"`.
   - `FooterMicSurfaceEffectsView.kt:14–16`: restore inline attribution comment pointing to `docs/licenses/footer-icons/README.md` (dropped in `975f32c`).
   - `PROJECT_CONTEXT.md`: sync top `## Live baseline` to latest signed release (`v1.0.647`).
3. **Remove dead Cloud / Gemini / Klipy / AiWritingTools stack:**
   - Remove `GeminiService.init(this)` (`App.kt:108`); delete `GeminiService.kt`, `CloudManager.kt`, `CloudScreen.kt`, and `SettingsContainer.kt:36` registration.
   - Remove `@layout/klipy_palettes_view` and `AiWritingToolsView` from `res/layout/main_keyboard_frame.xml:65–77`; clean dead wiring in `KeyboardSwitcher.java`, `LatinIME.java:521, 3318–3319, 5316–5318`, `RoundedKeyboardFrameView.kt:52`, `KeyboardState.kt:783`, `KeyboardIconsSet.kt:155–156, 221–222, 287–288`.
   - Rename `@drawable/klipy_search_bar_ripple_bg` → `@drawable/panel_search_bar_ripple_bg` (`emoji_palettes_view.xml:47`, `clipboard_history_view.xml:143`) and `getKlipySearchGestureSuggestion` (`ClipboardHistoryView.kt:1123`). Clean dead Cloud/Gemini/Klipy strings (`strings.xml:58–69, 329–331, 343–344, 1241–1259`).
4. **Remove retired 5-word chip bar, expired data-gathering & dead files:**
   - Remove `ElasticHorizontalScrollView` / `suggestions_chip_scroll` from `res/layout/suggestions_strip.xml:68–88` and dead `mUseFiveWordSuggestionChips` branches (`SuggestionStripView.kt:324, 2000`).
   - Remove `GestureFileProvider` from `AndroidManifest.xml:152–161`, delete `res/values/gesture_data.xml` (contains upstream ProtonMail string!), remove dead `SettingsDestination.DataGathering`/`DataReview` (`SettingsNavHost.kt:282–285, 394–395`), and remove unused DataGathering strings.
   - Remove unreferenced `QuickSetupCard`/`QuickSetupStep` (`MainSettingsScreen.kt:339–592`), `ClipboardIssueDiagnosticsScreen.kt`, unused `PreferencesScreen.kt` (check `SettingsNavHost.kt:222`), `MainKeyboardView.mBackgroundDimAlphaPaint` (`L320, 378`), and unused `PREF_LAST_SHOWN_EMOJI_CATEGORY_ID` (`Settings.java:247`).
   - Clean stale pre-API-35 `SDK_INT` branches (`Defaults.kt:49`, `AdvancedScreen.kt:71`, `BackupRestorePreference.kt:105`, `TextCorrectionScreen.kt:85`, `KeyboardSwitcher.java:687,723,1911,1934`, `MainKeyboardView.java:1003,1010,1017`, `FrostedGlassAdjustDialog.kt:844`, `WelcomeWizard.kt:203`). Fix `WelcomeWizard.kt:190–198` 100 ms `while` poll on `Dispatchers.IO`.
5. **Fix ALL daily-visible P1 HeliBoard/Frost Keys Settings bugs & copy:**
   - `AppearanceScreen.kt:146`: fix `PREF_NAVBAR_COLOR` summary (wrongly bound to `R.string.day_night_mode_summary`!).
   - `AppearanceScreen.kt:90–91`: always show `PREF_EMOJI_SKIN_TONE` (remove `PREF_EMOJI_MAX_SDK >= 24` check).
   - `strings.xml:323–325` & `GestureTypingScreen.kt:307`: rewrite outdated Swipe Setup guide to describe bundled FUTO Swipe (remove *"cannot be bundled"* and `openboard` link).
   - `AboutScreen.kt:68, 148–151`: move `PREF_LEGACY_KEY_SHAPE` out of About into Appearance/Size.
   - `strings.xml:258`: align `backup_restore_message` with actual default (`includeClipboard = false`, mentions images/encrypted rules).
   - Consistent branding & distinct titles: `"BR Brain"` (`DictionaryScreen.kt:129`), `"MangoLoads"` (`strings.xml:526–527`, `donottranslate.xml:75`), `"Voice behaviour"` (`FocusedSettingsScreens.kt:341`), 4 distinct titles for `"Switch to main keyboard after…"` (`AdvancedScreen.kt:174–189` + fix `PREF_ABC_AFTER_EMOJI` default typo at `L188`), fix `DebugScreen.kt:107` title, distinct icons for `"Glass Studio"` vs `"Appearance & accent"` (`SettingsHubs.kt:26–27`), distinguish the two `"Swipe typing"` entries (`L37` vs `L79`).
   - Replace stale user-facing `codeberg.org/Helium314` / `HeliBorg/HeliBoard` URLs (`Constants.kt:5,15–20`, `DictionaryScreen.kt`, `SubtypeScreen.kt`) with neutral docs/help copy. Update `Defaults.kt:100` KDoc (Original Lift only!), `hidden_features_message`, and polish flat `6dp` `clipboard_undo_bar` elevation / `#666666` `fake_toast` / `#15808080` divider to use frosted theme tokens.

**Watch out:** Keep `helium314.keyboard.*` package names, SPDX headers, `assets/licenses/`, `AppUpgrade.kt` migrations, and `res/xml/method.xml`. Check `tools/check_premium_settings_contract.py`, `tools/verify_offline_consumers.py`, and `docs/releases/notes.json`.

**Done when:** CI green, both signed APKs published.

---

### Batch 02 — Unified `BrrKeyEnvelope` Crypto, `~8` Thread Pools & Real 16 KB `libwebp*` Fix

**Goal:** Replace per-row Keystore TEE IPC with a fast hardware-wrapped RAM DEK, fix all 5 permanent storage error latches, consolidate 30 executor / 32 raw thread sites to ~8 bounded pools, and fix all 10 broken `libwebp*`/`libsharpyuv.so` files so `verify_distribution_abi.py --strict-pt-load` passes fail-closed!

**Exact steps:**
1. **Create `app/src/main/java/helium314/keyboard/latin/security/BrrKeyEnvelope.kt`:**
   - **DO NOT touch or migrate `VaultGestureStore.kt` here** (Batch 03 owns it!).
   - One non-exportable Android Keystore AES-256-GCM Master KEK (`com.mangoloads.board.master_kek_v1`, API 35 `setUnlockedDeviceRequired(true)` with explicit transient lock catching — never delete ciphertext on `UserNotAuthenticatedException` / locked device!).
   - Master KEK wraps a random 256-bit Master DEK stored in CE `noBackupFilesDir/brr_dek_v1.wrap` (atomic write + `fd.sync()` + readback verify).
   - Derive purpose-separated 256-bit subkeys in RAM via **HKDF-SHA256** (`info = "brrBoard/<store>/v1"`): `clipboard_text`, `clipboard_image`, `blind_hmac`, `smart_snippets`, `smart_paste`, `adaptive_touch`, `swipe_corrections`, `emoji_patterns`, `user_history`, `knn_lm`, `voice_recovery_audio`, `voice_recovery_text`.
   - **`ReentrantReadWriteLock` + epoch drain:** every encrypt/decrypt holds read-lock & verifies epoch; `ACTION_SCREEN_OFF` / wipe acquires write-lock (draining all in-flight `Cipher.init()`/`doFinal()`!) BEFORE zeroing DEK/subkey `ByteArray`s!
   - Lift `BrainLearningVault` `16 KiB` cap to explicit per-store bounds (`256 KiB` for emoji/learning, chunked streaming for images/audio/kNN).
   - Atomic **post-unlock-only** migration from `BRR2` (`BrainLearningVault`), `SmartSnippetStore`, `SmartPasteLearning`, `ClipboardTextVault`, `ClipboardImageVault`, `SwipeCorrectionLearner`, and `AdaptiveTouchStore` — verify decrypted readback byte-for-byte before removing old files. Provide one `cryptoShredAll(context)` entry point (shreds `brr_dek_v1.wrap` + deletes `master_kek_v1` + clears SQLite `BLIND_HMAC`/caches; `VaultGestureStore` untouched!).
   - Fix all **5 genuine permanent latches** (retry after transient lock/IO error instead of latching forever!): `SmartSnippetStore.kt:116`, `AppProfileStore.kt:200`, `AdaptiveVoiceRetention.kt:108`, `PerformanceDay.kt:117`, `PrivateGtcrnDenoiser.kt:41, 75`.
2. **Create `BrrExecutors.kt` (`~8` bounded pools, zero priority inversion):**
   - `vaultRead` (`THREAD_PRIORITY_DEFAULT`, 1–2 threads, `allowCoreThreadTimeOut(true)`) — interactive reads/search.
   - `vaultWrite` (`THREAD_PRIORITY_BACKGROUND`, 1 coalesced thread, timeout) — fsync/flushes (never blocks `vaultRead`!).
   - `suggest` (existing `InputLogicHandler`, `DEFAULT`).
   - `brainT1` (`DEFAULT`, 1 thread, replaceable latest-only slot — used by Batch 10).
   - `emojiSearch` (`DEFAULT`, 1 thread, non-blocking `<0.5 ms` Path A — used by Batch 07).
   - `voicePcm` (`THREAD_PRIORITY_AUDIO`, 1 thread).
   - `voiceStt` (`THREAD_PRIORITY_DEFAULT` — Batch 08 sets before `OfflineRecognizer`!).
   - `voiceEndpoint` / `aux` (1 bounded pool, timeout).
   - Migrate the 30 executor / 32 raw `Thread(` creation sites cleanly.
3. **Real 16 KB ELF `PT_LOAD` fix for `libwebp*.so` / `libsharpyuv.so`:**
   - Check `app/build.gradle.kts:219–223` `pickFirsts` collision against `com.aureusapps.android:webp-android:1.1.2` (`L307`).
   - Preferred order: (a) if Coil/UI animated WebP can use **Android 15's native `ImageDecoder` / `BitmapFactory`**, drop `webp-android` AND delete all 10 committed `.so` files in `app/src/main/jniLibs/` (huge APK win + zero native WebP maintenance!); else (b) upgrade `webp-android` to a verified 16 KB-aligned release or rebuild the 5 WebP libs from source with NDK r28 `-Wl,-z,max-page-size=16384` for `arm64-v8a` & `x86_64` and remove the colliding AAR copy.
   - Remove `PatchElf16KbTask`'s unsafe header-only mutation once all `.so` files pass natively.
   - Flip `.github/workflows/obtainium-release.yml` from `--report-pt-load` → **`--strict-pt-load`** (fail-closed!).

**Tests:** `BrrKeyEnvelopeTest` (HKDF isolation, RWLock drain under concurrent encrypt+zeroize, transient lock never deletes ciphertext, `BRR2→BRR3` migration, shred isolates `VaultGestureStore`), `verify_distribution_abi.py --strict-pt-load` green in CI.

**Done when:** CI green, both signed APKs published.

---

### Batch 03 — WhatsApp Secret Code / Vault Gesture Overhaul

**Goal:** Eliminate the 5-minute biometric timer completely (**Instant mode only**), make the invisible stealth shape gesture work reliably **1st try in public**, and fix every verified blind spot in one clean pass over all `Vault*` files.

**Exact steps:**
1. **Remove Smart mode (300 s timer) completely — Instant mode (`mode == 2`) ONLY (`VaultGestureStore.kt`, `VaultSetupScreen.kt`):**
   - Remove `AUTH_SECONDS = 300` and `mode == 1` creation paths. Use `brr.vault.credential.v1.2` (`setUnlockedDeviceRequired(true)`, **no** `setUserAuthenticationRequired` → works after 1+ hour of phone use!).
   - **One-time lossless migration (no re-drawing required if key is still readable!):** Right after `BiometricPrompt` succeeds in `VaultSetupScreen`, if an existing `mode == 1` (`brr.vault.credential.v1.1`) mapping exists: decrypt it once using the fresh auth window, re-encrypt the exact same secret code + 3 gesture templates under `mode == 2` (`brr.vault.credential.v1.2`), write atomically with `SETTINGS_FILE` verifier, verify readback, and *only then* delete `brr.vault.credential.v1.1` and update `PREF_SAVED_MODE = 2`. If the old key threw `KeyPermanentlyInvalidatedException` (e.g., fingerprint changed), display a clear banner prompting a one-time re-enroll (never silent generic `ERROR`!).
   - **Delete `recreateSmartKey()` destructive retry** (`VaultGestureStore.kt:122–127, 418–422`) — never destroy an existing saved key before a new save is confirmed!
   - Remove the dead `"Instant gesture on unlocked phone"` toggle from `VaultSetupScreen.kt:572–586` (Instant is now the only mode!).
   - **Atomic save (`VaultGestureStore.kt:140–151`):** write temp files + `fd.sync()` for both `brr_vault_mapping_v1` and `SETTINGS_FILE`, commit both cleanly, and update `PREF_SAVED_MODE`/`PREF_ENABLED`/`PREF_CONFIRMED` only after both succeed (rollback cleanly on failure!).
   - Reset local UI state (`scoped`, errors) in `confirmDelete` (`VaultSetupScreen.kt:761–770`). Re-validate accepted samples if tolerance changes mid-enrollment (`L496–498`).
2. **True shape-first matcher (`VaultGestureTrace.kt`):**
   - Keep **translation & scale invariant** (`POINT_COUNT = 32`, arc-length resampled, centered on bbox center, NOT tied to keys/letters!). Keep start restricted to the **invisible footer zone** (stealth).
   - **Fix enrollment-vs-runtime rotation bug:** compute the **aligned consensus mean template** across all 3 enrollment samples (at one consistent shared optimal rotation angle!) and **actually store & match against it** (plus the 3 samples — accept if best match against consensus OR 2-of-3 samples passes!).
   - **Replace brittle triple gate** (unwarped index-aligned RMS + rigid endpoint distance + strict aspect ratio) with **forgiving shape-first scoring**:
     - Procrustes best-fit rotation (continuous or dense sweep **`±25°–30°`** instead of narrow `±12°`!), allowing mild one-handed aspect-ratio stretch (log-ratio penalty instead of hard reject!).
     - **Full banded DTW** (`warpWindow = 5–6`) as primary shape distance (absorbs variable finger speed/corners!), with **softened** endpoint/start check (weighted in score rather than instant hard reject when slightly off at the lift!) and **soft non-destructive** handling of `TOO_FAST` / slightly slanted curves.
     - Keep 3 tuning tiers (`STRICT` / `BALANCED` default / `RELAXED`) — all noticeably more forgiving than before while still rejecting ordinary spacebar taps, straight swipes, and random accidental drags (`minChordRatio` / `minLength` kept above accidental tap/glide!).
     - **Important:** Do NOT use unwarped RMS on index `i` vs `i` as a hard veto.
3. **Fix capture, palm, edge, epoch, and feedback blind spots (`VaultStrokeCapture.kt`, `InputView.java`, `BoardFooterView.kt`, `LatinIME.java`):**
   - **Invisible start zone:** keep stealth (no visible icon/line on WhatsApp footer!), slightly expand vertical hit height/bottom-edge slack (`48dp → 56dp` effective catch area into footer bottom padding without stealing alphabet keys above!).
   - **Soft palm filter (`VaultStrokeCapture.kt:42, 57–59`):** ignore brief/edge-zone secondary pointer contacts (palm resting on curved edge or opposite thumb resting outside the active stroke) instead of immediately wiping the entire gesture as `MULTI_TOUCH`! Only abort if a second deliberate swipe pointer moves significantly inside the main keyboard.
   - **Edge slack (`L117–121`):** widen curved-screen edge tolerance from `16dp → 24dp` with smooth clamping instead of aborting as `LEFT_AREA`.
   - **Mid-stroke `mVaultStrokeEpoch` (`InputView.java:201–204`, `LatinIME.java:2065,2115,2691`):** once a valid footer gesture starts capturing (`ACTION_DOWN` claimed), ignore benign `onUpdateSelection` events until `ACTION_UP`/`CANCEL` (only abort on real editor change, window hide, screen lock, or privacy boundary!).
   - **Silent `pending` drop (`VaultGestureStore.kt:197`):** allow cancelling/queuing cleanly or give crisp feedback instead of silent no-op.
   - **Practice box parity (`VaultSetupScreen.kt:659–672`, `VaultPracticeOverlayView.kt`):** match live keyboard aspect ratio/width and refresh bounds on layout change; check `isMicTouchExplorationEnabled()`.
   - **InputView lifecycle:** override `onDetachedFromWindow()` to call `resetBoardGesture()`, and record `OUTSIDE_FOOTER` in `lastRejectReason` so diagnostics stay accurate (`InputView.java:198`).
4. **Fix the two dangerous Vault blind spots (`WhatsAppVaultPolicy.kt`, `SearchScreen.kt`):**
   - **`protectBeforeInsert()` `"*"` bomb (`WhatsAppVaultPolicy.kt:53–59`):** NEVER store `ALL = "*"`! If a field lacks a valid `fieldId`, guard only the narrow `type:<class|variation>:<imeAction>` tuple (never disable predictions/voice/swipe across ALL of WhatsApp!). Provide a clear `"Reset guarded fields"` action in Vault Setup.
   - **`SearchScreen.kt:338–346` 120 ms lockout hazard:** stop firing `verifySettingsCode()` 120 ms after every keystroke on partial wrong inputs! Verify **only on IME Search/Done submit** (or exact saved length with debounce ≥ 600 ms and reset only on true mismatch, not while actively typing!).
   - **Keep `com.whatsapp` exact package check** (no WhatsApp Business).
   - **Distinct failure message in Vault Setup:** clearly surface `LOCKED_OUT`, `KEY_INVALIDATED` (re-enroll needed), `MULTI_TOUCH`, `LEFT_AREA`, `NO_MATCH`. Also surface a subtle haptic difference ONLY for `LOCKED_OUT` (triple tick) vs shape miss (double tick) without revealing anything visually in public!

**Tests:** Unit tests for continuous-angle Procrustes + banded DTW shape invariance (translated, scaled 0.6×–1.5×, tilted ±25°, speed-warped circle/L/Z/S shapes PASS; straight horizontal/vertical swipes & taps FAIL!), consensus enrollment with mixed tilts, soft palm ignore, `protectBeforeInsert()` never emits `"*"`, atomic save rollback, Instant `mode == 2` migration test, and `SearchScreen` no-premature-lockout test.

**Done when:** CI green, both signed APKs published.

---

### Batch 04 — Live Light↔Dark Theme Fix, Render/Lifecycle Hot Paths & `FutoModelStore`

**Goal:** Touch every theme, blur, frame-render, `onTrimMemory`, and `FutoModelStore` file **once together**.

**Exact steps:**
1. **Fix live Light ↔ Dark theme-switch bug (black background + invisible strip):**
   - `FrostedGlassHelper.kt`:
     - `solidFallbackColor(context: Context)` (`L1032–1034`): light neutral (`0xE6F2F3F7`) in light mode, dark (`0xE6000000`) in dark mode — never unconditionally black!
     - `restoreFrostedThemeBackground()` (`L966`): always restore `target` opaque base color (remove `COMPATIBILITY_EDITION` skip).
     - `applySolidFallbackBackground()` (`L975–984`): use `solidFallbackColor(context)`.
     - `applySamsungSemBlur`, `samsungBlurTint`, `samsungBlurPreset` (`L429,506,510,520,548,1097`): pass updated `Context` (NEVER stale `window.context`!).
     - `applyDefaultBlur`/`applyNativeBlur` (`L645,720–726`): verify window background wasn't overwritten before skipping on cached state.
   - `Colors.kt`:
     - `DefaultColors.setBackground()` (`L640–644, 672`): also replace `ColorDrawable` with `alpha == 0` (not only `null`!) so `BlendModeCompat.MODULATE` never stays stuck transparent!
     - `DefaultColors.haveColorsChanged()` (`L679–695`): never skip night-mode comparison when `ogFrostSystemAccent`/`iosSystemAccent` is non-null.
   - `KeyboardTheme.kt`: ONE canonical `resolveIsDark(context: Context): Boolean` (`themeOverride` → `SettingsActivity.forceNight` → `PREF_THEME_DAY_NIGHT` → `ResourceUtils.isNight`). Route `isDarkThemeActive`, `getColorsForCurrentTheme`, `FrostedGlassHelper.isFrostedTheme`/`isNight`, `DynamicColors` (`Colors.kt:101`), and `SuggestionStripView.kt:739` ALL through it!
   - `LatinIME.java` (`L1953–1984`, `onConfigurationChanged`): call `super.onConfigurationChanged(conf)` **FIRST**, update `mDisplayContext` with fresh `conf`, call `setNavigationBarColor()` immediately on night-mask change, and never ignore real system changes unless Glass Studio preview explicitly pins mode (re-sync on preview exit!).
   - `KeyboardSwitcher.java`:
     - `updateKeyboardTheme` (`L251–256`): when replacing `InputView` while visible (`mKeyboardView != null`), call `loadKeyboard`/`reloadMainKeyboard()` immediately so `mKeyboard != null` and footer stays visible!
     - `updateLiveFrostedGlassColors` (`L2460–2508`): keep `Settings.getValues().mColors` synced and invoke `refreshThemeColors(colors)` on `SuggestionStripView` (+ mutable `SuggestionStripLayoutHelper` text colors `L93–96`, dividers, `enabledToolKeyBackground`, `debugInfoViews`), `BoardFooterView`, `EmojiPalettesView` (mutable `mColors` instead of constructor-only `L122,197`), `ClipboardHistoryView`, and `InputView.refreshBoardFrameBackground()`.
2. **Android 15 `onTrimMemory`, `mallopt(M_PURGE_ALL)` & `FutoModelStore`:**
   - `LatinIME.java:5547–5563` (`onTrimMemory`): respond to `TRIM_MEMORY_UI_HIDDEN` / `TRIM_MEMORY_BACKGROUND` (API 35 production trim levels!) — trim `KeyboardLayoutSet`, `mKeyboardSwitcher.trimMemory()`, `AdaptiveVoiceRetention`, `ClipboardImageVault` LRU, and `FutoSwipeRuntime.reset()` on background pressure!
   - Add tiny JNI `mallopt(M_PURGE_ALL, 0)` helper (`<malloc.h>`, `M_PURGE_ALL = -104`, native API 34+!) invoked after releasing heavy ASR/model heaps.
   - `FutoModelStore.kt:48–171`: persist `(manifestSha, appVersionCode, verifiedTimestamp)` marker so cold restarts skip redundant 10.4 MB SHA-256 re-hash and skip respawning `:brr_stage_smoke` when APK & manifest are unchanged! Prune obsolete `gen-*` directories after verified activation!
   - `BoardModelRecovery.kt:57`: skip full 727.9 MB Fluid Pro SHA-256 re-hash on every cold start when `.verified-fluid-speech-pro-int8-v1` + exact sizes + APK version match (keep full SHA-256 check on install/import/recovery/self-test!).
3. **Render hot paths (preserving Original Lift `0x52`/`0x62`!):**
   - `RoundedKeyboardFrameView.kt`: cache child `findViewById` refs in `onFinishInflate()`, cache theme/color lookups across unchanged config, drop redundant `canvas.clipPath(clipPath)` (API 33+ `clipToOutline = true` already clips!).
   - `BoardGlassLighting.kt:338`: invalidate only dirty `edges.keys` bounds instead of `invalidateAllKeys()`.
   - `InlineAutofillUtils.java:123`: cancel the 2 s `postDelayed` timeout on completion; keep bounded `OnPreDrawListener` **only** while an active translation animation runs (never permanent!).
   - `ClipboardRainbowGlowDrawable.kt`: honor `KeyboardMotionSpec.decorativeMotion()` (reduced-motion & power-save!).
   - `StaticSparkleDustOverlay.kt`: avoid churning ~3.9 MB bitmap allocation across brief hide/show.

**Tests:** `ThemeNightModeConsistencyTest` + live dark→light→dark `androidTest` verifying luminance, strip text contrast, and visible footer (`mKeyboard != null`).

**Done when:** CI green, both signed APKs published.

---

### Batch 05 — Unified Strip Actions, Silent Learning Fixes, 1,024-Char Snapshot, Adaptive Touch & Swipe

**Goal:** Touch `SuggestionStripView.kt`, `SuggestionStripLayoutHelper.java`, `AccessoryPriorityPolicy.kt`, `ClipboardAccessoryView.kt`, `InputLogic.java`, `RichInputConnection.java`, `BrContext*`, `AdaptiveTouch*`, and `Swipe*` **once together** — fixing all 19 contextual-action conflicts, `wordBindingEpoch`, silent learning drops, cross-sentence RAM snapshots, and Adaptive Touch decoder wiring!

**Exact steps:**
1. **`AccessoryPriorityPolicy.kt` — ONE canonical rank table:**
   - `INLINE_PROVIDER > OTP > AUDIO_PROCESSING > VERIFIED_EDIT > PERSONAL_PROTON > SMART_SNIPPET > CLIPBOARD_PASTE > AUDIO_SAVED > VOICE_RETRY > SELECT_ALL_OR_COPY_ALL > EDIT_SELECTION > REPASTE > BR_CONTEXT > DRAFT_FIX > NONE`.
   - Route ALL `blocks*`, `hasHigherPriority*`, `show*`, and `hasActive*` gates through this single table.
2. **Fix all 19 verified strip/accessory/emoji-overlap/TalkBack bugs:**
   - `ClipboardAccessoryView.kt`: add `hasLiveAction` (keeps `hasLiveChrome` strictly for visible trailing chrome+divider; Smart Snippet uses `isSmartSnippet || hasLiveAction`). Attach `iconId` compound drawable when `showLabel && secondaryAction == null`, bypass `compactFits` when `!compact`, pass `lifecycleOwned = true` for `personal:`/`proton:` (`LatinIME.java:4279,4288`).
   - Never compact a `SmartSnippet` (or any accessory without visible `chrome`)! Include `audioRecoveryKey != null` in `recoveryPriority` (`SuggestionStripView.kt:660`, excluding OTP).
   - Preserve active `"copy-all:" + editorGeneration()` in `updateBrContextActionAccessory()` when `start == 0 && end > start` (`LatinIME.java:2743–2760, 4397–4423, 4497–4498`).
   - Fix 170 s ghost `hasActiveSmartPaste()` (`ClipboardHistoryManager.kt:152–154`): check `if (it.compact) it.hasLiveChrome else true`, and return `true` for `Kind.OTP`, `Kind.RICH`, and active Smart Snippets.
   - Include `verifiedEditAccessory` in `recoveryOwnsOptional` (`SuggestionStripView.kt:1538–1540`); fix `audioRecovery(processing=true)` contradiction (`L437,446–447,454,467`); invoke `updateSelectionToolsAccessory` when `probeContextualSelectAll()` finishes with `after == 0` (`LatinIME.java:4384`); check `refreshVerifiedEditAccessory()` before `showPersonalOrProtonAccessory()` (`L4463–4464`); refresh compact visibility in `clearClipboardAccessory()` (`L375–385`); eliminate 1-frame Undo→Redo margin bounce (`L496–497`).
   - Fix Draft Fix (`accessPointTriggerBtn`): guard `L1773` to `AccessAction.MENU` only (never fall through from `HIDDEN`!), preserve `30_000L` deadline when already `FIX` for same epoch, disable `showMoreSuggestions()` long-click in `FIX` mode, support RTL, log `Owner.FIX` (`L2114`).
   - Fix narrow-phone width math & emoji region: raise `compactFits` (`ClipboardAccessoryPolicy.java:14` → `>= 296dp` accounting for 48dp compact + optional 42dp persistent toolbar key), add `4dp` gap before `chrome` divider, **re-ellipsize `wordViews` when `marginEnd` toggles `0 ↔ 48dp`**, filter `it.isEmoji() && target.paint.hasGlyph(it.mWord)` **BEFORE** `.take(limit)`, add `.distinctBy { it.mWord }` on continuation picks, stop querying detached `wordViews[emojiSlot()].paint` (`L1162`), log `marginEnd` (`L1272`). Enforce **dynamic 1–3 right-side emojis naturally** (never forcing 3!).
   - Fix TalkBack & policies: eliminate `"Paste Paste ..."` (`ClipboardAccessoryView.kt:95`), append pluralized `+N` extra screenshot count, add long-press More Suggestions + custom a11y action on `contextEmojiCells`, rename `"Show Fix text"` → `"Fix text"`, fix `hideChrome()` divider exit / `OnPreDrawListener` leak / compact `chrome.importantForAccessibility`.
   - **Mandatory `wordBindingEpoch` press-epoch guard** on `wordViews` (`SuggestionStripView.kt:264, 1791–1798`, matching `contextEmojiCells` `L1112–1117`): record `ACTION_DOWN` epoch, ignore click if epoch changed, defer non-urgent swaps while finger is down!
3. **Fix silent learning drops (`InputLogic.java`):**
   - Phantom-space bug (`L273–311, 1436–1446, 1698–1703, 1770, 2440–2446`): capture `expectsPhantomSpace` and settle `mPendingWordChoice` **after** phantom-space insertion against the real separator (`" "` or `""`).
   - Settle `mPendingWordChoice` on **punctuation (`. , ? ! ; :`), Enter, Space, and Emoji** too — not just `Character.isLetterOrDigit`! Discard without credit only on Delete/Backspace/Undo/editor-change/privacy-boundary.
   - Before overwriting `mPendingWordChoice` on a 2nd consecutive manual pick (`L4685`), verify & settle pick #1 if still matched.
   - Stage autocorrections with `origin = AUTOCORRECT`: low-weight `+1` credit only after forward continuation; Backspace-revert records contextual rejection (Batch 10 upgrades to bandit). Keep `adjustConfidences()` consistent with `hasSlowInputConnection()` (`L3230–3238`).
4. **Thread-safe 1,024+ char RAM snapshot (`RichInputConnection.java`):**
   - Cap `mCommittedTextBeforeComposingText` growth (trim head above `2048` chars keeping last `1024+`). Synchronize or publish immutable snapshot on mutation (eliminate worker-thread `StringBuilder` race!). Expose `getRecentTextSnapshot(maxChars = 1024): String` (0 warm Binder IPCs!).
5. **`EditorEditJournal`, `BrContext*`, `AdaptiveTouch*`, `Swipe*`:**
   - `EditorEditJournal.java:62–64`: expire only old entries (never `clear()` whole journal!).
   - `BrContextPolicy.kt:103, 129`: hoist `Regex`, match `email` against normalized `label` (catches `"Enter your email"` / `"Work email"`).
   - `BrContextActions.kt:17, 124–125`: fix duplicate `temperature(raw)`; add `rediffmail.com`/`zoho.com`, data (`MB/GB/TB`), area (`sqft/sqm/acre`), speed (`km/h`, `mph`), cooking (`cup/tbsp/gal`), `%`, `GST` (`+18%`/`-18%`), comma-grouped Indian numbers, 1-tap `₹` lakh/crore formatting. (Reject ambiguous `kal` / regional `bigha` auto-parse.)
   - `ContextualTextActions.kt`: hoist inline `Regex()` compilations.
   - `AdaptiveTouchStore.java:16`: lock-free `@Volatile` immutable snapshot on tap (`InputLogic.java:194`). `AdaptiveTouchGeometry.java:11–12`: thread-safe maps. `AdaptiveTouchEvidence.java:40`: keep `mismatchMask` on `halve()`. Wire learned per-key offsets into native `ProximityInfo` / `TouchPositionCorrection` (and check swipe centers; verify native replay passes!).
   - `SwipeGeometryRescue.kt:151–160`: reorder suffixes so `ed`/`er`/`ing` aren't truncated on `L=8..12`.
   - `FutoSwipeRuntime.kt:117–120`: skip redundant `setMode()` when layout unchanged, hoist `Regex("\\s+")`, keep apostrophe contractions in `CONTEXT_WORD`.

**Tests:** Full unit coverage for `AccessoryPriorityPolicy`, `hasLiveAction`, `copy-all:`, ghost `hasActiveSmartPaste`, Draft Fix guard, `wordBindingEpoch`, `PendingWordChoice` (phantom space / punctuation / consecutive pick / delete), `RichInputConnection` cap+concurrency, `EditorEditJournal`, `BrContextPolicy`/`Actions`, `SwipeGeometryRescue`.

**Done when:** CI green, both signed APKs published.

---

### Batch 06 — Complete Clipboard & Smart Snippets Pass

**Goal:** Touch ALL Clipboard & Smart Snippet files **once together**: exact owner ordering (**unpinned recents FIRST → manual pins BOTTOM → Smart Snippets button at VERY END**), latent swipe/empty bugs, async blind-HMAC search, 64 KB chunked image vault, entity/UPI/Indian formats, and off-UI Smart Snippets.

**Exact steps:**
1. **Schema `v6 → v7` (`Database.kt:53`, `ClipboardDao.kt`):**
   - Add `SNIPPET_RETAINED INTEGER NOT NULL DEFAULT 0`, `IS_IMAGE INTEGER NOT NULL DEFAULT 0`, and nullable `BLIND_HMAC BLOB` (lazily populated post-unlock via `BrrKeyEnvelope` `blind_hmac`; cleared on DEK wipe/rotation!). Add index `(SNIPPET_RETAINED, PINNED, TIMESTAMP DESC)`.
   - **Visible sort order:** exclude `snippetRetained && !isPinned` from normal list (protected from auto-expiry & Clear-unpinned via `WHERE PINNED = 0 AND SNIPPET_RETAINED = 0`!). Sort visible items: **`isPinned.compareTo(other.isPinned)` (`false` < `true` → unpinned recents FIRST, manual pins at BOTTOM!)**, newest first inside each group.
   - **Post-unlock atomic migration:** NEVER run while `!isUserUnlocked || isDeviceLocked(c)` or while `SmartSnippetStore` fails to decrypt! Verify live decrypted clip fingerprint matches `rule.fingerprint`, then in ONE SQLite transaction set `SNIPPET_RETAINED = 1` and `PINNED = 0`.
   - New snippets (`SnippetSaveTransaction.kt`, `ClipboardHistoryManager.kt`, `SmartSnippetController.kt`): set `SNIPPET_RETAINED = 1` directly (do NOT force `PINNED = 1`!). Deleting a snippet clears `SNIPPET_RETAINED = 0`.
2. **Fix latent deletion, empty-state, cache & search bugs:**
   - `ClipboardHistoryRecyclerView.kt:48–62`: swipe by stable **`clipId`** (NOT raw `absoluteAdapterPosition`!), disabling swipe on footer/pinned/snippets rows.
   - `ClipboardHistoryRecyclerView.kt:86`: check `adapter.contentItemCount == 0` so empty-state text still displays with the footer row present!
   - `ClipboardDao.kt:112–117, 367, 459, 555, 588–595`: never wipe whole `payloadCache` on 1 corrupt row; fix pre-sort index capture; fix listener callback inside `@Synchronized`; fix contiguous-range assumption `L555`; handle `deleteCachedImageFiles` per row.
   - Move `ClipboardAdapter.setSearchQuery()` off UI thread onto `BrrExecutors.vaultRead` with ~80 ms debounce + **`DiffUtil`** (multi-token AND, prefix/word-boundary ranking, entity-type & image-metadata filter — NO Phase-1 local OCR!).
3. **Add `VIEW_TYPE_SNIPPETS` bottom row (`ClipboardAdapter.kt`, `ClipboardHistoryView.kt`):**
   - Full-span row at the very end (below `VIEW_TYPE_CLEAR` and manual pins) in **BOTH Layout 1 and Layout 2**, `minHeight = 48dp`, frosted styling matching panel, snippet icon + `"Smart Snippets"` label + count badge when > 0, TalkBack label, hidden in `passwordPasteOnly` / `!mayConfigureSmartSnippets()`.
   - Preserve dynamic `paddingBottom`, `clipboard_bottom_glass`, and `clipboard_undo_bar` clearance (no floating bar!).
   - **Retire** hidden `"Clipboard"` header long-press & stale TalkBack hint (`ClipboardHistoryView.kt:526–542, 1242, 1282`). Keep `manageSmartSnippets()`, swipe-to-snooze (60 s), and 24-icon picker intact.
4. **Off-UI `SmartSnippetStore.kt` + backup:**
   - Keep `@Volatile` in-memory snapshot for instant reads; persist atomically on `BrrExecutors.vaultWrite` (never block UI thread, no permanent `failed` latch!). Support optional opt-in snippet metadata export in `ClipboardPortableBackup.kt`.
5. **64 KB Chunked `ClipboardImageVault.kt`:**
   - Replace full 12 MB in-RAM buffers (~48–60 MB spike!) with **64 KB chunked AES-256-GCM streaming**, acquiring `BrrKeyEnvelope` read-lock **per chunk**. Seal a `~40 KB` thumbnail on copy; serve via `4–8 MB` RAM `LruCache` cleared on `onTrimMemory`, `ACTION_SCREEN_OFF`, and `isDeviceLocked()`. Remove `Semaphore(2)` 60 s plaintext lease starvation; re-enable Coil memory cache for active session thumbnails!
6. **Entities, UPI, Indian formats & policies:**
   - `ClipboardEntityExtractor.kt`: reject ISO dates & IPv4 in phone regex (`L12, 106–109`); stop dropping query/fragment `Kind.LINK` URLs (`L102`); run `excludeFromAutomaticHistory()` / `hasSecret()` **once** per copy (kill 4× sweeps!).
   - Add **`NO_LEARNING` / secret guards** for UPI (`upi://`, `@okaxis`, `@ybl`, `@paytm`, etc.), PAN (`[A-Z]{5}\d{4}[A-Z]`), Aadhaar (12-digit Verhoeff), and IFSC (`[A-Z]{4}0[A-Z0-9]{6}`).
   - `SmartPastePolicy.kt`: Indian addresses (`Flat/Plot/H.No/Sector/Nagar/Colony/Blvd`, 6-digit PIN), `DD/MM/YYYY` dates.
   - `ParcelAccessoryPolicy.kt`: hoist 4 inline `Regex()`s, fix DHL (`L22`) & Delhivery (`L26`) dropped `$number`, add India Post/Ekart/DTDC.
   - `CalendarAccessoryPolicy.kt`: hoist `Regex()`, support relative weekdays (`next monday`, `day after tomorrow`) + optional durations.
   - `ContextualAccessoryPolicy.kt`: add `COPY_CLEAN_LINK` fallback when Chrome absent & link dirty; chain `TRIM_SPACES` inside `CASE` when double spaces exist; trim safely in matchers.
   - `SmartPasteLearning.kt`: migrate `SPL1` raw `.ordinal` → stable string keys (`SPL2`), queue pre-init events, widen calibrated bias cap thoughtfully.
7. **Extend `UpgradeDeviceTest`:** seed v6 pinned snippet + manual pin + recent copy → upgrade to v7 → verify recents FIRST, manual pin BOTTOM, Smart Snippets button at END, swipe deletes by `clipId`, `SNIPPET_RETAINED=1` protected from Clear-unpinned.

**Done when:** CI green, both signed APKs published.

---

### Batch 07 — Reproducible Offline Dictionaries & Unified Semantic Emoji Engine

**Goal:** Fix all 8 live emoji bugs, upgrade to **Unicode Emoji 18.0 + CLDR 49 (`en`, `en_IN`, `hi_Latn`) + `Paint.hasGlyph()`**, unify ALL 6 emoji layers into ONE shared semantic engine (typing + search!), fix all dictionary pipeline drift, and replace the zero-bigram `en-GB` hole with a unified EN+Hinglish lexicon.

**Exact steps:**
1. **Fix all 8 emoji bugs:**
   - Inverted `suggestEmoji` bool (`BrSuggestionBrain.java:80–91`, `BrrSmartEmojiEngine.java:254`, `Suggest.kt:305`).
   - `BrainLearningVault` `16 KiB` vs `24k`-char silent drop (now uses `BrrKeyEnvelope` `256 KiB` cap + logs content-free error count!).
   - Token-only redaction instead of wiping entire 160-char window on any digit/`:`/`@`/`/`/`\`/`=` (`EmojiContextScorer.java:125–129`).
   - `emoji_en-IN.dict` → `emoji.dict` filename lookup & inverted `useEmojiDict=false` filter (`DictionaryInfoUtils.kt:113,143`, `DictionaryFactory.kt:56`).
   - Pre-insertion `emojiContextBefore` capture everywhere (`LatinIME.java:5052,5067` vs `EmojiPalettesView.java:1893`).
   - `AdaptiveEmojiEngine` stop wiping `PREF_FAST_ROW_CACHE` on every tap (`L2008–2012`) & remove UI-thread call (`SuggestionStripView.kt:1361`).
   - Widen `BrrEmojiPatternModel` `a[0-9a-f]{20}f0` regex (`L45,237`) & replace positional 1-based `EmojiStripPolicy` IDs with stable string IDs (reading old `v1`/`v2` cleanly).
   - Align B4 doc note to live right-side `slot 2` LTR anchor.
2. **Unicode Emoji 18.0 + CLDR 49 + `Paint.hasGlyph()` hard gate:**
   - Upgrade `tools/generate_emoji_context_index.py` with pinned URLs & SHA-256s for Emoji 18.0 `emoji-test.txt` (`3,963` seqs) + CLDR 49 `en.xml`, `annotationsDerived/en.xml`, `en_IN.xml`, `hi_Latn.xml` (`Unicode-3.0`). Fix substring collisions (`chai→chair`, `holi→holiday`, `rizz→grizzly`) via word-boundary matching.
   - Cache runtime `Paint.hasGlyph(seq)` per font config (clear on config change) — hard-filter BOTH typing strip and Emoji Search so zero `□` tofu ever renders on Android 15!
   - Add CI reproducibility check for the generated CLDR 49 TSV.
3. **One Shared Semantic Emoji Engine (Path A, `<0.5 ms`, runs on `BrrExecutors.emojiSearch`!):**
   - Merge `EmojiContextScorer`, `EmojiStripPolicy`, `brrPersonal_rules.tsv`, `EmojiDescribeAliases`, CLDR 49, and **`OEWN 2025`** (`CC BY 4.0`) into ONE generated `emoji_concepts.tsv` + `emoji_triggers.tsv` (resolve `rofl`, `laughing so hard`, `sending hugs`, `bahut badhiya`, `bhai`, `mast` onto consistent concept IDs & scale!).
   - One immutable inverted **BM25F + char-trigram + Concept Graph** serving BOTH typing suggestions and Emoji Search (`"sour fruit"` → 🍋 in both!).
   - Optional pruned `2–6 MB` INT8 static multilingual embeddings (`univo`/`potion-128M`/`blink-multilingual-64M`) **ONLY** if automated off-phone ablation strictly beats BM25F + Concept Graph alone on EN + `en-IN` + Romanized Hinglish + paraphrase!
   - Migrate all 3 recents/pattern stores + `emoji_describe_custom.tsv` post-unlock into `BrrKeyEnvelope` `emoji_patterns` (`256 KiB`; fallback to 10 default emojis during Direct Boot `!isUserUnlocked`).
   - **Two-tier anti-recency cap:** `|Δ_global| ≤ 0.05·τ_sem` (tie-breaker only — `😂` never hijacks `"sour fruit"`!), `|Δ_concept| ≤ 0.25·τ_sem` (`😂→💀` flips inside `LAUGH_HARD` in 3–5 taps!), total `≤ 0.30·τ_sem`, plus explicit reject/undo + dual-exponential decay.
   - **Adaptive per-app/per-field policy (fixed right anchor `slot 2` LTR):** bounded encrypted `(app_bucket, field_class)` affinity learns *when*, *how many (1, 2, or 3 naturally — never forced 3!)*, *tone*, and *frequency* (incl. apps where user opens Emoji panel often). Excluded from protected/OTP/password/URL/email/code/address.
   - Add `emoji-semantic-eval.tsv` alongside `emoji-abstain.tsv` as CI gate!
4. **Fix dictionary pipeline drift & `main_en-GB.dict` 0-bigram hole:**
   - Fix `COMI-LINGUA` `MT_train.csv` vs `COMI_MT_train.csv` naming, parse `Annotator_1_RH_translation` (fixing Devanagari drop at `prepare_context.py:93`!) + include `TN_train.csv`, unify `% 10` vs `% 100` split keys, **pin `Tatoeba`** snapshot SHA-256, fix `check_quantized_parity.py` to test real lexical contexts (not `torch.randint`).
   - Fix `DictionaryFacilitatorImpl.kt:1156–1205` `blacklistLock` (replacing ephemeral `CoroutineScope` `synchronized(this)`!).
   - Build unified ratio-free `EN (US/GB/IN) + hi-Latn` lexicon (fixing `main_en-GB.dict` **0 bigrams** & `Defaults.kt:165–167` dead `hi-Latn;`/`en-GB` default safely with migration!).
   - Document `docs/dictionaries/REFRESH_RUNBOOK.md` (clean core licenses, segregated `CC BY-SA 4.0` pack rule, ban Emojipedia [Zedge Mar 2026 ToS], Urban Dictionary, EmojiNet, TweetEval, ESR 2015, **`L3Cube-HingCorpus`**, direct social scraping; flag `IndicCorpV2` unlicensed; include 5-check anti-noise trend durability gate).

**Done when:** CI green, both signed APKs published.

---

### Batch 08 — Pluggable ASR Registry, Fluid Speech Pro Fixes & Voice Learning (Cohere Nano Skipped!)

**Goal:** Keep **Fluid Speech Pro** as the default verified model (**do NOT swap to Cohere Nano!**), eliminate the `BACKGROUND` CPU core-pinning slowdown causing 5–10 s waits, refactor the ~12 hardcoded files into a clean pluggable ASR slot for future models, and add model-agnostic **voice-learns-you** correction + Indian-English ITN!

**Exact steps:**
1. **Fix `THREAD_PRIORITY_BACKGROUND` core pinning (BIGGEST immediate win!):**
   - `OfflineVoiceEngine.kt:29–33`: call `Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)` on `BrrExecutors.voiceStt` **STRICTLY BEFORE** constructing `OfflineRecognizer(config)` so ONNX Runtime's internal worker pool inherits `DEFAULT` (fast Cortex-A78 cores!) instead of `SP_BACKGROUND` (slow Cortex-A55 cores!). Never drop back to `BACKGROUND` before a reload.
   - Raise the other 4 active voice threads (`PrivateVoiceStreamingPipeline.kt:38,118`, `BrrBrainStreamService.kt:50`, `BrrCleanVoiceService.kt:36`) from `BACKGROUND` to `DEFAULT` during active dictation.
2. **Clean pluggable ASR registry (ready for future proven models!):**
   - `VoiceModelManifest.kt`: add `EngineKind` (`NEMO_TDT`, future `COHERE_TRANSCRIBE`), arbitrary asset filenames (including optional `.onnx.data` external weights), `language`, `transcriptMode`, `maxWindowSeconds`.
   - `VoiceModelChoice.kt`: registry list + `failedThisProcess: Set<String>` (instead of single Fluid boolean).
   - `VoiceModelInstaller.kt`: generation-scoped `.delivery-verified-<id>` receipt; fix `retireLegacyAfterReplacement()` (`L121`) to include prior receipt files in allowlist so retirement never stalls!
   - `VoiceStageProbe.kt`, `VoiceModelSmoke.kt`, `BoardModelSelfTest.kt`, `FullApkModelImport.kt`, `BoardModelRecovery.kt`: dispatch by `pack` from registry (`FluidProVoiceModelManifest.pack` remains the sole active production default!).
3. **Fluid Speech Pro tuning & diagnostics:**
   - Explicitly set `provider = "cpu"` and configurable `decodingMethod` (`"greedy_search"` default vs `"modified_beam_search"` testable — `sherpa-onnx 2.0.2` includes PR `#4084` fix).
   - Record content-free cold-load ms, decode ms, audio ms, RTF, peak RSS/PSS, and thread count in the 24 h performance report. Support safe `numThreads` tuning (`2` vs `4`, respecting thermal throttling).
   - Expose clear `VoiceNoiseMode` (`OFF` / `GTCRN` / `ANDROID`) diagnostics and inspect `VoiceNoiseProfile.shouldDenoise()` gating (currently dead on active path!). Keep `GTCRN` ON-vs-OFF documented for the final single target-device check (do NOT port `GruI8` until proven `GTCRN` helps Indian-English WER!).
   - Optimize `WhisperFeatures.kt` float-vs-double hot loops; support optional longer `15–30 s` pause-bounded windows (since accuracy > live words!). Keep Devanagari hard-drop active (English-only ASR).
   - Note in `docs/voice/ASR_STATUS_2027.md`: record why `Cohere Transcribe 2.0 Nano` was **skipped for now** (`Sporer` ARM64 `MatMulNBits` bug, `sherpa-onnx v2.0.2–2.0.4` vs `master` split) and criteria to revisit once `sherpa-onnx v2.0.5+` ships (plus check `rhasspy/fluid-speech-pro-onnx-int8` `accuracy_level=4` offline note!).
4. **Model-agnostic "voice learns you over time" + Indian-English ITN:**
   - Create encrypted `VoiceCorrectionLearner` (using `BrrKeyEnvelope` `user_history`/`emoji_patterns` budget, zero raw audio/logs!):
     - When a user manually edits a word immediately after a settled dictation (within the verified edit window, excluding private/OTP/incognito!), record `(heard_token → corrected_token)` count; once `count ≥ 2` (or present in personal vocab), automatically offer/apply post-ASR correction paired with **`A+Undo`** receipt!
     - Phonetic/edit-distance matcher against encrypted personal vocabulary (names, slang, Indian terms) gated conservatively by BR Brain context (`A+Undo` always available!).
   - Expand `VoiceTranscriptFormatter.kt` beyond 13 words: deterministic Indian-English ITN (`₹`, `lakh`/`crore`, dates/times, units, acronyms like `UPSC`, `NCERT`, `ISRO`, `UPI`, `GST`, `IFSC`), never touching URLs/emails and never auto-sending!

**Done when:** CI green, both signed APKs published.

---

### Batch 09 — R8 + `shrinkResources`, Baseline Profiles & Final Native/Runtime Polish

**Goal:** Run R8 minification & resource shrinking **once** after all code/model refactors settle (eliminating repeated keep-rule churn!), remove dead bundled assets, narrow `<queries>`, and test safe native/runtime bumps.

**Exact steps:**
1. **`app/proguard-rules.pro`:**
   - **Add `-keep class com.k2fsa.sherpa.onnx.** { *; }`** and confirm keep rules for `org.futo.ml.inference.**`, JNI `@Keep`/native methods, `kotlinx.serialization`, Compose, and reflection callers!
2. **`app/build.gradle.kts`:**
   - Enable `isMinifyEnabled = true` and `isShrinkResources = true` on `obtainium` (remove the `sizeExperiment` gate overriding `release`!).
   - Add `androidx.profileinstaller` for Baseline Profiles (ART AOT benefit on sideloaded APKs).
3. **Remove remaining dead bundled assets & broaden privacy:**
   - Remove obsolete `assets/contextlm/experimental/` (`1.25 MB`, update `tools/verify_contextlm_experiment_packaging.py` & remove unused `BrContextLmExperiment` toggle/assets cleanly).
   - Remove dead `gtcrn_simple.onnx` (`535 KB`, `fetch-board-gtcrn.sh`, `PrivateGtcrnDenoiser.kt`, `GtcrnProbeService` — keep active `brrclean_gtcrn.weights`!) and update `obtainium-release.yml` verifier.
   - Narrow `<queries>` `<action android:name="*" />` (`AndroidManifest.xml:203`) to `android.view.InputMethod` and required intents.
4. **Optional tested native/ORT bumps (revert cleanly if CI fails!):**
   - Test removing `-fno-vectorize -fno-slp-vectorize` on `arm64-v8a` (`Android.mk:48`) on NDK r28 (or NDK r29) with full native replay + emulator tests!
   - Evaluate `onnxruntime-libs` `v1.28.2 → v1.32.0` (`fetch-board-voice-endpoints.sh:17`, check `turn_jni.cpp` `ORT_API_VERSION`!).
5. **Verify minified APK rigorously in CI:** add/run smoke test ensuring `obtainium` APK passes `aapt`, `audit_public_apk.py`, `verify_distribution_abi.py --strict-pt-load`, `verify_futo_swipe_packaging.py`, `verify-voice-model-packaging.sh`, and zero missing-class warnings in R8!

**Done when:** CI green, both signed APKs published; record exact APK size reduction in `PROJECT_CONTEXT.md`.

---

### Batch 10 — Ground-Up BR Brain Tier-1 LM, Two-Stage `PrefixLattice`, `kNN-LM` & Draft Fix Upgrade

**Goal:** Deliver genuine cross-sentence unified EN+Hinglish prediction, zero-flicker two-stage decoding, months-long zero-backprop personal memory, upgraded preview-first Draft Fix, and encrypted migration of legacy `UserHistoryDictionary` & blacklists.

**Exact steps:**
1. **Reproducible off-phone eval harness (`tools/brain_eval/`):**
   - **≥28 EN/Hinglish homograph collision suite** (`main`, `are`, `to`, `is`, `hi`, `mat`, `kal`, `bad`, etc. in disambiguating sentences).
   - **180-day / 9-persona synthetic personalization simulator** (evolving vocab, recurring phrases, spelling habits, EN/Hinglish shifting, repeated rejections, anti-bubble diversity check, ColorOS kill/restart survival!).
   - Compare every candidate strictly against Batch 05/07 baseline (paired Recall@3, top-1, collision accuracy, personalization slope).
2. **Tier-1 Unified EN+Hinglish Neural Model + Two-Stage `PrefixLattice` (`BrrExecutors.brainT1`):**
   - Start with fast-track `4–12M` LSTM/CIFG (~5–15 MB INT8) or custom `15–42M` deep-thin INT8 Causal Transformer (small `13–15M`, `d=256–320, 6–8L, V=16k–24k`; large `25–42M`, `d=384–512, 8–12L, V=24k–32k`; RoPE/SwiGLU/GQA, bilingual EN+Hinglish Unigram+byte-fallback, **INT8 `~15–42 MB` disk / `~35–85 MB` RAM `[Est]`** — NO INT4 `<50M`!).
   - Train off-device strictly on clean Batch 07 corpora (**never** L3Cube-HingCorpus or private phone text!). Feed **full cross-sentence snapshot** (64–128 tokens from Batch 05's `1,024+`-char RAM buffer — NO `<bos>` truncation!).
   - **Two-stage execution (zero flicker, zero mis-taps!):**
     - **Word boundary / inter-word pause / animation window:** run **1-word default pass** (`~12–28 ms` `[Est]`) or optional **batched top-8 2-step beam** (`~20–55 ms` `[Est]`). **Avoid** unbatched 9-pass 40M INT8 (`~50–120+ ms` `[Est]`). Cache immutable `PrefixLattice` (top-K continuations + log-probs + `lm_epoch_hash` + `editorGeneration` + `selectionStart`).
     - **Per letter keystroke (`<1–3 ms`!):** Tier-0 core filters/re-ranks cached `PrefixLattice` + Tier-0 trie + encrypted personal stores → **one frozen, settled strip update protected by Batch 05's `wordBindingEpoch`!** If user out-types precompute or on cold start, fall back cleanly to Tier-0 without waiting or flickering.
   - **`BrainResourceArbitrator`:** evict optional Tier-2 engines before ASR (`>300 MB`); pause T1 on severe memory/thermal pressure and call `mallopt(M_PURGE_ALL, 0)` after release.
   - **STOP & ASK OWNER** if Tier-1 model assets would add `>~45 MB` to the APK.
3. **Encrypted Zero-Backprop `kNN-LM` (`BrrKeyEnvelope` `knn_lm` subkey):**
   - `8,192` slots × `82 B` ≈ **`656 KiB` plaintext** (no raw chat logs!).
   - **Upgrade-drift contract:** tag every record with `lm_epoch_hash` (never query old `v1` vectors against retrained `v2` `h_t`!); dual-key recurring patterns (`count ≥ 2`) in the model-agnostic encrypted ≤6-gram phrase/spelling trie so Obtainium model updates preserve learned habits!
   - **Privacy cap:** cap `RetoMaton next_slot_ptr` chains at `≤3–4` tokens requiring `count ≥ 2` across distinct sessions; non-chronological hash-bucket placement; exclude PAN/Aadhaar/IFSC/UPI/password/OTP/incognito/no-learning!
   - Soft Bayesian posterior over `EN / HI-Latn / Mix` (**zero hardcoded global ratio!**) + contextual rejection bandit (fed by Batch 05 Backspace-undo-autocorrect!) + PMI/IDF-damped anti-bubble caps.
4. **Optional Path B Emotion/Sarcasm/Abstention Head (`<250 KB` on `h_t`, version-pinned!):**
   - Only enable if off-phone **frozen-probe F1 / abstention AUROC** (or joint multi-task training on `GoEmotions` + `iSarcasmEval`) beats Batch 07 Path A clearly! Bundle inside the exact same LM version (`lm_epoch_hash` mismatch → Path A fallback!).
5. **Upgrade Draft Fix (`DraftFixPolicy.kt`):**
   - Expand beyond 39-word English allowlist using BR Brain's shared offline rules + language engine (punctuation, capitalization, apostrophes, subject-verb, double-space, basic Indian-English cleanup), **keeping explicit user-tap + preview + verified Undo + plain-text safety caps!**
6. **Encrypt legacy `UserHistoryDictionary` & blacklists:**
   - Post-unlock atomic migration into `BrrKeyEnvelope` `user_history` store (fast RAM trie on hot path!), removing plaintext `.dict`/`.txt` only after byte-verified readback!

**Done when:** Off-phone eval gates beat Batch 05/07 baseline, CI green, both signed APKs published.

---

## 4. Single Consolidated Final Physical Check (~10 min, After Batches Land)

Do **not** ask the owner for repeated device testing between batches. Once batches complete:
1. Switch **Android Settings → Apps → brrBoard → Battery → Unrestricted**.
2. Install latest signed Obtainium update in-place (preserving clipboard, snippets, learned data, Fluid Speech Pro).
3. Verify once: live light↔dark switch while keyboard open; clipboard recents first / manual pins bottom / Smart Snippets button at end; WhatsApp secret code works after 1+ hour unlocked (1st try, forgiving shape!); standalone Proton Pass & Select All→Copy; dynamic 1–3 right-side emojis (no blank `□` tofu); typing feel & rapid swipe; one Indian-English voice dictation (wait time vs old 5–10 s + Indian ITN!); Original Lift glass & 3+ clipboard thumbnails; R8 APK size & crash-free use.
4. Export **one** content-free Troubleshooting diagnostic report (`KeyInfo`, `sysconf(_SC_PAGESIZE)`, `ApplicationExitInfo`, Fluid Pro load/decode/RTF/PSS under `THREAD_PRIORITY_DEFAULT`, `KEY_DISPATCH` `>16 ms` tail vs old `8.7%`, zero permanent latches).
