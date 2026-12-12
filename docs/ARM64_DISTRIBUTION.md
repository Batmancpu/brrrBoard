# ARM64-first distribution (owner GO 2026-12-12)

One app, one main branch, one version/tag, two standalone APKs:
- brrBoard_arm64-v8a_<version>.apk: primary, ARM64 only.
- brrBoard_universal_<version>.apk: all four existing ABI targets.

Each variant has an isolated Gradle build and source-bound artifact, with shared full tests and separate signing/publishing jobs. A publication mutex serializes release creation and append-only variant uploads. A failing variant cannot prevent its successful peer from publishing; shared test/security failures prevent both. Only rerun failed jobs for transient failures; if source changes, use a new release version. Never overwrite a published asset. Keep existing bootstrap history and installed model weights.

Obtainium: select the ARM64 asset or use regex `^brrBoard_arm64-v8a_.*\.apk$`. A strict filter can require manual fallback when only universal exists. Existing same-version installs may need manual reinstall of the alternate APK, never uninstall first. Android replaces the original APK and its package-managed native libraries on upgrade; no app-data purge. Imported swipe libraries and their verified backup/recovery files are user data, not obsolete packages. Preserve installed private models, encrypted checkpoints and learned dictionaries.

The pinned native ASR fetch deliberately stages ARM64 only. Universal preserves prior non-ARM64 keyboard compatibility; do not claim offline ASR on other architectures without an independently tested upstream runtime. Existing native vectorization workaround for NDK compiler crashes remains. No measured performance claim until physical benchmarks. Device acceptance: install signed ARM64 over current universal, verify keyboard selection, settings, imported library, typing/swipe, voice, clipboard, recovery, memory/startup/frame pacing and battery. Compare actual APK size and native payload metrics; no broad cache deletions.

CI candidate verification and real-device acceptance pending.
