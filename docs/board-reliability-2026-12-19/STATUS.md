# Execution ledger

**Current checkpoint** — v1.0.566 Full and Light published and verified.
The directive remains open for the acceptance gaps recorded below.

[Directive](README.md) · [Task matrix](TASK_MATRIX.md). Owner GO received. The historical publication hold and subsequent release
checkpoints are recorded below.

## Baseline 00 and 10

- Parent `75ca586b05cbae406fa7c76831a5a2a8635f19c1`, clean main. Latest signed
  v1.0.532 source `e392b10b4a2a1c6c027793893fc941a3129a83ac`, run
  50301979272 attempt 1 successful; five most recent runs completed successfully.
- Downloaded both assets. ARM64 85,496,941 bytes SHA-256
  `655ed025a6902f7f86025c020729bdefe30c0b11b95d793b1a54898d974780a7`.
  Universal 106,016,484 bytes SHA-256
  `9118df1bf1c45278fb15d90e0f66cd48a19bebca31b05b7366dc0269ecbb7e43`.
  Both verified with Android apksig v2/v3, signer SHA-256
  `5bb8f27e18c9b04fe2d144da4bfe961b031c8e0b11d55938d545b2fe9bbea268`.
  aapt2 reports package com.mangoloads.board, versionCode 532, ARM64 and
  four-ABI universal respectively. No INTERNET permission in badging.
- Runs 50301979272, 50299017879, 50295725356, 50292321910, 50289289461
  have emulator job durations 700, 789, 818, 719, 856 seconds. Build ARM64
  258, 250, 309, 358, 281 seconds. Universal 362, 381, 417, 368, 439.
  Job duration includes setup; detailed phase and queue comparison remains open.
- Local Python tools/tests baseline 23/23 passed. Submodules initialized and
  FUTO LFS checked out. Android SDK not preinstalled.
- 10.03: preflight reuses paginated release metadata. Synthetic pagination
  selector test and existing workflow contract passed. Run 50445318265 failed before jobs because the multiline YAML block lacked indentation. Corrected indentation; YAML parsed and 24 Python tests passed. Replacement run pending. No measured speedup yet.

## Remaining

All product, model, recovery, migration, performance and final acceptance
checkpoints remain open until verified. Next inspect clipboard and report paths.
Track exact candidate SHA and CI attempts here as work proceeds. Physical
device acceptance requires actual device evidence.

## Candidate after baseline

- Replacement baseline run 50445428237, SHA
  `a0cfd0920d2adc94d3f22742b0cb457c086866ff`, attempt 1. Preflight, both
  verification variants and both builds passed; emulator completion pending.
  Publication remains held.
- 01–04 candidate: safe report summary, explicit history-save action,
  identity-scoped dismissal, bounded two-item paste within the same live editor,
  contextual search override. No physical acceptance. Added focused unit tests.
- 08 candidate: signed FUTO manifest and immutable verified private generations,
  packaging verification and model-update guide. Existing Fluid Pro delivery
  unchanged. Other graph consumers and full recovery distribution remain open.
- Next run Android verification for this candidate. A successful baseline run
  does not cover these changes. Further work remains in 05–11 and 09R.
- Candidate 534fdad70a39091680db76c1eb61b7945eb82b10 run 50446651841 failed
  Android compilation because a credential-storage context API is not public.
  Replaced it with the public application context and a device-storage guard.
- Additional candidate work covers inferred voice burst stability, explicit draft
  fix ownership, credential shortcut eligibility and full background verification
  of installed speech assets. Android verification pending.
- Exact-source run 50447434286 (a5abb09dc355365668485aebc1b7f98c99ed7aa0)
  verifies both Android unit lanes and ARM64 build. Emulator and universal
  build were still running at this checkpoint. Publication held.
- Priority adjustment received. Uncommitted recovery and full-distribution
  candidate preserved in local stash `Preserve checkpoint: full recovery and
  distribution candidate before chapter 10 priority`. Resume only after
  Chapter 10 reliability and timing evidence. Chapter 10 experiment splits
  functional and performance into fresh guests, builds the pinned reference
  and candidate concurrently on the performance runner, reuses identical
  hash-checked native inputs within the runner and keeps debug APKs local.
  No performance improvement has been established yet.
