# brrBoard — Suggestion Strip & Instagram Suggestions Plan

**Date:** 2026-12-22
**Status:** PLAN ONLY — awaiting explicit owner **GO** before editing any application code.
**Inspected base:** `main` at `5f6eda8` (`docs: reconcile latest signed release records`).
**Latest signed release:** `v1.0.602`, run `50920919286`, exact source `76587539af42cd5fa55389b3a2b9ce9ed7baa773`.
**Offline consumer / model graph impact:** **NONE** — none of the target files are listed in `tools/offline-consumers.json`. Do NOT modify `tools/offline-consumers.json` or `tools/offline-model-graph.json`.

---

## 0. Rules for the Executing ("Brick-Layer") Agent

Read and obey these rules strictly. Do NOT explore unrelated files.

1. **Wait for explicit owner GO** before modifying any file under `app/` or `docs/releases/notes.json`.
2. **Use `main` only.** Exact-parent non-force fast-forward push. No new branches. Check `gh run list --limit 5` first; do not push while a release workflow is active.
3. **Never add an Instagram package allowlist** (`AGENTS.md` Batch 3 invariant: never use a package allowlist for ordinary eligible natural-language predictions).
4. **Never add `INTERNET` permission, logging of editor text/hints/packages, or new background polling.**
5. **Do not break existing invariants:**
   - Keep `setAccessoryMargin` in `SuggestionStripView.kt` unchanged (`params.marginStart = 0`, `params.marginEnd = inset`) — verified by `tools/test_offline_voice_contract.py:150-151`.
   - Keep original 3-slot strip, native hit targets, QuickType Scale, Swipe, Voice, and protected-field exclusions unchanged.
   - Keep `mSuggestionOrigin` active board-dictation suppression unchanged (`ChatGptVoiceSuggestionStability.java:37`).
6. **Mandatory release notes:** In the **same commit** as any `app/` source change, update `docs/releases/notes.json` (schema 1) with the cumulative delta since `v1.0.602`.
7. **One coherent batch = one commit = one CI run** (do not push one file at a time; each push to `main` touching `app/` triggers a ~30–38 min Obtainium release workflow).
8. **CI is not device acceptance.** After the signed `v1.0.<run>` APK is published, report exact run ID, SHA, and APK asset digests, and ask the owner to verify on-device.

---

## 1. Summary of Owner Requests & Root Causes Found

| # | Owner Request | Verified Root Cause (Exact File & Line) | Risk |
|---|---|---|---|
| **1** | Stop showing **Select All** button after typing something long; show it **only after text/a word is already selected**. | `ContextualSelectAllPolicy.java:9-25` returns `true` for collapsed carets (`low == high`) when `multiline \|\| high >= 120 \|\| high + after >= 120`, and triggers a 250ms delayed Binder IPC probe (`LatinIME.java:4332-4371`). | Low |
| **2** | Move **emoji & multiple-emoji** suggestions from the **left** side of the suggestion strip to the **right** side. | (a) `SuggestionStripView.kt:1021-1023` `emojiSlot()` hardcodes physical **left** (`RTL ? 2 : 0`).<br>(b) `SuggestionStripLayoutHelper.java:374-385` `prioritizeEmojiSideSuggestions()` collects side slot `0` (left) before slot `2` (right) in its fallback multi-emoji path. | Low |
| **3** | Fix **Instagram** still not showing suggestions while typing. | Two concrete code defects found in the prediction recovery pipeline (plus missing physical `EditorInfo` capture):<br>(a) `LatinIME.java:4740-4744` `settleExternalHostEdit()` posts `INPUT_STYLE_PREDICTION` instead of `INPUT_STYLE_TYPING`, so after a spurious host selection update clears the composing span, `requestRecoveredPrefix()` (`InputLogic.java:3529-3535`) is **never** called.<br>(b) `InputLogic.java:3294-3323` `readRecoverablePrefix()` silently returns `null` with zero `PredictionTrace` signal when a host fails `isCursorPositionKnown()`, `absoluteRangeMatches()`, `getWordRangeAtCursor()`, or `getTextAfterCursor(1, 0)`.<br>**Honest uncertainty:** No physical Instagram `EditorInfo` trace exists in the repo (`STATUS.md` row `A09` is `blocked`). After shipping (a)+(b), capture one trace via **Report an issue → Capture next typing problem** if Instagram still fails. | Low–Med |
| **4** | Safe, proven optimizations (no speculative rewrites). | Eliminating the collapsed-caret Binder IPC probe in `LatinIME.java:4332-4360` removes a 250ms delayed `getTextAfterCursor`/`getTextBeforeCursor` IPC call on **every caret movement / typing pause** in ordinary text fields. No visual or timing degradation. | Low |

---

## 2. Step-by-Step Brick-Layer Tasks

