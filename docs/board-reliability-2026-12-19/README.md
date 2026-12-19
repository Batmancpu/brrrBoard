# brrBoard | Reliable suggestions, clipboard, performance and smaller updates

**Implementation handoff · execution directive · 19 December 2026**

Repository [Batmancpu/brrrBoard](https://github.com/Batmancpu/brrrBoard) · main · com.mangoloads.board · Android 15 ARM64 primary target

This document grants no permission to implement or publish. After a separate owner GO, work through the numbered tasks in order unless a dependency explicitly permits overlap. Use the owner’s current scope and repository instructions. Do not attach the supplied reports, private identifiers, photos, clipboard data or chat text to GitHub, logs, fixtures or artifacts. Recreate failures synthetically.

## Decisions to carry through every change

1. Make normal typing and deliberate paste reliable first. Smaller downloads and faster builds come after functional correctness. A larger compatible update is an acceptable outcome.
2. The keyboard remains offline. No INTERNET permission, telemetry, polling other apps, accessibility service, notification/SMS reading, extra storage access, root, model downloads or client-side patch installer. Keep existing application ID, signer, monotonic version, user preferences and encrypted data.
3. Use the existing clipboard manager, encrypted DAO, paste transaction, editor generation, strip renderer and learning controls. Add small policy helpers with tests. No parallel clipboard database or competing prediction engine.
4. Treat delivery, learning, correction, presentation, storage and disclosure as separate decisions. Suggestions may be appropriate where learning is forbidden. A user copying text never authorizes automatic insertion, sending or studying the text.
5. Preserve exact text, glyphs, whitespace, Unicode, existing glass, keyboard geometry, gestures, haptics, shortcuts, alternate layouts, accessibility and motion settings. A compact preview may elide text. The payload must never silently shrink.
6. Keep shared integrity gates and the permanent signing workflow. Distinguish candidate, tested, published, downloaded and verified, installed, and physically accepted. Never turn missing evidence into a pass.

## Evidence and open questions

| Evidence | Engineering implication |
|---|---|
| Historical regression baseline v1.0.529 and signed v1.0.532 | Compare with live main before modifying behavior. |
| Overlapping rolling performance windows | Never sum overlapping samples. |
| SEARCH, text class, variation 0, flags 0x90000, host_words false, override eligible but inactive, dictionary ready, words ineligible, header reserved, owner EMPTY, reason EDITOR_RESTRICTION. | The host no-suggestions flag won. Geometry was reserved with no word request. Neither a missing dictionary nor active dictation caused this event. The trace contains no app identity. |
| Two GENERAL sessions with 0x24000 later reach WORDS_BOUND. | The word pipeline can work. These events do not prove that a clipboard candidate was displayed in Telegram. |
| Explicit clipboard diagnostics inactive. A successful system paste establishes that Android held the latest report. | The complete diagnostic copy has a deterministic exclusion. The shorter report has a separate path. Its exact miss is unresolved. No evidence that Telegram or battery restrictions caused it. |
| Test an imported engine and bundled fallback independently | Preserve explicitly chosen decoder and verify first-use behavior. |
| Validate speech and optional font independently | Preserve installed data. |
| Historical RecyclerView exception belongs to v1.0.444. Latest blur sample has hidden input view. | Stress-test list changes and collect visible-window evidence. Neither record proves a current crash or blur failure. |

### Read first after GO

Read AGENTS.md and PROJECT_CONTEXT.md completely. Check docs/br-brain-2026-12-17/PROGRESS.md, docs/ARM64_DISTRIBUTION.md, docs/OBTAINIUM.md, current workflow and relevant model contracts. Resolve later owner instructions explicitly. Keep older user decisions unless superseded. Avoid undocumented scope expansion.

Paths below are relative to app/src/main/java/helium314/keyboard/ unless they start with tools/, docs/, app/ or .github/. Named line references are audit anchors that can move. Locate by symbol on the exact working revision.

## Required reading and execution order

Read all chapters before changing shared contracts. Return to the active section for each small task. These 183 checkboxes and the final acceptance matrix form one assignment, including the recovery chapter.

- [00 · Prepare one reproducible baseline](00.md)
- [01 · Repair report copying at the source](01.md)
- [02 · Make normal clipboard capture and display reliable](02.md)
- [03 · Paste the latest item, then offer the previous one](03.md)
- [04 · Restore predictions in ordinary and search fields](04.md)
- [05 · External speech, brrBoard speech and contextual controls](05.md)
- [06 · Improve responsiveness without reducing functionality](06.md)
- [07 · Measure APK reductions one variable at a time](07.md)
- [08 · Durable offline model and file compatibility contract](08.md)
- [09 · Roll out without stranding existing installations](09.md)
- [09R · Required recovery dialog, browser link, repair and diagnostics](RECOVERY.md)
- [10 · Shorten GitHub Actions without losing evidence](10.md)
- [11 · Final acceptance and handoff](11.md)
- [Execution ledger and resume procedure](STATUS.md)

## Worker operating rules after explicit GO

1. Execute continuously through all chapters including 09R and 11. No requests for routine approval, batch review or mid-work physical testing. Do not return a new plan. Document any evidence unavailable on actual hardware separately. Only an unavoidable external blocker after exhausting authorized alternatives may stop work early. Never bypass privacy, data protection, signing or failing tests.
2. Start with 00. Capture CI timing in parallel with code reading. Apply 10.01–10.07 early after baseline so subsequent checkpoints benefit. Validate workflow changes on a held candidate before relying on them. Keep 10.08–10.20 as a required comparison and release gate. Run 09R before thin rollout. No public experimental release.
3. Each loop takes one failing behavior, one small change and its nearest tests. Combine adjacent passing changes into a coherent commit. Unit checks locally where possible. Use the real Android workflow when local dependencies are absent. Preserve non-force main history and all unrelated work. Do not push a new run for every checklist item.
4. During CI, read the next chapter, prepare independent tests and inspect completed artifacts. Never claim an older green run covers untested edits. Track run ID, attempt, artifact origin and checkout SHA. For failures read the earliest causal log entry, reproduce, repair and retest. Do not rerun a deterministic failure unchanged or mask red checks. If the same fix fails twice, reassess assumptions and isolate the failing boundary before another change.
5. Keep raw outputs outside the permanent ledger. Save concise test summaries, remaining IDs, hypotheses ruled out and the next command. After interruption, reconcile GitHub before replaying work. Avoid context churn by opening targeted symbols and current failures after mandatory reading. Do not run two writers against main or the same checkout.
6. Preserve all existing features while achieving the smallest safe routine APK. Prefer 20–30 MB, permit larger when required. Always include the affected compatible model sets when contracts or support files change. If a reliable smaller route fails, ship the working compatible package once required checks pass and disclose the remaining size gap. Do not mark missed requirements complete.
7. End with a genuinely published permanent-signed APK and verified download URLs, checksums, CI evidence, before/after measurements, recovery instructions and limitations. Report remaining unsatisfied gates precisely if publication is impossible. Do not substitute a debug build.

## Efficiency experiments and sources

The community advice below is a lead to measure. Existing setup-gradle already provides caching. Do not stack competing writers to the same Gradle home. Use local profile reports without publishing private build scans. Benchmark total elapsed time and billed minutes independently.

- [Android developer CI discussion](https://www.reddit.com/r/androiddev/comments/1r7l109/a_quick_guide_to_github_actions_cicd_for_android/) · verify cache effectiveness against clean runs.
- [Gradle inspection](https://docs.gradle.org/current/userguide/inspect.html) · measure task-level time and misses before changing caches, task parallelism or worker limits.
- [GitHub matrix jobs](https://docs.github.com/en/actions/using-jobs/using-a-matrix-for-your-jobs) · test limited parallelism against runner availability. Prioritize the real critical path.
- [OpenAI guidance on instruction scope](https://developers.openai.com/blog/rethinking-skills-and-prompts-for-gpt-6-astra) · use a compact launch prompt, linked contracts and evidence-driven milestones. No assumed Luna-specific speedup.
