# brrBoard Ground-Up Rebuild Plan (Execution Manual for Implementer Agents)

> **Purpose:** Complete, step-by-step, brick-by-brick implementation manual derived from the live `Batmancpu/brrrBoard` audit (`v1.0.646` / `b91ab2e`, CI streamlined at `ce7d2e5`) and a 7-agent verified research investigation. Every batch is designed to be executed sequentially on `main` by a fast coding agent (**no guesswork, no skipping verification, no silent shortcuts**).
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
   - **Default pushes stay `bundle_fluid_pro=false`** (unbundled ~80–105 MB APK). Never hardcode `true`.
   - **Visual invariants:** Original Lift is the ONLY frame highlight (`0x52` dark / `0x62` graphite light reflection). **3-slot suggestion strip only** (5-word chip bar permanently retired). Keep ordinary long-press alternate-character popups working (`PointerTracker.showPopupKeysKeyboard`). Keep `hasLiveChrome` / smart-snippet swipe-to-snooze (60 s cooldown, keyboard stays open).
   - **Privacy & public-repo safety:** Never commit personal paths, emails, phone numbers, real text, device serials/models, accessory IDs, or credentials. Keep `allowBackup="false"`, `fullBackupContent="false"`, CE/no-backup authenticated encryption, fail-closed on errors, zero plaintext fallbacks when ciphertext exists.
   - **Keep `VaultGestureStore.kt` completely isolated** from `BrrKeyEnvelope` and general encryption refactors (active standalone vault code from `1193ffb`).
   - **Keep all legal attributions & SPDX headers** (`helium314.keyboard.*` package names, `app/src/main/assets/licenses/`, `docs/licenses/footer-icons/`, `voice-model-attribution.txt`, `brr_futo_swipe_attribution`, `AppUpgrade.kt` one-time brand migrations, `res/xml/method.xml` internal subtype catalogue).
3. **Every commit that touches shipped files (`app/`, `tools/`, `gradle/`, `*.gradle.kts`, `.github/workflows/`) MUST:**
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
   - Avoid writing literal regex trigger words like `assets.` inside KDoc comments of `.kt`/`.java` files (or `verify_offline_consumers.py` will flag them). When a change genuinely modifies an offline consumer or model reader, inspect the diff carefully and refresh fingerprints only after verifying compatibility:
     ```bash
     python3 tools/verify_offline_consumers.py --refresh
     python3 tools/offline_model_graph.py --refresh
     ```
   - **Kotlin → Java interop:** Any Kotlin method with default arguments called from Java **MUST** have `@JvmOverloads`.
4. **If CI fails:**
   - Read the failed job log: `gh run view <RUN_ID> --log-failed`.
   - Fix the **real root cause** — never weaken tests, skip gates, delete assertions, or add `continue-on-error`.
   - Re-run local checks, commit the fix, push, and watch the new run to completion:
     ```bash
     run_id=$(gh run list --commit "$(git rev-parse HEAD)" --limit 1 --json databaseId --jq '.[0].databaseId')
     gh run watch "$run_id" --interval 30 --exit-status
     ```
5. **STOP & ASK THE OWNER (do not guess!) if:**
   - A change would overwrite/purge existing user data (dictionaries, clipboard, snippets, voice models, learned choices) without a verified lossless migration.
   - You want to replace the default **Fluid Speech Pro** weights (~728 MB) with a challenger model (requires verified unbiased Indian-English WER advantage within ~700–800 MB and crash-free stability).
   - You need any download `>100 MB`, paid API, personal audio recording, or physical-device interaction.
   - A CI check fails twice on the same external upstream URL/service outage (e.g., HTTP 429 or changed rolling URL).
6. **Communication rule:** After each completed signed batch, post a concise plain-English update (5–8 lines max: what changed for the user, any real risk/gap, exact verified release tag & APK assets). Do not invent test results; never claim a local Gradle build ran if no SDK/Gradle exists in your environment.

---

## 1. Locked Product Decisions (Owner Approved — Do Not Re-Ask)

| Decision | Locked Rule |
|---|---|
| **Minimum Android version** | **`minSdk = 35` (Android 15+)** in `app/build.gradle.kts`. Remove obsolete pre-API-35 branches and `coreLibraryDesugaring` boilerplate cleanly. |
| **Clipboard order & Smart Snippets UX** | **1st (top):** unpinned recent clipboard items. **2nd (bottom):** ordinary manually pinned items. **3rd (very end):** dedicated, recognizable `VIEW_TYPE_SNIPPETS` button/row to open Smart Snippets. Retire the hidden `"Clipboard"` header long-press shortcut and stale TalkBack hint. Smart Snippet source clips are protected via `SNIPPET_RETAINED = 1` (never permanently stuck at the top). Do **not** redesign the rest of the clipboard. |
| **3-slot strip & emoji placement** | **Right slot (`slot 2` LTR)** fixed anchor (never jump left↔right dynamically per app — protects muscle memory). Show **1, 2, or 3 emojis** naturally based on relevance (never force 3!). Never steal autocorrection, typed literal word, or active high-priority actions. |
| **Voice recognition policy** | Keep **Fluid Speech Pro** safe until a challenger demonstrably beats it on unbiased comparable Indian-English benchmarks within ~700–800 MB and stays crash-free. **Accuracy > speed.** Do **not** download 3.3 GB datasets to any phone. |
| **Live theme switching** | Switching light ↔ dark while keyboard is visible must **never** leave a black background behind light keys or hide suggestion strip text, dividers, footer, emoji, or clipboard content. |
| **Ground-up BR Brain ambition** | Unified English + Romanized Hindi/Hinglish with **no hardcoded global ratio**; cross-sentence context from already-cached RAM; two-stage precompute-and-filter (`PrefixLattice` at word boundaries + `<1–3 ms` per-keystroke core + touch-lock = zero flicker, zero mis-taps); genuine cumulative months-long encrypted personal learning (no raw message logs); **one** shared semantic emoji engine for typing + search (CLDR 49 + Emoji 18.0 + `Paint.hasGlyph()`), reproducible off-device dictionary refreshes shipped via Obtainium. |
| **Contextual top-right buttons** | One canonical priority table in `AccessoryPriorityPolicy`; zero conflicts between Select All, Copy, Paste, OTP, Undo/Redo, Repaste, Audio Recovery, Smart Snippet, Proton Pass, Personal Field, Draft Fix, and the right-side 1–3 emojis. |
| **Legacy cleanup** | Remove daily-visible dead/conflicting upstream HeliBoard & Frost Keys leftovers while keeping every legal license, attribution, package name, and upgrade migration. |
| **CI baseline (already shipped at `ce7d2e5`)** | Streamlined single `verify` job (`compatibilityEdition="false"`), 5-pair emulator perf suite removed, bloated `GestureDeviceTest` loops trimmed (`60→12`, `100→16`), non-blocking `verify_distribution_abi.py --report-pt-load` enabled (to be flipped to `--strict-pt-load` in Batch 08 after `libwebp*` fix). |

---

## 2. Batch Execution Overview (14 Sequential Releases)

| Batch | Focus | Key User-Visible Win | Risk |
|---|---|---|---|
| **01** | `minSdk = 35`, FUTO license fix, `PROJECT_CONTEXT` sync | Clean Android 15+ baseline & legal compliance | Low |
| **02** | Light ↔ Dark live theme-switch bug fix | Fixes black background / invisible strip on theme toggle | Low |
| **03** | Contextual top-right action conflicts, emoji overlap & `wordBindingEpoch` touch-lock | Proton Pass/Personal chips work, Select All→Copy works, no dead holes, no mis-taps | Medium |
| **04** | Silent learning bug fixes, cross-sentence RAM snapshot & small core bugfixes | Manual picks, punctuation & swipe corrections actually stick; foundation for BR Brain | Low–Med |
| **05** | All 8 emoji bugs + Unicode Emoji 18.0 + CLDR 49 (`en`, `en_IN`, `hi_Latn`) + `hasGlyph()` | Indian-English/Hinglish emojis work, no silent vault drops, no blank tofu boxes | Low–Med |
| **06** | Smart Snippets bottom-of-clipboard UX & pinned-at-bottom ordering (`v6→v7` DB) | Recent copies appear first immediately; pins & Smart Snippets neatly at bottom | Medium |
| **07** | HeliBoard / Frost Keys legacy cleanup & dead Cloud/Gemini/Klipy removal | Smaller cleaner app, faster cold start, accurate settings & guides, no dead UI | Medium |
| **08** | Unified `BrrKeyEnvelope` crypto, `~8` thread pools, real 16 KB `libwebp*` fix (`--strict-pt-load`) | Eliminates Keystore IPC lag, 5 permanent error latches & 16 KB alignment defects | High (careful!) |
| **09** | Clipboard intelligence, chunked image vault, entities, UPI & Indian formats | Instant async search, no 48 MB image spikes, UPI/address/GST/tracking smartness | Medium |
| **10** | R8 + `shrinkResources`, API 35 `onTrimMemory`, FUTO cold-start fix, render hot paths, Adaptive Touch into decoder | Much smaller APK, snappier typing (`>16 ms` tail cut), faster cold restart | High (R8!) |
| **11** | Voice thread-priority fix, `accuracy_level=4` check, `GTCRN` audit, post-ASR personal-vocab corrector & Indian ITN | Faster, more accurate Indian-English dictation without risking Fluid Pro stability | Medium |
| **12** | Reproducible offline dictionary pipeline & unified EN+Hinglish lexicon (fix `en-GB` 0 bigrams) | Fixes zero-bigram English next-word gap & establishes repeatable refresh pipeline | Medium |
| **13** | One shared Semantic Emoji Engine (Typing + Search + anti-recency + adaptive per-app policy) | `"sour fruit"→🍋` in both typing & search; personal habits without recency drowning | Medium–High |
| **14** | Ground-up BR Brain Tier-1 LM (`PrefixLattice` two-stage), encrypted `kNN-LM`, Bayesian EN/Hinglish, Draft Fix upgrade | True sentence-level anticipation & months-long cumulative personal intelligence | High |

---

## 3. Brick-by-Brick Batch Specifications

### Batch 01 — `minSdk = 35`, License Attribution & Handover Hygiene

**Goal:** Raise minimum SDK to Android 15 (`API 35`), drop broken/unused desugaring dependency, fix the wrong FUTO license label, and sync `PROJECT_CONTEXT.md`.

**Exact files to inspect & edit:**
1. `app/build.gradle.kts`
   - Line ~85: change `minSdk = 24` → `minSdk = 35`.
   - Line ~292: remove `coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")` (it was declared without `isCoreLibraryDesugaringEnabled = true`; on API 35 all 16 `java.time.*` calls are native!).
   - Inspect `defaultConfig` / `compileOptions` / `composeOptions` / lint baselines for any `minSdk` warnings.
