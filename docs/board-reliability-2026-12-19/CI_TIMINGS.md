# Chapter 10 timing evidence

Gate wall time excludes publication. Historical times use GitHub job start and
completion timestamps. New times use first and last job log timestamps and
are approximate. Runs had different source changes, cache states and hosted
runner load. These measurements do not establish a controlled speedup.

| Run | Gate seconds | Emulator seconds | Result |
| --- | ---: | --- | --- |
| [50289289461](https://github.com/Batmancpu/brrrBoard/actions/runs/50289289461) | 881 | 856 | Successful |
| [50292321910](https://github.com/Batmancpu/brrrBoard/actions/runs/50292321910) | 746 | 719 | Successful |
| [50295725356](https://github.com/Batmancpu/brrrBoard/actions/runs/50295725356) | 843 | 818 | Successful |
| [50299017879](https://github.com/Batmancpu/brrrBoard/actions/runs/50299017879) | 818 | 789 | Successful |
| [50301979272](https://github.com/Batmancpu/brrrBoard/actions/runs/50301979272) | 729 | 700 | Successful |
| [50447434286](https://github.com/Batmancpu/brrrBoard/actions/runs/50447434286) | 800 | 763 | Successful |
| [50451376519](https://github.com/Batmancpu/brrrBoard/actions/runs/50451376519) | ~799 | 775 functional 616 | Successful |
| [50451679249](https://github.com/Batmancpu/brrrBoard/actions/runs/50451679249) | ~693 | 656 functional 529 | Successful |

The five-release historical median is 818 s. The two successful split runs
have a median of approximately 746 s, about 9% lower. The latest run was
approximately 15% lower. The 20% goal remains unproven. Publication was held
in the new runs, so compare gate time only.

The first split experiment [50448754811](https://github.com/Batmancpu/brrrBoard/actions/runs/50448754811)
failed in the performance build when concurrent Gradle processes attempted
to install the same NDK. [50449639070](https://github.com/Batmancpu/brrrBoard/actions/runs/50449639070)
failed on an ORT staging variable. [50449868164](https://github.com/Batmancpu/brrrBoard/actions/runs/50449868164)
failed when a Gradle seed download received HTTP 429. All three causes were
corrected before the successful runs above.

The functional and paired-performance guests are isolated. The paired
baseline and candidate builds share a preinstalled NDK, an ephemeral debug
signer and verified native inputs. Debug APKs remain on the runner. Guest
SDK preparation overlaps compilation, and measurement starts after both
builds finish. Public archive cache entries are verified on restore. The
historical seed is generated from its own rules against the pinned corpus.

Run [50466052841](https://github.com/Batmancpu/brrrBoard/actions/runs/50466052841)
passed both emulator lanes and the shared gate. Log spans were 470 s for
functional and 813 s for paired performance, with about 856 s from preflight
start to shared verdict completion. This run included additional upgrade
checks and differs in source and cache state. It does not establish the 20%
target. The independent unsigned size comparison failed and is being retested.

Run [50468394845](https://github.com/Batmancpu/brrrBoard/actions/runs/50468394845)
passed all gates and all four published-asset checks. Job timestamps give
906 s from preflight start to shared verdict completion, 336 s functional
and 848 s paired performance job duration. The independent size experiment
ran for 677 s concurrently. Publication finished at 09:24:31 UTC.
Additional full/light builds and different runner load prevent a controlled
comparison with the historical 818 s median. The 20% target remains unproven.

## Expanded run evidence

The following values come from GitHub job and artifact metadata. Queue is
workflow creation to first job start, including the workflow concurrency queue.
Runner minutes are the sum of each non-skipped job duration rounded up to
minutes, including publication. Artifact volume is the sum of reported
artifact sizes, not network billing. Gate time excludes publication. Historical
runs and current runs have different test scope and cache state. Cache warmth
cannot be established consistently from historical logs.

| Run | Queue s | Gate s | Runner min | Artifact bytes |
|---|---:|---:|---:|---:|
| [50289289461](https://github.com/Batmancpu/brrrBoard/actions/runs/50289289461) | 7 | 881 | 44 | 204106115 |
| [50292321910](https://github.com/Batmancpu/brrrBoard/actions/runs/50292321910) | 7 | 746 | 41 | 204618756 |
| [50295725356](https://github.com/Batmancpu/brrrBoard/actions/runs/50295725356) | 3 | 843 | 45 | 204078030 |
| [50299017879](https://github.com/Batmancpu/brrrBoard/actions/runs/50299017879) | 8 | 818 | 41 | 204375943 |
| [50301979272](https://github.com/Batmancpu/brrrBoard/actions/runs/50301979272) | 8 | 729 | 38 | 204224168 |
| [50451376519](https://github.com/Batmancpu/brrrBoard/actions/runs/50451376519) | 7 | 801 | 49 | 203303853 |
| [50451679249](https://github.com/Batmancpu/brrrBoard/actions/runs/50451679249) | 598 | 697 | 43 | 204084534 |
| [50466052841](https://github.com/Batmancpu/brrrBoard/actions/runs/50466052841) | 320 | 859 | 68 | 1651543274 |
| [50468394845](https://github.com/Batmancpu/brrrBoard/actions/runs/50468394845) | 6 | 906 | 83 | 1836805379 |
| [50474852436](https://github.com/Batmancpu/brrrBoard/actions/runs/50474852436) | 2112 | 782 | 64 | 1835916805 |
| [50477758051](https://github.com/Batmancpu/brrrBoard/actions/runs/50477758051) | 1223 | 891 | 74 | 1835253335 |

The five historical gates have median 818 s. The six successful split gates
shown have median 830 s. These are different workloads, and this evidence does
not establish the 20% target. A failed queued workflow delayed later runs.
The new 20-minute unit-step timeout and bounded test-worker forks were added
after run 550 stalled; run 552 passed both unit lanes. The 549 and 550 runs
failed, 551 passed all tests but failed publication, and 552 passed all gates
and all four published-asset verifications. The selected successful-run logs
contained no HTTP 429 messages; the earlier failed rate-limit experiment is
recorded above.

Run 552 spent 637 s in the functional job and 833 s in paired performance.
The functional build took 260 s plus 55 s for the upgrade version. The gesture
matrix completed 16 tests and a separate glide test, followed by 3 Brain tests
and the signed-debug upgrade and repair probes. Splitting the latter short
groups would duplicate the isolated candidate build and would not shorten this
run's performance critical path. Keep the functional group together until
measurements justify another guest. The two emulator jobs remain isolated,
and the performance guest retains reversed baseline/candidate pairs.

## Run 557

[50487271651](https://github.com/Batmancpu/brrrBoard/actions/runs/50487271651)
passed both unit and emulator lanes, all four builds and all four published
asset checks. The gate took 955 s from first job start. Functional took
429 s and paired performance took 919 s. Full ARM64/universal builds took
314/377 s and Light ARM64/universal builds took 339/409 s. The complete run
used 71 rounded runner minutes and produced 1,836,198,234 artifact bytes.
The performance lane remains the critical path. The gate is slower than the
historical 818 s median, and differing test scope and runner load prevent a
controlled speedup claim. Retain all checks and the isolated paired workload.