Apply Tasks **T1–T5** together in **one single commit** on `main` after owner GO.

### Task T1 — Show Select All only when text is already selected (Zero-Waste IPC)

**File 1:** `app/src/main/java/helium314/keyboard/latin/ContextualSelectAllPolicy.java`

- **Exact change in `probeLength(int start, int end)` (lines 9–14):**
  - When `low == high` (nothing selected), return `0`.
  - When `low != high` (selection active), keep `return low == 0 ? 1 : 0;` (only need to check if ≥1 char exists after the selection; if `low > 0`, we already know unselected text exists before the selection and need zero IPC).
- **Exact change in `shouldOffer(int start, int end, int after, boolean multiline)` (lines 20–25):**
  - Replace:
    ```java
    if (low != high) return low > 0 || after > 0;
    return multiline || high >= THRESHOLD || (after >= 0 && (long) high + after >= THRESHOLD);
    ```
    with:
    ```java
    return low != high && (low > 0 || after > 0);
    ```
- **Why:** Directly implements owner rule ("no Select All until a word/range is already selected") and stops Select All from showing when the entire field is already selected (`low == 0 && after <= 0`).

**File 2:** `app/src/main/java/helium314/keyboard/latin/LatinIME.java`

- **Exact change in `probeContextualSelectAll()` (lines 4341–4371):**
  - Because `ContextualSelectAllPolicy.probeLength(start, end)` now returns `0` whenever `start == end`, the `if (start == end)` branch at lines 4355–4358 (`getTextBeforeCursor` + `hasThreeLines`) is unreachable dead code.
  - Simplify lines 4352–4359 to:
    ```java
    final CharSequence result = connection.getTextAfterCursor(limit, 0);
    if (result != null && result.length() <= limit) {
        after = result.length();
    }
    ```
  - Note: Keep `mSelectAllMultiline` set to `false` (or remove the unused field if clean) and keep all existing `editorGeneration()`, `connection`, `mayOfferContextualSelectAll()`, and `mayUseContextualEditing()` checks intact.

**File 3:** `app/src/test/java/helium314/keyboard/latin/ContextualSelectAllPolicyTest.java`

- **Exact change:** Update the assertions to verify the new contract:
  1. Collapsed carets NEVER offer Select All and NEVER schedule an IPC probe:
     - `assertFalse(ContextualSelectAllPolicy.shouldOffer(0, 0, 0));`
     - `assertFalse(ContextualSelectAllPolicy.shouldOffer(119, 119, -1));`
     - `assertFalse(ContextualSelectAllPolicy.shouldOffer(120, 120, -1));`
     - `assertFalse(ContextualSelectAllPolicy.shouldOffer(10, 10, 110));`
     - `assertFalse(ContextualSelectAllPolicy.shouldOffer(7, 7, 6, true));`
     - `assertEquals(0, ContextualSelectAllPolicy.probeLength(10, 10));`
     - `assertEquals(0, ContextualSelectAllPolicy.probeLength(120, 120));`
  2. Invalid negative offsets return `false`:
     - `assertFalse(ContextualSelectAllPolicy.shouldOffer(-1, 100, 120));`
  3. Partial selection offers Select All; full selection does not:
     - `assertFalse(ContextualSelectAllPolicy.shouldOffer(0, 200, 0));`
     - `assertFalse(ContextualSelectAllPolicy.shouldOffer(0, 200, -1));`
     - `assertTrue(ContextualSelectAllPolicy.shouldOffer(0, 200, 1));`
     - `assertTrue(ContextualSelectAllPolicy.shouldOffer(200, 4, -1));`
     - `assertEquals(1, ContextualSelectAllPolicy.probeLength(0, 200));`
     - `assertEquals(0, ContextualSelectAllPolicy.probeLength(4, 200));`

**Leave untouched:**
- `ContextualSelectAllPolicy.hasThreeLines` (keep method so nothing else breaks, or keep its unit test lines 18–19 passing).
- Toolbar `SELECT_ALL` key (`ToolbarUtils.kt`) — user only asked about the automatic suggestion-strip button.

---

### Task T2 — Move Emoji & Multiple-Emoji Suggestions to the Right Side

**File 1:** `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt`

- **Exact change at lines 1021–1023:**
  Replace:
  ```kotlin
  // The group occupies the physical left region, including on RTL layouts.
  private fun emojiSlot(): Int =
      if (suggestionsStrip.layoutDirection == View.LAYOUT_DIRECTION_RTL) 2 else 0
  ```
  With:
  ```kotlin
  // The group occupies the physical right region, including on RTL layouts.
  private fun emojiSlot(): Int =
      if (suggestionsStrip.layoutDirection == View.LAYOUT_DIRECTION_RTL) 0 else 2
  ```
