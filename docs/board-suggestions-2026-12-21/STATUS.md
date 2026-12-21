# Execution ledger

Baseline main `0335f2eac`. Latest verified signed release v1.0.602, run 50920919286, exact source 76587539af42cd5fa55389b3a2b9ce9ed7baa773.

Local work is a candidate until exact-source CI passes. Pending entries retain the directive’s full acceptance criteria. Physical app, accessibility, performance and upgrade evidence is unavailable in this environment.

| ID | State | Red evidence / changed symbol | Test or evidence | SHA/run | Remaining limitation |
|---|---|---|---|---|---|
| A01 | reproduced | Live main 0335f2eac; v1.0.566; no active runs in latest listing | Git and GitHub metadata | local | Exact-source CI or acceptance pending |
| A02 | reproduced | Execution ledger created | Source inspection | local | Exact-source CI or acceptance pending |
| A03 | fixed-local | Tracked source inventory and call sites in SOURCE_AUDIT.md | Source inspection | local | Correction-only classification needs review |
| A04 | fixed-local | Traced workspace/search/About registrations, Report an issue routes, SafeDiagnosticCopy, reportText, SAVE_LOG, issue URL and export activity callers in SOURCE_AUDIT.md | Source map audit | 7afb98d6 | Deep-link, translated-label and restoration tests remain unverified |
| A05 | CI-verified | Test-APK-only SyntheticEditorActivity now provides plain EditText, custom InputConnectionWrapper, local network-blocked WebView textarea, flag/action/selection controls, bounded read delay, null reads, composing-span removal, repeated restart and detach/reattach controls | Both unit lanes, functional emulator and all five paired-performance jobs passed, run 50886830184 | 4ff0823d | Fixture controls are CI synthetic hosts; no captured Instagram or WhatsApp EditorInfo is claimed |
| A06 | pending | Choose three deterministic prefixes with at least two known dictionary candidates on the installed test subtype. Freeze a fak | Not yet verified | — | Full criterion pending |
| A07 | fixed-local | Visible slot and actual touch assertions in GestureDeviceTest | 20 trials per prefix and protected controls added | local | New interaction tests await CI |
| A08 | pending | Run each H fixture on baseline. Save first differing stage per failure. Where baseline passes, retain as regression protectio | Not yet verified | — | Full criterion pending |
| A09 | blocked | No physical device access in this session | Hardware unavailable | local | Instagram and WhatsApp require separate physical checks |
| B01 | pending | Extend PredictionDiagnostics.java with finite enums for event, stage, reason, field class, request kind and row owner. No arb | Not yet verified | — | Full criterion pending |
| B02 | pending | Assign RAM-only rolling session slots, demand ordinals and view generation. Reset on process death. Never export package, fie | Not yet verified | — | Full criterion pending |
| B03 | CI-verified | Coalesces adjacent start/restart, view-replaced, hide, finish and app-profile-change boundaries with bounded counts; an intervening diagnostic decision splits groups | PredictionDiagnosticsTest plus both verification lanes and all run gates passed, run 50879912597 | c833bd06 | Protected/locked boundaries are purged under B04 privacy rules and are not retained as counts; no persistent lock reason is exported |
| B04 | CI-verified | Bounded failed-demand summaries and session TTL | PredictionTraceTest passed in both verify lanes, run 50787768402 | 9877339a | Full boundary and lock matrix pending |
| B05 | fixed-local | TypingCapture and ReportIssueScreen | Run 50736895839 verification | befe2030d | Physical capture lifecycle pending |
| B06 | pending | Snapshot safe classification once per eligible session. Include masked flag booleans, action family, restart status, effectiv | Not yet verified | — | Full criterion pending |
| B07 | pending | Mark demand creation at real manual typing, swipe completion, settled own dictation and next-word boundary. Record batch-acti | Not yet verified | — | Full criterion pending |
| B08 | CI-verified | Serial-scoped outcomes and late callbacks | PredictionTraceTest passed in both verify lanes, run 50787768402 | 9877339a | Per-stage queue and UI latency pending |
| B09 | pending | At LatinIME and SuggestionStripView distinguish setter invoked, declined by owner, hidden, detached, awaiting layout, no usab | Not yet verified | — | Full criterion pending |
| B10 | CI-verified | Settle prefix-only results after 250 ms; cancel on newer request | PredictionTraceTest passed in both verify lanes, run 50787768402 | 9877339a | Other terminal reasons pending |
| B11 | CI-verified | Boundary churn, supersession and private purge tests | PredictionTraceTest passed in both verify lanes, run 50787768402 | 9877339a | Allocation measurement pending |
| B12 | pending | Use that classification to choose the fix. Policy denied goes to C, no demand or stale to D, delivered but invisible to E, em | Not yet verified | — | Full criterion pending |
| C01 | CI-verified | Explicit safe ordinary compatibility matrix, messaging and protected-field context fixtures, independent per-app choices, and AUTO_CORRECT with NO_SUGGESTIONS all remain covered | AppProfilePolicyTest, BrContextPolicyTest, PredictionAvailabilityPolicyTest and InputAttributesRestartTest passed in both lanes; runs 50811111574, 50816706819, 50865806340 and 50873301837 | b4b2e4bf, 8d5e6dd, 7afb98d6, 297c8e3a | Physical-host policy acceptance remains H27–H28; corrected words lookup/display behavior is not asserted by this flag-policy test |
| C02 | CI-verified | AppProfileStore compatibility encoding | AppProfilePolicyTest; run 50736895839 | befe2030d | Physical persistence check pending under C04 |
| C03 | fixed-local | Named profile decoding and conservative force handling | AppProfilePolicyTest; run 50736895839 | befe2030d | Import/export and failed-write coverage pending |
| C04 | CI-verified | In addition to AES-GCM tamper, direct-boot, envelope bounds and malformed-input checks, a v1.0.566-schema payload was sealed, authenticated and decoded with all historical sparse choices preserved and the newer Always override defaulted off | AppProfilePolicyTest passed in both lanes, runs 50851980929, 50859819555 and 50893015567 | 628bfda0, 5a0b8218, 452870b6 | This is a schema fixture, not an AndroidKeyStore file migration test; save/remove/restart and atomic replacement fault injection remain |
| C05 | fixed-local | Four radio choices in AppProfileControls | Source inspection and build 50736895839 | befe2030d | Accessibility and physical UI checks pending |
| C06 | CI-verified | Extracted suggestion choice mapping; Inherit clears the per-app Always override and preserves unrelated profile values | AppProfilePolicyTest passed in both verify lanes, run 50798369700 | c6c461ed | Dedicated settings interaction and localization/accessibility matrix pending |
| C07 | CI-verified | BrContextPolicy fixture matrix covers message, comment, caption, reply, edit-message, generic host and username/password/OTP negative controls; package-neutral | BrContextPolicyTest passed in both lanes, run 50811111574 | b4b2e4bf | Real messaging hosts and physical acceptance remain H06–H07/H27–H28 |
| C08 | fixed-local | PredictionAvailabilityPolicy.compatibilityOverride | Table-driven unit test added; execution pending | local | Exact-source CI or acceptance pending |
| C09 | fixed-local | Respect search hints before global override | Table test covers compatibility; full matrix pending | local | Exact-source CI or acceptance pending |
| C10 | CI-verified | Kept AUTO_COMPLETE completion ownership separate from ordinary NO_SUGGESTIONS hint handling; no flag-only completion row is fabricated | InputAttributesRestartTest matrix passed in both lanes, run 50805365287; audited LatinIME.onDisplayCompletions | 7c2c9591 | Actual third-party completion-host acceptance remains part of H04 and physical app checks |
| C11 | CI-verified | Immutable restart snapshot rejects changed hint classification, package, action label and action ID; existing suite covers input/IME flags, field ID/private options, URI hint reclassification and fullscreen transition | InputAttributesRestartTest passed in both lanes, run 50865806340 | 7afb98d6 | Subtype/unlock/preference lifecycle matrix and late-callback invalidation remain |
| C12 | CI-verified | App A Always, app B inherited global Off, app C Off; chat → username/login → chat; direct-boot access fails closed; bounded encrypted-envelope restoration preserves app choices and unrelated values; legacy plaintext cannot grant Always | AppProfilePolicyTest and AppProfileAvailabilityTest passed in both lanes, run 50851980929 | 628bfda0 | Physical messaging-host checks remain H27–H28 |
| D01 | pending | Trace LatinIME.onStartInputInternal, onStartInputViewInternal, editor generation, InputAttributes.isSameInputType and setting | Not yet verified | — | Full criterion pending |
| D02 | pending | Compare wrapped rich editor callbacks with plain editor callbacks. Check selection echo, rejected composing spans, restart af | Not yet verified | — | Full criterion pending |
| D03 | pending | Keep only a content-free pending-demand marker scoped to current editor, request, settings revision and view. Recompute from  | Not yet verified | — | Full criterion pending |
| D04 | pending | Audit every early return in performUpdateSuggestionStripAsync and canRefreshVisiblePredictions. Classify permanent denial vs  | Not yet verified | — | Full criterion pending |
| D05 | pending | Wire missing wakeups from dictionary initialized, input view shown/attached, owner dismissed, panel closed, batch finished, b | Not yet verified | — | Full criterion pending |
| D06 | CI-verified | Preserve explicit board-dictation suppression when a local edit arrives; inferred host speech remains releasable by manual typing or swipe | Both unit lanes, installed-IME functional gate, five paired performance runs, aggregate verdict and all four signed publishers passed; active-board-dictation/manual-input regression included | 76587539 / run 50920919286 | No physical microphone/editor timing evidence; the synthetic host exercise does not capture third-party IME behavior |
| D07 | fixed-local | Read-only bounded recovery when composer is missing | RecoveredPrefixPolicyTest added | local | Installed recovery proof pending |
| D08 | fixed-local | Conservative token and boundary validation | RecoveredPrefixPolicyTest added | local | Host-specific verification pending |
| D09 | fixed-local | Transient composer for read-only decoder query | Source inspection | local | Exact-source CI pending |
| D10 | fixed-local | Editor, serial, settings, connection and cursor receipt | Source inspection | local | Exact-source CI pending |
| D11 | fixed-local | Manual selection and readback before single commit | Source inspection | local | Installed receipt and undo proof pending |
| D12 | pending | Keep refreshPendingCorrectionBeforeCommit separate. A preview cannot become an implicit autocorrection. Test space, punctuati | Not yet verified | — | Full criterion pending |
| D13 | pending | Inject a decoder callback arriving after timeout, after view rotation and after private entry. Assert no current word overwri | Not yet verified | — | Full criterion pending |
| E01 | pending | Follow a delivered candidate through LatinIME, KeyboardSwitcher, SuggestionStripRestorePolicy, SuggestionStripView.setSuggest | Not yet verified | — | Full criterion pending |
| E02 | fixed-local | Manual typing compacts ordinary clipboard accessory | Device interaction pending | local | Exact-source CI or acceptance pending |
| E03 | pending | Distinguish provider request, response, inflation, attached usable view and dismissal. Respect Android requests before startI | Not yet verified | — | Full criterion pending |
| E04 | pending | For a live eligible row with missing view or zero width, register one cancellable next-layout check scoped to the view. Disca | Not yet verified | — | Full criterion pending |
| E05 | fixed-local | Pre-draw visibility and alternative bounds | Run 50736895839 build | befe2030d | Touch and clipping negative controls pending |
| E06 | pending | Check delayed empty clears against the latest demand. Ensure stale empties cannot erase newer words. Revoke targets immediate | Not yet verified | — | Full criterion pending |
| E07 | pending | Restore ordinary row on live return from emoji, clipboard, toolbar, voice and external completion dismissal. Preserve origina | Not yet verified | — | Full criterion pending |
| E08 | pending | Assert at least one genuinely different candidate is visible for each seeded prefix, tap each slot in separate trials and ver | Not yet verified | — | Full criterion pending |
| F01 | fixed-local | ReportSnapshot canonical text and end marker | Section status and byte tests pending | local | Exact-source CI or acceptance pending |
| F02 | CI-verified | DiagnosticSectionRunner rejects blank, over-character and over-UTF-8-byte section output while allowing later sections to run | Both unit lanes, installed-IME functional gate, five paired performance runs and aggregate verdict passed in test-only run 50914830291 | 579149b7 / production run 50907432075; f4e79585 / test run 50914830291 | Full independent collector inventory/deadline and cancellation matrix remains pending |
| F03 | pending | Inventory every v4 section against the table below and every separate diagnostics screen from A04. Add unit fixtures for each | Not yet verified | — | Full criterion pending |
| F04 | pending | Use an allowlisted writer with typed enums, booleans, bounded numeric fields and build metadata. Validate outputs before prev | Not yet verified | — | Full criterion pending |
| F05 | pending | Produce a short first-screen summary of the last unresolved stage, useful next action, snapshot completeness and coverage. Se | Not yet verified | — | Full criterion pending |
| F06 | fixed-local | Export-time transition compression | Run 50736895839 build | befe2030d | Round-trip fixture pending |
| F07 | fixed-local | Existing model health retained | Verified/idle distinction pending | local | Exact-source CI or acceptance pending |
| F08 | pending | Use one model snapshot for detailed health and voice summary. Test cold process, Full first start, prepared Light, missing Li | Not yet verified | — | Full criterion pending |
| F09 | fixed-local | Existing blur section retained | Hidden-state refinement pending | local | Exact-source CI or acceptance pending |
| F10 | fixed-local | Prioritized bounded crash frames and build labels | DiagnosticExportFormatTest added | local | Exact-source CI pending |
| F11 | fixed-local | Platform exit reason labels and numeric fallback | DiagnosticExportFormatTest added | local | Exact-source CI pending |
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
| H25 | fixed-local | Add instrumentation for SAF, a fake read-only share recipient, unauthorized sibling file, denied write, expired grant and a c | Not yet verified | — | Full criterion pending |
| H26 | CI-verified | Three seeded prefixes, 20 actual visible word taps each and 100 alternating editor switches; zero mismatches on functional emulator. | Run 50776165302 functional job, 20 tests passed | 50776165302 | Real-phone and app-specific hosts pending |
| H27 | pending | Physical recipe for each available messaging host. Use a disposable unsent draft, default profile, type a known prefix slowly | Not yet verified | — | Full criterion pending |
| H28 | pending | If a host still fails, capture one isolated session with B05, return to Settings, read first unresolved stage, reproduce the  | Not yet verified | — | Full criterion pending |
| I01 | fixed-local | Fixed-memory key dispatch histogram | KeyDispatchHistogramTest in run 50736895839 | befe2030d | Paired physical metrics pending |
| I02 | pending | In a controlled test build sample input handling, editor IPC, composing, prediction enqueue, decoder, UI bind, layout and dra | Not yet verified | — | Full criterion pending |
| I03 | fixed-local | Replay the same typing, search, rapid delete, swipe and owner-switch workload on baseline and candidate with same subtype, di | Not yet verified | — | Full criterion pending |
| I04 | fixed-local | Compare p50/p95/p99, over-8/16/32 rates, queue depth, recovery count and CPU per visible minute. Predeclare noise from repeat | Not yet verified | — | Full criterion pending |
| I05 | pending | Separate visible idle, active typing, hidden idle and post-voice release. Account for observation gaps and process restarts.  | Not yet verified | — | Full criterion pending |
| I06 | pending | Measure memory before first use, after emoji, after voice, after release and after repeated cycles. Compare PSS, managed heap | Not yet verified | — | Full criterion pending |
| I07 | pending | For emoji measure trigger to commit, commit to overlay, first draw, second draw and release separately. Split cold and warm e | Not yet verified | — | Full criterion pending |
| I08 | pending | Trace layout request origins during exit when measure count increases with unchanged root size. Compare diagnostics enabled/d | Not yet verified | — | Full criterion pending |
| I09 | pending | Use available frame timing or local system traces for missed deadlines. Compare like-for-like movement and recording conditio | Not yet verified | — | Full criterion pending |
| I10 | pending | Fix only proven redundant remeasure, allocations or duplicate callbacks. Preserve blur radius, artwork, motion duration, qual | Not yet verified | — | Full criterion pending |
| I11 | pending | Reproduce the historical bounds exception only through controlled stress on editor switching, accessory churn, result replace | Not yet verified | — | Full criterion pending |
| I12 | pending | Verify hidden blur diagnostics become “inactive at capture” while retaining allowed last visible evidence. Test frosted on/of | Not yet verified | — | Full criterion pending |
| I13 | pending | Record unresolved physical metrics, swipe accuracy, emoji opportunity coverage, spellchecker activation and clipboard behavio | Not yet verified | — | Full criterion pending |
| J01 | CI-verified | Full testRunTests and source gates passed in both compatibility lanes on the corrected exact source | Run 50798369700 verify true and false | c6c461ed | XML test totals and skipped-case counts were not emitted in available logs |
| J02 | CI-verified | Replaced obsolete About report source assertion with stronger checks | Eight offline voice contract tests passed; run 50736895839 | befe2030d | New candidate requires fresh CI |
| J03 | CI-verified | 20 installed-IME tests, separate glide test and all five paired performance jobs passed on both release and follow-up runs | Runs 50798369700 and 50811111574 | c6c461ed, b4b2e4bf | Physical install and app-host acceptance pending |
| J04 | fixed-local | Synthetic signed-debug upgrade and same-version repair passed | Run 50736895839 functional job | befe2030d | Production in-place hardware upgrade unverified |
| J05 | fixed-local | Cumulative notes and execution ledger updated; reviewed consumer inventory and dependent model-graph fingerprint refreshed | Runs 50795336939, 50795584820 and 50795973986 | local | New exact-source verification pending |
| J06 | CI-verified | Exact-source preflight, both compatibility lanes, installed IME, five performance pairs, Full and Light ARM64/universal builds, shared verdict and all four publishers passed for lifecycle-boundary diagnostics | Run 50879912597 | c833bd06 | Physical upgrade and app-host acceptance pending |
| J07 | CI-verified | Full and Light ARM64/universal v1.0.596 assets were downloaded and independently verified by their publishers for package, version, signer, pinned model inventory, exact source and digest | Run 50879912597; four URLs, sizes and SHA-256 values below | c833bd06 | Physical in-place production upgrade pending |
| J08 | CI-verified | Release run, completion-ownership, context/app-switch, semantic restart, correction/display policy, lifecycle-boundary and expanded synthetic-editor host tests passed; functional emulator job, five paired-performance jobs and aggregate verdict passed | Runs 50798369700, 50805365287, 50811111574, 50816706819, 50837327065, 50851980929, 50865806340, 50873301837, 50879912597 and 50886830184 | c6c461ed, 7c2c9591, b4b2e4bf, 8d5e6dd, 7afb98d6, 297c8e3a, c833bd06, 4ff0823d | Physical upgrade, app hosts and actual phone metrics pending |
| J09 | pending | On regression disable only the newly introduced fallback path via profile reset or a forward corrective patch. Preserve encry | Not yet verified | — | Full criterion pending |

