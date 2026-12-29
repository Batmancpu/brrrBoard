"""Protect the coordinated exact-source release trust boundary."""
import json
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]
WORKFLOWS = ROOT / ".github" / "workflows"
RELEASE = WORKFLOWS / "obtainium-release.yml"

class CiWorkflowContractTest(unittest.TestCase):
    def test_required_runner_scripts_are_tracked(self):
        import subprocess
        required = ["tools/run-upgrade-emulator.sh", "tools/run-size-experiment.sh",
                    "tools/build-emulator-inputs.sh", "tools/run-android15-gesture-ci.sh"]
        subprocess.run(["git", "ls-files", "--error-unmatch", *required], cwd=ROOT,
                       check=True, stdout=subprocess.DEVNULL)

    def setUp(self):
        self.text = RELEASE.read_text()
        self.jobs = dict(re.findall(r"(?ms)^  (preflight|verify|emulator|build_perf_inputs|performance_pair|performance|shared_verdict|build|publish|build_universal|publish_universal|build_light_arm64|build_light_universal|publish_light_arm64|publish_light_universal):\n(.*?)(?=^  (?:preflight|verify|emulator|build_perf_inputs|performance_pair|performance|shared_verdict|build|publish|build_universal|publish_universal|build_light_arm64|build_light_universal|publish_light_arm64|publish_light_universal):\n|\Z)", self.text))

    def test_single_entrypoint(self):
        self.assertEqual({p.name for p in WORKFLOWS.glob("*.yml")}, {RELEASE.name})
        self.assertEqual(set(self.jobs), {"preflight", "verify", "emulator", "build_perf_inputs", "performance_pair", "performance", "shared_verdict", "build", "publish", "build_universal", "publish_universal", "build_light_arm64", "build_light_universal", "publish_light_arm64", "publish_light_universal"})
        for obsolete in ( "Waiting for exact-commit debug CI", "actions/runs?per_page"):
            self.assertNotIn(obsolete, self.text)

    def test_main_and_exact_source_parallel_required_jobs(self):
        self.assertIn("branches: [main]", self.text)
        for name in ("preflight", "verify", "emulator", "build_perf_inputs", "build", "publish"):
            self.assertIn("ref: ${{ github.sha }}", self.jobs[name])
            self.assertIn("git rev-parse HEAD", self.jobs[name])
        self.assertIn("steps: *variant_build_steps", self.jobs["build_universal"])
        self.assertIn("steps: *variant_publish_steps", self.jobs["publish_universal"])
        for name in ("verify", "emulator", "build_perf_inputs", "build", "build_universal"):
            self.assertIn("needs: preflight", self.jobs[name])
        publish = self.jobs["publish"]
        for needle in ("needs: [preflight, verify, emulator, shared_verdict, build]", "github.ref == 'refs/heads/main'", "needs.verify.result == 'success'", "needs.build.result == 'success'"):
            self.assertIn(needle, publish)

        secondary = self.jobs["publish_universal"]
        self.assertIn("needs: [preflight, verify, emulator, shared_verdict, build_universal]", secondary)
        self.assertIn("needs.build_universal.result == 'success'", secondary)
        self.assertNotIn("needs.build.result", secondary)
        for job in (publish, secondary):
            self.assertIn("needs.emulator.result == 'success'", job)
            self.assertIn("needs.shared_verdict.result == 'success'", job)
            self.assertIn("needs.preflight.outputs.publication_held == 'false'", job)
        self.assertIn("tools/release-review-hold.txt", self.jobs["preflight"])
        self.assertIn("run-android15-gesture-ci.sh", self.jobs["emulator"])
        runner = (ROOT / "tools" / "run-android15-gesture-ci.sh").read_text()
        self.assertIn("prepare-emulator-sdk.sh", runner)
        self.assertIn("system-images;android-35;default;x86_64", (ROOT / "tools/prepare-emulator-sdk.sh").read_text())
        self.assertIn('test "$gestures" = 0', runner)
        self.assertIn('test "$brain" = 0', runner)
        self.assertIn("suite: [functional]", self.jobs["emulator"])
        pairs = self.jobs["performance_pair"]
        self.assertIn("needs: [preflight, build_perf_inputs]", pairs)
        self.assertIn("pair: [1, 2, 3, 4, 5]", pairs)
        self.assertIn("fail-fast: false", pairs)
        self.assertIn("checksums.sha256", pairs)
        self.assertIn('run-android15-gesture-ci.sh performance "${{ matrix.pair }}"', pairs)
        self.assertIn("needs: performance_pair", self.jobs["performance"])
        self.assertIn("actions/download-artifact@v4", self.jobs["performance"])
        self.assertIn("compare_prediction_performance.py", self.jobs["performance"])
        self.assertIn("needs: [preflight, verify, emulator, performance]", self.jobs["shared_verdict"])
        self.assertIn("fail-fast: false", self.jobs["emulator"])
        self.assertIn('if [[ "$suite" == functional ]]', runner)
        self.assertLess(runner.index("run-gesture-emulator.sh"), runner.index("run-brain-emulator.sh"))
        self.assertIn("run-upgrade-emulator.sh", runner)
        upgrade = (ROOT / "tools/run-upgrade-emulator.sh").read_text()
        self.assertIn('adb install -r "$candidate"', upgrade)
        self.assertIn("run_probe seed", upgrade)
        self.assertEqual(upgrade.count("run_probe verify"), 2)
        builds = (ROOT / "tools/build-emulator-inputs.sh").read_text()
        self.assertIn("--max-workers=1", builds)
        self.assertIn('wait "$sdk"', builds)
        self.assertIn("prepare-emulator-sdk.sh", builds)
        self.assertIn('wait "$candidate"', builds)
        self.assertIn('wait "$reference"', builds)
        self.assertIn("sha256sum -c", builds)
        self.assertLess(builds.index("sdkmanager"), builds.index('./gradlew --no-daemon --max-workers=1'))
        self.assertIn("ndk;28.0.13004108", builds)
        self.assertIn("actions/cache@v4", self.jobs["emulator"])
        self.assertIn("actions/cache@v4", self.jobs["build_perf_inputs"])
        self.assertIn("if: matrix.compatibility == 'false'", self.jobs["verify"])
        self.assertLess(runner.index("wait_for_gesture_ui.py"), runner.index("run-gesture-emulator.sh"))
        self.assertIn("run-gesture-performance-pair.sh", runner)
        self.assertNotIn("build_universal", publish)
        self.assertIn("APK_VARIANT: arm64-v8a", self.jobs["build"])
        self.assertIn("APK_VARIANT: universal", self.jobs["build_universal"])
        self.assertIn("group: brrboard-publish-", secondary)
        self.assertIn("group: brrboard-publish-", publish)

    def test_submodule_checkout_hydrates_runtime_lfs_without_demo_gif(self):
        action = ROOT / ".github" / "actions" / "restore-source-submodules" / "action.yml"
        self.assertTrue(action.is_file())
        action_text = action.read_text()

        # Keep root-repository LFS enabled, but initialize pinned submodules
        # without automatic smudge so one nonessential Hugging Face demo cannot
        # abort every matrix job before the actual Android checks begin.
        self.assertEqual(self.text.count("submodules: false"), 7)
        self.assertEqual(self.text.count("submodules: recursive"), 0)
        self.assertEqual(self.text.count("lfs: true"), 7)
        self.assertEqual(self.text.count("uses: ./.github/actions/restore-source-submodules"), 7)

        for required in (
            "GIT_LFS_SKIP_SMUDGE=1",
            "submodule update --init --force --recursive",
            "submodule update --init --force --depth=1 --recursive",
            "lfs.fetchexclude",
            "animations/swipe_demo_computer.gif",
            "lfs pull origin",
            "futo-swipe",
        ):
            self.assertIn(required, action_text)

        self.assertIn('full-history: "false"', self.jobs["verify"])
        self.assertIn('full-history: "false"', self.jobs["build"])
        self.assertIn('full-history: "false"', self.jobs["publish"])
        self.assertIn("checkout-path: gesture-baseline", self.jobs["build_perf_inputs"])
        self.assertNotIn("checkout-path: gesture-baseline", self.jobs["performance_pair"])
        self.assertIn('git -C "$swipe_models" lfs pull origin', action_text)
        self.assertIn('git -C "$swipe_library" lfs pull origin', action_text)

    def test_full_unit_suite_both_flags_failure_and_skip_gate(self):
        verify = self.jobs["verify"]
        self.assertIn('compatibility: ["true", "false"]', verify)
        self.assertEqual(verify.count("./gradlew --no-daemon --stacktrace testRunTests"), 1)
        self.assertNotIn("continue-on-error:", verify)
        self.assertIn("assert reports", verify)
        self.assertIn('r.get("skipped", 0)', verify)
        self.assertIn("if: failure()", verify)
        self.assertIn("testRunTestsUnitTest/*.xml", verify)

    def test_scope_and_release_notes(self):
        preflight = self.jobs["preflight"]
        for needle in ("refs/tags/$last_signed_tag^{commit}", 'git diff --name-only "$release_base" "$GITHUB_SHA"', "workflow_dispatch", "No shipped application or release infrastructure inputs changed", "docs/releases/notes.json"):
            self.assertIn(needle, preflight)
        for name in ("build", "publish", "build_universal", "publish_universal"):
            self.assertIn("needs.preflight.outputs.product_changed == 'true'", self.jobs[name])
        self.assertIn("- 'docs/releases/notes.json'", self.text)
        self.assertNotIn("- 'docs/**'", self.text)
        notes = json.loads((ROOT / "docs/releases/notes.json").read_text())
        self.assertEqual(notes["schema"], 1)
        self.assertTrue(notes["summary"].strip() and notes["changes"])

    def test_artifact_integrity_and_signing_isolation(self):
        build, publish = self.jobs["build"], self.jobs["publish"]
        for identity in ("GITHUB_RUN_ID", "GITHUB_SHA", "GITHUB_RUN_NUMBER", "BUNDLE_MODE"):
            self.assertIn(identity, build)
            self.assertIn(identity, publish)
        self.assertIn("ci_release_artifact.py create", build)
        self.assertIn("ci_release_artifact.py verify", publish)
        self.assertIn("needs.build.outputs.artifact_name", publish)
        self.assertIn("needs.build.outputs.attempt", publish)
        self.assertLess(publish.index("ci_release_artifact.py verify"), publish.index("OBTAINIUM_KEYSTORE_BASE64"))
        for name in ("preflight", "verify", "emulator", "build", "build_universal"):
            self.assertNotIn("OBTAINIUM_KEYSTORE", self.jobs[name])
            self.assertNotIn("contents: write", self.jobs[name])
        for needle in ("contents: write", "keystore_cert", "apksigner", "zipalign"):
            self.assertIn(needle, publish)

    def test_apk_checks_before_and_after_signing(self):
        for name in ("build", "publish"):
            for needle in ("verify_distribution_abi.py", "audit_public_apk.py --apk", "verify_futo_swipe_packaging.py", "verify_clean_dictionary_assets.py", "verify-voice-model-packaging.sh", "verify-gtcrn-packaging.sh", "verify-brrclean-packaging.sh", "verify-voice-endpoints-packaging.sh", "verify_contextlm_experiment_packaging.py", "application-debuggable", "allowBackup", "fullBackupContent", "version_history.json", "ACCESS_NETWORK_STATE"):
                self.assertIn(needle, self.jobs[name])
        self.assertIn("gh release download", self.jobs["publish"])

    def test_queue_and_version_immutability(self):
        self.assertIn("queue: max", self.text)
        self.assertIn("cancel-in-progress: false", self.text)
        publish = self.jobs["publish"]
        for needle in ("last_run >= GITHUB_RUN_NUMBER", "Refusing to overwrite an existing tag", "publish=false", "gh release upload", '--target "$GITHUB_SHA"'):
            self.assertIn(needle, publish)
        self.assertNotIn("--clobber", publish)

    def test_parallel_gradle_builds_do_not_share_configuration_keystore(self):
        builds = (ROOT / "tools/build-emulator-inputs.sh").read_text()
        self.assertIn('"$baseline_home/caches/modules-2"', builds)
        self.assertIn('"$baseline_home/wrapper"', builds)
        self.assertNotIn('for shared in caches wrapper', builds)
        self.assertIn('GRADLE_USER_HOME="$baseline_home"', builds)