- **Verify automatically handled interactions (DO NOT rewrite these):**
  - `hasAttachedPredictionSlots()` (line 1018) uses `emojiSlot()` automatically.
  - `refreshContextEmojiRegion()` (lines 1191, 1204, 1237, 1246) uses `emojiSlot()` automatically for mounting, removal, width, and divider updates.
  - `obtainEmojiRegion()` (line 1157) uses `emojiSlot()` automatically for glyph check.
  - `setPredictionAccessoryMargins()` (lines 355–363) already posts `refreshEmojiWidth` when `marginEnd` changes, so if a compact accessory (like Select All after selecting text) occupies the trailing edge, the emoji region automatically recalculates its width from `measuredPredictionWidth(stripView)`.
  - `tools/test_offline_voice_contract.py:150-151` stays green because `setAccessoryMargin` is untouched.

**File 2:** `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripLayoutHelper.java`

- **Exact change in `prioritizeEmojiSideSuggestions()` (lines 374–385):**
  Currently:
  ```java
  final ArrayList<Integer> sideSlotIndices = new ArrayList<>(2);
  for (int position = 0; position < mSuggestionsCountInStrip; position++) {
      if (position == mCenterPositionInStrip) {
          continue;
      }
      ...
  ```
  Change loop direction so the **right/trailing** side slot (`mSuggestionsCountInStrip - 1`, i.e., `2`) is populated **before** slot `0` (left):
  ```java
  final ArrayList<Integer> sideSlotIndices = new ArrayList<>(2);
  for (int position = mSuggestionsCountInStrip - 1; position >= 0; position--) {
      if (position == mCenterPositionInStrip) {
          continue;
      }
      for (int i = 0; i < original.size(); i++) {
          if (getPositionInSuggestionStrip(i, original) == position) {
              sideSlotIndices.add(i);
              break;
          }
      }
  }
  ```
- **Why:** When `mEmojiStripEvaluated` is `false` (fallback path with multiple decoder-emitted emojis), the highest-ranked emoji now goes to the right side slot (`2`) instead of the left side slot (`0`).
- **Do NOT change** `getPositionInSuggestionStrip()` (lines 277–315) — that controls normal word-slot ordering, not emoji-only placement.

---

### Task T3 — Instagram / Spurious-Selection Suggestion Recovery

**File 1:** `app/src/main/java/helium314/keyboard/latin/LatinIME.java`

- **Exact change in `settleExternalHostEdit()` (lines 4740–4744):**
  Replace:
  ```java
  private void settleExternalHostEdit() {
      if (mSuggestionOrigin.settleHostEdit(android.os.SystemClock.uptimeMillis())
              && !mIsDestroyed && isInputViewShown())
          mHandler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_PREDICTION);
  }
  ```
  With:
  ```java
  private void settleExternalHostEdit() {
      if (mSuggestionOrigin.settleHostEdit(android.os.SystemClock.uptimeMillis())
              && !mIsDestroyed && isInputViewShown()) {
          final int style = (mInputLogic.isComposingWord()
                  || mInputLogic.mConnection.isCursorTouchingWord(
                          mSettings.getCurrent().mSpacingAndPunctuations, false))
                  ? SuggestedWords.INPUT_STYLE_TYPING
                  : SuggestedWords.INPUT_STYLE_PREDICTION;
          mHandler.postUpdateSuggestionStrip(style);
      }
  }
  ```
- **Wait — double-check method visibility before editing!**
  - Check whether `mInputLogic.isComposingWord()` exists (or use `mInputLogic.getComposingLength() > 0`, which is already used at `LatinIME.java:4645` and `4659`).
  - Check null-safety of `mSettings.getCurrent()` before reading `mSpacingAndPunctuations`:
    ```java
    final SettingsValues values = mSettings.getCurrent();
    final int style = (mInputLogic.getComposingLength() > 0
            || (values != null && mInputLogic.mConnection.isCursorTouchingWord(
                    values.mSpacingAndPunctuations, false)))
            ? SuggestedWords.INPUT_STYLE_TYPING
            : SuggestedWords.INPUT_STYLE_PREDICTION;
    mHandler.postUpdateSuggestionStrip(style);
    ```
- **Why:** If Instagram (or any React Native / custom `EditText` host) emits an unexpected `onUpdateSelection` while the user is typing a word, `mSuggestionOrigin` suppresses predictions for 500–2400ms and clears composing candidates. Previously, when suppression expired, `settleExternalHostEdit()` posted `INPUT_STYLE_PREDICTION`, which **bypasses** `requestRecoveredPrefix()` (`InputLogic.java:3529-3535`). Using `INPUT_STYLE_TYPING` when composing or touching a word lets `performUpdateSuggestionStripAsync()` recover the live prefix automatically without touching any edit!

**File 2:** `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java`