2. `app/src/main/assets/offline-futo-manifest.json`
   - Line ~6: change `"license": "Apache-2.0"` → `"license": "FUTO-Model-Weights-1.0"` (verify exact schema checked by `tools/tests/test_futo_model_manifest.py` and `tools/offline_model_graph.py` first!).
   - Check `tools/offline-model-graph.json` line ~250 (`"license": "Apache-2.0"`): update to match `"FUTO-Model-Weights-1.0"` and refresh graph ONLY after confirming `FutoModelStore.kt` does not hard-fail on the license string!
   - Confirm `brr_futo_swipe_attribution` (`app/src/main/res/values/strings.xml:1493`) and About/Licenses screen visibly display `"FUTO Swipe"` attribution (FUTO Model Weights License 1.0 requires visible notice).
3. `app/src/main/java/helium314/keyboard/latin/FooterMicSurfaceEffectsView.kt` (around lines 14–16)
   - Restore accurate inline provenance comment pointing to `docs/licenses/footer-icons/README.md` (comment was dropped in `975f32c`).
4. `PROJECT_CONTEXT.md`
   - Consolidate the top `## Live baseline` section so it points to the actual latest signed release (not stale `v1.0.644`).
5. `docs/releases/notes.json` — update delta cleanly.

**Watch out:**
- Check `tools/tests/test_futo_model_manifest.py`, `tools/verify_futo_swipe_packaging.py`, and `FutoModelStore.kt` before changing `offline-futo-manifest.json`. If ANY test or runtime check asserts `"Apache-2.0"`, update that test in the same commit with a clear reason pointing to upstream `futo-org/futo-swipe/LICENSE.md`.
- Note: `obtainium-release.yml` uses `system-images;android-35;default;x86_64` — **already API 35**, so emulator tests work seamlessly!
- Check `app/src/main/AndroidManifest.xml` for any `uses-sdk` or `maxSdkVersion` conflicts.

**Done when:** CI passes (`verify`, `emulator (functional)`, `build`, `build_universal`, `publish`, `publish_universal`) and both signed APKs publish cleanly.

---

### Batch 02 — Light ↔ Dark Live Theme-Switch Fix

**Goal:** Completely eliminate the bug where switching light ↔ dark mode while the keyboard is on screen shows light whitish keys over a black background with invisible suggestion strip text/dividers/footer icons.