- Run 50447434286 completed successfully for all verification, build and
  emulator jobs. Both publication jobs were intentionally skipped by the
  existing hold. This is the unsplit baseline for the Chapter 10 experiment.
- Experiment 50448754811: functional emulator, both unit lanes and both
  builds passed. Performance emulator failed before testing. Parallel Gradle
  processes both attempted to install NDK 28 into the same SDK temporary
  directory (FileAlreadyExistsException). Fixed by installing and checking
  the pinned NDK once before starting either Gradle process.
- Additional CI candidate consolidates source-only and host smoke checks in
  one compatibility lane, caches public pinned archives with SHA-256 verification
  on every restore, and records run timing via a tested report tool. Replacement
  run required. No timing benefit or release is claimed yet.
- Run 50449639070 failed all native-staging lanes. The cache refactor left
  the old ORT fetch line while changing the unzip variable. Corrected the
  assignment and added a regression contract for assignment before use.
  No emulator assertions ran in this failed attempt.
- Run 50449868164: paired performance, both production builds and both unit
  lanes passed. Functional emulator failed before tests because the Gradle
  seed task hit HTTP 429 fetching PHINC. Added a reviewed, hash-locked
  58,686-byte deterministic seed to source. Builds verify it locally; one
  CI lane regenerates it against the pinned SHA-256 corpus and compares bytes.
  Historical comparison builds generate the historical seed with their own
  rules from the same verified corpus. Local reproduction matched exactly.
  Replacement run is required before accepting the optimization.
- Run 50449868164 completed: paired performance and both production builds and
  unit lanes passed; functional failed on the PHINC HTTP 429 above. Its
  performance job log span was approximately 859 s, including two concurrent
  builds. Historical pre-publication gate wall times were 881, 746, 843, 818,
  729 s (median 818 s); no improvement is established by this failed run.
- Further experiment limits each concurrent Gradle build to one worker and
  bounded heap, prepares the guest SDK during compilation, and boots only
  after compilation and SDK preparation finish. All test cases and paired
  measurements remain mandatory. Compare a successful replacement run before
  accepting a speed claim.
- Chapter 10 replacement runs 50451376519 and 50451679249 passed both emulator
  lanes, both unit lanes and both builds. Publication was held. Measured gate
  log spans ~799 and ~693 s against the five-run historical median of 818 s.
  The 20% goal remains unproven. See CI_TIMINGS.md for caveats and failures.
- Added an exact-attempt shared verdict that checks every required matrix job
  by name, source, run, attempt and conclusion before signing. Its synthetic
  tests cover missing, duplicate, skipped, failed and stale jobs. The next
  run verifies the live API response and release gates.
- Chapter 10 exact-source run 50454112132, SHA da36d15c169520def3c80f396db1f662b696599f, attempt 1 passed preflight, both builds, both unit variants, both emulator lanes and the shared verdict. Publication was held. Median timing improvement remains approximately 9% across two measured split runs; the 20% goal is unproven.
- Resumed the preserved recovery candidate. Added same-version public Full routes, bounded signed-APK data import, model health and Settings repair, independently named optional lightweight assets and paired Full verification. Local Python tests pass. Android compilation and actual recovery remain unverified until exact-source CI completes. Publication remains held.
- Run 50461727391, SHA 1bf6baf0067bbff55d5812638de7b00908cc4d71, attempt 1: four unsigned distribution builds and functional emulator passed. Both unit lanes failed two storage compatibility tests that assumed size-only verification. Paired performance failed during concurrent Gradle daemon startup. Publication was skipped. Updated the tests to require actual digest verification and isolated the baseline Gradle daemon registry. Added a reviewed model graph gate and per-entry APK inventory; unknown or changed graphs now require a Full release. Android retest pending.
- Added an isolated synthetic clipboard self-test and boundary regressions, plus unlock handling for model verification. Local Python suite 43 passed. The full/alternative release path remains held pending complete acceptance.

- Run 50462572816, SHA 4f9cbe3854942aa9a62ba28f2bdfc31e35b27ea5, attempt 1:
  all four distribution builds, both unit lanes, both emulator lanes and
  shared verdict passed. Publishing intentionally skipped under the hold.