## CI repair

[Run 50732361075](https://github.com/Batmancpu/brrrBoard/actions/runs/50732361075) stopped at preflight because the offline storage consumer inventory changed. Reviewed the clipboard and profile readers and the new diagnostic-only cache provider, then regenerated the inventory and graph. The existing graph gate marks lightweight publication ineligible for this change. No signed asset was published by that attempt.

[Run 50732676866](https://github.com/Batmancpu/brrrBoard/actions/runs/50732676866) passed preflight but failed Kotlin compilation because the About refactor removed the project-keys declaration. Restored that declaration. Remaining compilation and device gates await the next run.

[Run 50734108970](https://github.com/Batmancpu/brrrBoard/actions/runs/50734108970) compiled the universal build but both verification lanes rejected the obsolete About-screen performance-copy assertion. Replaced it with checks for the unified screen, canonical snapshot, complete performance report and absence of raw log export. Local follow-up also captures blur state on the UI thread, compresses transition geometry and adds process-scoped dispatch histogram bounds. Device measurements remain unavailable.

Run 50734108970 completed with functional and performance emulator lanes passing, and both Android builds passing. The shared verdict rejected the obsolete source check and skipped publication. The replacement source check and diagnostic follow-up require a new exact-source run.

## Acceptance work in progress

[Run 50736895839](https://github.com/Batmancpu/brrrBoard/actions/runs/50736895839) passed both verification lanes and both emulator lanes for commit `befe2030d28d48a68051b93664773c30e8272f6a`. Full ARM64 and universal publication ran. Lightweight builds were skipped by the existing offline model graph gate. Published-download verification is tracked in the workflow.

The next candidate adds a bounded, read-only recovered-prefix query, a separately validated manual-edit receipt, conservative token tests, diagnostic crash and exit summaries, source inventory and installed-IME interaction trials. These changes require a new exact-source run. The recovered-prefix path is limited to Android 12 and later because absolute selection proof is required. Physical host checks remain unavailable.

## Verified release 1.0.570

[Release](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.570) from `befe2030d28d48a68051b93664773c30e8272f6a`. Both publication jobs independently downloaded and verified their assets, signer and package checks, and pinned model inventories.

- ARM64 SHA-256 `e1bcdbd7d463bcaec4efbd74d539e4e09cab37978b599500e82d222d4b01ed95`
- Universal SHA-256 `2fc78ab95c29f787fc6a2f8e3b808ed0e2d4b4ef55a7c754173e84d65fe3746a`

Functional instrumentation reported 16 gesture tests and one glide test passing, plus the brain and synthetic debug upgrade suites. Paired performance instrumentation passed four single-test runs. Light publication remains ineligible under the existing graph gate. No physical-device upgrade or host verification was performed.

## Follow-up verification

[Run 50740115046](https://github.com/Batmancpu/brrrBoard/actions/runs/50740115046) on `e81d241903532554d1d86c3eed99a881c7b711d6` passed builds, both verification lanes and the performance lane. The functional lane failed one of 18 gesture tests at the visible suggestion tap. Publication was skipped. The test used window-relative coordinates for screen input. The next candidate converts the clipped slot bounds to screen coordinates and waits for stable geometry before tapping.

The next candidate also adds separate-UID read-only sharing checks, document writer fault tests, protected-session diagnostic purging, localized report controls and five alternating performance pairs against the exact parent. The comparison retains all runs and flags median percentile regressions beyond the measured baseline range with a 2 ms resolution floor. The synthetic workload covers letter typing and deletion with keyboard layer switches. Matched physical display, swipe and host-specific metrics remain unverified.

## Subsequent CI repair

[Run 50743104639](https://github.com/Batmancpu/brrrBoard/actions/runs/50743104639) on `0d63fc3dbca75bcc8b9d8c8007857f1b8a1ad418` passed builds and both unit lanes. Functional instrumentation failed at input injection for the visible suggestion tap. The performance job was cancelled at its 75-minute limit after eight successful single-run probes. Publication was skipped.

The next candidate uses physical shell input for the visible slot and still requires the editor receipt. It runs five alternating pairs on separate clean emulators, keeping 400 warm samples per side per pair and comparing all five artifacts before the shared verdict. A document save is retained across configuration changes and cancelled on final destruction or snapshot expiry. New exact-source verification is required.

## Additional local verification work

Serial-scoped prediction outcomes retain four bounded failures and distinguish late callbacks. Tests cover boundary churn, supersession and private purge. The paired comparison also checks within-emulator deltas alongside the existing cross-run gate. Exact-source CI remains required.

## Parallel verification repair

[Run 50770390493](https://github.com/Batmancpu/brrrBoard/actions/runs/50770390493) on `245048fbe42aafd8e3fc71b74e9f6fd80bf20521` passed both unit lanes, all four builds and five paired performance jobs. Functional instrumentation failed the visible suggestion edit receipt. The shared verdict withheld publication.

The five-pair median warm touch-to-editor p50/p95/p99 was 53/116/162 ms baseline and 55/121/160 ms candidate. The IME-dispatch-to-editor p99 median was 85 ms baseline and 97 ms candidate, within the observed 21 ms baseline range. These are emulator accessibility-event timings. The candidate changed no typing path. The follow-up retains paired deltas and applies the existing baseline noise bound to paired flags.

The next candidate resolves suggestion bounds through the input-method accessibility window where available and prints synthetic input traces. The functional runner now checks all 20 non-glide tests, with the glide probe still run separately. Physical touch and editor receipt remain mandatory.

## Run 50776165302

Both installed-IME functional instrumentation (20 tests plus the separate glide probe) and all five alternating 400-letter performance pairs passed. Three seeded prefixes were tapped 20 times each. The run failed both full unit lanes on the writer cancellation test at line 42 after the writer was changed to validate cancellation before opening a destination. That test now separately covers pre-open rejection and cancellation after stream acquisition. All release jobs were consequently skipped.

## Signed universal v1.0.575

[Universal APK](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.575/brrBoard_universal_1.0.575.apk) was published from `3d2d4da8f4327d90ef1755bdbc7b51c780b62f41` by run 50782051486. Size 830,075,098 bytes. SHA-256 `34e03fbf65cc9d0f352d3238cd1fdf621b49ec058596720a62d5350d4d155d1b`. The publication lane verified package, version, pinned signer, source and model inventory. Full ARM64 packaging was skipped after the US-west-2 runner failed to refresh its package indexes because packages.microsoft.com returned 403 during the espeak-ng prerequisite. The next commit limits that update to Ubuntu sources.

## Verified full and light release v1.0.576

[Run 50787768402](https://github.com/Batmancpu/brrrBoard/actions/runs/50787768402) completed on exact source `9877339ac4e85c9a9ee6b093891f918a5e1b82b6`. Preflight, verify true, verify false, installed-IME functional tests, all five isolated paired-performance jobs, the aggregate performance verdict, Full ARM64 and universal builds, Light ARM64 and universal builds, shared verdict, and all four publication jobs succeeded. The functional log reports 20 installed-IME tests, one separate glide test, and a synthetic signed-debug upgrade and same-version repair that preserved data. Each performance pair reported no regression. These are emulator and CI observations, not physical-device measurements.

- [Full ARM64](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.576/brrBoard_arm64-v8a_1.0.576.apk), 809,555,555 bytes, SHA-256 `a6cc7f7505ec39a021e80ce4b27bd4d46eaf348cf54ac9614691bbee5d368dec`.
- [Full universal](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.576/brrBoard_universal_1.0.576.apk), 830,075,098 bytes, SHA-256 `0c5596a7959dc3d90a78fdbb773c22987d63e4746db09bcee35a00fc65f881d8`.
- [Light ARM64](https://github.com/Batmancpu/brrrBoard/releases/download/light-v1.0.576/brrBoard_light_arm64-v8a_1.0.576.apk), 81,728,730 bytes, SHA-256 `c074aa8bdd0f8934396f349f67dcde9bc34d0c0a6acc45806db5e6e42c960588`.
- [Light universal](https://github.com/Batmancpu/brrrBoard/releases/download/light-v1.0.576/brrBoard_light_universal_1.0.576.apk), 102,244,177 bytes, SHA-256 `1b36528c649e70e8c1896826e211d2cf5afdf9c48240262b0e8faa5adf19bce8`.

All four publication logs verified the downloaded artifact against the exact source and checked package, version, signer, and model inventory. The Ubuntu-only apt index update repaired the earlier Microsoft repository 403 without removing or altering that third-party source. In-place upgrade on the owner’s phone, messaging-host behavior, actual phone latency, memory, GPU and battery remain unverified.

## Preflight repairs after v1.0.576

[Run 50795336939](https://github.com/Batmancpu/brrrBoard/actions/runs/50795336939) on `02f755b74275cf8bed0a6984b05ff7e9c3c85b40` stopped before builds because source changes did not update cumulative release notes. The preflight and shared verdict failed, and all build, verification, emulator and publication jobs were skipped. Updated `docs/releases/notes.json` to document the app-profile inheritance behavior. The next exact-source run must pass before the new change can be considered verified.

[Run 50795584820](https://github.com/Batmancpu/brrrBoard/actions/runs/50795584820) then stopped at the offline-consumer inventory gate. Review showed the edited AppProfileStore remains a durable private-storage consumer. The only inventory delta is its source hash. The profile envelope, file path, encryption, migration and durable data semantics are unchanged. Refreshed the inventory and ran `tools/verify_offline_consumers.py` successfully across 71 reviewed consumers.

[Run 50795973986](https://github.com/Batmancpu/brrrBoard/actions/runs/50795973986) confirmed the inventory gate passed, then stopped because the offline model graph pins the inventory file fingerprint. The sole graph delta is that consumer-inventory source hash. No model input, output, dependency, model or reader changed. Refreshed and revalidated the fingerprint with `tools/offline_model_graph.py`. This keeps the existing graph contract and release eligibility gates intact. Exact-source verification remains pending.

[Run 50796283482](https://github.com/Batmancpu/brrrBoard/actions/runs/50796283482) passed preflight, then the full ARM64 and universal builds, both test variants, the installed-IME build input and five performance-pair build inputs failed Kotlin compilation at `AppProfileControls.kt:111`. The compiler reported comparison of `SuggestionChoice` to `Int`. Replaced the stale integer comparison with `ALWAYS_WHEN_POSSIBLE`. All benchmark jobs and the shared verdict completed, publication was skipped. New exact-source verification is required.


## Verified signed release v1.0.581

[Run 50798369700](https://github.com/Batmancpu/brrrBoard/actions/runs/50798369700) passed preflight, both compatibility verify lanes, both Full production builds, 20 installed-IME tests, a separate glide test, 60 settled word trials, all five isolated performance pairs, the aggregate performance verdict, the shared verdict, and both publication jobs. Both Light build jobs were skipped by the existing offline model graph eligibility gate. No release gate or test was weakened.

The emulator fixture recorded 60 settled word trials with p50 201 ms and p95 331 ms. Across the five pairs, median baseline/candidate timings in milliseconds were:
- Warm touch to editor event: p50 48/54, p95 107/110, p99 143/143.
- Warm touch to IME dispatch: p50 34/35, p95 80/80, p99 103/102.
- IME dispatch to editor event: p50 6/6, p95 62/61, p99 87/90.
All pairwise regression and review flags were false. These are emulator accessibility-event timings, not physical typing latency.

- [Full ARM64 APK](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.581/brrBoard_arm64-v8a_1.0.581.apk), 809,555,555 bytes, SHA-256 `bb868827faddad63213869217b22ab81f77faf6902764a94d3bdb104e92533cb`.
- [Full universal APK](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.581/brrrBoard_universal_1.0.581.apk), 830,075,098 bytes, SHA-256 `b760972443f9be23b30a5dd9d2a380d5b31c3b11700bba94227d63c95ab5d83a`.

Both publishers verified their downloaded APK against exact source `c6c461edf813c08947fedd286af752c3ef3d4aaa`, including package, version, pinned signer and model inventory. Light v1.0.576 remains the latest eligible Light release. The failed 50795336939 and 50795584820 preflights, 50795973986 graph refresh and 50796283482 compilation failure are recorded above with their repairs. No physical device installation, messaging-host behavior, real-app visual acceptance or phone PSS, GPU and battery measurement was available.


## Completion ownership regression test

[Run 50805365287](https://github.com/Batmancpu/brrrBoard/actions/runs/50805365287) passed preflight, both full verification lanes, installed-IME functional tests, all five paired performance jobs, aggregate performance validation and shared verdict. Both product build and publication sets were skipped because this was a test-only commit. The new Robolectric fixture sets AUTO_COMPLETE and NO_SUGGESTIONS together and confirms NO_SUGGESTIONS governs word predictions while full-screen application completion ownership remains enabled. This preserves the existing Android completion callback path and creates no synthetic row from flags alone. The fixture is not a physical third-party host test.


## Messaging context fixtures

[Run 50811111574](https://github.com/Batmancpu/brrrBoard/actions/runs/50811111574) passed preflight, both full verification lanes including BrContextPolicyTest, installed-IME functional tests, five performance pairs, aggregate performance validation and shared verdict. Production builds and publication were skipped because this commit only extended test fixtures. The added matrix covers Message, Add a comment, Write a caption, Reply, Edit message and related prose labels in Instagram, WhatsApp and a generic editor, with no package-specific classification. Username, password and one-time-code controls remain ineligible for ordinary strip reservation. No physical app-host result is claimed.


## Per-app policy switching

[Run 50816706819](https://github.com/Batmancpu/brrrBoard/actions/runs/50816706819) passed preflight, both full verification lanes, installed-IME functional instrumentation, all five paired-performance jobs, aggregate performance validation and shared verdict. It was a test-only commit, so production builds and publication were correctly skipped. The new fixture verifies Always → username/login → chat returns to Always for app A, while app B remains inherited global Off, app C stays Off, and A’s unrelated autocorrect and number-row settings are preserved. Functional instrumentation reported 20 tests, a separate glide test, and 60 settled word trials at p50 201 ms and p95 209 ms. This is emulator evidence. No messaging-host or physical-device verification is claimed.


## Direct-boot profile guard and verified signed release v1.0.590

[Run 50837327065](https://github.com/Batmancpu/brrrBoard/actions/runs/50837327065) passed exact-source preflight, both full compatibility verification lanes, both Full APK builds, installed-IME functional instrumentation, all five isolated performance pairs, aggregate performance validation, shared verdict and both production publishers. Light builds and publishers remained skipped by the existing offline model-graph eligibility gate.

The direct-boot test exposed that AppProfileStore normalized a device-protected context to the regular application context before checking availability. The store now preserves device-protected contexts through its access methods. Direct-boot calls therefore return inherited defaults and cannot apply or save a forced per-app suggestion override while credential-protected storage is unavailable. AppProfileAvailabilityTest passed in both unit lanes. The encrypted profile serialization/restore round-trip from C12 remains untested.

The functional emulator run reported 20 installed-IME tests, a separate glide test and 60 settled word trials at p50 201 ms and p95 203 ms. The performance aggregate passed with all five pairs reporting no paired regression. These are CI/emulator measurements and are not physical-device claims.

- [Full ARM64 APK](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.590/brrBoard_arm64-v8a_1.0.590.apk), 809,555,555 bytes, SHA-256 `445bfcea74f3f2ec6d970e7f96914c686820e78b69901b210b4e5fde328ff6f2`.
- [Full universal APK](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.590/brrBoard_universal_1.0.590.apk), 830,075,098 bytes, SHA-256 `2ff0978c7d9a237dff2226c27a4a9108d8b2c2f03edd9c796130c521c844dbd7`.

Both publishers verified package, version, pinned signer, model inventory, exact source `018d6374c93c9f021738993232b3681cb9af11e1), and each downloaded artifact digest.

Preflight attempts 50835699640 and 50836930878 stopped at the offline model graph gate because the inventory fingerprint was refreshed in the wrong form. The graph uses a path-bound fingerprint. Corrected it with the repository formula and confirmed preflight passed in 50837327065. Earlier test attempts 50824166537 and 50830056282 were test-only CI failures caused first by Robolectric SDK annotation syntax and then by the real direct-boot context-normalization defect. Neither produced a release.


## Encrypted app-profile restoration and verified signed release v1.0.592

[Run 50851980929](https://github.com/Batmancpu/brrrBoard/actions/runs/50851980929) passed preflight, both compatibility unit lanes, both Full APK builds, installed-IME functional tests, five paired performance jobs, aggregate performance validation, shared verdict and both production publishers. Light stayed skipped by the existing offline model-graph eligibility gate.

The profile envelope encoder and decoder are now shared by durable save/load and covered by a round-trip test. The test restores Always, Off, privacy, autocorrect, number-row, sound, haptics, capitalization and spacing choices. A legacy plaintext decode is prohibited from restoring the stronger Always override or automatic autocorrect adaptation. Existing AES-GCM seal/open and tamper checks remain separate safeguards. AppProfilePolicyTest and AppProfileAvailabilityTest passed in both lanes.

Functional instrumentation reported 20 installed-IME tests, a separate glide test and 60 settled word trials at p50 201 ms and p95 206 ms. All five paired-performance jobs passed. These are CI/emulator results, not physical-device observations.

- [Full ARM64 APK](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.592/brrBoard_arm64-v8a_1.0.592.apk), 809,555,555 bytes, SHA-256 `9b4d473396886575bb31b92fa5a31df0a09c0fa86563a2a214c58db80d76932d`.
- [Full universal APK](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.592/brrBoard_universal_1.0.592.apk), 830,075,098 bytes, SHA-256 `ddf6b561a2109b8628fd44390c5a05a8fd2917c69ad1009b68cc21a0670c27fc`.

Both publisher jobs verified the downloaded artifact against exact source `628bfda02ad0681919de75488c0f16ebe40270bd`, package, version, pinned signer and pinned model inventory. Physical upgrade, actual app hosts and phone performance/thermal/battery remain unverified.


## Profile envelope limits

[Run 50859819555](https://github.com/Batmancpu/brrrBoard/actions/runs/50859819555) passed both full verification lanes, installed-IME functional instrumentation, all five paired-performance jobs, aggregate validation and shared verdict. This commit only added tests, so production builds and publishers were skipped. The added cases reject malformed JSON/schema/identifiers, more than 32 profiles and envelopes exceeding 16 KiB. Existing encrypted restore, legacy conservative behavior and direct-boot checks remain in the suite. Disk migration from v1.0.566 and atomic-file fault injection remain outstanding.


## Semantic editor-restart invalidation

[Run 50865806340](https://github.com/Batmancpu/brrrBoard/actions/runs/50865806340) passed exact-source preflight, both full verification lanes, installed-IME functional instrumentation, all five paired-performance jobs, aggregate validation and shared verdict. Production build and publication jobs were skipped because this commit adds tests only. `InputAttributesRestartTest` verifies that mutations to semantic hint classification, editor package, action label and action ID invalidate an immutable restart snapshot. It also retains existing checks for input/IME flags, field ID, private IME options, URI metadata and fullscreen changes. The test does not complete the full subtype, unlock, preference and callback-lifecycle matrix in C11. Emulator and CI evidence only.


## Correction and word-display policy separation

[Run 50873301837](https://github.com/Batmancpu/brrrBoard/actions/runs/50873301837) passed preflight, both full verification lanes, installed-IME functional instrumentation, all five paired-performance jobs, aggregate validation and shared verdict. This was a test-only update, so build and publication jobs were skipped. The new `InputAttributesRestartTest` fixture combines `TYPE_TEXT_FLAG_AUTO_CORRECT` with `TYPE_TEXT_FLAG_NO_SUGGESTIONS` and verifies that word display remains off while the editor’s autocorrection eligibility remains on. This confirms the input-flag distinction. It does not assert that correction-only decoder requests are dispatched end to end or that their results are excluded from the visible strip.


## Lifecycle boundary coalescing and signed v1.0.596

[Run 50879912597](https://github.com/Batmancpu/brrrBoard/actions/runs/50879912597) passed exact-source preflight, both compatibility verification lanes, Full and Light ARM64/universal builds, installed-IME functional instrumentation, all five paired-performance jobs, aggregate performance validation, shared verdict and all four publication jobs. The diagnostic regression verifies that 100 adjacent editor restarts coalesce into one bounded count and that a prediction decision separates later restart events. Ordinary lifecycle events include start, restart, view replacement, hide, finish and profile change. Locked/protected boundaries continue to purge under the existing privacy rule, so no lock count is retained.

The emulator functional job reported 20 installed-IME tests, a separate glide test and 60 settled word trials with p50 202 ms and p95 204 ms. These are CI/emulator results, not physical-device measurements.

- [Full ARM64 APK](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.596/brrBoard_arm64-v8a_1.0.596.apk), 809,555,555 bytes, SHA-256 `ec66a2d2230a4698b0470434026c62152c682dcd77a4346f1c47a4b5f5ba240d`.
- [Full universal APK](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.596/brrBoard_universal_1.0.596.apk), 830,075,098 bytes, SHA-256 `aecd437e5dfac252bb34e1333dfb1776056da214e5a527feaaa260716394bc5d`.
- [Light ARM64 APK](https://github.com/Batmancpu/brrrBoard/releases/download/light-v1.0.596/brrBoard_light_arm64-v8a_1.0.596.apk), 81,728,730 bytes, SHA-256 `8c597d8f2b3915692012900aa74e7bbbf237001178a2ea190ca154506ee7587a`.
- [Light universal APK](https://github.com/Batmancpu/brrrBoard/releases/download/light-v1.0.596/brrBoard_light_universal_1.0.596.apk), 102,244,177 bytes, SHA-256 `7b93a21a4305d486aaac07f52526b0de9f89342a4cd4b4be3d21b10668b3d3d7`.

All four publishers verified the published APKs against exact source `c833bd062ff81822ab7b448edb84f2dcd568b304`, package, version, pinned signer and model inventory. Physical installation, Obtainium in-place upgrade, app-specific hosts and handset timing, memory, GPU and battery remain unverified.


## Synthetic editor host coverage

[Run 50886830184](https://github.com/Batmancpu/brrrBoard/actions/runs/50886830184) passed preflight, both full verification lanes, installed-IME functional instrumentation, all five paired-performance jobs, aggregate performance validation and shared verdict. Production build and publication jobs were skipped because only the instrumentation host changed. The test APK host now supports local WebView textarea input, editor flag and action changes, selection movement, delayed and null surrounding-text reads, removed composing spans, repeated input restarts, and editor detach/reattach. No host-specific metadata from Instagram or WhatsApp is part of this fixture. CI confirms compilation and the existing emulator interaction suite, but does not claim physical app-host acceptance.


## Encrypted v1.0.566 profile compatibility fixture

[Run 50893015567](https://github.com/Batmancpu/brrrBoard/actions/runs/50893015567) passed preflight, both compatibility lanes, installed-IME functional instrumentation, all five paired-performance jobs, aggregate validation and shared verdict. Production builds and publishers were skipped because this commit only adds tests. The test seals the exact v1.0.566 sparse-profile schema with a deterministic AES key, opens it through the authenticated envelope helper, and verifies autocorrect, suggestions, number row, sound, haptics, privacy, capitalization, spacing and learned autocorrect preference survive. The new Always override is false and the choice remains `ON`. Actual AndroidKeyStore-backed file migration, save/remove/restart and atomic file fault injection remain unverified.
