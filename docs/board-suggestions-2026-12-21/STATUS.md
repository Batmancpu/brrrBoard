# Execution ledger

Baseline main `0335f2eac`. Latest observed signed release v1.0.566, run 50517376047.

Local work is a candidate until exact-source CI passes. Pending entries retain the directive’s full acceptance criteria. Physical app, accessibility, performance and upgrade evidence is unavailable in this environment.

| ID | State | Red evidence / changed symbol | Test or evidence | SHA/run | Remaining limitation |
|---|---|---|---|---|---|
| A01 | reproduced | Live main 0335f2eac; v1.0.566; no active runs in latest listing | Git and GitHub metadata | local | Exact-source CI or acceptance pending |
| A02 | reproduced | Execution ledger created | Source inspection | local | Exact-source CI or acceptance pending |
| A03 | pending | Run git ls-files for every basename in this plan. Trace every caller of needsToLookupSuggestions, isSuggestionsEnabledPerUser | Not yet verified | — | Full criterion pending |
| A04 | pending | Trace settings registration through search, workspace, About, deep links, restore, translated labels and tests. Locate every  | Not yet verified | — | Full criterion pending |
| A05 | pending | Build a test-only editor host beside BrainEditorDeviceTest with plain EditText, custom InputConnectionWrapper and a local Web | Not yet verified | — | Full criterion pending |
| A06 | pending | Choose three deterministic prefixes with at least two known dictionary candidates on the installed test subtype. Freeze a fak | Not yet verified | — | Full criterion pending |
| A07 | pending | Establish plain multiline positive and password negative controls. Send actual IME key touches. Assert text integrity, altern | Not yet verified | — | Full criterion pending |
| A08 | pending | Run each H fixture on baseline. Save first differing stage per failure. Where baseline passes, retain as regression protectio | Not yet verified | — | Full criterion pending |
| A09 | pending | If authorized physical access exists, reproduce before changing defaults. Use local unsent drafts and the B capture. Otherwis | Not yet verified | — | Full criterion pending |
| B01 | pending | Extend PredictionDiagnostics.java with finite enums for event, stage, reason, field class, request kind and row owner. No arb | Not yet verified | — | Full criterion pending |
| B02 | pending | Assign RAM-only rolling session slots, demand ordinals and view generation. Reset on process death. Never export package, fie | Not yet verified | — | Full criterion pending |
| B03 | pending | Coalesce consecutive identical boundary events into one count. Retain reason counts for start, restart, view replacement, hid | Not yet verified | — | Full criterion pending |
| B04 | pending | Keep up to eight ordinary session summaries and four recent failed demands in RAM for at most ten minutes. Store counts, late | Not yet verified | — | Full criterion pending |
| B05 | pending | Add optional **Capture next typing problem** inside Report an issue. Explain that it watches the next eligible non-settings e | Not yet verified | — | Full criterion pending |
| B06 | pending | Snapshot safe classification once per eligible session. Include masked flag booleans, action family, restart status, effectiv | Not yet verified | — | Full criterion pending |
| B07 | pending | Mark demand creation at real manual typing, swipe completion, settled own dictation and next-word boundary. Record batch-acti | Not yet verified | — | Full criterion pending |
| B08 | pending | In InputLogic record queued, superseded, started, computed, query-failed, empty, prefix-only, alternatives, stale-reason and  | Not yet verified | — | Full criterion pending |
| B09 | pending | At LatinIME and SuggestionStripView distinguish setter invoked, declined by owner, hidden, detached, awaiting layout, no usab | Not yet verified | — | Full criterion pending |
| B10 | pending | Add one terminal classification per settled demand. Resolve on success, cancellation, invalidation or next observation of exp | Not yet verified | — | Full criterion pending |
| B11 | pending | Simulate 100 redundant boundaries, an owner change, late callback and Settings entry. Verify the pinned failure survives ordi | Not yet verified | — | Full criterion pending |
| B12 | pending | Use that classification to choose the fix. Policy denied goes to C, no demand or stale to D, delivered but invisible to E, em | Not yet verified | — | Full criterion pending |
| C01 | pending | Add table-driven tests first in PredictionAvailabilityPolicyTest, BrContextPolicyTest and AppProfilePolicyTest. Include confl | Not yet verified | — | Full criterion pending |
| C02 | fixed-local | AppProfileStore.Profile compatibility field and canonical encoding | AppProfilePolicyTest extended; Android execution pending | local | Exact-source CI or acceptance pending |
| C03 | fixed-local | Named profile decoding and conservative force handling | AppProfilePolicyTest extended; persistence integration pending | local | Exact-source CI or acceptance pending |
| C04 | pending | Retain existing Keystore protection, bounds, atomic replacement, profile revision and CE/no-backup policy. Verify a v566 encr | Not yet verified | — | Full criterion pending |
| C05 | fixed-local | Four radio choices in AppProfileControls | Visual acceptance pending | local | Exact-source CI or acceptance pending |
| C06 | pending | Show effective choice and limitations before Save. Provide reset to inherit without resetting any other property. In the glob | Not yet verified | — | Full criterion pending |
| C07 | pending | Use BrContextPolicy as the sole classifier. Add fixtures for Message, Add a comment, Write a caption, reply, Edit message, ge | Not yet verified | — | Full criterion pending |
| C08 | fixed-local | PredictionAvailabilityPolicy.compatibilityOverride | Table-driven unit test added; execution pending | local | Exact-source CI or acceptance pending |
| C09 | fixed-local | Respect search hints before global override | Table test covers compatibility; full matrix pending | local | Exact-source CI or acceptance pending |
| C10 | pending | Audit AUTO_COMPLETE separately from NO_SUGGESTIONS. If host completions actually own the row, preserve them. For a flag alone | Not yet verified | — | Full criterion pending |
| C11 | pending | Reload decisions on app/profile revision, field semantics, subtype, unlock, preference and same-app restart changes. Invalida | Not yet verified | — | Full criterion pending |
| C12 | pending | Test app A Always, B inherit, C Off and two fields in A switching chat → login → chat. Confirm B remains default and A’s logi | Not yet verified | — | Full criterion pending |
| D01 | pending | Trace LatinIME.onStartInputInternal, onStartInputViewInternal, editor generation, InputAttributes.isSameInputType and setting | Not yet verified | — | Full criterion pending |
| D02 | pending | Compare wrapped rich editor callbacks with plain editor callbacks. Check selection echo, rejected composing spans, restart af | Not yet verified | — | Full criterion pending |
| D03 | pending | Keep only a content-free pending-demand marker scoped to current editor, request, settings revision and view. Recompute from  | Not yet verified | — | Full criterion pending |
| D04 | pending | Audit every early return in performUpdateSuggestionStripAsync and canRefreshVisiblePredictions. Classify permanent denial vs  | Not yet verified | — | Full criterion pending |
| D05 | pending | Wire missing wakeups from dictionary initialized, input view shown/attached, owner dismissed, panel closed, batch finished, b | Not yet verified | — | Full criterion pending |
| D06 | pending | Check own dictation and inferred external speech separately. Real manual letter or swipe must lift stale inferred suppression | Not yet verified | — | Full criterion pending |
| D07 | pending | Test restart wiping the composing word. Prefer current WordComposer.snapshotForSuggestions. If lost in otherwise eligible ord | Not yet verified | — | Full criterion pending |
| D08 | pending | When recovery is necessary, reuse existing tokenizer and word limit, respect surrogate pairs, graphemes, apostrophes and mixe | Not yet verified | — | Full criterion pending |
| D09 | pending | Route a verified recovered prefix through the existing suggestion engine with a transient snapshot, no learning or automatic  | Not yet verified | — | Full criterion pending |
| D10 | pending | Require the same editor, serial, settings, selection and current prefix at delivery. Keep SuggestionDeliveryPolicy strict. Gi | Not yet verified | — | Full criterion pending |
| D11 | pending | On tap verify the live range again before using existing atomic replacement and undo. If verification fails, dismiss and refr | Not yet verified | — | Full criterion pending |
| D12 | pending | Keep refreshPendingCorrectionBeforeCommit separate. A preview cannot become an implicit autocorrection. Test space, punctuati | Not yet verified | — | Full criterion pending |
| D13 | pending | Inject a decoder callback arriving after timeout, after view rotation and after private entry. Assert no current word overwri | Not yet verified | — | Full criterion pending |
| E01 | pending | Follow a delivered candidate through LatinIME, KeyboardSwitcher, SuggestionStripRestorePolicy, SuggestionStripView.setSuggest | Not yet verified | — | Full criterion pending |
| E02 | fixed-local | Manual typing compacts ordinary clipboard accessory | Device interaction pending | local | Exact-source CI or acceptance pending |
| E03 | pending | Distinguish provider request, response, inflation, attached usable view and dismissal. Respect Android requests before startI | Not yet verified | — | Full criterion pending |
| E04 | pending | For a live eligible row with missing view or zero width, register one cancellable next-layout check scoped to the view. Disca | Not yet verified | — | Full criterion pending |
| E05 | fixed-local | Pre-draw clipping and ancestor visibility sampled | Slot and touch proof pending | local | Exact-source CI or acceptance pending |
| E06 | pending | Check delayed empty clears against the latest demand. Ensure stale empties cannot erase newer words. Revoke targets immediate | Not yet verified | — | Full criterion pending |
| E07 | pending | Restore ordinary row on live return from emoji, clipboard, toolbar, voice and external completion dismissal. Preserve origina | Not yet verified | — | Full criterion pending |
| E08 | pending | Assert at least one genuinely different candidate is visible for each seeded prefix, tap each slot in separate trials and ver | Not yet verified | — | Full criterion pending |
| F01 | fixed-local | ReportSnapshot canonical text and end marker | Section status and byte tests pending | local | Exact-source CI or acceptance pending |
| F02 | fixed-local | Existing bounded section runner with preparation timeout | Cancellation and fault injection pending | local | Exact-source CI or acceptance pending |
| F03 | pending | Inventory every v4 section against the table below and every separate diagnostics screen from A04. Add unit fixtures for each | Not yet verified | — | Full criterion pending |
| F04 | pending | Use an allowlisted writer with typed enums, booleans, bounded numeric fields and build metadata. Validate outputs before prev | Not yet verified | — | Full criterion pending |
| F05 | pending | Produce a short first-screen summary of the last unresolved stage, useful next action, snapshot completeness and coverage. Se | Not yet verified | — | Full criterion pending |
| F06 | pending | Retain chronological event ordering but compress unchanged transition geometry into initial state plus changes and per-frame  | Not yet verified | — | Full criterion pending |
| F07 | fixed-local | Existing model health retained | Verified/idle distinction pending | local | Exact-source CI or acceptance pending |
| F08 | pending | Use one model snapshot for detailed health and voice summary. Test cold process, Full first start, prepared Light, missing Li | Not yet verified | — | Full criterion pending |
| F09 | fixed-local | Existing blur section retained | Hidden-state refinement pending | local | Exact-source CI or acceptance pending |
| F10 | pending | Keep crash type and a bounded set of safe code frames, prioritizing first approved app frame and cause where available. Inclu | Not yet verified | — | Full criterion pending |
| F11 | pending | Label historical exits by platform reason and age separately, retain numeric fallback for unknown codes. Keep low-memory snap | Not yet verified | — | Full criterion pending |
| F12 | pending | Inspect any previous Save log path. Retire raw export from user-facing troubleshooting and offer only allowlisted event count | Not yet verified | — | Full criterion pending |
| F13 | fixed-local | One snapshot shared across actions | Transport tests pending | local | Exact-source CI or acceptance pending |
| F14 | pending | Inject failures, timeout, cancellation, corrupted counters, huge transition histories and hostile strings into every collecto | Not yet verified | — | Full criterion pending |
| G01 | fixed-local | ReportIssueScreen replaces troubleshooting route | Navigation tests pending | local | Exact-source CI or acceptance pending |
| G02 | fixed-local | About and legacy routes point to report screen | Search and Back tests pending | local | Exact-source CI or acceptance pending |
| G03 | fixed-local | Report actions and preview implemented | Accessibility tests pending | local | Exact-source CI or acceptance pending |
| G04 | fixed-local | Process-local snapshot state and handle | Rotation and process-death tests pending | local | Exact-source CI or acceptance pending |
| G05 | fixed-local | SafeDiagnosticCopy capacity and clipboard guard | History admission tests pending | local | Exact-source CI or acceptance pending |
| G06 | fixed-local | DiagnosticExportActivity streams selected snapshot | Provider failure tests pending | local | Exact-source CI or acceptance pending |
| G07 | fixed-local | Dedicated DiagnosticFileProvider and cache directory | Grant instrumentation pending | local | Exact-source CI or acceptance pending |
| G08 | fixed-local | Bounded cleanup on access and delayed revocation | Receiver and restart tests pending | local | Exact-source CI or acceptance pending |
| G09 | fixed-local | Explicit disclosure and fixed public issue template | Browser handoff tests pending | local | Exact-source CI or acceptance pending |
| G10 | fixed-local | Explicit actions and no added network permission | Manifest and cancellation checks pending | local | Exact-source CI or acceptance pending |
| G11 | pending | Add localized resources and accessibility tests for long action labels, 200% text, screen reader order, progress announcement | Not yet verified | — | Full criterion pending |
| H21 | pending | Extend existing PredictionAvailabilityPolicyTest, BrContextPolicyTest, InputAttributesRestartTest, AppProfilePolicyTest and E | Not yet verified | — | Full criterion pending |
| H22 | pending | Extend PredictionRequestRecoveryTest, SuggestionDeliveryPolicyTest, SuggestionPrefixPreviewTest, StartupSuggestionPolicyTest, | Not yet verified | — | Full criterion pending |
| H23 | pending | Extend SuggestionStripRestorePolicyTest, SuggestionStripVisualPolicyTest and installed-IME tests. Deliberately hide or clip a | Not yet verified | — | Full criterion pending |
| H24 | pending | Extend PredictionDiagnosticsTest, DiagnosticSectionRunnerTest, DiagnosticExportFormatTest, DiagnosticReportPresenterTest, Saf | Not yet verified | — | Full criterion pending |
| H25 | pending | Add instrumentation for SAF, a fake read-only share recipient, unauthorized sibling file, denied write, expired grant and a c | Not yet verified | — | Full criterion pending |
| H26 | pending | Run at least 20 settled repetitions per supported synthetic positive fixture and 100 rapid alternating editor switches. Requi | Not yet verified | — | Full criterion pending |
| H27 | pending | Physical recipe for each available messaging host. Use a disposable unsent draft, default profile, type a known prefix slowly | Not yet verified | — | Full criterion pending |
| H28 | pending | If a host still fails, capture one isolated session with B05, return to Settings, read first unresolved stage, reproduce the  | Not yet verified | — | Full criterion pending |
| I01 | pending | Locate PerformanceDay.keyTransaction callers. Document start/end, exclusions and thread. Measure dispatch separately from vis | Not yet verified | — | Full criterion pending |
| I02 | pending | In a controlled test build sample input handling, editor IPC, composing, prediction enqueue, decoder, UI bind, layout and dra | Not yet verified | — | Full criterion pending |
| I03 | pending | Replay the same typing, search, rapid delete, swipe and owner-switch workload on baseline and candidate with same subtype, di | Not yet verified | — | Full criterion pending |
| I04 | pending | Compare p50/p95/p99, over-8/16/32 rates, queue depth, recovery count and CPU per visible minute. Predeclare noise from repeat | Not yet verified | — | Full criterion pending |
| I05 | pending | Separate visible idle, active typing, hidden idle and post-voice release. Account for observation gaps and process restarts.  | Not yet verified | — | Full criterion pending |
| I06 | pending | Measure memory before first use, after emoji, after voice, after release and after repeated cycles. Compare PSS, managed heap | Not yet verified | — | Full criterion pending |
| I07 | pending | For emoji measure trigger to commit, commit to overlay, first draw, second draw and release separately. Split cold and warm e | Not yet verified | — | Full criterion pending |
| I08 | pending | Trace layout request origins during exit when measure count increases with unchanged root size. Compare diagnostics enabled/d | Not yet verified | — | Full criterion pending |
| I09 | pending | Use available frame timing or local system traces for missed deadlines. Compare like-for-like movement and recording conditio | Not yet verified | — | Full criterion pending |
| I10 | pending | Fix only proven redundant remeasure, allocations or duplicate callbacks. Preserve blur radius, artwork, motion duration, qual | Not yet verified | — | Full criterion pending |
| I11 | pending | Reproduce the historical bounds exception only through controlled stress on editor switching, accessory churn, result replace | Not yet verified | — | Full criterion pending |
| I12 | pending | Verify hidden blur diagnostics become “inactive at capture” while retaining allowed last visible evidence. Test frosted on/of | Not yet verified | — | Full criterion pending |
| I13 | pending | Record unresolved physical metrics, swipe accuracy, emoji opportunity coverage, spellchecker activation and clipboard behavio | Not yet verified | — | Full criterion pending |
| J01 | pending | At each stage run focused tests, then run the workflow's full `./gradlew --no-daemon --stacktrace testRunTests` in its requir | Not yet verified | — | Full criterion pending |
| J02 | pending | Check source guards for obsolete row keys before refactoring. Replace superseded UI expectations with stronger one-entry, act | Not yet verified | — | Full criterion pending |
| J03 | pending | Run installed-IME functional and paired performance jobs. Include a real tap and editor receipt, not just logs. No local SDK  | Not yet verified | — | Full criterion pending |
| J04 | pending | Verify in-place upgrade from the prior production build with synthetic encrypted profiles and clipboard pins, dictionaries, c | Not yet verified | — | Full criterion pending |
| J05 | fixed-local | Release notes updated with candidate changes | Diff check passed; publication pending | local | Exact-source CI or acceptance pending |
| J06 | pending | Push only reviewed coherent changes to main on the verified parent. Follow the exact SHA through .github/workflows/obtainium- | Not yet verified | — | Full criterion pending |
| J07 | pending | Verify published Full and Light ARM64 and universal assets against workflow outputs, downloads, sizes, SHA-256, pinned signer | Not yet verified | — | Full criterion pending |
| J08 | pending | Record exact commit, run, test counts, failure repairs, release URLs, before/after metrics, unverified hosts and residual ris | Not yet verified | — | Full criterion pending |
| J09 | pending | On regression disable only the newly introduced fallback path via profile reset or a forward corrective patch. Preserve encry | Not yet verified | — | Full criterion pending |

## CI repair

[Run 50732361075](https://github.com/Batmancpu/brrrBoard/actions/runs/50732361075) stopped at preflight because the offline storage consumer inventory changed. Reviewed the clipboard and profile readers and the new diagnostic-only cache provider, then regenerated the inventory and graph. The existing graph gate marks lightweight publication ineligible for this change. No signed asset was published by that attempt.

[Run 50732676866](https://github.com/Batmancpu/brrrBoard/actions/runs/50732676866) passed preflight but failed Kotlin compilation because the About refactor removed the project-keys declaration. Restored that declaration. Remaining compilation and device gates await the next run.

[Run 50734108970](https://github.com/Batmancpu/brrrBoard/actions/runs/50734108970) compiled the universal build but both verification lanes rejected the obsolete About-screen performance-copy assertion. Replaced it with checks for the unified screen, canonical snapshot, complete performance report and absence of raw log export. Local follow-up also captures blur state on the UI thread, compresses transition geometry and adds process-scoped dispatch histogram bounds. Device measurements remain unavailable.

Run 50734108970 completed with functional and performance emulator lanes passing, and both Android builds passing. The shared verdict rejected the obsolete source check and skipped publication. The replacement source check and diagnostic follow-up require a new exact-source run.