**Exact root causes to fix (all verified in live source):**
1. **`app/src/main/java/helium314/keyboard/latin/FrostedGlassHelper.kt`**
   - Lines ~1032–1034 (`solidFallbackColor()`): currently unconditionally returns `ColorUtils.setAlphaComponent(Color.BLACK, 230)` (`#E6000000`)!
     - **Change to:** take `context: Context` parameter; return light frosted neutral (e.g., `ColorUtils.setAlphaComponent(0xFFF2F3F7.toInt(), 230)`) when `!isNight(context)` and `ColorUtils.setAlphaComponent(Color.BLACK, 230)` when `isNight(context)`. Update every caller.
   - Lines ~966 (`restoreFrostedThemeBackground()`): remove the `BuildConfig.COMPATIBILITY_EDITION` skip so `target.setBackgroundColor(Color.WHITE)` (or theme base color) ALWAYS restores cleanly when leaving solid fallback.
   - Lines ~975–984 (`applySolidFallbackBackground()`): pass explicit light/dark color to `roundedWindowBackground(context, solidFallbackColor(context))`.
   - Lines ~429, 506, 510, 520, 548, 1097 (`applySamsungSemBlur`, `samsungBlurTint`, `samsungBlurPreset`): stop reading `window.context` for night-mode! Pass the fresh `service`/`displayContext` explicitly so `SemBlurInfo` tint & preset match the newly active light/dark mode immediately.
   - Lines ~645, 720–726 (`applyDefaultBlur`, `applyNativeBlur`): verify `window.decorView.background` wasn't overwritten before early-returning on cached `DefaultBlurState`.
   - Lines ~208–213 (`isFrostedTheme`) & ~1120 (`isNight`): delegate to ONE canonical night-mode helper (see #3 below).
2. **`app/src/main/java/helium314/keyboard/latin/common/Colors.kt`**
   - Lines ~640–644, 672 (`DefaultColors.setBackground()`): currently only sets `Color.WHITE` when `view.background == null`! When `mMainKeyboardFrame.background` was set to `ColorDrawable(0x00000000)` by solid fallback, `BlendModeCompat.MODULATE` on alpha 0 stays transparent forever!
     - **Fix:** if `view.background == null || (view.background is ColorDrawable && Color.alpha((view.background as ColorDrawable).color) == 0)`, replace it with `ColorDrawable(Color.WHITE)` (or the actual opaque base color) before applying `colorFilter`.
   - Lines ~679–695 (`DefaultColors.haveColorsChanged()`): do NOT early-return comparing only `system_accent1_500` when night-mode changed — also compare `isDark`/`night` state or background/key-text colors.
   - Line ~101 (`DynamicColors`): route night check through the single canonical helper.
3. **Unify night-mode resolution in `app/src/main/java/helium314/keyboard/keyboard/KeyboardTheme.kt`**
   - Create ONE authoritative `resolveIsDark(context: Context): Boolean` (respecting `themeOverride` → `SettingsActivity.forceNight` → `PREF_THEME_DAY_NIGHT` → `ResourceUtils.isNight(context.resources)` — document exact precedence in KDoc!).
   - Make ALL 4 disagreeing sites call it: `KeyboardTheme.isDarkThemeActive(context)` (L71–75), `KeyboardTheme.getColorsForCurrentTheme(context)` (L183), `FrostedGlassHelper.isFrostedTheme(context)` (L208–213) & `isNight(context)` (L1120), `DynamicColors` (`Colors.kt:101`), and `SuggestionStripView.kt:739`.
4. **`app/src/main/java/helium314/keyboard/latin/LatinIME.java`**
   - Lines ~1953–1984 (`onConfigurationChanged(conf)`):
     - Call `super.onConfigurationChanged(conf)` **FIRST**, **before** `mKeyboardSwitcher.updateKeyboardTheme(...)`!
     - Refresh `mDisplayContext` with the updated `conf` (create/update display context; on API 35 `createConfigurationContext` / `getDisplayContext` always reflects fresh `conf`).
     - If `uiMode` night mask changed: call `setNavigationBarColor()` immediately (currently only called in `onWindowShown:2575`) and **never** early-return ignoring real system changes unless an active Glass Studio preview specifically pins the mode (and when preview closes, force-sync immediately!).
5. **`app/src/main/java/helium314/keyboard/keyboard/KeyboardSwitcher.java`**
   - Lines ~251–256 (`updateKeyboardTheme`): when `themeUpdated && mKeyboardView != null` (visible live swap!), after `mLatinIME.setInputView(onCreateInputView(...))`, **call `loadKeyboard(...)` / `reloadMainKeyboard()`** so `mKeyboard` is never `null` and the footer doesn't vanish until next `onStartInputView`!
   - Lines ~2460–2508 (`updateLiveFrostedGlassColors`):
     - Keep `Settings.getValues().mColors` synced with the newly computed `colors` (or refresh `SettingsValues` reference safely).
     - Call a new `refreshThemeColors(colors)` method on:
       - `SuggestionStripView` → updates `SuggestionStripLayoutHelper` text colors (`mColorValidTypedWord`, `mColorTypedWord`, `mColorAutoCorrect`, `mColorSuggested` — make them mutable non-`final` fields!), divider drawables (`L275–281, 1094–1097`), `enabledToolKeyBackground` (`L695–696`), `debugInfoViews` (`L284`).
       - `BoardFooterView` → re-runs `render()` with fresh `colors`.
       - `EmojiPalettesView` → make `mColors` mutable (or re-bind colors on live theme refresh instead of constructor-only capture `L122, 197`).
       - `ClipboardHistoryView` → re-apply header/card/empty/footer colors if initialized.
     - Force `InputView.refreshBoardFrameBackground()` to restore light/dark base properly.

**Tests to add:**
- Unit test `ThemeNightModeConsistencyTest`: verifies `resolveIsDark` matches across `KeyboardTheme`, `FrostedGlassHelper`, `solidFallbackColor(light)` (bright, NOT black!) vs `solidFallbackColor(dark)` (dark), and `DefaultColors.setBackground` recovers from `ColorDrawable(0x00000000)`.
- `androidTest` in `GestureDeviceTest` (or new `ThemeSwitchDeviceTest`): inflate/show IME in dark, simulate live `uiMode` dark→light→dark swap, assert background frame is light (luminance > 0.7), strip divider/text contrast ≥ 4.5:1 against backdrop, footer visible (`mKeyboard != null`).

**Done when:** CI green, both signed APKs published.

---

### Batch 03 — Strip Contextual Top-Right Action Conflicts, Emoji Overlap & `wordBindingEpoch` Touch-Lock

**Goal:** Fix all 19 audited contextual-accessory / strip / emoji / Draft Fix bugs, unify priority in ONE table, and add the mandatory press-epoch guard on `wordViews` before any future async prediction swaps.

**Exact changes (do every item cleanly):**
1. **Single authoritative priority table in `app/src/main/java/helium314/keyboard/latin/suggestions/AccessoryPriorityPolicy.kt`:**
   - Add an ordered `enum class StripOwnerPriority` (higher = wins):
     `INLINE_PROVIDER > OTP > AUDIO_PROCESSING > VERIFIED_EDIT > PERSONAL_PROTON > SMART_SNIPPET > CLIPBOARD_PASTE > AUDIO_SAVED > VOICE_RETRY > SELECT_ALL_OR_COPY_ALL > EDIT_SELECTION > REPASTE > BR_CONTEXT > DRAFT_FIX > NONE`.
   - Route ALL checks (`blocksSmartSnippet()`, `hasHigherPriorityEditorAccessory()`, `showVerifiedEditorAccessory()`, `showEditorAccessoryInternal()`, `showContextualEditorAccessory()`, `showAudioRecoveryAccessory()`, `showPersonalOrProtonAccessory()`, `hasActiveSmartPaste()`) through this single rank helper!
2. **Fix standalone Proton Pass & Personal Field chips being invisible & dead (P0):**
   - `ClipboardAccessoryView.kt`: add `val hasLiveAction: Boolean get() = !retired && (hasLiveChrome || (!compact && paste.isVisible && paste.isEnabled))`. Keep `hasLiveChrome` strictly true ONLY when the trailing chrome button is actually visible & enabled (WAIT: check `SmartSnippetController` — `isSmartSnippet` MUST keep full-width card ownership via `isSmartSnippet || hasLiveAction`, NOT fake `hasLiveChrome = true` when `chrome` is `GONE`!).
   - `SuggestionStripView.kt` (`L541, 565, 577–581, 596–597, 658, 2023, 2058, 2072, 2076–2078`): replace `hasLiveChrome` with `hasLiveAction` for visibility, click `runCurrent()`, `hasExclusivePredictionAccessory()`, and `shouldCollapseUnusedStrip()`.
   - When `showLabel && secondaryAction == null`: attach `iconId` (`ic_board_password_key`) as compound drawable on `clipboardSuggestionText` (`L560`), bypass `compactFits` when `!accessory.compact` (`L553, 654`), and pass `lifecycleOwned = true` for `personal:` / `proton:` (`LatinIME.java:4279, 4288`) so they do not auto-expire after 10 s.
3. **Never compact a Smart Snippet (eliminates 48dp dead hole + audio-recovery hiding, P0):**
   - `SuggestionStripView.kt` (`L423–424, 656–667, 1538, 1561–1563`): only call `moveClipboardToCompact()` when `clip.hasLiveChrome` is genuinely `true` (never when `clip.isSmartSnippet` or chrome is `GONE`!). Include `audioRecoveryKey != null` in `recoveryPriority` (`L660`) while keeping `clip?.isVerificationCode != true`.
4. **Preserve `copy-all:` after tapping `Select All` (P0):**
   - `LatinIME.java` (`L2743–2760, 4397–4423, 4497–4498`): when `updateBrContextActionAccessory()` sees `start == 0 && end > start` and the active accessory tag is `"copy-all:" + editorGeneration()`, **preserve it** instead of calling `clearContextualEditorAccessory()`. Clear it only on selection collapse, editor change, privacy boundary, or `copy` tap.
5. **Fix 170-second ghost `hasActiveSmartPaste()` (P0):**
   - `ClipboardHistoryManager.kt:152–154`: check `clipboardSuggestionView?.let { !it.retired && (if (it.compact) it.hasLiveChrome else true) } == true`. Also return `true` for `Kind.OTP`, `Kind.RICH` (image/screenshot), and active Smart Snippets so `canShowDraftFix()` and `refreshContextualRepaste()` see them accurately.
6. **Fix Undo/Redo eviction, `audioRecovery(processing=true)`, `edit_selection`, `clearClipboardAccessory`, and Undo→Redo bounce (P1):**
   - `SuggestionStripView.kt:1538–1540`: include `verifiedEditAccessory` in `recoveryOwnsOptional` for non-OTP, non-provider `ClipboardAccessoryView`s; don't call `clearEditorAccessory()` until confirming exclusive ownership.
   - `SuggestionStripView.kt:437, 446–447, 454, 467`: let `processing == true` override non-OTP `clipboardAccessory` / `personal:` / `proton:` consistently.
   - `LatinIME.java:4384`: when `probeContextualSelectAll()` finishes and `after == 0`, call `updateSelectionToolsAccessory(start, end)` (without wiping active `copy-all:`).
   - `LatinIME.java:4463–4464`: check `refreshVerifiedEditAccessory()` priority vs `showPersonalOrProtonAccessory()`.
   - `SuggestionStripView.kt:375–385`: call `updateSuggestionContainersVisibility(!toolbarContainer.isVisible)` when clearing a compact clipboard accessory so a waiting `editorAccessory` becomes visible immediately.
   - `SuggestionStripView.kt:496–497`: defer visibility pass inside Undo click until `callback.run()` finishes (no 1-frame `48→0→48dp` bounce).
   - `SuggestionStripView.kt:423, 466`: allow `verifiedEditAccessory` / `editorAccessory` to query priority cleanly even when a paste-only clipboard chip is shown.
7. **Fix Draft Fix (`accessPointTriggerBtn`) bugs (P1):**
   - `SuggestionStripView.kt:1765–1779`: **only** open Access Point menu when `accessBinding.action == AccessAction.MENU` (never fall through from `HIDDEN`!).
   - `L2029–2031, 2099–2101`: preserve existing `30_000L` deadline when already `FIX` for the same epoch; mutate visibility only when desired state actually changed.
   - `L702 / 1810`: disable `showMoreSuggestions()` long-click when `accessBinding.action == AccessAction.FIX`.
   - `L2091–2092`: support RTL via `marginStart` / `layoutDirection`, and log `Owner.FIX` (not `Owner.EMPTY`) in `recordPredictionGeometry()` (`L2114`).
8. **Right-side 1–3 emoji overlap, narrow-phone width math & re-ellipsize (P2):**
   - `ClipboardAccessoryPolicy.java:14`: raise `compactFits` from `244dp` to account for `48dp` compact slot + optional `42dp` persistent toolbar key (target `>= 296dp` available width, or fall back cleanly so words stay readable).
   - `SuggestionStripView.kt:355–363, 710–715`: add `4dp` visual gap between `suggestionsStrip` trailing edge and `chrome` divider; **re-run `layoutHelper.layoutWord` / ellipsize on `wordViews`** whenever `suggestionsStrip` width changes due to `marginEnd` toggling `0 ↔ 48dp`!
   - `SuggestionStripView.kt:1217–1226`: filter `it.isEmoji() && target.paint.hasGlyph(it.mWord)` **BEFORE** `.take(limit)`, add `.distinctBy { it.mWord }` on `continuationEmojiPicks`, stop querying detached `wordViews[emojiSlot()].paint` (`L1162` — use attached `contextEmojiCells[0].paint`!), and log `marginEnd` (not `marginStart`) at `L1272`.
   - Confirm RTL symmetry deliberately: keep `emojiSlot()` on physical right (`slot 2` LTR) with explicit `gravity`/margin handling so compact accessories never collide on RTL.
9. **TalkBack & policy polish (P2–P3):**
   - Fix double `"Paste Paste ..."` (`ClipboardAccessoryView.kt:95` / `ClipboardHistoryManager.kt:1794–1800`).
   - Append pluralized `+N` extra screenshot count to TalkBack `contentDescription` (`ClipboardAccessoryView.kt:114–137`).
   - Add `onLongClickListener` (calling `showMoreSuggestions()`) + accessibility custom action on `contextEmojiCells` when `startIndexOfMoreSuggestions < snapshot.size()`; change `"Show Fix text"` (`brr_draft_fix.xml:3`) to `"Fix text"`.
   - `ClipboardAccessoryView.kt`: fix `hideChrome()` divider disappearing on frame 0 during slide, remove `OnPreDrawListener` in `retire()`, and set `chrome.importantForAccessibility` properly in compact mode.
   - `ContextualAccessoryPolicy.kt`: add `COPY_CLEAN_LINK` fallback when Chrome is disabled/absent and `cleanForNavigation(url) != url`; chain `TRIM_SPACES` inside `CASE` when double spaces exist; trim safely in `ParcelAccessoryPolicy` / `CalendarAccessoryPolicy` matchers.
10. **Mandatory `wordBindingEpoch` press-epoch guard (prerequisite for Batch 14!):**
    - `SuggestionStripView.kt:264, 1791–1798`: mirror `contextEmojiCells` (`L1112–1117`). Record `wordDownEpoch[slot] = bindingGeneration` on `ACTION_DOWN`; on `onClick` / `ACTION_UP`, ignore click if `wordDownEpoch[slot] != bindingGeneration`. Also defer any non-urgent visual swap while a finger is down on any word slot!

**Tests to add:** Pure unit tests for `AccessoryPriorityPolicy` full ranking matrix, `hasLiveAction` vs `hasLiveChrome`, `copy-all:` preservation, ghost `hasActiveSmartPaste()`, Draft Fix `HIDDEN` click guard, `wordBindingEpoch` stale-tap rejection, `.filter(hasGlyph)` before `.take(limit)`, and double-`"Paste"` formatting.

**Done when:** CI green, both signed APKs published.

---

### Batch 04 — Fix Silent Learning Bugs, Cross-Sentence RAM Snapshot & Core Quick Fixes

**Goal:** Stop brrBoard from silently throwing away months of user learning, safely unlock the 1,024+ char RAM cache for cross-sentence context, and fix small verified core bugs.

**Exact changes:**
1. **Fix `PendingWordChoice` phantom-space, punctuation & overwrite drops (`app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java`):**
   - Lines ~245–311, 1436–1446, 1698–1703, 1770, 2440–2446, 4685:
     - **Phantom space bug:** Save `boolean expectsPhantomSpace = (mSpaceState == SpaceState.PHANTOM)` when checking `pendingChoiceSeparator()`! Either (a) settle `mPendingWordChoice` **after** `handleNonSeparatorEvent()` inserts the phantom space, checking against the actual separator (`" "` when inserted, `""` when not), **or** (b) read `expectedSeparator = expectsPhantomSpace ? " " : ""` and verify `p.word + expectedSeparator + next` after the transaction! Test both `mAutospaceAfterSuggestion = true` and `false`.
     - **Non-alphanumeric continuation:** Settle `mPendingWordChoice` on **punctuation (`. , ? ! ; :`), Enter, Space, and Emoji** too (NOT only `Character.isLetterOrDigit(nextCode)`!). Clear *without* crediting only on Delete/Backspace/Undo/editor-change/privacy-boundary.
     - **Consecutive manual pick (`L4685`):** Before overwriting `mPendingWordChoice` with pick #2, verify & settle pick #1 if its text still matches the live editor!
   - **Autocorrection learning (`L4637–4641`):** Stage autocorrections with a separate `origin = AUTOCORRECT` flag. Credit `UserHistoryDictionary` (low weight `+1` only after forward-continuation settlement — **never** if reverted via Backspace!). When reverted via Backspace, record into the contextual rejection store (Batch 14 upgrades this to full bandit).
   - **Slow-IC mismatch (`L3230–3238`):** Keep `adjustConfidences()` consistent with `hasSlowInputConnection()` guard.
2. **Thread-safe 1,024+ char context snapshot (`app/src/main/java/helium314/keyboard/latin/RichInputConnection.java`):**
   - Lines ~112–116, 440, 574–581: cap `mCommittedTextBeforeComposingText` growth (e.g., trim head when length > `2048` chars, keeping last `1024+` chars — fixes unbounded RAM growth!).
   - Guard reads/writes of `mCommittedTextBeforeComposingText` + `mComposingText` with a tiny lock (or publish an immutable `String` snapshot on mutation) so the worker thread NEVER races with UI-thread `StringBuilder` mutation!
   - Add `getRecentTextSnapshot(maxChars = 1024): String` (0 Binder IPCs on warm typing!) while keeping `getNgramContextFromNthPreviousWord()` compatible for legacy callers (Batch 14 reads the full snapshot across sentence boundaries!).
3. **Other verified small core bugs:**
   - `DictionaryFacilitatorImpl.kt:1156–1205`: fix `synchronized(this)` (which locks each ephemeral coroutine receiver!) → use a dedicated `private val blacklistLock = Any()` (or `@Volatile` immutable `Set<String>` swapped atomically!).
   - `EditorEditJournal.java:62–64`: change `prune()` from `clear()` (wiping ALL edits when one expires!) to removing **only** expired entries older than TTL (`removeIf` / head poll).
   - `SwipeGeometryRescue.kt:151–160`: reorder suffix candidates so `ed`, `er`, `ing`, `s`, `e`, `y`, `ly` aren't truncated by `.take(14)` on words of length 8–12 (remove hardcoded `"py"` bias unless justified by real dict check).
   - `BrContextPolicy.kt:103, 129`: hoist `Regex` to `companion object` constant; check `email.matches(label)` (normalized) instead of raw `hintText.trim()` so `"Enter your email"` / `"Work email"` classify as `EMAIL`!
   - `BrContextActions.kt:124–125`: fix duplicate `temperature(raw)` call on non-match (store result in a local `val`).
   - `ParcelAccessoryPolicy.kt`, `CalendarAccessoryPolicy.kt`, `ContextualTextActions.kt`: hoist all inline `Regex(...)` compilations to top-level/companion constants.
   - `Defaults.kt:161`: evaluate keeping `PREF_ADD_TO_PERSONAL_DICTIONARY = false` vs teaching unknown words through `UserHistoryDictionary` / encrypted BR Brain personal lexicon (preferred: keep Android's global unencrypted `UserDictionary` opt-in `false` to preserve privacy, and let BR Brain's encrypted store learn unknown words seamlessly!).

**Tests to add:** Unit tests for manual pick + phantom space settlement, manual pick + `.` / Enter / Space settlement, consecutive pick #1 settlement, manual pick + Delete (must NOT learn!), autocorrect kept vs reverted, `RichInputConnection` cap + concurrent snapshot test, `EditorEditJournal` partial expiry, `SwipeGeometryRescue` `L=8..12` suffixes, `BrContextPolicy` `"Enter your email"`.

**Done when:** CI green, both signed APKs published.

---

### Batch 05 — Fix All 8 Emoji Bugs & Upgrade to Unicode Emoji 18.0 + CLDR 49

**Goal:** Eliminate every live emoji bug and ship fresh official Unicode Emoji 18.0 + CLDR 49 (`en`, `en_IN`, `hi_Latn`) data with hard font-glyph filtering (zero `□` tofu!).

**Exact changes:**
1. **Fix all 8 verified emoji bugs:**
   - **Bug #1 (`BrSuggestionBrain.java:80–91` → `BrrSmartEmojiEngine.java:254`, `Suggest.kt:305`):** fix the inverted `includeRecents` vs `stripOnly` boolean so `Suggest.kt:305` never loads 48 fast-row recents or bypasses strip thresholds on typing requests!
   - **Bug #2 (`BrainLearningVault.java:29, 64` vs `BrrEmojiPatternModel.java:232` & `BrrSmartEmojiEngine.java:109`):** align serialized byte cap to **strictly fit** `BrainLearningVault` (temporarily raise vault limit or tighten `BrrEmojiPatternModel` to UTF-8 `<= 16,000` bytes — Batch 08 lifts cap permanently under `BrrKeyEnvelope` to `256 KiB`!). Log content-free failure count instead of silently dropping writes!
   - **Bug #3 (`EmojiContextScorer.java:125–129`):** stop wiping the entire 160-char window if `:`, `@`, `/`, `\`, `=` or a digit appears *anywhere*! Redact/skip only the individual token containing URL/email/code/digits (e.g., `"Meeting at 10:30, happy birthday"` MUST still match `"happy birthday"`!).
   - **Bug #4 (`DictionaryInfoUtils.kt:113, 143` + `DictionaryFactory.kt:56`):** fix extracted filename matching for `emoji.dict` (or extract as `emoji_en-IN.dict` with migration) AND fix the inverted filter when `useEmojiDict == false` so all 4 direct lookups work cleanly.
   - **Bug #5 (`LatinIME.java:5052, 5067` vs `EmojiPalettesView.java:1893`):** always capture pre-insertion `emojiContextBefore` before inserting the emoji in BOTH code paths (remove post-insertion re-query!).
   - **Bug #6 (Anchor consistency):** confirm live physical right slot (`slot 2` LTR) in `SuggestionStripView.kt:1027` matches comments/docs (update `docs/br-brain-2026-12-17/B4.md` note if helpful — no behavior change).
   - **Bug #7 (`EmojiPalettesView.java:2008–2012` & `SuggestionStripView.kt:1361`):** stop deleting `PREF_FAST_ROW_CACHE` on every tap (update incrementally in memory + debounced persist off UI thread); remove synchronous UI-thread `AdaptiveEmojiEngine.getFastRowEmojis(context, 48)` call!
   - **Bug #8 (`BrrEmojiPatternModel.java:45, 237` & `EmojiStripPolicy.java`):** widen app-profile key regex from `a[0-9a-f]{20}f0` to accept all valid field variation suffixes; replace brittle 1-based positional IDs with stable string IDs (with backwards-compatible read of `v1`/`v2` files!).
2. **Upgrade `tools/generate_emoji_context_index.py` → Unicode Emoji 18.0 + CLDR 49 (Oct 2026):**
   - Pin exact upstream release URLs & SHA-256 checksums for:
     - Unicode Emoji 18.0 `emoji-test.txt` (`3,963` fully-qualified sequences, `Unicode-3.0`).
     - CLDR 49 `annotations/en.xml`, `annotationsDerived/en.xml`, `annotations/en_IN.xml` (`namaste` etc.), `annotations/hi_Latn.xml` (`khushi ke aansoo wala face` etc.).
   - Emit updated `app/src/main/assets/emoji_cldr49_en_in_hilatn.tsv` (keep `emoji_cldr48_license.txt` updated to `CLDR 49 / Unicode-3.0`!).
   - **HARD GATE — `Paint.hasGlyph()` runtime filtering:** Android 15 system emoji fonts may lack Sept 2026 Emoji 18.0 glyphs. Filter EVERY candidate in both typing strip and Emoji Search via `Paint.hasGlyph(seq)` (caching results per font configuration in memory, cleared on `onConfigurationChanged` / font change!) so **zero** `□` tofu boxes ever appear!
   - Fix word-boundary token matching in `EmojiDescribeIndex` so substring collisions like `chai→chair`, `holi→holiday`, `rizz→grizzly` stop firing on exact terms!
   - Add `tools/tests/test_emoji_context_index.py` + update `tools/verify_offline_consumers.py` / `tools/offline-model-graph.json`.

**Done when:** CI green, both signed APKs published. Verify in `verify` job that generated TSV reproduces deterministically.

---

### Batch 06 — Smart Snippets Bottom-of-Clipboard UX & Pinned-at-Bottom Ordering

**Goal:** Implement the exact owner clipboard UX requirement with minimal surface area (no unnecessary clipboard redesign!): **Unpinned recents FIRST → ordinary manually pinned items at the BOTTOM → dedicated Smart Snippets button/row at the VERY END.**

**Exact changes:**
1. **Database Schema `v6 → v7` (`app/src/main/java/helium314/keyboard/latin/database/Database.kt:53` & `ClipboardDao.kt`):**
   - Add column `SNIPPET_RETAINED INTEGER NOT NULL DEFAULT 0` via existing `addColumnIfMissing`.
   - **Sort order (`ClipboardDao.kt:79–83`):**
     1. Exclude `snippetRetained && !isPinned` from the normal clipboard list (`browseHistoryIndex` / `searchIds` / visible adapter list), keeping them **protected from auto-expiry and Clear-unpinned** (`DELETE ... WHERE PINNED = 0 AND SNIPPET_RETAINED = 0` at `L529, 533, 541, 546`)!
     2. For visible items: **`isPinned.compareTo(other.isPinned)`** (`false` < `true` → **unpinned recent items FIRST, manually pinned items at the BOTTOM!**), then `other.timeStamp.compareTo(timeStamp)` (newest first inside each group).
   - **CRITICAL Upgrade Migration (Direct Boot & Lock Safe!):**
     - NEVER run during `!isUserUnlocked || isDeviceLocked(context)` or when `SmartSnippetStore` fails to decrypt!
     - On first post-unlock load, for each rule ID in `SmartSnippetStore`: verify decrypted live clip fingerprint matches `rule.fingerprint`, then inside **ONE SQLite transaction**: set `SNIPPET_RETAINED = 1` AND `PINNED = 0` (unless the user explicitly marks it as a dual manual pin going forward). Keep untouched if fingerprint doesn't match or store unreadable!
   - **New snippets (`SnippetSaveTransaction.kt`, `ClipboardHistoryManager.kt:1136–1149, 1206–1215`, `SmartSnippetController.kt:233, 777–781, 823–858`):** save directly sets `SNIPPET_RETAINED = 1` (without forcing `PINNED = 1`!). Deleting a snippet clears `SNIPPET_RETAINED = 0` (if also unpinned, deletes/expires normally).
2. **Fix 3 latent clipboard deletion/empty bugs (MUST land in this batch!):**
   - `ClipboardHistoryRecyclerView.kt:48–62`: swipe-to-delete currently passes raw `absoluteAdapterPosition` into `ClipboardDao.cache`! **Switch to stable `clipId` lookup** (`adapter.clipIdAt(pos)` → `removeUnpinnedEntryById(id)`) and disable swipe on footer/pinned/snippets rows!
   - `ClipboardHistoryRecyclerView.kt:86`: empty-state check `adapter?.itemCount == 0` will hide `"Clipboard is empty"` once the `VIEW_TYPE_SNIPPETS` footer row exists! Check `adapter.contentItemCount == 0` instead.
   - `ClipboardDao.kt:555`: replace contiguous `onClipsRemoved(indicesToRemove[0], indicesToRemove.size)` with proper full-diff/individual removal notifications.
3. **Add `VIEW_TYPE_SNIPPETS` footer row (`ClipboardAdapter.kt`, `ClipboardHistoryView.kt`, `res/layout/`):**
   - Place a full-span `VIEW_TYPE_SNIPPETS` row at the **very end** of `clipboard_list` (below `VIEW_TYPE_CLEAR` and below manually pinned items), in **BOTH Layout 1 (default) and Layout 2 (opt-in compact)**!
   - Visual style: clean frosted pill/row matching existing panel theme (recognizable snippet icon + `"Smart Snippets"` label + count badge when > 0), `minHeight = 48dp`, proper `contentDescription` for TalkBack, hidden in `passwordPasteOnly` and incognito/read-only (`!mayConfigureSmartSnippets()`).
   - Preserves existing dynamic `paddingBottom` (`rowHeight + extra + config_board_footer_height`), `clipboard_bottom_glass`, and `clipboard_undo_bar` clearance — zero floating bar stealing viewport height!
   - **Retire** the hidden `"Clipboard"` header long-press trigger & stale TalkBack hint (`ClipboardHistoryView.kt:526–542, 1242, 1282`). Keep existing `manageSmartSnippets()` workspace, swipe-to-snooze (60 s), and 24-icon picker completely intact!
4. **Fix `SmartSnippetStore.kt` UI-thread IO & permanent latch:**
   - Move `snapshot()`, `save()`, `markUsed()`, `remove()` off the UI thread (keep in-memory `@Volatile` snapshot for instant read; atomic background persist; propagate save failure toast cleanly instead of latching `failed = true` permanently for process lifetime!).
   - Export/import Smart Snippet metadata safely in `ClipboardPortableBackup.kt` (optional/opt-in, respecting privacy warning!).
5. **Add `androidTest` for Smart Snippets + Upgrade:** extend `UpgradeDeviceTest` to seed a v6 pinned snippet row, upgrade to v7, verify `SNIPPET_RETAINED=1`, recent unpinned item appears BEFORE manual pin, Smart Snippets button sits at end and opens workspace, and swipe deletes by `clipId`.

**Done when:** CI green, both signed APKs published.

---

### Batch 07 — HeliBoard / Frost Keys Legacy Cleanup & Dead Cloud Removal

**Goal:** Strip dead cloud/Gemini/Klipy/5-chip/expired-provider bloat and fix every daily-visible misleading settings label, link, and flat legacy color — **without touching legal licenses/attributions or upgrade continuity**.

**Exact removals (verify zero callers before deleting each!):**
1. **Dead Cloud / Gemini / Klipy stack:**
   - Remove `GeminiService.init(this)` from `App.kt:108`, delete `GeminiService.kt`, `CloudManager.kt`, `CloudScreen.kt`, and `SettingsContainer.kt:36` registration.
   - Remove `com.squareup.okhttp3:okhttp:4.12.0` from `app/build.gradle.kts:304` (verify no remaining import in `app/src/main`!).
   - Remove `@layout/klipy_palettes_view` and `AiWritingToolsView` from `app/src/main/res/layout/main_keyboard_frame.xml:65–77` and clean dead wiring in `KeyboardSwitcher.java`, `LatinIME.java:521, 3318–3319, 5316–5318`, `RoundedKeyboardFrameView.kt:52`, `KeyboardState.kt:783`, `KeyboardIconsSet.kt`.
   - Rename `@drawable/klipy_search_bar_ripple_bg` → `@drawable/panel_search_bar_ripple_bg` (`emoji_palettes_view.xml:47`, `clipboard_history_view.xml:143`) and rename `getKlipySearchGestureSuggestion` (`ClipboardHistoryView.kt:1123`). Clean dead Cloud/Gemini/Klipy strings.
2. **Retired 5-word scrolling chip strip:** remove `ElasticHorizontalScrollView` / `suggestions_chip_scroll` from `suggestions_strip.xml:68–88` and dead branches in `SuggestionStripView.kt:324, 2000`.
3. **Expired upstream HeliBoard gesture data-gathering stack:** remove `GestureFileProvider` from `AndroidManifest.xml:152–161`, delete `app/src/main/res/values/gesture_data.xml` (contains upstream ProtonMail address!), dead `SettingsDestination.DataGathering`/`DataReview`, and dead `DataGathering` strings.
4. **Dead unreferenced files & helpers:** remove `QuickSetupCard`/`QuickSetupStep` (`MainSettingsScreen.kt:339–592`), `ClipboardIssueDiagnosticsScreen.kt`, unused `PreferencesScreen.kt` (check `SettingsNavHost.kt`!), `MainKeyboardView.mBackgroundDimAlphaPaint` (`L320, 378`), `App.kt:105` `transferOldPinnedClips` (only if confirmed obsolete; safe to keep 1 release if unsure!), and unused `PREF_LAST_SHOWN_EMOJI_CATEGORY_ID` (`Settings.java:247`).
5. **Pre-API-35 `SDK_INT` dead checks:** remove now-always-true/false `< Q`, `< S`, `< M`, `< 31` guards (e.g., `Defaults.kt:49`, `AdvancedScreen.kt:71`, `BackupRestorePreference.kt:105`, `TextCorrectionScreen.kt:85`, `KeyboardSwitcher.java`, `MainKeyboardView.java`, `FrostedGlassAdjustDialog.kt:844`, `WelcomeWizard.kt:203`). Fix `WelcomeWizard.kt:190–198` 100ms busy-poll if convenient (or event-driven).
6. **Daily-visible P1 Settings bugs & copy fixes:**
   - `AppearanceScreen.kt:146`: fix `PREF_NAVBAR_COLOR` summary (currently wrongly shows `R.string.day_night_mode_summary`!).
   - `AppearanceScreen.kt:90–91`: stop hiding `PREF_EMOJI_SKIN_TONE` behind `PREF_EMOJI_MAX_SDK >= 24` (always visible on API 35!).
   - `strings.xml:323–325` & `GestureTypingScreen.kt:307`: rewrite outdated Swipe guide to match bundled FUTO Swipe (no *"cannot be bundled"* / *"openboard"* confusion!).
   - `AboutScreen.kt:68, 148–151`: move `PREF_LEGACY_KEY_SHAPE` out of About into Appearance/Size!
   - `strings.xml:258`: align `backup_restore_message` with actual default (`includeClipboard = false`, notes images/encrypted rules!).
   - Consistent branding & titles: `"BR Brain"` (`DictionaryScreen.kt:129`), `"MangoLoads"` (`strings.xml:526–527`, `donottranslate.xml:75`), `"Voice behaviour"` (`FocusedSettingsScreens.kt:341`), 4 distinct labels for `"Switch to main keyboard after…"` (`AdvancedScreen.kt:174–189` + fix `PREF_ABC_AFTER_EMOJI` default typo at `L188`), fix `DebugScreen.kt:107` title, differentiate `"Glass Studio"` vs `"Appearance & accent"` icons (`SettingsHubs.kt:26–27`) and two `"Swipe typing"` entries (`L37` vs `L79`).
   - Replace/remove stale upstream `codeberg.org/Helium314` / `HeliBorg/HeliBoard` user-facing links (`Constants.kt:5,15–20`, `DictionaryScreen.kt`, `SubtypeScreen.kt`) with safe local/brrBoard docs (keeping legal attributions intact!).
   - Update `Defaults.kt:100` KDoc (Original Lift only!), `hidden_features_message`, and polish flat `6dp` `clipboard_undo_bar` elevation / `#666666` `fake_toast` / `#15808080` divider to match frosted theme tokens.
   - Deduplicate traced vector path string between `FooterIncognitoEmojiDrawable.kt` and `res/drawable/ic_board_emoji.xml` if trivial.

**Watch out:** Run `python3 tools/check_premium_settings_contract.py` + `tools/tests` + refresh `offline-consumers.json` (removing deleted files!) before pushing. Do NOT touch `ColorsScreen.kt` until verifying `SettingsNavHost.kt` compiles cleanly.

**Done when:** CI green, both signed APKs published.

---

### Batch 08 — Unified `BrrKeyEnvelope` Crypto, `~8` Thread Pools & Real 16 KB `libwebp*` Fix

**Goal:** Eliminate per-row Android Keystore TEE IPC, fix all 5 permanent storage error latches, consolidate 30 executor / 32 raw thread sites to ~8 bounded pools, **and fix the 10 broken `libwebp*`/`libsharpyuv.so` binaries for real 16 KB ELF compliance**.

**Exact changes:**
1. **`BrrKeyEnvelope` (`app/src/main/java/helium314/keyboard/latin/security/BrrKeyEnvelope.kt`):**
   - **Keep `VaultGestureStore.kt` 100% untouched & isolated!**
   - One non-exportable Android Keystore AES-256-GCM Master KEK (`com.mangoloads.board.master_kek_v1`, `setUserAuthenticationRequired(false)` for CE unlocked access or handle API 35 `setUnlockedDeviceRequired(true)` with explicit transient lock catching!).
   - Master KEK wraps a random 256-bit Master DEK saved in CE `noBackupFilesDir/brr_dek_v1.wrap` (atomic write + `fd.sync()` + readback verify).
   - Derive purpose-separated 256-bit subkeys in RAM via **HKDF-SHA256** (`info = "brrBoard/<store>/v1"`): `clipboard_text`, `clipboard_image`, `blind_hmac`, `smart_snippets`, `smart_paste`, `adaptive_touch`, `swipe_corrections`, `emoji_patterns`, `user_history`, `knn_lm`, `voice_recovery_audio`, `voice_recovery_text`.
   - **Concurrency & Lock-Safe Zeroization (`ReentrantReadWriteLock` + epoch!):** every encrypt/decrypt acquires the read lock and checks epoch; `ACTION_SCREEN_OFF` / wipe acquires write lock (draining all in-flight `Cipher.init()`/`doFinal()`!) BEFORE zeroing DEK/subkey `ByteArray`s!
   - **Transient Lock vs Key Loss:** NEVER delete ciphertext or permanently latch read-only on `UserNotAuthenticatedException` / locked-device / transient Keystore error! Only mark temporarily unavailable until next unlock/retry.
   - **Lift 16 KiB limit** to explicit per-store bounds (e.g., `256 KiB` for emoji/learning vaults, chunked streaming for images/audio/kNN).
   - **Unified atomic migration:** Migrate legacy `BRR2` (`BrainLearningVault`), `SmartSnippetStore`, `SmartPasteLearning`, `ClipboardTextVault`, `ClipboardImageVault`, `SwipeCorrectionLearner`, and `AdaptiveTouchStore` **post-unlock only**, verifying decrypted readback byte-for-byte before retiring legacy files! One privacy-wipe shreds `brr_dek_v1.wrap` + deletes `master_kek_v1` + clears SQLite `BLIND_HMAC`/caches.
   - Fix all **5 genuine permanent latches**: `SmartSnippetStore.kt:116`, `AppProfileStore.kt:200`, `AdaptiveVoiceRetention.kt:108`, `PerformanceDay.kt:117`, `PrivateGtcrnDenoiser.kt:41, 75`.
2. **Thread pool consolidation (`~8` bounded pools, zero priority inversion):**
   - Create `BrrExecutors.kt`:
     1. `vaultRead` (`THREAD_PRIORITY_DEFAULT`, 1–2 threads, `allowCoreThreadTimeOut(true)`) — interactive clipboard search / snippet read.
     2. `vaultWrite` (`THREAD_PRIORITY_BACKGROUND`, 1 coalesced thread, timeout) — fsync/flushes (never blocks `vaultRead`!).
     3. `suggest` (existing `InputLogicHandler` thread, `DEFAULT`).
     4. `brainT1` (`DEFAULT`, 1 thread, replaceable latest-only request — Batch 14!).
     5. `emojiSearch` (`DEFAULT`, 1 thread, non-blocking `<0.5 ms` Path A!).
     6. `voicePcm` (`THREAD_PRIORITY_AUDIO`, 1 thread).
     7. `voiceStt` (`THREAD_PRIORITY_DEFAULT` — Batch 11 sets before `OfflineRecognizer`!).
     8. `voiceEndpoint` / `aux` (1 bounded pool, timeout).
   - Migrate the 30 executor / 32 raw `Thread(` sites incrementally without touching audio capture timing.
3. **Real 16 KB ELF `PT_LOAD` fix for `libwebp*.so` / `libsharpyuv.so`:**
   - Check `app/build.gradle.kts:219–223` `pickFirsts` collision with `com.aureusapps.android:webp-android:1.1.2` (`L307`)!
   - Either (a) upgrade `webp-android` to a verified 16 KB-aligned release (inspect every `.so`'s `PT_LOAD` with `tools/verify_distribution_abi.py`!), (b) rebuild the 5 WebP libs from source with NDK r28 `-Wl,-z,max-page-size=16384` for `arm64-v8a` & `x86_64` and remove the colliding dependency, or (c) replace WebP decoding with API 35's **native built-in `ImageDecoder` / `BitmapFactory` animated WebP support** (huge bonus: removes ALL 10 `.so` files and shrinks the APK — verify Coil animated-WebP usage first!).
   - Once `arm64-v8a` and `x86_64` `.so` files pass real `p_align >= 0x4000` AND `(p_offset % 0x4000) == (p_vaddr % 0x4000)`:
     - Switch `.github/workflows/obtainium-release.yml` from `--report-pt-load` → **`--strict-pt-load`** (fail-closed!) and remove `PatchElf16KbTask`'s unsafe header-only overwrite!

**Tests to add:** `BrrKeyEnvelopeTest` (HKDF isolation, RWLock drain during concurrent encrypt + zeroize, transient lock does not wipe ciphertext, atomic `BRR2→BRR3` migration, unified crypto-shred leaving `VaultGestureStore` intact); `verify_distribution_abi.py --strict-pt-load` CI green!

**Done when:** CI green, both signed APKs published.

---

### Batch 09 — Clipboard Intelligence, Chunked Image Vault, Entities, UPI & Indian Formats

**Goal:** Make clipboard search instant and smarter, eliminate the 48 MB image copy spike and thumbnail failures, and add Indian-everyday entity/formatting intelligence.

**Exact changes:**
1. **`ClipboardDao.kt` indexes & async search:**
   - Add `IS_IMAGE INTEGER NOT NULL DEFAULT 0` and **nullable** `BLIND_HMAC BLOB` (computed lazily post-unlock with `BrrKeyEnvelope` `blind_hmac` subkey; cleared on DEK wipe/rotation!). Add SQLite composite index `(SNIPPET_RETAINED, PINNED, TIMESTAMP DESC)`.
   - Never wipe entire `payloadCache` on single-row decrypt error (`L112–117`); skip only the bad row (and handle `deleteCachedImageFiles` `L588–595` safely per row).
   - Move `ClipboardAdapter.setSearchQuery()` off the UI thread onto `BrrExecutors.vaultRead` with ~80 ms debounce + **`DiffUtil`** (replace `notifyDataSetChanged()`!). Support multi-token AND, prefix/word-boundary ranking, entity-type filtering (`link`, `phone`, `email`, `otp`, `image`), and image metadata search (still NO Phase-1 local OCR!).
   - Fix `ClipboardDao.kt:367` pre-sort index capture & `L459` listener callback inside `@Synchronized`.
2. **`ClipboardImageVault.kt` chunked streaming AEAD:**
   - Replace full-file 12 MB in-RAM buffers (~48–60 MB churn!) with **64 KB chunked AES-256-GCM streaming** (unique per-chunk nonce derived via index/AAD; hold `BrrKeyEnvelope` read-lock **per 64 KB chunk**, never across a 60 s lease!).
   - Generate & seal a tiny `~40 KB` thumbnail on copy; serve thumbnails via a RAM-only `4–8 MB` `LruCache` cleared on `onTrimMemory`, `ACTION_SCREEN_OFF`, and `isDeviceLocked()`. Remove `Semaphore(2)` 60 s plaintext lease starvation; re-enable Coil memory cache for active session thumbnails safely!
3. **`ClipboardEntityExtractor.kt` & single-pass classification:**
   - Fix phone regex (`L12, 106–109`) rejecting ISO dates (`2026-12-29`) and IPv4 addresses (`192.168.1.1`).
   - Stop dropping `Kind.LINK` with query/fragment params (`L102`) — `hasSecret()` already screens credential parameters!
   - Compute `excludeFromAutomaticHistory()` / `hasSecret()` **once** per copy (eliminate 4× redundant regex sweeps!).
4. **UPI, privacy & Indian-everyday formats:**
   - Add **explicit `NO_LEARNING` / secret guards** for UPI IDs/deep links (`upi://`, `@okaxis`, `@ybl`, `@paytm`, etc.), PAN (`[A-Z]{5}\d{4}[A-Z]`), Aadhaar (12-digit Verhoeff check), and IFSC (`[A-Z]{4}0[A-Z0-9]{6}`).
   - `SmartPastePolicy.kt`: add Indian address tokens (`Flat`, `Plot`, `H.No`, `Sector`, `Nagar`, `Colony`, `Blvd`, 6-digit PIN), `DD/MM/YYYY` dates, improved tracking detection.
   - `ParcelAccessoryPolicy.kt`: fix dropped `$number` for DHL (`L22`) & Delhivery (`L26`); add India Post, Ekart, DTDC.
   - `CalendarAccessoryPolicy.kt`: support relative weekdays (`next monday`, `day after tomorrow`) and optional durations.
   - `BrContextActions.kt`: add `rediffmail.com`, `zoho.com`; add data (`MB/GB/TB`), area (`sqft/sqm/acre`), speed (`km/h`, `mph`), cooking (`cup/tbsp/gal`), `%`, `GST` (`+18%`/`-18%` tax split), comma-grouped Indian numbers, and 1-tap `₹` lakh/crore formatting (do **not** auto-parse ambiguous `kal` or regional `bigha`!).
   - `SmartPasteLearning.kt`: migrate `SPL1` raw `.ordinal` keys → stable string keys (`SPL2`), queue pre-init events instead of dropping them, widen calibrated bias cap thoughtfully beyond `-5..5` on `0..100` scale.

**Done when:** CI green, both signed APKs published.

---

### Batch 10 — R8 Shrinking, API 35 Lifecycle, FUTO Restart Fix, Render Hot Paths & Adaptive Touch

**Goal:** Shrink APK & cold-start cost, fix dead API 35 memory trimming, eliminate FUTO restart spawning, speed up typing dispatch (`>16 ms` tail), and wire Adaptive Touch into the real decoder.

**Exact changes:**
1. **R8 + `shrinkResources` on `obtainium` (HIGH CARE — test minified APK in CI!):**
   - `app/proguard-rules.pro`: **add `-keep class com.k2fsa.sherpa.onnx.** { *; }`** plus verify keep rules for `org.futo.ml.inference.**`, JNI `@Keep`/native methods, `kotlinx.serialization`, Compose, and reflection callers!
   - `app/build.gradle.kts`: enable `isMinifyEnabled = true` and `isShrinkResources = true` on `obtainium`.
   - Remove obsolete `assets/contextlm/experimental/` (1.25 MB) + update `tools/verify_contextlm_experiment_packaging.py` (or gate behind explicit test flag — check `BrContextLmExperiment.java` references first!). Remove dead `gtcrn_simple.onnx` (`fetch-board-gtcrn.sh` + `PrivateGtcrnDenoiser.kt` + `GtcrnProbeService` — check `obtainium-release.yml` verifier!). Narrow `<queries>` `<action android:name="*" />` (`AndroidManifest.xml:203`) to explicit `android.view.InputMethod` / needed intents.
   - Add `androidx.profileinstaller` for Baseline Profiles if compatible cleanly.
   - Check CI: confirm `obtainium` build succeeds, size drops cleanly, and add a quick minified smoke check if feasible!
2. **Android 15 lifecycle, memory & `FutoModelStore`:**
   - `LatinIME.java:5547–5563` (`onTrimMemory`): respond to `TRIM_MEMORY_UI_HIDDEN` / `TRIM_MEMORY_BACKGROUND` (API 35 production trim levels!) — trim `KeyboardLayoutSet`, `mKeyboardSwitcher.trimMemory()`, `AdaptiveVoiceRetention`, `ClipboardImageVault` LRU, AND `FutoSwipeRuntime.reset()` on background pressure!
   - Call `mallopt(M_PURGE_ALL, 0)` (via tiny JNI helper using Bionic `<malloc.h>` `M_PURGE_ALL = -104`, native API 34+!) right after releasing ASR/heavy native heaps!
   - `FutoModelStore.kt:48–171`: persist `(manifestSha, verifiedTimestamp, appVersionCode)` marker so process restarts skip redundant 10.4 MB SHA-256 re-hash and skip respawning `:brr_stage_smoke` when APK/manifest haven't changed! Prune obsolete `gen-*` directories after verified activation!
   - `BoardModelRecovery.kt:57`: skip full 727.9 MB Fluid Pro SHA-256 re-hash on every cold start when `.verified-fluid-speech-pro-int8-v1` marker + exact file sizes + APK version/mtime match (retain full SHA-256 check on install/import/recovery or user-triggered health check!).
   - `FutoSwipeRuntime.kt`: skip redundant `setMode()` when layout unchanged (`L120`), hoist `Regex("\\s+")` (`L117`), preserve apostrophe contractions in `CONTEXT_WORD`. Check whether `futo-org/futo-swipe` `honorable_sturgeon/model_int8.pte` (`1.0 MB`) improves swipe speed/RAM with equal accuracy before switching (separate optional commit!).
3. **Render & input hot paths:**
   - `RoundedKeyboardFrameView.kt`: cache child `findViewById` refs in `onFinishInflate()`, cache theme/color lookups across unchanged config, **remove redundant `canvas.clipPath(clipPath)` on API 33+ where `clipToOutline = true` already clips**! Keep Original Lift `0x52`/`0x62` intact!
   - `BoardGlassLighting.kt:338`: invalidate only dirty `edges.keys` bounds instead of `invalidateAllKeys()`.
   - `InlineAutofillUtils.java:123`: cancel the 2 s `postDelayed` timeout on completion; remove `SurfaceView` overhead only if safe; keep bounded `OnPreDrawListener` **only** while an active translation animation runs (never permanent!).
   - `ClipboardRainbowGlowDrawable.kt`: honor `KeyboardMotionSpec.decorativeMotion()` (reduced-motion & power-save!) instead of checking only `areAnimatorsEnabled()`.
   - `StaticSparkleDustOverlay.kt`: avoid unnecessary full ~3.9 MB bitmap reallocation churn during brief hide/show.
4. **Adaptive Touch upgrade (`AdaptiveTouchModel`/`Evidence`/`Geometry`/`Store`):**
   - `AdaptiveTouchStore.java:16`: eliminate `synchronized get()` lock on every letter tap (`InputLogic.java:194`) via `@Volatile` immutable snapshot!
   - `AdaptiveTouchGeometry.java:11–12`: fix unsynchronized `WeakHashMap`s (`Collections.synchronizedMap` or `ConcurrentHashMap`!).
   - `AdaptiveTouchEvidence.java:40`: stop wiping `mismatchMask[letter] = 0` inside `halve()`.
   - Feed learned per-key offsets into native `ProximityInfo` (`libjni_latinime`) / `TouchPositionCorrection` AND optionally swipe key-center inputs (verify native replay doesn't regress!).
5. **Optional tested compiler/runtime bumps (verify in CI — revert if flaky!):**
   - Test removing `-fno-vectorize -fno-slp-vectorize` on `arm64-v8a` (`Android.mk:48`) on NDK r28 (or NDK r29) with full native replay + emulator tests!
   - Evaluate `onnxruntime-libs` `v1.28.2 → v1.32.0` (`fetch-board-voice-endpoints.sh:17`, verifying `turn_jni.cpp` `ORT_API_VERSION`!).

**Done when:** CI green, both signed APKs published; record exact APK size reduction (expect significant drop from R8 + dead-code removal!).

---

### Batch 11 — Voice Recognition Optimization & Indian-English Challenger Readiness

**Goal:** Fix the 5–10 s wait root causes and add personal-vocabulary + Indian-English ITN intelligence **while keeping Fluid Speech Pro safely intact** (never swapping weights without verified unbiased Indian-English WER win!).

**Exact changes:**
1. **Fix `THREAD_PRIORITY_BACKGROUND` core pinning (HIGHEST ROI!):**
   - `OfflineVoiceEngine.kt:29–33`: call `Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)` on `brrBoard-private-stt` **STRICTLY BEFORE** constructing `OfflineRecognizer(config)` so ONNX Runtime's internal `numThreads` worker pool inherits `DEFAULT` (fast Cortex-A78 cores!) instead of `SP_BACKGROUND` (slow Cortex-A55 cores)! Never lower priority before reload.
   - Raise the other 4 active voice threads (`PrivateVoiceStreamingPipeline.kt:38,118`, `BrrBrainStreamService.kt:50`, `BrrCleanVoiceService.kt:36`) from `BACKGROUND` to `DEFAULT` during active dictation!
2. **Explicit `OfflineRecognizerConfig` & `Fluid Pro` tuning:**
   - Explicitly pass `provider = "cpu"` and configurable `decodingMethod` (`"greedy_search"` default vs `"modified_beam_search"` selectable/testable).
   - Add diagnostic telemetry (content-free!) capturing cold-load ms, decode ms, audio ms, RTF, peak RSS/PSS, and thread count into the 24 h performance report.
   - Test `numThreads` = `2` (current) vs `4` safely (respecting thermal state!). Remember `sherpa-onnx` `2.0.2` includes PR `#4084` (TDT MBS fix).
   - **Document check (no large download on phone):** inspect `rhasspy/fluid-speech-pro-onnx-int8` metadata notes — if Dictate `8a6a686f` lacks `accuracy_level=4` on its 270 `MatMulNBits` nodes, add an off-device CI/research verification note (do NOT alter pinned model bytes without full `offline-model-graph.json` review and owner approval!).
3. **Chunking, `GTCRN` ablation readiness & dead code:**
   - Add an explicit `VoiceNoiseMode` toggle/diagnostic for `OFF` vs `GTCRN` vs `ANDROID` (preserving user choice!), and inspect whether `VoiceNoiseProfile.shouldDenoise()` should gate `GTCRN` cleanly instead of running unconditionally! (Note: do **not** invest time porting `GruI8` NEON until `GTCRN` ON-vs-OFF proves it helps Indian-English WER — retiring `:brr_brain_stream` would save ~25–50 MB child PSS + 2× duplicate Silero VAD + `Process.killProcess` timeouts!)
   - Because owner prioritizes **accuracy over live words**, add optional **full-utterance decoding** (or longer `25–35 s` pause-bounded windows instead of chopping every `6–12 s`!) behind a clean preference/default test once measured.
   - Optimize `WhisperFeatures.kt` float-vs-double hot loops (avoid unnecessary double precision) and note Devanagari hard-drop stays active (per owner: English-only ASR!).
4. **Model-agnostic post-ASR BR Brain Synergy (works for Fluid Pro AND any future model!):**
   - **Encrypted personal-vocabulary phonetic corrector:** build a compact phonetic/edit-distance index over the user's encrypted personal words/names/Indian terms (from Batch 04/14). After ASR returns a settled transcript, fix high-confidence homophone/proper-noun misses (gated by Tier-1 LM / conservative score margin, **always paired with `A+Undo` receipt** so one tap reverts to raw ASR text!).
   - **Deterministic Indian-English ITN & formatting (`VoiceTranscriptFormatter.kt`):** expand beyond 13 hardcoded words to clean Indian currency (`₹`), `lakh`/`crore` formatting, dates/times, units, and common acronyms (`UPSC`, `NCERT`, `ISRO`, `UPI`, `GST`, `IFSC`, etc.) while never corrupting URLs/emails or triggering auto-send!
5. **Challenger Readiness (NO blind swap!):**
   - Record clear evaluation contract in `docs/voice/ASR_CHALLENGERS_2027.md` comparing published unbiased Indian-English numbers for:
     - **Baseline:** `Fluid Speech Pro` (`728 MB`, CC-BY-4.0, `3.71%` Monsoon `en-IN` card)
     - **#1 Accuracy challenger:** `CohereLabs/cohere-transcribe-2.0-nano` (`~520 MB` INT8 `Sporer`, Apache-2.0, `2.85%` Monsoon card; watch `use_itn=True → <|clean|>` trap and mandatory `--language en`!)
     - **#1 RAM/Coexistence challenger:** `FeanorLabs/Kirinki-Global` (`133.2 MB` `.kbin`, Apache-2.0, `3.52%` Monsoon card; **`15 s` mode / `80 MB` dirty RAM** mandatory for 170 s dictations — `5 s` mode degrades to `15.87%` on monologues!; requires C5 gates: real 16 KB `PT_LOAD`, zero-network binary audit, ARMv8.0 HWCAP, R8 rules).
   - **STOP & ASK OWNER** before running any `>100 MB` cloud-VM download (`Svarah` + `MonsoonASR` — confirm `MonsoonASR` license tag first!) or switching default ASR weights!

**Done when:** CI green, both signed APKs published.

---

### Batch 12 — Reproducible Offline Dictionaries & Unified English + Hinglish Lexicon

**Goal:** Fix all dictionary pipeline drift, eliminate the zero-bigram `en-GB` hole, and build a unified, ratio-free English + Hinglish lexicon pipeline with documented yearly refresh runbooks.

**Exact changes:**
1. **Fix pipeline drift (`tools/dictionary/` & `tools/contextlm/` & `.github/workflows/`):**
   - Fix `COMI-LINGUA` filename/URL mismatch (`MT_train.csv` vs `COMI_MT_train.csv`).
   - Fix `prepare_context.py:93`: live `MT_train.csv` contains Devanagari in `Sentences` (silently dropped by ASCII regex!) — parse `Annotator_1_RH_translation` and include `TN_train.csv` properly!
   - Unify train/dev/holdout split keys (`% 10` vs `% 100` drift).
   - **Pin `Tatoeba` snapshot** (fixed version/release archive or mirror SHA-256 instead of rolling `sentences_CC0.tar.bz2`!).
   - Fix `tools/contextlm/check_quantized_parity.py:45–47` to test **held-out real lexical contexts** (not `torch.randint`!).
   - Add CI validation of `emoji_cldr49_en_in_hilatn.tsv` reproducibility.
2. **Fix `main_en-GB.dict` zero-bigram hole & `Defaults.kt:165–167`:**
   - Replace/augment `main_en-GB.dict` (0 bigrams!) with a clean reproducible unified English (`US`/`GB`/`IN`) + Romanized Hindi (`hi-Latn`) lexicon carrying per-entry dialect/language tags (**no hardcoded global EN-vs-Hinglish ratio!**).
   - Update `Defaults.kt:165–167` (currently `PREF_SELECTED_SUBTYPE="hi-Latn;"` with missing `main_hi-Latn.dict` + zero-bigram `en-GB` first!) to select the unified locale cleanly while safely migrating existing users' selected subtype!
3. **Legal & Quality Firewall (`docs/dictionaries/REFRESH_RUNBOOK.md`):**
   - Allowed Clean Core: Unicode CLDR 49 / Emoji 18.0 (`Unicode-3.0`), `OEWN 2025` (`CC BY 4.0`), `COMI-LINGUA`/`HinGE`/`PHINC`/`Sangraha` (`CC BY 4.0`, document social provenance), `Aksharantar`/`IndicXlit`, pinned `Tatoeba` (`CC0`/`CC BY 2.0 FR`), `FineWeb` (`ODC-By 1.0`), `GoEmotions` (`Apache-2.0`, weights only), `iSarcasmEval` (`MIT`), `OpenSubtitles2024` (`ODC-BY`, frequencies only).
   - Segregated `CC BY-SA 4.0` (separate attributed pack + build script): `ConceptNet 5.7`, `Kaikki`/Wiktionary, `Dakshina`.
   - **Permanently banned:** Emojipedia (Zedge Mar 2026 ToS TDM ban!), Urban Dictionary, EmojiNet (BabelNet), TweetEval/SemEval-2018, ESR 2015, **`L3Cube-HingCorpus`** (`CC-BY-NC-SA 4.0`!), direct social scraping. Flag `IndicCorpV2` (unlicensed per Hub Discussion `#3`).
   - Document the 5-check anti-noise trend durability gate (multi-source agreement, multi-month persistence, spam/slur screen, holdout regression gate, reversible version tag) so the owner can request a fresh refresh 6–12 months later!

**Done when:** CI green (including updated `verify_clean_dictionary_assets.py`, `verify_context.py`, `offline_model_graph.py`), both signed APKs published.

---

### Batch 13 — Unified Semantic Emoji Engine (Typing + Search + Adaptive Personal Policy)

**Goal:** Replace the 6+ fragmented emoji systems with **ONE shared semantic engine** powering both typing suggestions and Emoji Search (`"sour fruit"` → 🍋 in both!), with adaptive per-app/per-field tone/frequency and anti-recency guarantees.

**Exact changes:**
1. **Reconcile all 6 emoji tables into one generated, versioned semantic resource (`emoji_concepts.tsv` + `emoji_triggers.tsv`):**
   - Merge `EmojiContextScorer` (79 rules), `EmojiStripPolicy` (25 regexes), `brrPersonal_rules.tsv` (75 rows), `EmojiDescribeAliases` (33 words / 10 phrases), and **CLDR 49 `en`/`en_IN`/`hi_Latn` + `OEWN 2025`**!
   - Resolve explicit disagreements (`rofl`/`laughing so hard`, `sending hugs`, `bahut badhiya`, `bhai`, `mast`) using one consistent score scale and concept IDs (e.g., `LAUGH_HARD`, `AFFECTION_HUG`, `PRAISE_FIRE`, `SOUR_FRUIT`). Keep `brrPersonal_rules.tsv` shortcuts referencing the same IDs.
2. **Path A — Shared Semantic Retrieval Engine (`<0.5 ms`, runs on `BrrExecutors.emojiSearch`, zero ML runtime bloat!):**
   - Build one immutable inverted **BM25F + char-trigram + Concept Graph** index loaded lazily once and shared by **both** `Suggest` (typing strip) and `EmojiPalettesView` (search!).
   - Query-time `Paint.hasGlyph()` hard gate (from Batch 05).
   - **Ablation rule for static vectors:** Only bundle optional pruned `2–6 MB` INT8 static multilingual embeddings (`univo`/`potion-128M`/`blink-multilingual-64M`) if an automated off-phone test on **English + Indian-English + Romanized Hinglish + paraphrase (`"sour fruit"`)** strictly beats **BM25F + Concept Graph alone**! (Do NOT force them in if they regress MRR.)
3. **Personalization & Anti-Recency Firewall (encrypted in `BrrKeyEnvelope`!):**
   - Migrate `PREF_EMOJI_RECENT_KEYS`, `AdaptiveEmojiEngine` JSON, `emoji_describe_custom.tsv`, and `br_brain_emoji_patterns_v1.bin` post-unlock into ONE CE encrypted store (`emoji_patterns` HKDF subkey, `256 KiB` bound; fallback to 10 default emojis during Direct Boot `!isUserUnlocked`!).
   - **Two-tier bounded personal delta (strictly prevents recency from drowning semantics!):**
     - `|Δ_global| ≤ 0.05 × τ_sem` (tie-breaker only — `😂` can NEVER hijack `"sour fruit"` → 🍋!).
     - `|Δ_concept| ≤ 0.25 × τ_sem` (within `LAUGH_HARD`, picking `💀` over `😂` 3–5 times cleanly flips rank!).
     - Total `≤ 0.30 × τ_sem`. Include explicit reject/dismiss decay + dual-exponential decay.
4. **Adaptive Per-App & Per-Field Policy (fixed right anchor `slot 2` LTR!):**
   - Track bounded `(app_bucket, field_class)` affinity (encrypted, zero app names exported!): learns *when* to show emojis, *how many* (**1, 2, or 3 naturally** — rising confidence bar so 1 strong match stays 1 emoji!), *tone* (meme/sarcasm/expressive vs clean), and *frequency* — including learning from apps where the user frequently opens the Emoji panel! Never show in protected/OTP/password/URL/email/code/address fields. Never move left↔right dynamically.
5. **Evaluation gates (`tools/emoji/`):**
   - Build `emoji-semantic-eval.tsv` (concrete paraphrases like `"sour fruit"`, English/Indian-English/Hinglish idioms, sarcasm/meme, negation, `"Meeting at 10:30, happy birthday"`, abstention) alongside existing `emoji-abstain.tsv`. Fail CI on regression!

**Done when:** CI green, both signed APKs published.

---

### Batch 14 — Ground-Up BR Brain Tier-1 LM, Two-Stage `PrefixLattice`, `kNN-LM` & Draft Fix Upgrade

**Goal:** Deliver the genuine ground-up intelligence leap: cross-sentence unified English + Hinglish prediction, zero-flicker two-stage decoding, months-long zero-backprop personal memory, and upgraded preview-first Draft Fix.

**Exact architecture & execution gates (do NOT skip offline evaluation!):**
1. **Reproducible Off-Phone Evaluation Harness (`tools/brain_eval/`):**
   - **Homograph collision suite** (≥28 EN/Hinglish collision words: `main`, `are`, `to`, `is`, `hi`, `mat`, `kal`, `bad`, etc. in disambiguating EN and Hinglish contexts).
   - **180-day / 9-persona synthetic personalization simulator** (evolving vocabulary, recurring phrases, spelling preferences, EN/Hinglish shifting, repeated rejections, anti-bubble diversity check, ColorOS process-kill/restart survival check!).
   - Compare every candidate strictly against Batch 04's fixed baseline (native `UserHistory` + Batch 12 unified lexicon).
2. **Tier-1 Unified EN+Hinglish Neural Model (two-stage `PrefixLattice`):**
   - **Path:** start with fast-track `4–12M` LSTM/CIFG (low risk, reference ~5–15 MB INT8) **or** custom `15–42M` deep-thin INT8 Causal Transformer (small `13–15M`, `d=256–320, 6–8L, V=16k–24k`; large `25–42M`, `d=384–512, 8–12L, V=24k–32k`; RoPE/SwiGLU/GQA, bilingual EN+Hinglish Unigram+byte-fallback, **INT8 `~15–42 MB` disk / `~35–85 MB` RAM `[Est]`** — NO INT4 `<50M`!).
   - Train off-device strictly on clean Batch 12 corpora (**never** L3Cube-HingCorpus or private phone text!). Feed **full cross-sentence snapshot** (up to 64–128 tokens from Batch 04's `1,024+` char RAM buffer — NO `<bos>` truncation bug!).
   - **Two-stage execution contract (`BrrExecutors.brainT1`, zero flicker, zero mis-taps!):**
     - **Word boundary / inter-word pause / animation window:** run **1-word default pass** (`~12–28 ms` `[Est]`) or optional **batched top-8 2-step beam** (`~20–55 ms` `[Est]`). **Do NOT run unbatched 9-pass 40M INT8** (`~50–120+ ms` `[Est]`). Cache immutable `PrefixLattice` (top-K continuations + log-probs + `lm_epoch_hash` + `editorGeneration` + `selectionStart`).
     - **Every letter keystroke (`<1–3 ms`!):** Tier-0 core filters/re-ranks the cached `PrefixLattice` + Tier-0 trie + encrypted personal stores → **one frozen, settled strip update protected by Batch 03's `wordBindingEpoch`!** If the user out-types the precompute or on cold start, fall back seamlessly to Tier-0 without waiting or flickering.
   - **`BrainResourceArbitrator`:** evict optional Tier-2 engines before ASR (`>300 MB`); on severe memory/thermal pressure (`PowerManager.ThermalStatus` / `onTrimMemory`), pause T1 cleanly and call `mallopt(M_PURGE_ALL, 0)` after release.
3. **Encrypted Zero-Backprop `kNN-LM` Personal Memory (`BrrKeyEnvelope` `knn_lm` subkey):**
   - Capacity: `8,192` slots × `82 B` ≈ **`656 KiB` plaintext** (no raw chat logs!).
   - **Upgrade-drift contract:** tag every record with `lm_epoch_hash` (never query old `v1` vectors against retrained `v2` `h_t`!); dual-key recurring patterns (`count ≥ 2`) in the model-agnostic encrypted ≤6-gram phrase/spelling trie so Obtainium model updates preserve learned habits!
   - **Privacy cap:** cap `RetoMaton next_slot_ptr` chains at `≤3–4` tokens requiring `count ≥ 2` across distinct sessions; non-chronological hash-bucket placement; exclude PAN/Aadhaar/IFSC/UPI/password/OTP/incognito/no-learning!
   - **Dynamic EN/HI-Latn/Mix adaptation:** soft Bayesian posterior over recent context + confirmed picks (**zero hardcoded global ratio!**) + contextual rejection bandit (fed by Batch 04 Backspace-undo-autocorrect!) + PMI/IDF-damped anti-bubble caps.
4. **Optional Path B Emotion/Sarcasm/Abstention Head (`<250 KB` on `h_t`, version-pinned!):**
   - Only enable if off-phone **frozen-probe F1 / abstention AUROC** (or joint multi-task training of Tier-1 LM on `GoEmotions` + `iSarcasmEval`) beats Batch 13 Path A clearly! Bundle strictly inside the same LM version (`lm_epoch_hash` mismatch → instant fallback to Path A!).
5. **Upgrade Draft Fix (`DraftFixPolicy.kt`):**
   - Expand beyond the 39-word English allowlist using BR Brain's shared offline rules + language model (punctuation, capitalization, apostrophes, subject-verb, double-space, basic Indian-English cleanup), **keeping explicit user-tap + preview + verified Undo + plain-text safety caps!** Never silently rewrite earlier text.
6. **Encrypt Legacy `UserHistoryDictionary` & Blacklists:**
   - Post-unlock atomic migration into `BrrKeyEnvelope`-encrypted `user_history` store (keeping native hot-path lookup fast via RAM trie!), wiping plaintext `UserHistoryDictionary.<tag>.dict` and `blacklists/<tag>.txt` only after byte-verified readback!

**STOP & ASK OWNER** before finalizing Tier-1 model weights in `app/src/main/assets/` if APK growth exceeds ~45 MB (or if `bundle_fluid_pro` policy is affected).

**Done when:** All off-phone eval gates beat Batch 04 baseline (paired EN+Hinglish Recall@3, collision disambiguation, 180-day personalization gain, zero regression on tap fixtures, zero flicker/mis-taps), CI green, both signed APKs published.

---

## 4. Single Consolidated Final Physical Check (~10 min, After Batches Land)

Do **not** ask the owner for repeated device testing between every batch. Once off-phone gates are green, ask for **one** consolidated check:
1. Switch **Android Settings → Apps → brrBoard → Battery → Unrestricted** (resolves `app_battery_restricted=true`).
2. Update in-place via Obtainium (keep existing learned data, clipboard, snippets, and Fluid Speech Pro).
3. Spot-check: live dark↔light switch while keyboard open; clipboard shows unpinned recents first, manual pins at bottom, Smart Snippets button at end; standalone Proton Pass / Select All→Copy; dynamic 1–3 right-side emojis (no blank `□` tofu); typing feel & rapid swipe; one Indian-English voice dictation (check wait time vs prior 5–10 s!); Original Lift frosted glass & 3+ clipboard thumbnails.
4. Export **one** content-free Troubleshooting diagnostic report to confirm: `KeyInfo`, `sysconf(_SC_PAGESIZE)`, `ApplicationExitInfo`, Fluid Pro load/decode/RTF/PSS under `THREAD_PRIORITY_DEFAULT`, `KEY_DISPATCH` `>16 ms` tail vs old `8.7%`, and zero permanent storage latches.

---

## 5. Reference Links (Verified Primary Facts)

- Live workflow & release policy: `.github/workflows/obtainium-release.yml`, `.agents/skills/brrrboard-release-and-verify/SKILL.md`
- Upstream `futo-org/futo-swipe` license: `FUTO Model Weights License 1.0` (visible `"FUTO Swipe"` notice mandatory)
- Upstream Android 15/NDK references: NNAPI deprecated API 35; `ComponentCallbacks2` background cap `TRIM_MEMORY_BACKGROUND = 40` on Android 14+; `mallopt(M_PURGE_ALL, 0)` API 34+; LiteRT NeuroPilot excludes `MT6877`
- Upstream voice references: `rhasspy/fluid-speech-pro-onnx-int8` (`accuracy_level=4`), `sherpa-onnx` PR `#4084` / `#4509`, `CohereLabs/cohere-transcribe-2.0-nano`, `FeanorLabs/Kirinki-Global`
- Upstream emoji/dictionary references: Unicode Emoji 18.0 + CLDR 49 (`en`, `en_IN`, `hi_Latn`), `OEWN 2025`, `COMI-LINGUA`, `HinGE`, `PHINC`, `Sangraha`, `Aksharantar`, `IndicXlit`, `Tatoeba CC0`, `GoEmotions`, `iSarcasmEval`
