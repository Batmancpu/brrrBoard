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