- **Exact change in `requestRecoveredPrefix()` (lines 3320–3323):**
  - Currently returns silently when `readRecoverablePrefix(values, script)` returns `null`.
  - Record an existing bounded `PredictionTrace.stage(...)` event (e.g., `NO_DEMAND` or existing stage enum — **do NOT invent strings or log editor text!**) when `word == null`, so if Instagram still fails on-device, **Report an issue → Capture next typing problem** immediately tells us whether `readRecoverablePrefix` rejected the host cursor/boundary.
- **Verify:** Do NOT relax `readRecoverablePrefix`'s safety checks (`SDK_INT >= 31`, `absoluteRangeMatches`, `RecoveredPrefixPolicy.validToken`, `knownBoundary`, `right` check, or `mayUseContextualEditing()`). Those protect against corrupting text on ambiguous host editors.

---

### Task T4 — Cumulative Release Notes (`docs/releases/notes.json`)

In the **same commit** as T1–T3, prepend these entries to `changes` in `docs/releases/notes.json` (and keep prior unpublished-since-v1.0.602 entries intact — actually, since `v1.0.602` is the latest signed release and `5f6eda8` was docs-only, update `summary` and prepend the 3 new entries):

```json
{
  "title": "Contextual Select All",
  "detail": "Offer the automatic Select All strip action only when text is already selected with unselected characters remaining, removing the idle cursor text probe."
},
{
  "title": "Emoji suggestion placement",
  "detail": "Display contextual and multiple emoji suggestions on the physical right side of the suggestion strip instead of the left."
},
{
  "title": "Typing prediction recovery",
  "detail": "Request typing-style prefix recovery after inferred host-edit suppression settles while the cursor is composing or touching a word."
}
```

---

### Task T5 — Tests & Verification Gate Checklist

1. **Before pushing:**
   - Check `gh run list --limit 5` — confirm no active `brrBoard Obtainium Release` run.
   - Check `git diff --check` (no trailing whitespace / conflict markers).
   - Check `python3 -m json.tool docs/releases/notes.json > /dev/null`.
   - Check `python3 -m unittest discover -s tools/tests -p 'test_app_profile_privacy_contract.py' -v` (if python tests run locally).
   - Check `python3 -m unittest tools/test_offline_voice_contract.py -v` (ensures `setAccessoryMargin` contract is intact).
2. **Add/update unit tests (keep them minimal & deterministic):**
   - `app/src/test/java/helium314/keyboard/latin/ContextualSelectAllPolicyTest.java` (Task T1).
   - Add a small test in `app/src/test/java/helium314/keyboard/latin/suggestions/` (or extend an existing `SuggestionStripLayoutHelper` test) verifying `prioritizeEmojiSideSuggestions` fills the trailing slot (`2`) before the leading slot (`0`) when multiple decoder emojis are present.
3. **Commit & push to `main`:**
   - Single coherent commit on `main` (exact-parent non-force fast-forward).
   - Commit message example: `fix: refine Select All trigger, right-side emoji strip, and edit-settle recovery`
4. **Poll GitHub Actions directly until finished:**
   - Poll the triggered `brrBoard Obtainium Release` run until completion.
   - Required green jobs: `preflight`, both `verify` lanes (`true` and `false`), installed-IME functional job, paired performance jobs, builds, shared verdict, and publisher verification.
   - If any test fails (e.g., an existing test still expecting left-side emoji slot `0` or collapsed-caret Select All), inspect the exact failed log, fix the test assertion or bug in one follow-up commit (still within the batch), and re-verify.
5. **Confirm published APK & report back:**
   - Verify the new signed release tag `v1.0.<run>` exists, is non-draft/non-prerelease, and has downloadable ARM64/universal APK assets matching the exact SHA.

---

## 3. On-Device Verification Recipe (For Owner After Install)

CI cannot prove physical Instagram behavior or visual layout. After installing the new release:

1. **Select All check:** Open any notes/chat app, type >150 characters or 4 lines without selecting text → confirm **no** Select All button appears. Now long-press to select one word → confirm **Select All** appears. Select everything → confirm **Select All** disappears.
2. **Emoji placement check:** Type a message word that triggers single or multiple contextual emojis (e.g., `haha`, `love`, `happy`) → confirm the emoji(s) appear on the **right** side of the suggestion strip, with words on the left/center.
3. **Instagram check:** Open Instagram DM / comment draft (unsent) and type a known prefix like `hel` or `tom`.
   - If suggestions work: done!
   - If suggestions **still** do not appear: go to **brrBoard Settings → Report an issue → Capture next typing problem**, switch straight back to Instagram, type 4–5 letters in the DM/comment box, return to Settings, tap **Copy full report**, and share that safe content-free report (or check **Settings → Apps → Instagram → Suggestions → Always show when possible → Save**).
