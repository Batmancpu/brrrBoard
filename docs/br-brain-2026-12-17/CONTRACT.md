# Shared contract · Every batch

[Execution order](README.md) · [Test recipes](FIXTURES.md) · [Delivery](RELEASE.md)

## A. Locate the existing ownership boundaries

All module paths below are under `app/src/main/java/helium314/keyboard/`. Use the matching `app/src/test/java` and `app/src/androidTest/java` packages. A proposed name means a new small seam only where no existing seam fits.

| Owner | Keep its authority | Change at the boundary |
|---|---|---|
| [BrContextPolicy.kt L17](../../app/src/main/java/helium314/keyboard/latin/brain/BrContextPolicy.kt#L17), [SettingsValues.java L215](../../app/src/main/java/helium314/keyboard/latin/settings/SettingsValues.java#L215), [BrSuggestionBrain.java L44](../../app/src/main/java/helium314/keyboard/latin/brain/BrSuggestionBrain.java#L44) | Field classification, settings resolution, privacy eligibility | Snapshot separate capabilities once per request. Never infer permission from the visibility of a chip. |
| [LatinIME.java L3734](../../app/src/main/java/helium314/keyboard/latin/LatinIME.java#L3734), [InputLogic.java L947](../../app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java#L947), [SuggestionDeliveryPolicy.java](../../app/src/main/java/helium314/keyboard/latin/inputlogic/SuggestionDeliveryPolicy.java) | Live editor, selection, lifecycles, delivery and commit | One per-IME session. Validate at request, delivery, activation and feedback. |
| [Suggest.kt L227](../../app/src/main/java/helium314/keyboard/latin/Suggest.kt#L227), [SuggestedWords.java L134](../../app/src/main/java/helium314/keyboard/latin/SuggestedWords.java#L134), [DictionaryFacilitatorImpl.kt L679](../../app/src/main/java/helium314/keyboard/latin/DictionaryFacilitatorImpl.kt#L679) | Actual candidates, pinned actions, native score semantics | Pass source and rank type through the decision. Never merge scores on incompatible scales. |
| [SuggestionStripView.kt L1281](../../app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt#L1281), [SuggestionStripLayoutHelper.java L247](../../app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripLayoutHelper.java#L247) | Presentation, focus, hit targets and overflow | Choose from the final legal visible candidates. Keep original candidate identity through every view reuse. |
| [OfflineBoardDictation.kt L319](../../app/src/main/java/helium314/keyboard/latin/OfflineBoardDictation.kt#L319), [PrivateVoiceStreamingPipeline.kt L300](../../app/src/main/java/helium314/keyboard/latin/voice/PrivateVoiceStreamingPipeline.kt#L300) | Audio, draft, completion and recovery | Only a settled result can start ordinary continuation. Keep all audio and recovery data out of the ranking layer. |

### B. Common API sketch

Use the current static `BrSuggestionBrain` as the public boundary and a small instance owned by `InputLogic` or `LatinIME` for editor state. Do not introduce a second IME, global event bus, service locator or new executor per feature. Keep Java-facing methods static or `@JvmStatic` where needed. Avoid Kotlin default-argument assumptions at Java call sites. The following names indicate responsibilities, not required ABI.

```kotlin
enum class Origin { TAP, SWIPE, MANUAL_PICK, EMOJI, OWN_VOICE_FINAL,
    VOICE_PARTIAL, RECOVERY, EXTERNAL, PASTE, EXPLICIT_FIX }
enum class Evidence { UNCONFIRMED, KEPT, VERIFIED_REVERT, CANCELLED }
enum class RankKind { NATIVE, ORDINAL, RULE }
data class Stamp(val editorEpoch: Long, val request: Long,
    val policyEpoch: Long, val layoutId: Int, val start: Int, val end: Int)
data class Rights(val ordinary: Boolean, val context: Boolean,
    val correct: Boolean, val personalize: Boolean, val emoji: Boolean,
    val recall: Boolean, val explicitFix: Boolean)
```

Adapt or reuse existing snapshots. The stamp must be content-free. Retain editor and connection identity only in an owner-confined guard. Never export them or access a live view from a worker. Do not serialize a stamp, suggestion, word, transient receipt or input context. Do not create auto-generated printable representations of text-bearing state. Use one cheap generation increment at privacy, reset and preference boundaries. A genuine selection or text edit invalidates old requests. A verified rejection can survive an unrelated normal key. An asynchronous feedback write needs the same privacy/reset epoch and a proven outcome, not the exact pre-edit cursor after the write.

### C. Eligibility and events

1. Start with current settings, `mBrContext`, `mNoLearning`, virtual keyboard state, app/temporary privacy choice and existing protected policies. Take their intersection for additional learning. Respect secure app, vault and device lock rules. If metadata is missing or contradictory, skip optional processing. Do not suppress baseline typing, provider UI or necessary editor calls.
2. Separate the following permissions. “Allowed” means only where existing flags and field policies permit.

| Case | Presentation | Learning and retention |
|---|---|---|
| Eligible ordinary chat or prose | Current correction, suggestions, relevant emoji, explicit Fix | Confirmed allowed effects only, including explicit opt-outs |
| Learning off, incognito, locked, protected, password, PIN, OTP, secure app or private vault | Preserve required baseline, system and existing special actions. No added contextual read, recall, adaptive emoji or Fix. | No new history, unlearning, diagnostics, adaptive touch, app feedback, swipe pairs, recents, delayed writes or cross-mode caches |
| Search, URL, email address, name, tracking, numeric, code, unknown | Preserve existing contextual layout and ordinary safe search behavior. No added automatic changes, emoji sequence or draft tool. | No new personal signals. Avoid interpreting chat content as search globally. |
| Autofill or editor-provided completion | Provider retains its lifecycle, views and action semantics | No inspection, reranking or learning from provider content |
| Active gesture, held delete, recording, voice recovery, explicit panel or contextual accessory | Respect existing owner and current priority. Release optional targets before handoff. | Never infer rejection from hidden or interrupted suggestions |

3. Keep app-provided action ownership intact. For ordinary content, protect the literal, active correction, recorrection and confirmed recall first. Consider manual alternatives, then optional emoji only if allowed. Existing clipboard, OTP, vault, Smart Snippet, Undo, Redo, Select all, dictation and recovery controls keep priority over optional Fix. No extra row.
4. Capture the minimal context once. Use existing ordinary cache and composer. No new `getTextBeforeCursor`, surrounding-text request, clipboard lookup or binder call per key for optional inference. A deliberate action may perform bounded reads following existing ownership and slow-host checks. A composing word is never treated as stable text until verified.
5. Bind a result only if the captured identity, current settings, layout, mode, serial, selection and composing revision still match. A→B→A is three epochs even when A reuses the same object. Rebind during a press cancels that activation. On release activate the exact captured identity or nothing. Treat keyboard focus and accessibility actions as independent of touch callbacks. Never remap a focused action to a different word.
6. Call the shared invalidation path on real editor change, finish, hide where applicable, lock, incognito, secure mode, clear-history, dictionary reset, subtype/layout swap, permission change and service destruction. Distinguish ordinary request cancellation from clearing confirmed session receipts and from erasing persistent data. Respect pre-existing authorized voice recovery outside this state.
7. Each editor mutation has at most one proposed feedback action per intended store. Duplicate callbacks are harmless. A keyboard tap, a positive boolean from an input connection, a composing span or a timeout alone cannot establish a kept edit. Reject stale writes even after queued decryption, asynchronous preference saves or a reset. No pending task may repopulate a cleared store.

### D. Time and memory

- Bind the best ready result. No polling, network, disk, fresh model load, lock wait, forced GC or added synchronous wait on key dispatch. Keep the existing separator fallback. Use one replaceable optional request for the current edit, not a queue per keystroke. Cancel rather than publish obsolete work.
- Use the existing five-millisecond context limit as a total ceiling for that pass. Target at most two milliseconds of additional optional worker work **within** this limit. Check deadline inside loops and before publication. Do not start or keep a speculative scorer if baseline binding would be held up. Do not apply this budget to required native input, Undo or explicit Fix.
- Keep the current animation and gesture timings. The animation for one result can overlap preparation for the next edit. Freeze selectable results for a given presentation once bound. Never wait 130–145 ms to reveal an answer or replace it because a delayed worker finished. Reduced motion must yield the same decisions.
- Reuse existing pressure evidence at lifecycle or expensive-work boundaries. State may be normal, constrained or active voice. Enter constrained on actual memory/thermal warning or sustained measured misses, immediately suppress speculation. Restore optional work only after sustained healthy evidence at existing events. Do not poll app lists, infer installed games, register new permissions or schedule periodic wakeups. Protect first input, the selected swipe engine, active audio and native release leases.
- Collect fixture-only stage timings and aggregate distributions. In release use existing bounded, content-free diagnostic paths only. Never log raw text, tokens, per-event gestures, coordinates, audio, app IDs, credentials, editor hints, content hashes, stack messages containing user input, clipboard or model outputs. No telemetry. Keep profiler traces limited to authorized synthetic sessions.

### E. Settings are part of the feature

Apply the matching row of the [settings implementation and upgrade checks](SETTINGS.md) in each batch. Verify both the stored setting and the behavior seen in the live IME.

Use [WorkspaceSettings.kt L31](../../app/src/main/java/helium314/keyboard/settings/WorkspaceSettings.kt#L31), [SettingsNavHost.kt L258](../../app/src/main/java/helium314/keyboard/settings/SettingsNavHost.kt#L258), [SettingsHubs.kt L80](../../app/src/main/java/helium314/keyboard/settings/screens/SettingsHubs.kt#L80), [FocusedSettingsScreens.kt L196](../../app/src/main/java/helium314/keyboard/settings/screens/FocusedSettingsScreens.kt#L196), [BrainDashboardScreen.kt L60](../../app/src/main/java/helium314/keyboard/settings/screens/BrainDashboardScreen.kt#L60), [TextCorrectionScreen.kt L249](../../app/src/main/java/helium314/keyboard/settings/screens/TextCorrectionScreen.kt#L249), [GestureTypingScreen.kt L85](../../app/src/main/java/helium314/keyboard/settings/screens/GestureTypingScreen.kt#L85), [SettingsResetManager.kt L18](../../app/src/main/java/helium314/keyboard/settings/SettingsResetManager.kt#L18). Never put protected information on the ordinary dashboard. Existing protected route and reauthorization remain mandatory. Keep familiar names and use string resources. Provide summary text that describes actual behavior. No fake accuracy number, new setup wizard, generic AI master switch, obsolete five-word option or reset of current preferences.

| Row | Ordinary, short description and link | Actual control owner |
|---|---|---|
| B1 | “Learns from corrections you keep.” Link existing correction settings and privacy controls. | Existing correction preset, Backspace reversal, personalized dictionaries, protected detail and reset |
| B2 | “English and Roman Hindi in the same message.” | Advanced intelligence, existing offline context and next-word switches. Keep experimental ContextLM off by default. |
| B3 | “Swipe typing works offline.” Show active engine, optional import and pending restart truthfully. | Gesture Typing, advanced swipe learning and forget |
| B4 | “Emoji suggestions can follow your choices.” | Advanced intelligence, existing Suggest emoji toggle. Inline search and full panel remain independent. |
| B5 | “Offline dictation” with actual model availability, noise mode and batching. | Existing Voice screen, preserve legacy noise choice, explicit external Dictate shortcut and model controls |
| B6 | “Fix text” with “Only when you tap. Review wording changes before applying.” | Advanced intelligence and existing text tools. One optional preference for showing the shortcut. |

Avoid inventing a second home for a toggle. A dashboard link should navigate to the canonical screen. Include settings search aliases, correct destinations, state after Back and process recreation, scoped reset/undo, restore from old preferences, large text, theme contrast and TalkBack. Test [AdvancedSettingsOwnershipTest.kt](../../app/src/test/java/helium314/keyboard/settings/AdvancedSettingsOwnershipTest.kt), `SettingsSearchRankTest`, `SettingsResetScopeTest` and `PrivateSettingsSessionTest`. If removing a stale visual entry, retain reading its stored key or implement a tested reversible migration. No removal of data or existing external engine access.

### F. Storage discipline

Use the established CE/no-backup, purpose-separated, authenticated encryption, worker serialization, atomically replaced files and verified migration routines. Existing [BrainLearningVault.java L29](../../app/src/main/java/helium314/keyboard/latin/brain/BrainLearningVault.java#L29) limits sealed records to 16 KiB. Check the actual serialized bound before encryption. A new aggregate must not evict existing learned records merely to fit a feature. No cleartext fallback, content logs, new backup exposure, private data in APK assets or blanket model purge. An unreadable, locked, corrupt, unsupported or newer store is read-only for this code. Keep its bytes untouched and use a nonpersonal fallback. Test reset while load/save is queued, crash during save and upgrade from prior versions. No app-wide unscoped erase.
