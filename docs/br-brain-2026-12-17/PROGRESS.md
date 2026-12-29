# BR Brain execution ledger

[Start here](README.md) · [Release procedure](RELEASE.md)

**Status (reconciled 2026-12-29):** B1–B6 and follow-ups are **published and CI-verified through [`v1.0.532`](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.532)** (live app is now on `v1.0.644+`; see [PROJECT_CONTEXT.md](../../PROJECT_CONTEXT.md) for current next work). Historical planning baseline: [e891ddd](https://github.com/Batmancpu/brrrBoard/commit/e891dddcc74e375f05e1e0f7e9a18f5942f62303) · [run 50045757376](https://github.com/Batmancpu/brrrBoard/actions/runs/50045757376) · [v1.0.511](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.511).

| Batch | State | Product SHA and run | Stable tag | Next action |
|---|---|---|---|---|
| [B1](B1.md) | Published | `20404f4` · [50267237443](https://github.com/Batmancpu/brrrBoard/actions/runs/50267237443) | [v1.0.520](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.520) | Physical device acceptance |
| [B2](B2.md) | Published | `f84d230` · [50270770838](https://github.com/Batmancpu/brrrBoard/actions/runs/50270770838) | [v1.0.521](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.521) | Physical device acceptance |
| [B3](B3.md) | Published | `8169d26` · [50274020785](https://github.com/Batmancpu/brrrBoard/actions/runs/50274020785) (+ [v1.0.531](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.531)) | [v1.0.522](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.522) | Physical paired swipe check |
| [B4](B4.md) | Published | `8aa5d89` · [50277766045](https://github.com/Batmancpu/brrrBoard/actions/runs/50277766045) (+ [v1.0.530](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.530)) | [v1.0.523](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.523) | Physical accessibility check |
| [B5](B5.md) | Published | `8d6ab1f` · [50289289461](https://github.com/Batmancpu/brrrBoard/actions/runs/50289289461) | [v1.0.528](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.528) | Acoustic WER measurement |
| [B6](B6.md) | Published | `7493232` · [50292321910](https://github.com/Batmancpu/brrrBoard/actions/runs/50292321910) (+ [v1.0.532](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.532)) | [v1.0.529](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.529) | Physical TalkBack & pressure check |

## Recording a batch

Replace each row as evidence arrives. Use Pending, Candidate, Repairing, Published partial, Verified release or Blocked. Link a concise entry below with the following information. Never enter placeholders as passes.

- Parent and production SHA, reason for change and tested paths.
- Exact run, attempt, job outcomes, tests and measured comparisons against named baseline.
- Release URL and direct assets, size and SHA-256 per variant. Original signer, provenance and downloaded verification step outcomes.
- Important decisions, regression and repair history, preserved behavior and limitations. Record cutoff of any unqualified risky alternative.
- Physical, accessibility, acoustic and optional proprietary evaluations marked passed, failed or unmeasured separately. No sensitive records.
- Exact next action, outstanding failure, next source to inspect and whether a run is active.

Reconcile the ledger against actual GitHub source and release evidence after interruption. Carry forward only unfinished work. Keep the corresponding project context record concise and link here instead of duplicating long logs.

## B1 candidate checkpoint

Base main 74e87bf0c1393aae3bf02207c6f27c6d67b27d5e. Changes make exact rejection matching non-consuming, retain unrelated receipts on verified reversal, mask automatic correction in the displayed snapshot, and preserve history during ordinary deletion/reversal. Updated focused policy and handler tests. Publication is held while B1 remains incomplete. No tests have been run locally because the executor failed to provision.

Next: inspect exact-source CI, repair failures, implement remaining B1 verified-learning, privacy and device fixtures, then remove only this work's hold after review and verify signed publication. B2–B6 remain pending.

### B1 follow-up candidate

[Run 50246264906](https://github.com/Batmancpu/brrrBoard/actions/runs/50246264906) on 920eefb465feaea9c58e6710c3e2883193a7abdb passed preflight, both builds, both unit variants and emulator; publication skipped by our review hold. This evidence covers the earlier candidate only. Follow-up stages word, swipe and touch credit until a bounded editor readback after a forward edit, and separates the settings status labels. New exact-source CI required. Additional B1 contract and fixture review remains pending.

### B1 verification repair

[Run 50248710987](https://github.com/Batmancpu/brrrBoard/actions/runs/50248710987) on 545380bbf6154a25d998861ffd01970cd8d993be passed builds and emulator, but both unit variants failed five assertions expecting immediate history updates for structured input or a pasted phrase. Update those assertions to require no unverified learning and retain exact text checks. Add canonical 60-family policy fixture coverage. Publication remains held. Replacement CI pending.

### B1 emulator repair and policy coverage

[Run 50251217593](https://github.com/Batmancpu/brrrBoard/actions/runs/50251217593) passed both builds and unit variants, but the emulator protected Backspace drag test observed an edit after Android coalesced MOVE events. Process historical delete movement to preserve drag ownership. Add independent capability policy tests and a synthetic Android editor suite; link the public Brain page to Privacy. New exact-source verification pending. Publication remains held.

### B1 gate repair

[Run 50253749577](https://github.com/Batmancpu/brrrBoard/actions/runs/50253749577) passed both builds and the emulator, including 3 synthetic Brain editor tests. Both verify jobs failed the pre-existing static shell contract because the final expression changed. Restore that expression, check the additional Brain result separately, and add explicit verified acceptance of only the matching rejected pair. Exact-source verification pending.

### B1 device test input repair

[Run 50256514280](https://github.com/Batmancpu/brrrBoard/actions/runs/50256514280) passed builds and unit tests. Emulator failed a rapid tap assertion and a paired baseline layout/readback timeout. Stabilize keyboard layout before touch coordinate capture and dispatch rapid gestures without waiting on editor IPC between touches. This changes the test harness, retaining the assertions and timing measurements. Exact-source verification remains pending. Publication remains held.

### B1 candidate verified

[Run 50259197263](https://github.com/Batmancpu/brrrBoard/actions/runs/50259197263) completed successfully for 08180c70af8a182c3bf8e871fcccf009fb884e5e. Both builds, both unit variants and the Android 15 emulator passed. This was a held candidate, with publication skipped. Remove the temporary hold owned by this work for the fresh signed release run. Publication verification remains pending.

### B1 signed run blocked by rotation fixture

[Run 50261709774](https://github.com/Batmancpu/brrrBoard/actions/runs/50261709774) passed both builds and unit suites. The emulator rotation test missed the final portrait tap, so both publication jobs were skipped. The fixture checked orientation before the IME window necessarily settled. Wait for stable rendered geometry after rotation before resolving key coordinates. A temporary work-owned hold protects the next candidate while verifying this repair.

### B1 repaired candidate verified

[Run 50264123000](https://github.com/Batmancpu/brrrBoard/actions/runs/50264123000) passed both builds, both unit variants and Android 15 checks at b9747266e62e0db884b540984fcc94a29f3f452d. Publication was held. Remove the temporary work-owned hold for the signed run; release verification remains pending.

### B1 published · B2 candidate

B1 source [20404f4](https://github.com/Batmancpu/brrrBoard/commit/20404f4e1ddac8110d147ec8ecde315833b83b7f) passed [run 50267237443](https://github.com/Batmancpu/brrrBoard/actions/runs/50267237443), including both published APK verification steps. [v1.0.520](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.520) is stable and contains ARM64 and universal assets. CI verified the original certificate and package. ARM64 SHA-256 750f3f59e466b5307922020a023fbb03d792d0fb2f7282bf77eb314eb6addf4a; universal bac17b2cdecca1ff314c301b9158f486798c0dfd4b42de406c3ea903623103a9. Physical-device acceptance has not been observed.

B2 candidate routes reviewed whole-token mixed phrases with English fallback, preserves existing user and shortcut candidates, and updates settings explanation. Added focused routing and protected-choice tests. Exact-source CI and signed publication pending.

### B2 published · B3 candidate

[f84d230](https://github.com/Batmancpu/brrrBoard/commit/f84d23027b49aae7e3fb98ca528916c5b7f45197) passed [run 50270770838](https://github.com/Batmancpu/brrrBoard/actions/runs/50270770838), including both published APK verification steps. [v1.0.521](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.521) is stable. ARM64 SHA-256 f921160dc2c6993ef912c01ff8cd4b3a176f0df55b84c975e3867e399777638e; universal 4f9e7ef48184eb842fa5a38428210d142dc26788c6483c49be5c0dd6a5721385. No owner-device comparison observed.

B3 candidate prepares one generation at a time from a bounded-lifetime dictionary snapshot, rejects stale native initialization, validates FUTO candidates and tags ordinal results. Adds a focused score-policy test. Exact-source CI and publication pending. Physical paired comparison and imported-engine superiority remain unmeasured.

### B3 published · B4 candidate

[Run 50274020785](https://github.com/Batmancpu/brrrBoard/actions/runs/50274020785) passed all jobs for 8169d2625840221614631e15f6e7068de6b7d4e6, including published APK verification. [v1.0.522](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.522) is stable. ARM64 SHA-256 1d88047fdb9a8cd9ea599650a0853435964a343b885b83cee3f5bb2e34ce4f37; universal 901bbc25b9d8873c7f257500f8690eb3c68d8b335427222420a22ab1a0ba7c79. Physical paired swipe comparison remains unmeasured.

B4 candidate moves eligible emoji targets left, protects non-prediction actions, adds bounded exact-host continuation and delays strip learning until verified insertion. Added idiom and grapheme-spacing tests. CI and publication pending. Full STOP/REPEAT/MIX preference adaptation and physical accessibility acceptance require further verification.

### B4 published · B5 candidate

[Run 50277766045](https://github.com/Batmancpu/brrrBoard/actions/runs/50277766045) passed all jobs for 8aa5d89c04b4e9c4393775ed7d46f5661d596a1b, including both published APK checks. [v1.0.523](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.523) is stable. ARM64 SHA-256 8e926df4f4f9c6259484c757467f42390256127e8df4eea8b6b4bcc9796c7af7; universal 1fce7159505bed231790e716d164a82a77ca73ff80317b2b7127cf00da1ae684. Physical accessibility and learned STOP/REPEAT/MIX behavior remain unverified.

B5 candidate uses a serialized incremental joiner, retains the original joiner as a test oracle and adds deterministic partial/final equivalence tests. The existing recognizer and audio processing remain unchanged. All noise modes are visible in settings. CI and publication pending. Acoustic WER remains unmeasured.

### B5 compilation repair

[Run 50280578454](https://github.com/Batmancpu/brrrBoard/actions/runs/50280578454) failed because the offline fallback decoder still referenced the test-only joiner. A separate checkout received HTTP 429 from the model host. Migrate the fallback caller to the incremental implementation and rerun all gates. No release was published.

### B5 settings contract repair

[Run 50281326507](https://github.com/Batmancpu/brrrBoard/actions/runs/50281326507) passed builds, unit tests and emulator, but both verify jobs failed the existing voice settings label contract. Restore the brrClean heading while retaining the three explicit noise options. Publication was skipped. New exact-source verification pending.

### B5 noise-mode contract repair

[Run 50284048963](https://github.com/Batmancpu/brrrBoard/actions/runs/50284048963) passed builds, units and emulator. The source-contract test still expected the removed boolean UI calls. Update it to check the actual selected-mode reader, writer and all three options, retaining the offline and packaging checks. Publication skipped; exact-source verification pending.

### B5 second voice contract repair

[Run 50286375987](https://github.com/Batmancpu/brrrBoard/actions/runs/50286375987) passed builds and emulator, but both verify jobs retained static assertions for the old merge and settings APIs. Update those assertions to verify the serialized merge and all noise modes. Other capture, fallback, packaging and privacy checks remain in force. Publication skipped.

### B5 published · B6 candidate

[Run 50289289461](https://github.com/Batmancpu/brrrBoard/actions/runs/50289289461) passed all jobs for 8d6ab1fe46989ef9a783661249d92cd95747ec16, including both published APK checks. [v1.0.528](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.528) is stable. ARM64 SHA-256 e40f84291913d15a472f2da6ddff3d7d072d18e4a55c897c6be825aa410d43a4; universal 31414b9aee9eee1b9b42f9fc71b9cf5cf59033be1291873ac0445c85fce39b17. No acoustic WER or physical voice performance comparison observed.

B6 candidate adds bounded reviewed prose rules, explicit selection or verified full-field acquisition, preview for wording changes, a dedicated verified Undo kind, and a conditional free-position shortcut with settings and Text tools fallback. Unsupported text is preserved. Exact-source CI and publication pending. Physical TalkBack, host diversity and pressure acceptance remain unverified.

### B6 published · sequence learning repair

[Run 50292321910](https://github.com/Batmancpu/brrrBoard/actions/runs/50292321910) passed all jobs for 7493232d1f30dbdf391006f2ba470dcfe2d6c1b8, including both published APK checks. [v1.0.529](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.529) is stable. ARM64 85,496,941 bytes, SHA-256 1ec6bf5786dfd6435468ac913f5e02e4e4fc428dedcd5c99a69165169e929fc3; universal 106,016,484 bytes, SHA-256 1c75c3d1e2ae280798064d138a4fbe7e6056168636b4145d3d1f1755977150c0. The original signer and package were verified by the release workflow. Physical TalkBack, host diversity and pressure acceptance remain unmeasured.

Review found B4 sequence adaptation was absent in the published build. Follow-up adds bounded encrypted intent and choice aggregates for verified completed sequences, conservative STOP timing and stable-target MIX suggestions. Repeat remains available without a fixed count limit. No raw draft is stored. CI and publication pending. Physical acceptance remains unmeasured.

### Sequence follow-up published · swipe recovery candidate

[Run 50295725356](https://github.com/Batmancpu/brrrBoard/actions/runs/50295725356) passed all jobs on 141786e9e8d2eedd52ac1e61eac9909a07ff6fbf, including both published APK checks. [v1.0.530](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.530) is stable. ARM64 85,496,941 bytes, SHA-256 9ab79a2872a86aeab112c5ecfc3d8eb7a864c648434f1d3a83fd098a20fe4a39; universal 106,016,484 bytes, SHA-256 e3a3f9c4dc6ac4f925b3d31849885fd83434250f8d3a9976570ae3b5d247d512. Verified original signer and package. Sequence policy tests passed. Physical touch and accessibility remain unmeasured.

B3 follow-up captures up to three verified eligible swipe alternatives in the existing 8-entry, 30-second exact-range RAM receipt store. Rechecks current dictionary eligibility at display and activation; delayed swipe selection does not teach autocorrection rejection. CI and signed publication pending.

### Swipe recovery published · final delivery follow-up

[Run 50299017879](https://github.com/Batmancpu/brrrBoard/actions/runs/50299017879) passed all jobs for e726393c5d18c294b9321cdaca27b9da26f60cd1, including both published APK checks. [v1.0.531](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.531) is stable. ARM64 85,496,941 bytes, SHA-256 b214fd55fdaa41d2b773f9349acccbd0bed3ad9a58a0181aa33195672f565d80; universal 106,016,484 bytes, SHA-256 e487968de73e267157128ee02e9d4dd33ed3f8d11c55e185cde213095e69e8a9. Original signer and package verified.

Final follow-up adds a verified Undo journal entry for delayed swipe replacement and requests current predictions after a complete settled board dictation. Partial and detached results do not trigger this request. CI and publication pending. Physical host and accessibility acceptance remain unmeasured.

### Final delivery published

[Run 50301979272](https://github.com/Batmancpu/brrrBoard/actions/runs/50301979272) passed preflight, both build and unit variants, Android 15 emulator, and both published APK checks for e392b10b4a2a1c6c027793893fc941a3129a83ac. [v1.0.532](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.532) is stable and is the latest Obtainium release. ARM64 85,496,941 bytes, SHA-256 655ed025a6902f7f86025c020729bdefe30c0b11b95d793b1a54898d974780a7; universal 106,016,484 bytes, SHA-256 9118df1bf1c45278fb15d90e0f66cd48a19bebca31b05b7366dc0269ecbb7e43. Both published assets passed original signer and package verification.

| Batch | Signed release | Exact source | CI |
| --- | --- | --- | --- |
| B1 | [v1.0.520](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.520) | 20404f4e1ddac8110d147ec8ecde315833b83b7f | [50267237443](https://github.com/Batmancpu/brrrBoard/actions/runs/50267237443) |
| B2 | [v1.0.521](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.521) | f84d23027b49aae7e3fb98ca528916c5b7f45197 | [50270770838](https://github.com/Batmancpu/brrrBoard/actions/runs/50270770838) |
| B3 | [v1.0.522](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.522) | 8169d2625840221614631e15f6e7068de6b7d4e6 | [50274020785](https://github.com/Batmancpu/brrrBoard/actions/runs/50274020785) |
| B4 | [v1.0.523](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.523) | 8aa5d89c04b4e9c4393775ed7d46f5661d596a1b | [50277766045](https://github.com/Batmancpu/brrrBoard/actions/runs/50277766045) |
| B5 | [v1.0.528](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.528) | 8d6ab1fe46989ef9a783661249d92cd95747ec16 | [50289289461](https://github.com/Batmancpu/brrrBoard/actions/runs/50289289461) |
| B6 | [v1.0.529](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.529) | 7493232d1f30dbdf391006f2ba470dcfe2d6c1b8 | [50292321910](https://github.com/Batmancpu/brrrBoard/actions/runs/50292321910) |
| B4 follow-up | [v1.0.530](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.530) | 141786e9e8d2eedd52ac1e61eac9909a07ff6fbf | [50295725356](https://github.com/Batmancpu/brrrBoard/actions/runs/50295725356) |
| B3 follow-up | [v1.0.531](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.531) | e726393c5d18c294b9321cdaca27b9da26f60cd1 | [50299017879](https://github.com/Batmancpu/brrrBoard/actions/runs/50299017879) |
| Final follow-up | [v1.0.532](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.532) | e392b10b4a2a1c6c027793893fc941a3129a83ac | [50301979272](https://github.com/Batmancpu/brrrBoard/actions/runs/50301979272) |

All listed releases passed their exact-source publication gates. These are CI results. Physical-device acceptance, TalkBack behavior, acoustic WER and a paired imported-engine comparison remain unmeasured. No proprietary engine was bundled or automatically selected. Remaining engineering evidence gaps include a paired native-history versus learned-choice evaluation, full first-loss swipe benchmarks, and pressure/endpoint acoustic evaluation. The mixed-language path uses reviewed routing and existing native history, with no new free-form word store. Do not infer measured accuracy gains from passing CI.

Next action · On the owner device verify fresh and upgraded profiles, repeated swipe and emoji activation, TalkBack and large fonts, long dictation under pressure, and privacy/clear behavior. Record only non-sensitive outcomes. No CI run is active for this release.
