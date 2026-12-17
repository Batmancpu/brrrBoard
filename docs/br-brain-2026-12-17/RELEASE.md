# Delivery · Run this for every B1–B6 release

[Order](README.md) · [Shared tests](FIXTURES.md) · [Ledger](PROGRESS.md)

**Applies after explicit implementation GO only.** The owner authorizes continuous execution with one stable signed release per complete batch. Never require routine prompts between batches. Repairs are part of the same batch. Do not send messages, open issues or publish elsewhere.

## R0 · Establish the exact starting state

1. Read [repository instructions](../../AGENTS.md), [current context](../../PROJECT_CONTEXT.md), [distribution](../ARM64_DISTRIBUTION.md), [history policy](../VERSION_HISTORY_POLICY_2026_11_20.md) and the live [obtainium-release.yml L1](../../.github/workflows/obtainium-release.yml#L1) workflow. Check main, local changes, active pushes, run queue, current holds, releases, tags and latest successful assets. Inspect diffs since v1.0.511. A later documentation commit need not have a release.
2. Reconcile [PROGRESS.md](PROGRESS.md) with the code, source of each release and workflow status. A stale “pending” row is not a reason to republish. A green run without a stable matching APK is not delivery. If a prior attempt is running, resume monitoring it. If a prior attempt failed, inspect it before editing. Keep concurrent user changes intact. Never overwrite an unexpected unrelated product change or publish unreviewed work under this authorization.
3. Use an authenticated local checkout where available. Otherwise use the connected GitHub tools. For each write read the live main tip and its tree, create changed blobs and a tree based on that exact tree, then a single-parent commit and non-force update with expected head. On divergence inspect the diff, port changes to the new head and repeat checks. Do not upload an entire stale tree, force, rewrite history or create a separate branch.
4. Canonical GitHub read targets relative to `https://api.github.com/repos/Batmancpu/brrrBoard/` are `branches/main`, `actions/runs?branch=main&per_page=30`, `actions/runs/{id}/jobs`, `releases/latest`, `releases/tags/{tag}` and `git/ref/tags/{tag}`. Use repository tools for exact-SHA runs, jobs, logs and artifacts. If the UI or one tool hides a job, inspect the equivalent permitted GitHub API or workflow log. Never expose credentials, outputs containing keys or owner-specific data.
5. At this baseline push paths include `app/**`, `tools/**`, build inputs, the workflow itself and `docs/releases/notes.json`. A product push on main can sign automatically. Do all edits and static checks for a batch before one coordinated push. No mid-batch push for convenience. No automatic ASR bootstrap. Never use a release workflow as a private test unless publication is positively held.

## R1 · Prepare and test

Use Java 21 and repository-pinned Gradle, Android SDK/NDK, recursive submodules and Git LFS. Verify clean input, source SHA and real model assets. Follow the current workflow if commands have changed. Examples below are for a local build-capable checkout during implementation. Do not commit generated manifests, fixture results, native binaries or downloaded weights. No local signing key required.

```bash
git status --short
git rev-parse HEAD
git submodule status --recursive
git lfs status
git diff --check
python3 -m unittest discover -s tools/tests -p 'test_ci_workflow_contract.py' -v
python3 -m unittest discover -s tools/tests -p 'test_private_log_contract.py' -v
python3 -m unittest discover -s tools/tests -p 'test_app_profile_privacy_contract.py' -v
python3 -m unittest discover -s tools -p 'test_generate_version_history.py' -v
python3 -m unittest discover -s tools -p 'test_ci_release_artifact.py' -v
python3 -m unittest discover -s tools -p 'test_fluid_pro_release_policy.py' -v
python3 -m unittest discover -s tools -p 'test_contextlm_training_contract.py' -v
python3 -m unittest discover -s tools -p 'test_evaluate_ngram_predictions.py' -v
```

In an isolated checkout stage the normal dependencies exactly as CI. Review those scripts before running. Tests under both compatibility flags are different from the two distribution ABIs.

```bash
set -euo pipefail
python3 tools/generate_version_history.py --output app/src/main/assets/version_history.json
bash tools/fetch-board-sherpa-onnx.sh
bash tools/fetch-board-gtcrn.sh
bash tools/fetch-board-brrclean.sh
bash tools/fetch-board-voice-endpoints.sh
for flag in true false
do
  ORG_GRADLE_PROJECT_compatibilityEdition="$flag" ./gradlew --no-daemon --stacktrace testRunTests
done
./gradlew --no-daemon --stacktrace :app:assembleDebug :app:assembleDebugAndroidTest -PdistributionAbi=universal
```

Also run the targeted unit and Android tests in the active chapter. Use real test report counts. Never treat a no-tests-matched result as a pass. Preserve the [native replay and context verification](../../.github/workflows/obtainium-release.yml#L215). Keep the pinned baseline paired performance job and extend it as specified in FIXTURES. `tools/run-android15-gesture-ci.sh` expects a disposable hosted runner and a second baseline checkout. Never aim it at an owner phone. If local Gradle, SDK or network access is absent, complete source review and available static checks, then use the repository's gated CI. Do not give the owner manual build work.

## R2 · Release contents and source review

- Update `docs/releases/notes.json` in the **same commit** as every application-changing update. Use schema 1 with `summary` and `changes` entries containing `title` and `detail`, following the current file and generator constraints. Cover the full new delta since the last actual signed production release. Do not carry forward unrelated already-released claims, invent version timestamps or say a phone test passed without evidence. Keep private identities, prompts and internal diagnostic material out of release notes.
- Add one concise batch entry in `PROJECT_CONTEXT.md`, mark the ledger candidate and reference the relevant chapter. Use `docs/ENGINEERING_HANDOFF.md` for navigation only if useful. Edit AGENTS only for a genuinely durable changed rule. Never claim a future commit SHA, test pass, publication or owner approval inside its own source commit.
- Review the complete staged diff including untracked assets. Verify untouched permanent signer, package, network permission removal, source provenance, physical data exclusions, existing model install paths and applicable credits. No keys, raw captures, private paths, owner device or contact data. Keep the cumulative notes gate, workflow identity, concurrency, native checks, signing conditions and action permissions intact.
- Check `tools/release-review-hold.txt` and current holds. Never remove another person's or a standing review hold to obtain a release. If a candidate needs full gated CI before publication, use the existing documented hold only when safe and owned by this work. Commit the tested product delta with notes. Verify all candidate jobs. Remove only the temporary hold created by this work after comparing the actual tested tree. Confirm remaining product and notes delta versus last signed source still triggers the full fresh run. A held run is never a release. Do not create a second automatic push if publication is already in progress.

## R3 · Poll, diagnose, recover

1. After updating main, get the exact SHA push run for `.github/workflows/obtainium-release.yml`. Match repository, branch, event, head and workflow. Save ID, attempt, run number and URL. If absent, confirm branch tip, paths, workflow enablement, queue and existing runs. Do not dispatch duplicates or repeatedly push empty commits.
2. Poll directly after roughly 30 seconds initially and around 60 seconds while unchanged, sooner on meaningful state changes. Respect rate limits and server retry hints. Use the wait for independent read-only checks or preparation in a private scratch workspace. Never update main for another batch until the current release resolves. No hourly automation standing in for direct checks.
3. Verify `preflight`, `verify (true)`, `verify (false)`, `emulator`, `build`, `build_universal`, `publish` and `publish_universal`. Read the failed step and the first actionable error, not just the final exception. Preserve success/skip/failure per job. Look at test XML, native crashes and sanitized fixture evidence. A matrix peer may still be running.
4. For transient infrastructure failure on identical source, rerun only failed jobs and dependencies when supported. Recheck attempt provenance. For deterministic failure, add or preserve a reproduction, fix the cause, rerun available checks, create a new exact-parent correction with current notes and follow the new run. Never bypass checks, mask flaky assertions, widen timeouts as the sole fix or repeatedly retry unchanged deterministic failures.
5. If ARM64 or universal has already published, treat those exact bytes as immutable. For a transient missing peer, retry its failed path on the same source when supported. For a code change publish a **new version**, keep the old release intact and document both. A new source must pass all shared and variant gates again. Do not silently accept one failed variant when its repair is possible.
6. If shared test failures prevent signing, fix them before proceeding. If blocked by unavailable signing authority, an explicit hold, irreconcilable concurrent work, service outage or exhausted tools, continue safe independent work, save exact recovery information and distinguish genuine remaining blockers from ordinary engineering choices. Never claim future background execution.

| Symptom | First check | Safe repair |
|---|---|---|
| Red tests around “consume once” | Is the failure precisely the intentional B1 change? | Update the semantic assertion with stronger repeated/expiry tests. Preserve independent privacy and cancellation coverage. |
| Empty or stale mixed suggestions | Determine first failure among eligibility, table, dictionary, freshness and slot mapping | Repair that step. No blanket threshold decrease. |
| “FUTO ready” and no words | Confirm tail route, active ABI, layout, trie and filters | Repair actual integration. Preserve cold fallback. No manual user library requirement. |
| Android suite missing or apparently green | Inspect instrumentation output, expected methods, crash buffer and APK under test | Fail empty runs. Restore real fixture startup. Keep the old exact gesture suite. |
| Model packaging fails | Check LFS pointer, submodule SHA, verified bytes, ABI, release mode | Restore pinned inputs. Never change checksums merely to pass. |
| Stale result or wrong host text | Compare request identity and post-write evidence | Cancel before mutation. After ambiguous dispatch never issue the same edit again. |
| Green verification, no release | Check product diff, hold, skipped publish needs, notes, stale version and tag | Correct scope or recover failed path. Do not call verification a delivered APK. |

## R4 · Verify publication, then move immediately

The existing workflow derives `versionCode=N`, `versionName=1.0.N` and `v1.0.N` from the **actual run number**. Repairs and skipped publications can leave gaps. Never predict the next tag.

1. Verify non-draft, non-prerelease GitHub release and tag commit exactly match the intended production SHA. Verify the expected assets `brrBoard_arm64-v8a_1.0.N.apk` and `brrBoard_universal_1.0.N.apk` under the same tag. Each must be uploaded, nonempty and have a distinct valid SHA-256 matching its verified file. Confirm normal unbundled ASR mode, no expensive repeat bootstrap. Never enable `bundle_fluid_pro_model` or reactivate a special edition.
2. Check both **Verify published APK from GitHub** steps and corresponding API metadata. The workflow [obtainium-release.yml L655](../../.github/workflows/obtainium-release.yml#L655) downloads the published bytes, compares size and digest, verifies zip alignment, pinned original signing certificate, application ID `com.mangoloads.board`, label, nondebuggable build, ABI, version, offline permissions, backup and packaging. If downloads are available independently, verify again. Identify whether evidence came from CI or independent inspection. No printing signer secrets.
3. ARM64 is primary. Obtainium filter `^brrBoard_arm64-v8a_.*\.apk$`. Check the stable release URL and direct asset URL. No claim about what is installed or automatically updated on a device unless observed.
4. Immediately append evidence to [PROGRESS.md](PROGRESS.md) and close the single project context record. Prefer combining documentation with the next batch when safe. Otherwise a Markdown-only exact-parent update is appropriate after confirming live paths still skip it. A documentation commit is never the published SHA. Re-read main and then **start the next row without asking**.
5. After B6 reconcile all six rows, clear no data, leave no intentional pending release or unreported failure. Return release links, latest actual APK links, per-batch verification, measured improvements, exceptions, deferred hardware tests and constrained features. State exactly what remains unverified.