- Current candidate corrects the missing preflight model-graph invocation,
  serializes clipboard admission off the UI thread with clear/privacy
  invalidation, adds stage timing and a bounded isolated model self-test.
  Adds earlier gesture/Brain evidence mapping. Python suite 43 passed,
  workflow YAML and graph checks passed locally. The new Android changes
  still require an exact-source CI run. Graph differences require Full.
- Candidate 72b9624d3c5f2d573a9bc8acfdca9a10cd2e3c7d is running as
  50463918068, attempt 1. Preflight passed; publication held. Its graph
  changed, so lightweight builds are intentionally skipped.
- Next candidate adds an actual signed-debug version 1 → 2 replacement and
  same-version repair probe on the isolated functional guest, preserving a
  synthetic encrypted clipboard row and preferences. It also changes clipboard
  browsing to use metadata-only snapshots and defers resolving existing row
  fingerprints until needed. Local Python suite passed; Android verification
  remains pending. No physical installation or timing claim is made.
- Run 50463918068: both Full builds, both Android unit lanes and functional
  emulator passed. Paired performance still running at this checkpoint.
- Additional candidate adds debug-only numeric trace spans around dispatch,
  editor IPC, suggestion generation and clipboard binding. A separate
  one-time unsigned size experiment measures baseline, R8, resources and
  native compression independently, requiring identical model/native bytes.
  Experimental APKs are never published. Local Python suite 44 passed.
  The experiment and replacement tests require their own exact-source run.

- Run 50463918068, SHA 72b9624d3c5f2d573a9bc8acfdca9a10cd2e3c7d,
  attempt 1 passed both Full builds, both unit lanes, functional and paired
  performance emulators and shared verdict. Publishing was held.
- The owner-authorized compatible Full transition is now enabled for the
  next exact-source run. The release gate still requires all mandatory
  verification and permanent signing. No lightweight asset is authorized
  until this Full graph is published. The unsigned size experiment cannot
  enter the release artifact path. The new upgrade and trace changes require
  this next run's validation.

- Run 50465559516, SHA f4a94523059f2929bae57954c5b3cb74b6af9889,
  attempt 1: source verification and size experiment failed before Android
  testing because two new shell scripts were ignored by Git. The release
  verdict cannot pass. Both scripts are now tracked, with a regression check
  for required tracked runner scripts. Existing runs were left intact.
- Expanded the reviewed reader graph and added a conservative source inventory
  for asset, native and storage access. Graph changes require a Full update.
  Reduced successful native-build log output while retaining full failure logs.
  Local Python suite 45 passed. Next exact-source run must verify the upgrade
  probe, size experiment, full signing and publication.
- Run 50465559516 completed with shared verdict failure. Both APK builds,
  the paired performance emulator and one unit lane passed. The other unit
  lane and size experiment failed because ignored scripts were absent.
  No releases were published by that run.
- Replacement 50466052841, SHA 7121f3294d0bb61d9f28b3c9dc4404b841eada00,
  attempt 1: preflight, both unit lanes and both Full builds passed.
  Functional, performance and unsigned size experiment remain in progress.
- Next checkpoint adds source fingerprints to the consumer inventory and
  checks the one-time inventory-format migration against every reader at the
  exact published source. Only unchanged reader bytes and unchanged access
  policy qualify for reuse. A changed reader or model still requires Full.
  Added external-speech pause matrix tests and the 183-task evidence index.
  Python suite 46 passed. No release is claimed for this checkpoint.

- Run 50466052841, SHA 7121f3294d0bb61d9f28b3c9dc4404b841eada00,
  attempt 1 passed both unit lanes, both emulator lanes, both Full builds,
  shared verdict, and both signing/publishing/download-verification jobs.
  Full [v1.0.547](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.547)
  independently confirmed through release metadata, source and published digests.
  ARM64 809502251 bytes SHA-256
  0a5989ae70c6a9736224a227091efdfcf21b10ff630ef4ccb66cd710600541d7;
  universal 830021794 bytes SHA-256
  a14e36d5e6629789287378062e3b295b759f55b37aa6a51977a72940c2789c6e.
  The workflow verified the permanent pinned certificate after download.
  Functional guest also passed signed-debug version 1 → 2 and same-version
  repair with an encrypted synthetic clipboard row and a preference.
