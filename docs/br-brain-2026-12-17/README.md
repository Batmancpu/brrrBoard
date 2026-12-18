# BR Brain · Implementation directive

**Board project · 17 December 2026 · Execution starts only on an explicit implementation GO.** Saving or reading this document grants no authority to implement or release. This is a complete handoff for a new work session. No earlier chat, cloud file, private corpus or owner backup is required.

## Start here

1. Read [AGENTS.md](../../AGENTS.md), then [PROJECT_CONTEXT.md](../../PROJECT_CONTEXT.md) in full. Read this index and [the release procedure](RELEASE.md). Verify the live branch, releases, active work and the state of each row below. Use the latest explicit owner direction when older topic documents conflict.
2. The audit baseline is [v1.0.511](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.511) at [e891ddd](https://github.com/Batmancpu/brrrBoard/commit/e891dddcc74e375f05e1e0f7e9a18f5942f62303), [run 50045757376](https://github.com/Batmancpu/brrrBoard/actions/runs/50045757376). Never reset to it. Paths and line anchors below identify that revision. Find the named methods again if lines moved. The current branch is main. Never force a push.
3. On GO implement **all six batches in order**. Read [shared policy and qualification](CONTRACT.md) and [test recipes](FIXTURES.md) before B1, then the full chapter for the active batch. Its code sketches express behavior. Integrate into the real source with its existing Java/Kotlin types. Each row includes a shippable product change, settings, tests and one signed stable GitHub release. Steps inside a row are work items, never separate release requests.
4. Execute continuously within the active work session. Give concise status at meaningful transitions, including the verified tag, then continue. Do not return a plan or wait for approval between rows. Poll the exact workflow while doing independent inspection, designing fixtures or preparing the next change locally. Never advance main to the next batch during an active release. Fix failures and resume the same row. The overnight target does not override safety, signer or testing.
5. Follow [the release procedure](RELEASE.md) after **every** row. Record the evidence in [the ledger](PROGRESS.md). Move directly to the next unfinished row. If interrupted, re-read the ledger and reconcile it against GitHub before editing. Resume a pending run before creating another. Do not claim work continues outside an active execution environment.

## Materials included for execution

Read the [settings and upgrade checklist](SETTINGS.md) with the active chapter. Implement its matching row before that batch ships. [Shared tests](FIXTURES.md) explains how to use the [60 repair families](repair-cases.tsv) and [100 emoji abstention cases](emoji-abstain.tsv). Both sets are authored development inputs. Keep them outside the shipped keyboard and use separate unseen families for qualification.

## Batch map

| Sequence | Deliverable | Core regression to demonstrate |
|---|---|---|
| [B1 · Learn from verified choices](B1.md) | One decision policy, precise rejection, safe learning, privacy and candidate freshness | Undo A, undo B, retry A twice. Both literal retries survive. No unrelated word loss or private mutation. |
| [B2 · Mixed-language prediction](B2.md) | Selective context recovery, literal safety, useful visible words, latency controls | English → Roman Hindi → English in one field. Correct offers reach the actual three regions without new automatic edits. |
| [B3 · Swipe reliability](B3.md) | Working bundled FUTO, reliable cold path, engine-aware ranking, personal alternatives and revisit | With no external file, first and warm swipes work. A repeated correction is easy to reach. Imported installations remain recoverable. |
| [B4 · Emoji intent and continuation](B4.md) | Physical left region, zero to three picks, adaptive stop/repeat/mix and verified learning | Two quick taps insert exactly two chosen emoji. No wrong word replacement or stolen correction. |
| [B5 · Voice and resource coordination](B5.md) | Preserve Fluid Pro, improve long dictation and typed continuation, route/pressure handling | A pause or chunk boundary never invents a word, triggers Send or drops an intentional repeat in the test stream. |
| [B6 · Fix and integrated acceptance](B6.md) | Explicit offline draft cleanup, preview, Undo, settings integration and end-to-end regression | A supported plain draft gets safe changes on request. A stale, truncated or styled draft gets zero edits. |

## What “one Brain” means

One editor session owns permission, current request, interaction outcome and the choice of what the user sees. Specialized code still owns dictionary lookup, native decoding, audio and editor writes. A single small decision layer coordinates these sources using the same preferences, language context, feedback rules, privacy checks and resource limits. No always-on process, full-sentence database, general LLM, background recorder or new network service.

User-facing acceptance story, using authored examples only

- Swipe “I told them”. Pick “them” if needed. Continue “and then we left”. Earlier corrections must never teach a universal substitution of “them” for “then”.
- Type “kal call” in the English layout. Offer “karna”. If the next letters are “at”, return to appropriate English suggestions. Preserve “kal”, nicknames and mixed spelling literally.
- Dictate “happy birthday” into the same eligible conversation. Once settled, the same emoji policy used for typing can show 🎂 🎉 🥳 at left. Tap 🎉 twice. See exactly 🎉🎉 with the original text intact.
- Tap Fix on a supported draft. Inspect uncertain edits. Undo restores exactly the prior draft. Switch into a game under pressure. The first key, swipe and backspace work. Old results do not cross into the new editor.

## Owner decisions and boundaries

- Favor bundled FUTO as a self-contained default. It is already the fresh-install preference. Eliminate any requirement to fetch an external library. Only move an existing explicit imported selection automatically if the B3 comparison qualifies it and the migration is reversible. No deletion or redistribution of imported binaries. No hidden fall-through to a network provider.
- Keep installed Fluid Speech Pro. The high-error experimental speech engine is rejected. Do not package or switch recognizers. Report any measured WER of 20% or more as unacceptable for that speech slice. Below that alone does not demonstrate quality. No unsupported language claims.
- Use the physical leftmost suggestion region in supported English/Roman layouts, superseding the earlier trailing-region specification. Three regions stay. Preserve Undo, literal escape, chosen gestures, settings, accessibility, protected routes, app-provided completions, mic controls, secure data, visual style, identity and signing.
- Fix is user-invoked. No silent revision of earlier words. Grammar and punctuation proposals are constrained and reviewable. No cloud, remote content or new resident language model. Do not weaken a safeguard for speed.
- Delivery includes changes to relevant settings in the batch that ships each behavior. No surprise reset, feature duplication, cosmetic rewrite, unrelated feature or speculative engine replacement. Honor current settings and clear-history choices. Keep protected information behind its existing authorization.

**Conditional evidence is explicit.** Run all feasible comparisons. If a proprietary binary, rights-cleared audio or physical hardware is unavailable, ship the tested conservative route described in the chapter. Record the unmeasured item and its exact validation procedure. Continue with the remaining mandatory work. Never turn missing evidence into approval of a model, forced migration, speed claim or wider rewrite. Standard required CI, release and integrity gates still apply.
