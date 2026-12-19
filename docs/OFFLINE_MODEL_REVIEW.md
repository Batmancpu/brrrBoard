# Offline model review

The release workflow checks `tools/offline-model-graph.json` against the
current readers and pinned inputs before approving a lightweight release.
The graph records model generations, dependency edges, input/output contracts,
licenses and source revisions for FUTO and Fluid Pro, and reader fingerprints.
The native and voice fetch scripts pin the remaining public dependencies.
The full release remains the default for a missing or changed baseline.

For a model or reader change, inspect the affected nodes and their dependents.
Review metadata, tokens, shapes, runtime operators and ABI support against
the actual readers and smoke tests. Update the contract ID when the data or
interface changes. Record the supported starting releases, required bundled
files, skipped-upgrade behavior, rollback and measured sizes in the change.
Run `python3 tools/offline_model_graph.py --refresh` only after that review,
inspect the resulting diff, then run
`python3 tools/offline_model_graph.py --base <published-source-sha>`.
A changed graph requires a Full release. Unknown generations cannot use the
lightweight route. Keep model bytes and executables within the established
signed APK and verified private data boundaries.

Each production build uploads a compressed public APK entry inventory with
sizes, offsets, compression, digests and duplicate names. Unclassified
reader/source entries require manual inspection. Compare inventories from
Full and lightweight builds for the same source and ABI. APK inventories
measure package size, not installed storage, power or physical latency.