- The separate unsigned size experiment built all four modes successfully
  but its inventory comparison failed. The overall workflow therefore
  concluded failure despite the verified Full releases. The replacement
  comparison excludes only the two named generated ART profile files from
  model-byte equality and reports all remaining changed names. This is a
  hypothesis pending the next run, not a proven cause.
- Next candidate enables the opt-in lightweight build against Full v1.0.547.
  The one-time inventory migration must prove all prior reader bytes and
  access categories unchanged. Both same-version Full assets must verify
  before either lightweight asset can publish.
- Run 50468394845, SHA 6f5e8981f485c941e1fc21921b858c695182d4c0,
  attempt 1: preflight passed. It approved the one-time inventory migration
  after comparing all 70 prior reader files. Full and lightweight builds,
  both unit lanes, both emulators and the isolated size experiment are running.
  Publication is gated on shared verification and the same-version Full assets.
- A follow-up synthetic model-staging test covers truncated/corrupt input,
  interrupted writes and unknown files. It is committed locally and still
  needs exact-source Android verification.

- Run 50468394845: the isolated size experiment passed. Downloaded and
  independently digest-checked its JSON artifact. Results and rejected
  unverified optimizations are recorded in [APK_SIZE.md](APK_SIZE.md).
  The one-time experiment marker has been removed to avoid repeating four
  unsigned builds on routine runs. The remaining paired emulator and release
  jobs were still running at this checkpoint.

- Run 50468394845, source 6f5e8981f485c941e1fc21921b858c695182d4c0,
  attempt 1 completed successfully. Both unit lanes, functional and paired
  performance guests, four package builds, size experiment and shared verdict
  passed. All four signing and publication jobs verified their downloaded
  assets. Independent release metadata confirms Full v1.0.548 and
  light-v1.0.548, with unchanged production identity and permanent signer.
  Full ARM64 809502251 bytes SHA-256 0903774bb0384001fe66e8f2cb84d185883ffc2b14e2cec98cd98b23e69cb407;
  universal 830021794 bytes SHA-256 bf9db953d3b5cf7cfb832d6b8bc82218bacdd562ff114bbdd5317e3973c3912f.
  Light ARM64 81671330 bytes SHA-256 26fc28690f96393c2a36b0c4a0b83b81fd014fc5f54ec54e7be1e5b3f42b79cb;
  universal 102190873 bytes SHA-256 af028f51b75bc139c74d037f1b180407a0cf579c3d125ede8049e097afc2e3b2.
  Pinned certificate 5bb8f27e18c9b04fe2d144da4bfe961b031c8e0b11d55938d545b2fe9bbea268.
- Next candidate adds cancellable local report preparation and explicit
  document export, isolates contributor exceptions, and tests synthetic
  interrupted and corrupt model staging. Android tests and publication
  remain pending on the exact next source. Physical host, power, accessibility,
  device installer and Obtainium acceptance remain unmeasured.

- Run 50472743644, source 9a79f29d9a77dabb7605c933c2dc0f771b3cc702:
  both unit lanes failed compilation because the existing diagnostic test
  still referenced the removed copyReport API. The shared verdict cannot
  authorize publication. The replacement test now exercises the actual safe
  clipboard copy path with a Robolectric Activity. Other active jobs are
  allowed to finish. Replacement verification remains pending.

- Run 50473211572, source 10988ab625770cb955b74be2aafb2ef402018d8a:
  unit lane failure exposed Robolectric's zero default free-space statistics
  in the new staging fixture. The fixture now registers available space for
  its private directory. The test worker also exhausted its heap later in
  the suite; bound sandbox lifetime with periodic worker forks and an
  explicit heap limit. All assertions remain enabled. Replacement run
  required to confirm both fixes.

- Run 50472743644 failed both unit lanes at test compilation due to a stale
  copyReport reference. Both emulator lanes and all package builds passed.
- Run 50473211572 passed both emulator lanes and all four builds. Its
  compatible unit lane failed on synthetic staging assertions and later
  reported JVM heap exhaustion; the other lane remains in progress beyond
  normal duration. No release is authorized. Replacement source
  08739c6be1aedc6890de3c242e3ea1871ad77893 registers Robolectric free-space
  statistics and limits test-worker lifetime and heap. Run 50474852436 is
  queued behind the active run.
