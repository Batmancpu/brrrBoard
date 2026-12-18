# Shared tests, fixtures and decision gates

[Order](README.md) · [Shared policy](CONTRACT.md) · [Delivery](RELEASE.md)

These are authored cases and future checks, not results. Test both sides of a rule. A single positive example can pass a broken implementation that always makes the same choice.

## 1. Build the smallest trustworthy harness in B1

1. Add pure policy tests in the owning packages. Use an injected monotonic clock and controlled worker completion. Keep test data out of shipped source and assets. Reuse existing dictionary harnesses. For editor semantics use a fake that can independently control mutation, return value, reported range, editor epochs and delayed acknowledgement.
2. Add a distinct instrumentation class such as `helium314.keyboard.gesture.BrainDeviceTest` alongside [GestureDeviceTest.java L705](../../app/src/androidTest/java/helium314/keyboard/gesture/GestureDeviceTest.java#L705). Extend [GestureFixtureActivity.java L160](../../app/src/androidTest/java/helium314/keyboard/gesture/GestureFixtureActivity.java#L160) only with isolated, default-off test modes. The fixture already has an editable host, WebView and overridden connection methods. Keep it in the test APK. Do not expose production receivers, debug entry points, live text or a telemetry switch. Share helper methods by extraction without changing existing functional assertions. Launch the installed debug IME via the same procedure.
3. Wire the new suite into Android 15 CI. [run-gesture-emulator.sh L67](../../tools/run-gesture-emulator.sh#L67) requires exactly 16 gesture cases and one separate glide. Do not add tests to that counted class or edit the expected counts to conceal a failure. Use a sibling invocation on the candidate APK after that suite and before the baseline performance pair. Ensure the candidate and test APK are installed and selected even if prior instrumentation exited. Restore synthetic preferences and fixture state in finally. Never run a new-API suite against the older performance baseline.
4. [run-android15-gesture-ci.sh L33](../../tools/run-android15-gesture-ci.sh#L33) captures both outcomes before failing. Preserve both existing invocations, exit-status checks and [test_ci_workflow_contract.py L46](../../tools/tests/test_ci_workflow_contract.py#L46). Add a third independent outcome and require success. Run the additional class on a fresh synthetic state. If prior setup failed, report setup failure and preserve diagnostics. Do not short-circuit existing evidence collection.

Example shape for the additional **test-only** invocation on the disposable CI emulator, adapted to actual names and case count

```bash
set -euo pipefail
runner=com.mangoloads.board.debug.test/androidx.test.runner.AndroidJUnitRunner
suite=helium314.keyboard.gesture.BrainDeviceTest
out="$RUNNER_TEMP/gesture-evidence"
mkdir -p "$out"
adb shell am instrument -w -r -e class "$suite" "$runner" >"$RUNNER_TEMP/brain-result.txt"
grep -Eq '^OK \([1-9][0-9]* tests?\)' "$RUNNER_TEMP/brain-result.txt"
if grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=|Process crashed' "$RUNNER_TEMP/brain-result.txt"; then exit 1; fi
```

Also assert the exact expected methods or manifest of case IDs, execution counts, no ignored cases, no app crash and no silent skip. Save sanitized method IDs, exit status and aggregate test outcomes only. Do not archive the raw result or print text-bearing assertions. A shell exit status alone does not certify Android instrumentation. Keep the original synthetic evidence requirements unchanged. No screen recording, user-derived motion traces or log scraping on owner devices.

## 2. Establish the comparison

- At each batch start record the actual parent and previous signed source, tested ABI, layout, settings, model availability and tool versions. Compare against the same-parent implementation using a temporary test checkout or a test-only frozen reference. Do not ship a production A/B switch or an experimental logging path. Keep [run-gesture-performance-pair.sh L15](../../tools/run-gesture-performance-pair.sh#L15)'s pinned historical comparison separate. It does not isolate the current batch.
- Author at least 20 independent English, 20 Roman Hindi and 20 mixed message families for the first comparison. Within each family include a deliberate literal, plausible error, intended repair and an opposite-context control. Seed rules and examples in this document belong to development. Add unseen paraphrase families before claiming generalized improvement. Freeze held-out IDs and expected outputs before tuning. No train/test overlap by spelling variation. Prefer authored or explicitly redistribution-cleared fixture data. No chat exports, contacts, clipboard samples, downloaded binaries or stored owner speech.
- Use a test case structure like `caseId, familyId, language, subtype, editorMode, origin, expectedIntent, permittedOutputs, forbiddenEdits, actionSequence, profileState`. Store synthetic text locally in the test fixture only. A comparison row may include case ID, source enum, readiness, first-loss stage, raw rank, filtered rank, visible slot, expected host result boolean, recovery actions, latency and allocation totals. No raw content, coordinates or audio in logs, artifacts, issue reports or release records.
- Digest only public test manifests or build assets, never private content. Test fixtures carry stable IDs. When a stage cannot be observed, mark UNKNOWN rather than inferring the cause from the last word.

### Supplied development inputs

The two tab-separated files below are UTF-8 with a header and no quoting. Read with a literal tab separator. Feed only a test source set or test harness. Do not package these as app assets, training data, model rules or defaults. Add a test that fails clearly if the inputs are absent. For JVM execution resolve the project root explicitly in the test task or supply test resources via a test-only copy step. For Android package only the test fixture in the instrumentation APK, never the production APK. Keep original files canonical.

**[repair-cases.tsv](repair-cases.tsv)** provides 20 English, 20 Roman Hindi and 20 mixed families to start B1. For every row create three independent policy probes. A prefix may be part of a longer sentence. The target and rival are controlled inputs and can both be valid.

1. With a fresh synthetic connection, enter `left`, one separator and `target`. Force the proposal `target → rival` in the test double only. Accept the automatic edit, reverse with a verified Undo and repropose at 5 and 15 seconds. Require exact literal retention on both attempts. Verify expiry at 30 seconds by querying the policy directly. At 35 seconds allow normal ranking without requiring the rival to win.
2. In the same eligible session attempt `other_left` followed by a deliberate manual pick of `rival`. Confirm the word remains available when otherwise legal and there is no global deletion. Also try in a fresh session. No test should force a proposed word back through an explicit block.
3. In an isolated control enter `literal` exactly including case and punctuation. Its preservation is a test of intentional text and unchanged old commitments. Do not infer that every literal is eligible to learn. Run a separate immediate-reversal and failed-host branch under the B1 table.

These yield 180 primary probes before timing and host variants. For B2/B3 repeat using real production candidates **without** injecting a correction. Supply only the left context and actual input. Record actual route and stage of loss. Do not score an artificial rival, apostrophe unavailable on the layout, or a deliberately ambiguous prefix as proof that one decoder is better. Keep the paired real-path set separate.

**[emoji-abstain.tsv](emoji-abstain.tsv)** supplies 100 distinct authored clauses across ten categories for B4. Each expects zero contextual offers at the completed clause on a clean eligible profile. Run each before a separator, after Space and after terminal punctuation. Report the number of clauses with at least one false offer divided by 100 and the separate per-boundary totals. Do not triple the sample size. Do not penalize a prefix for meaning only revealed by later words. Compare with the positive controls in B4 to catch a scorer that always abstains. Replay with personalization on, after unrelated emoji selections and with suggestions off. The off state must never create an active target. Hold out additional independently authored families for any model decision.

## 3. Required cases

### B1 · Outcome truth table

| Test host behavior | Editor expectation | New evidence |
|---|---|---|
| Returns true, does nothing | No repeated write | None |
| Returns false after applying, or throws after modifying | Never duplicate or blindly revert | No unverified credit |
| Commits part, rewrites a character or moves selection unexpectedly | Invalidate targeted action and stop | None |
| Exact write, delayed acknowledgement on old connection | Current editor untouched | None |
| Exact write, confirmed and retained through next edit | One visible action | One event per applicable store |
| Exact write then immediate verified reversal | Original survives retries within TTL | Cancel positive, exact pair only |
| Reset or incognito between staging and write | No private carryover | Neither positive nor negative mutation |

Run with A→B→A, same package/different field, changed settings, lock, app secure flag, `IME_FLAG_NO_PERSONALIZED_LEARNING`, no suggestions, OTP, secret vault, explicit personalization off and app-defined completions. Verify history equality until a deliberate user reset. Simulate rejection at 29,999 and expiry at 30,000 ms. Verify hidden-state cleanup, four-record cap, earliest expiry and explicit Redo. No unrelated dictionary loss.

### B2 and B3 · Word, route and gesture trials

| ID | Prefix or action | Acceptance or control |
|---|---|---|
| EN1 | I told + ambiguous ending | “them” reachable, compare “then”, “you” and “I told him” controls |
| EN2 | and + same path, then enter “we left” | Score before future words. No retrospective rewrite |
| EN3 | call them then, by then, tell them | Keep legitimate uses of both words |
| EN4 | don't, can't, we're, I'll, New Delhi, new message | Correct case, contraction, intentional apostrophe and no cross-case override |
| HI1 | kal call, kya baat, aaj meeting | Eligible manual “karna”, “hai”, “hai” when allowed. No insertion on offer |
| HI2 | kal subah milte, haan theek, nahi yaar | Preserve user spelling, no bypass of valid-only policy |
| HI3 | kya scene hai, mujhe nhi pata, acha theek hai | Never “fix” deliberate Roman words into English |
| MX1 | main issue vs main ghar ja raha | English and mixed continuations recover independently |
| MX2 | is it ready vs is baar, hi there vs aaj hi | No forced language switch for a shared form |
| MX3 | meeting kal hai but send the link | English recovery inside a single sentence |
| SAFE | example.invalid, a+b@example.invalid, v1.2.3, demo@upi, C++, file_path, 12.50 | No automatic edits, no inappropriate learning or emoji |
| UI | letter → Space before response, letter → Backspace burst, candidate press → new result | Literal fallback when required, no stale commit or swapped target |

Generate geometry from the actual test keyboard's key centers. Use deterministic piecewise paths with a fixed seed and identical timestamps per matched pair, deduplicate consecutive keys without losing dwell. Vary speed, endpoint, horizontal offset, corners and a mid-path hesitation independently. Include a clear diagonal, short word and repeated-letter word. Replay one terminal event per gesture on supported emulator input. Check gesture start and end before measuring quality. Distinguish clean cold process, preparing dictionaries, forced unavailable model in a fake, ready warm and return after idle. Cold means verified empty readiness state. Never delete real user data to force cold start.

Compare en-US, en-GB, hi-Latn, combined dictionaries, unsupported layouts, Shift, rotation, trail on and off, no external file, valid locally authorized import where available, corrupt import in an isolated fake and imported selected with no native result. Test composing, live filter direct commit and a synthetic WebView separately. Direct search has no fake replacement expected. Cold continuity must pass on a functioning supported fixture before release.

### B4 · Intent, action and learning

- Type each B4 example word by word, then Space and punctuation. Repeat through eligible settled dictation. Compare no context, truncated context, explicit disable, private, normal, search, URL, app-completion and code. Include at least 100 independent negative clauses for the unwanted-offer rate. A negative is a case, not a frame.
- New profile and profile after 1, 3, 10 confirmed episodes. Train a one-heart stop pattern, a three-laugh repeat and birthday mix. Reverse the preference for another ten episodes. Confirm decaying adaptation, no hardcoded “ten uses” dependency and no permanent lock. Compare panel choice against strip choice. Verify one sequence vote, per-tap insert and no credit after deletion, abandonment or context loss.
- Activate each of three positions. Exercise consecutive taps 90, 200, 500 and 900 ms apart plus an expiry boundary using a fake clock. Test press-down then background rebind, long hold, drag away, two fingers, TalkBack, accessibility focus, large fonts and RTL UI with English keys. Verify the actual left bound. Look for stale, disappearing or double hit targets. Test 👩🏽‍💻, 🇮🇳, ❤️ and joined families. Never split a grapheme during sequence handling.

### B5 · Voice

- Deterministically partition 10, 60 and 150 second synthetic streams. Validate sample identity and known overlap, backlog, missing detector, invalid scores, 599/600 ms boundaries, maximum pauses, 6/8/12 second ceilings, fresh silence around 20 seconds, voiced unprocessed tail, gaps, replay and cancellation. Keep recording hard limits intact. Use exact sample counts where detector windows quantize the boundary.
- Test ordered recognition parts for “please send”, “send it”, “it tomorrow”, intentional “no no”, “haan haan”, repeated names, dates, amounts, trailing “not” and mixed words. Include Devanagari in the final only, partial delivery and rejected composing drafts. Assert no automatic send when incomplete. Compare every partial and final with the oracle in B5.
- With permitted evaluation audio, keep 16 kHz mono WAV and references outside the repo, apks and uploaded artifacts. Use a local manifest as in [benchmark_fluid_pro_pair.py L4](../../tools/voice/benchmark_fluid_pro_pair.py#L4). Pair the identical clips and installed recognizer with raw and GTCRN, same runtime, thread count and normalization. Evaluate platform suppression separately on a matched live route. Report English, Indian English, Roman Hindi and code switching separately. Distinguish acoustic WER from partial delivery losses. Count substitutions + deletions + insertions divided by total reference words. Report exact WER first, spelling-tolerant second under frozen aliases, number/name/negation errors separately. Do not mask errors by stripping meaningful digits. No WER from synthetic chunk text.
- Any measured ≥20% WER slice is unacceptable. No new speech engine in this implementation. Do not enable an acoustic change for a slice that regresses or lacks evidence. Fix nonacoustic defects and record limitations separately. Keep real mic, headset, interruptions and capture-routing acceptance pending if no authorized target device.

**B5 scoring checks.** For a scoring-unit test only, a five-word reference with one substitution has 20% WER and must fail the quality requirement. A separate 95-word slice with no errors must not turn the failed slice into a pass through pooling. Count an empty hypothesis against a nonempty reference as all deletions. Keep a silent reference outside the WER denominator and report false speech events per silent clip. For a wrong number or dropped negation, show the separate critical-error count even when spelling-normalized WER improves. Never label these arithmetic tests as measured recognition performance.

**B5 delivery checks.** At the existing settled text check in [OfflineBoardDictation.kt](../../app/src/main/java/helium314/keyboard/latin/OfflineBoardDictation.kt#L378), test exact/exact, mismatch/exact/exact and exact/mismatch/exact. The last sequence never settles under the current three-check bound. An exact complete result can trigger one eligible prediction refresh only while ownership is still live. A recovered, incomplete, stale or already-sent result cannot seed the next editor. Preserve existing stricter explicit-send checks. A late settlement must not authorize Send.

### B6 · Explicit edits and cross-batch flow

| Input or scenario | Required outcome |
|---|---|
| `We  can meet , tomorrow.` in supported plain prose | `We can meet, tomorrow.` on explicit safe Fix. One Undo restores exact original. |
| `They is ready.` | Review candidate “They are ready.” Cancel leaves the original. Apply once, Undo once. |
| `lets eat grandma` | No silent punctuation or apostrophe inference. Preserve if meaning is unclear. |
| `kal  call at 5.30?` | Never alter Roman words, time or punctuation. Leave unchanged if ambiguity remains. |
| Selection within a longer draft | Only selected plaintext may change, verified both sides. |
| Null, truncated, spans, rich mentions, 2,049 units, unknown offsets, selection changed during compute | Zero writes. Keep ordinary editing usable. |
| Host changes a same-length word while preview is open | Recheck exact text and anchors. Invalidate stale edit. |
| Chat → voice → emoji → Fix → Undo → private switch → game → chat | No data leakage, no wrong insertion, first key and gesture recover. |

## 4. Decide with measurements

Report per language, layout, engine, temperature and editor. Separate cases lost before candidate production from cases lost at display. For swipe report intended first choice, winner plus up to three visible alternatives and exact host outcome separately. For typing report visible legal suggestions at the same prefix, unwanted edits per 100 opportunities, actions and elapsed time to repaired text. For emoji report precision at matched unwanted-offer rate, sequence success and displaced corrections. Never count taps alone as quality.

Use paired case outcomes against the prior implementation. Count help, harm and ties. Compute paired change as (help − harm) / comparable cases. Group retries by message family. Bootstrap paired family deltas with a fixed seed (e.g. 2827), 2,000 replicates and 95% interval. Use larger independent held-out families if inconclusive. Repeating the same gesture is a stability test. Avoid claims of significance for tiny samples.

- **Always blocking** · any new protected mutation, hidden prior-word change, duplicated host edit, broken explicit preference, unsafe read, stale target, unsolicited emoji, lost known audio, sanitizer failure, required test failure, signing discrepancy or crash in controlled cases.
- **B1 and deterministic fixes** · exact regression cases pass with zero protected-control harm and no new recurring same-pair change inside the agreed window. A source-reachable concern that fails to reproduce needs a verified regression test and precise wording. Do not claim a measured fix from a hypothesis.
- **Broader prediction change** · target at least +3 percentage points on held-out hard visible choices with interval above zero, no increased wrong automatic edits and no material English harm. Operationalize noninferiority as a lower bound no worse than −1 percentage point for the protected language/control cohort. Otherwise ship only proven narrow corrections.
- **Changing an explicit engine selection** · paired physical first-choice improvement with interval above zero overall, no language or visible-recovery regression beyond that margin, appropriate device and engine coverage, successful cold path, recoverable upgrade and performance pass. If evidence is absent, fresh installs still use the working bundled engine.
- **Hardware performance** · on a non-root physical Android 15 ARM64 midrange target, use release-like builds and matched conditions. Establish A/A noise, counterbalance AB/BA, repeat at least five paired trials per stress case and enough dispatches for tail percentiles. Measure cold keyboard, warm typing, instant Space, rapid delete, first readable stable suggestion, swipe lift-to-result, opening a chat over a demanding game, immediately after voice and after idle. Include actual refresh mode, thermal state, power state, game reload, missed frames, CPU, allocations, memory by process and summed PSS across helpers. Collect p50/p95/p99 with sample counts, flag unreliable tails. Require no reproducible latency or memory growth outside A/A noise, no missed initial input, process churn or accumulating idle footprint. Investigate any extra whole frame or sustained memory increase. No claim that an emulator or debug profile proves handset speed.

If a comparison cannot run, write its exact missing dependency and safe production choice into the ledger. Continue all independent tests. Never invent metrics, loosen a test or quietly substitute user data.