- Next candidate bounds individual diagnostic contributors and the overall
  report budget, with synthetic failure and timeout tests. Deletion boundary
  processing now fails closed if a platform iterator does not advance.
  These changes require exact-source CI. The existing runs remain intact.
  The unit-test step also has a 20-minute failure timeout to prevent a
  stalled worker from blocking the release queue indefinitely.

## Verified publication checkpoint

[Run 50477758051](https://github.com/Batmancpu/brrrBoard/actions/runs/50477758051),
source fc9551b63d358d2202836f42a986b0fcb3fbbad9, attempt 1 passed both
unit lanes, both emulator lanes, all four builds and the shared verdict.
The four publishing jobs verified downloaded bytes and the pinned production
certificate. Release metadata independently confirms the following assets.

| Asset | Bytes | SHA-256 |
|---|---:|---|
| Full ARM64 | 809502251 | e89ca612f9ddefec58522decfad7203b6cdef3bcdebbd8a1b577cb4247f32b1c |
| Full universal | 830021794 | 429e4f73d96087520b53a3b2ae70ca7d427ae608a92cac70eec4c3c9951fbb74 |
| Light ARM64 | 81671330 | 7f79c58466efe02ffe3b273c8936e02677bc2f43314a1091a31d9cb827bd6b5d |
| Light universal | 102190873 | 06029d5927293a23883a3b991d296fc4251d4d7da03e80963e823e4a50c9d2cc |

[Full v1.0.552](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.552) and
[Light v1.0.552](https://github.com/Batmancpu/brrrBoard/releases/tag/light-v1.0.552)
use certificate 5bb8f27e18c9b04fe2d144da4bfe961b031c8e0b11d55938d545b2fe9bbea268.
Full remains the default Obtainium channel. Light requires a prepared Full
installation and has an independently verified same-version Full recovery
route. See [Obtainium instructions](../OBTAINIUM.md).

Run 551 passed both unit and emulator lanes but its release creation returned
403. The target was behind a subsequent main change to the workflow. GitHub's
release API requires workflow write authorization when the target changes
workflow files relative to the default branch. The current-head run 552
published successfully with the existing signing boundary. Avoid changing
workflow files while a release targeting the prior source is active.
Run 550's second unit lane stalled until its job timeout; 551 and 552 passed
after the fixture and worker-lifetime corrections.

The 20–30 MB download goal and 20% CI median goal remain unproven. The
81.7 MB lightweight ARM64 is the smallest verified shipped variant. Physical
host, power, accessibility, ARM64 inference and Obtainium installation remain
unmeasured. See [timings](CI_TIMINGS.md), [size experiments](APK_SIZE.md) and
[task evidence](TASK_MATRIX.md).

## Next candidate
Voice staging now holds a stable private file lock across processes during
verification, staging and activation. A synthetic lock-conflict test checks
that no source is opened while another writer owns the lock and that a later
retry succeeds. The reviewed consumer and model graph fingerprints are
updated. This changes the reader implementation and requires a Full release.
Exact-source Android and release verification remain pending.

- Run 553 failed preflight because the graph also fingerprints the consumer
  inventory itself. The replacement updates that dependent fingerprint.
  No build or publication was authorized. The next exact-source run must
  validate the entire graph and the strengthened lock-conflict test.

- Run 50483253913, source dd1dd59905c27002d306d5b707fb935ff084bf94,
  passed both unit and emulator lanes, both Full builds and the shared
  verdict. Full v1.0.555 published and verified from GitHub. ARM64
  809502251 bytes SHA-256 e8880eaf463f97d686852aaceefcb69740a9ba640e0ec919c94569f56dc3668d;
  universal 830021794 bytes SHA-256 f983b9edb3ce33c9c3f13992244eda6b4ff7368bc8e581c5310a95df3febc922.
  The changed model reader graph deliberately held Light publication.
- Next candidate safely removes recognized abandoned FUTO staging trees under
  the writer lock. Unknown entries and links preserve the entire tree.
  Synthetic tests cover valid, unknown, linked and out-of-root stages.
  Consumer and graph fingerprints refreshed together. This requires Full.

- Run 50485107438, source cf8e62898b50c2beedafba53cab78e2d58c02e04,
  passed both unit and emulator lanes and both Full builds. Full v1.0.556
  was published and verified from GitHub. ARM64 809502251 bytes SHA-256
  941689fa599f9adb417bfac80a0f524d763eb62426648e488658b1eb8dbfbcdf;
  universal 830021794 bytes SHA-256
  7b802a41051561d31c43c01280ed1c7c4b2e3b518e25802bb200ca01b1aee167.
  Light was held for the changed reader graph.
- Workflow candidate checks the target's workflow tree against current main
  before preflight and signing. This prevents the late GitHub workflow
  permission failure observed on run 551. Five synthetic tests cover the
  comparison and unavailable API. Local Python suite 52 passed.

## Staged native smoke candidate

The swipe generation writer now verifies a synthetic native decode in a
private service process before renaming a stage into a generation. Existing
generations are probed once per writer process after digest verification.
A bounded failure preserves previous generations and basic typing. The
functional emulator exercises a real staged decode and rejects an unsafe
probe path after the signed-debug upgrade. Exact-source CI and publication
must establish the result before this checkpoint is accepted. This does not
cover every interruption boundary or voice-model preactivation.

- Run 50490772031 failed the shared verdict. Both unit lanes reported four
  Robolectric setup failures and the functional lane did not reach swipe
  readiness. No APK was published. The candidate now logs bounded probe
  outcomes, avoids killing an idle service process during rebinding, waits
  for the bounded native warmup in the gesture test, and records full unit
  failure stacks. Exact-source verification is pending.
- Run 50499858899 reproduced a Robolectric null service callback and
  timed out the device service probe. Full stacks identified the callback
  source. The replacement uses a private provider with bounded binder calls
  and an isolated watchdog, avoiding main-loop service callbacks. Native
  verification and publication remain pending.

## Verified staged model checkpoint

[Run 50505280574](https://github.com/Batmancpu/brrrBoard/actions/runs/50505280574)
passed both unit lanes, both emulator lanes, both Full builds and the shared
verdict. The synthetic upgrade probe exercised real isolated staged swipe
inference and rejected an invalid path. Both signed Full assets were
independently downloaded and verified in [v1.0.561](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.561).
ARM64 809502251 bytes SHA-256 d78a55236e783c9267e4582f316976a0e418a7fe2a6dd1ebf515395cb7bf34b2.
Universal 830021794 bytes SHA-256 f92d9d11a90be16384c994ea0d28d8c695c581681470d546c5b274098a3611d5.
Light was held because the reader graph changed. The next release retains
the exact graph and requests the separately filtered, paired Full/Light track.

## Verified paired release v1.0.563

[Run 50508652754](https://github.com/Batmancpu/brrrBoard/actions/runs/50508652754)
passed both unit lanes, functional and paired performance emulators, all
four builds, the shared verdict and four publication verification jobs.
[Full](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.563) and
[Light](https://github.com/Batmancpu/brrrBoard/releases/tag/light-v1.0.563)
are bound to 2f930b7ef5012b32323fa8b5e40d3b5dee51b432.

| Asset | Bytes | SHA-256 |
|---|---:|---|
| Full ARM64 | 809502251 | 0b375c74295d7138e199a6f988aa50c6308b53b563a2fac723747df42817e789 |
| Full universal | 830021794 | 7656a64c31f1f2ba73ecc46dd7ca273dbee734e1b93df8abdc9e7524ca3570b6 |
| Light ARM64 | 81671330 | d5c435e4992983b7cbf412ea9390124c81d175a4d7a866324212b3cc090cd313 |
| Light universal | 102190873 | d05b4975f4bb09dbb63b195d564bf102b64630c172712a1b0e3b1f8769a81ab5 |

Full is the default for fresh installs and recovery. Light requires the
prepared matching model graph. All four assets use the pinned production
certificate. The earlier Full-only v1.0.561 remains available.

## Context action ownership candidate

Footer action taps and delayed expiry now carry a unique presentation token
and monotonic deadline. Replaced, detached or expired controls cannot invoke
the current callback. Focused policy tests cover replacement and expiry.
Exact-source verification remains pending.

## Verified paired release v1.0.564

[Run 50511661513](https://github.com/Batmancpu/brrrBoard/actions/runs/50511661513)
passed both unit lanes, functional and paired performance emulators, all
four builds, shared verdict and all four published-asset verifications.
Source 668ce063954044fb7f0c35f7884f74719e5dfb46. Footer actions now validate their presentation token and
monotonic deadline before invocation or expiry. Focused tests cover
replacement and expiration.

[Full](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.564) and
[Light](https://github.com/Batmancpu/brrrBoard/releases/tag/light-v1.0.564)
retain the pinned production signer
5bb8f27e18c9b04fe2d144da4bfe961b031c8e0b11d55938d545b2fe9bbea268.

| Asset | Bytes | SHA-256 |
|---|---:|---|
| Full ARM64 | 809502251 | 7011fe1e4d33a3139c9922845f49c961930376b56ce4f9b960a815bbb89a49fc |
| Full universal | 830021794 | acb5caf0b06d4d6cd4e77fa67ba8912447f66e15aed09f37dfd32d58105adf32 |
| Light ARM64 | 81671330 | 3fe630373cb4dc600c4e6bfaf3e72c6c424ac36f20472993352218befae563a0 |
| Light universal | 102190873 | 0ab671af8616705447733942d3087c7e6143bb4850da5f056f987eb718db795d |

## Outstanding acceptance

Full remains the safe default for fresh and skipped installations. Light
requires a prepared matching graph. The isolated native probe verifies staged
swipe decoding on the x86_64 guest. Voice staging has digest verification;
native pre-activation proof on supported ARM64 remains open. Exhaustive
interruption boundaries, historical package skip paths, physical host and
accessibility behavior, matched power/PSS/latency measurements and real
Obtainium installation remain unverified. The 20–30 MB target and 20%
comparable CI median improvement are unproven. Current Light ARM64 is
81,671,330 bytes. No physical acceptance is inferred from emulator success.

## Voice staging candidate

The staged Fluid Pro pack is probed with synthetic silence in a private
ARM64 process before activation. A bounded failure preserves the previous
destination. Synthetic tests cover rejection and ordering. The x86_64
emulator cannot execute the ARM64 voice runtime, so native voice acceptance
remains unverified on hardware. Exact-source CI and publication are pending.

## Verified Full v1.0.565

[Run 50514692184](https://github.com/Batmancpu/brrrBoard/actions/runs/50514692184)
passed both unit and emulator lanes, both Full builds and shared verdict.
Both Full assets were downloaded and verified in
[v1.0.565](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.565).
ARM64 809502251 bytes SHA-256 e44ce951c1248aed6f4f0d982212bf0ec833d9410c3179626d6ed9646018b70f.
Universal 830021794 bytes SHA-256 11c4fa3a51ae09ef8c21c7f4ef4e1a24f16b58be03477b6c722e8b773ee0bd76.
Light was held because the reader graph changed. ARM64 native voice
execution remains unverified on physical hardware.

## Verified paired release v1.0.566

[Run 50517376047](https://github.com/Batmancpu/brrrBoard/actions/runs/50517376047)
passed both unit lanes, functional and paired performance emulators, all
four builds, shared verdict and all four publication verification jobs.
Source 5d362956288426082b3b3126b0c5a3556d1e3433.

[Full](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.566) and
[Light](https://github.com/Batmancpu/brrrBoard/releases/tag/light-v1.0.566)
use the pinned production certificate
5bb8f27e18c9b04fe2d144da4bfe961b031c8e0b11d55938d545b2fe9bbea268.

| Asset | Bytes | SHA-256 |
|---|---:|---|
| Full ARM64 | 809502251 | 2df0e2d7a1d96aa0b2449ddb51f35a7b7bccb82dea21ee5037a809d003508ce5 |
| Full universal | 830021794 | eef4493b7cb923d184361fd171386d2fd3ebea7c10b9b7058a47ba77d0177a61 |
| Light ARM64 | 81671330 | 8b440be4c44f40f5e8a9d8b135792ea6c650c4982ff0e6be5faafd28ab7966c3 |
| Light universal | 102190873 | db1d5000b3186ff476d01be334e1d55be9de00490ce387cb3099c6c7b38ac787 |

Full is the default and recovery route. Light requires the matching prepared
model graph. The staged voice probe is enabled for ARM64, with synthetic
failure and activation-order tests passing in CI. Its native execution on
physical ARM64 remains unverified. The directive remains open for exhaustive
interruption and historical upgrade paths, host/accessibility acceptance,
physical performance measurements and the unproven size and CI targets.
