# Deep Researching the Feasibility of Our Project

**Status:** Architecture implemented; OEM cold-start behaviour remains unverified on the target phone.  
**Research boundary:** The remaining blocker is the only active question in this record: starting the brrSpeak process on demand from brrBoard when brrSpeak is not running, without opening brrSpeak's activity or switching keyboards.  
**Repository snapshot audited:** brrBoard `main` at `1193ffb09e4fd7417cb5105273581b363dd01021`; Dictator-/brrSpeak `main` at `600d1e667ef1b42624962791166251e8e9f7c58a`.  
**Target handset:** OPPO Reno10 5G (CPH2531), Android 15, ColorOS 15.

> This is a source-and-history audit, not proof of a successful cold start on the physical device. Green CI validates source/build/test contracts; it does not prove that Oplus permits another app to cold-start brrSpeak.

## 1. Executive status

The cross-app dictation architecture is in place. brrBoard captures audio while it is the active keyboard, finalises a private PCM file, and sends a read-only file descriptor to a dedicated exported brrSpeak bound service. brrSpeak runs the recording through its existing recognition pipeline and returns the final transcript. The current implementation first invokes a narrowly scoped, UID-verified ContentProvider in brrSpeak, retains a provider client during the subsequent explicit service bind, and then calls `bindService()` with `BIND_AUTO_CREATE`.

**The unresolved problem is not transcription or the audio wire protocol. It is whether this provider-first / bound-service startup sequence reliably creates and connects to a non-running brrSpeak process on this OPPO ColorOS 15 build.**

The repository documents an owner-observed distinction:

- The record-first handoff worked when brrSpeak was already open.
- When brrSpeak was not running, the first direct bound-service implementation reported that the brrSpeak service was unavailable.
- A provider-based wake-up was then implemented as a possible OEM-compatible process-start mechanism.
- The historical implementation notes explicitly leave real ColorOS cold-start acceptance pending. The current test and workflow records do not establish that the provider solves it.

Therefore the correct verdict is **implemented mitigation, device-level cold-start result unknown**. Do not label the blocker fixed until the prescribed physical-device experiment passes repeatedly.

## 2. Applications and fixed constraints

| Item | brrBoard | brrSpeak |
|---|---|---|
| Repository | [Batmancpu/brrrBoard](https://github.com/Batmancpu/brrrBoard) | [Batmancpu/Dictator-](https://github.com/Batmancpu/Dictator-) |
| Package | `com.mangoloads.board` | `com.mangoloads.speak` |
| Role | Active Android keyboard / IME; audio capture and text insertion | Transcription engine and receiving IPC service |
| Process requirement | Already foreground/active as the keyboard when the user records | Must be able to start on demand without showing its activity |
| Network constraint | Must retain zero `INTERNET` and `ACCESS_NETWORK_STATE` permissions | Existing configured recognition provider remains responsible for transcription networking, when applicable |

Target test environment:

- OPPO Reno10 5G, model CPH2531.
- Android 15 / ColorOS 15.
- MediaTek Dimensity 7050.
- No root, Shizuku, USB debugging, ADB, or PC-based device test.
- User-facing test actions must be possible through Android settings, Recents, and normal app UI.

Non-negotiable product constraints:

1. brrBoard remains the selected and active keyboard.
2. No brrSpeak activity or popup may appear during dictation.
3. No keyboard switch is allowed.
4. No clipboard transfer is used.
5. brrBoard must not gain Internet/network-state permissions.
6. No permanently running background service is introduced merely to keep brrSpeak alive.
7. brrSpeak must not silently take a second microphone recording; it consumes the already captured audio.
8. Explicit Android Force Stop is not to be bypassed.

The user has declared the rest of the architecture resolved and has restricted the remaining research to this blocker and directly adjacent process-start/lifecycle causes. Reopen other subsystems only when a concrete dependency on them is demonstrated.

## 3. Current architecture (source-verified)

### 3.1 Record-first audio handoff

1. brrBoard's active IME captures 16 kHz, mono, PCM16 audio through `AudioRecord` using `VOICE_RECOGNITION`.
2. It writes the recording to a uniquely named, app-cache-private file. The current capture limit is 120 seconds / 3,840,000 bytes.
3. Capture is stopped and the completed file is validated before IPC.
4. brrBoard opens the file as a read-only `ParcelFileDescriptor`.
5. It sends the descriptor and fixed format metadata through Messenger/Binder to the explicit brrSpeak component:
   `dev.patrickgold.florisboard.dictate.recognition.BoardRecordedAudioService`.
6. brrSpeak validates the Binder caller UID against the installed `com.mangoloads.board` package, validates format and size, and uses the existing `RecognitionSession` / Dictate controller path with the external descriptor.
7. The receiver returns only the final text or an integer error.
8. brrBoard inserts the result only if the original InputConnection, EditorInfo, and visible IME still match the session's original editor. Stale results are discarded.

The wire format is 16,000 Hz, one channel, PCM16, with a positive session ID and bounded byte count. The client/server do not use editor text, typed context, passwords, clipboard content, contact data, or audio history as part of this handoff.

Primary source files:

- [brrBoard sender: BrrSpeakRecordedAudioClient.kt](https://github.com/Batmancpu/brrrBoard/blob/main/app/src/main/java/helium314/keyboard/latin/BrrSpeakRecordedAudioClient.kt)
- [brrBoard session/original-editor logic: InlineDictation.kt](https://github.com/Batmancpu/brrrBoard/blob/main/app/src/main/java/helium314/keyboard/latin/InlineDictation.kt)
- [brrBoard microphone capture: KeyboardRecordedAudioSource.kt](https://github.com/Batmancpu/brrrBoard/blob/main/app/src/main/java/helium314/keyboard/latin/KeyboardRecordedAudioSource.kt)
- [brrBoard manifest](https://github.com/Batmancpu/brrrBoard/blob/main/app/src/main/AndroidManifest.xml)
- [brrSpeak receiver: BoardRecordedAudioService.kt](https://github.com/Batmancpu/Dictator-/blob/main/app/src/main/kotlin/dev/patrickgold/florisboard/dictate/recognition/BoardRecordedAudioService.kt)
- [brrSpeak manifest](https://github.com/Batmancpu/Dictator-/blob/main/app/src/main/AndroidManifest.xml)
- [brrSpeak record-first protocol document](https://github.com/Batmancpu/Dictator-/blob/main/docs/BRRBOARD_RECORD_FIRST_HANDOFF_2026_11_19.md)

### 3.2 Current cold-start sequence

The current brrBoard sender does **not** begin with direct service binding alone. It implements this sequence:

```text
User records and stops in brrBoard
        |
        v
Validate completed PCM file
        |
        v
Worker acquires ContentProviderClient for:
content://com.mangoloads.speak.boardaudio
        |
        v
call("prepare-recorded-audio")
        |
        +---- provider failure / unavailable
        |          |
        |          v
        |     still attempt explicit service bind
        |
        v
Retain provider client temporarily as a process lease
        |
        v
Explicit bindService(
  ComponentName(com.mangoloads.speak,
    ...BoardRecordedAudioService),
  BIND_AUTO_CREATE
)
        |
        v
onServiceConnected
        |
        v
Release provider client
        |
        v
Send read-only PFD and bounded PCM metadata
        |
        v
brrSpeak recognition pipeline
        |
        v
Final text / error via Messenger
        |
        v
Validate original editor and commit once
```

The provider is called on a worker thread. The client retains the acquired provider client until the bound service connects, intending to reduce a process-death race between provider wake-up and service binding. If the provider cannot be acquired or its call fails, the code still tries the explicit bind and logs whether the provider acknowledged the wake. A package version below the current protocol minimum is rejected; the current sender requires brrSpeak versionCode at least `142009`.

Current implementation details relevant to the research:

- Provider authority: `com.mangoloads.speak.boardaudio`.
- Provider method: `prepare-recorded-audio`.
- Provider response key: `ready`.
- Service class: `dev.patrickgold.florisboard.dictate.recognition.BoardRecordedAudioService`.
- Bind flag currently used: `Context.BIND_AUTO_CREATE`.
- `BIND_IMPORTANT` is not currently used.
- The current code has a 150-second overall transcription result deadline in `InlineDictation`; the source audit did not find a separate short bind-connect timeout.
- The provider lease is released in `onServiceConnected` or cleanup.
- The service and provider are declared exported in brrSpeak's main manifest. Both independently verify the calling app's UID/package; the provider accepts one no-data `call()` method and denies query/insert/update/delete/MIME operations.
- brrSpeak's service waits for `FlorisApplication.preferenceStoreLoaded` to become true, with a 15-second timeout, before creating the recognition session. Therefore service connection and successful recognition initialisation are separate checkpoints.

Current source references:

- [Current brrBoard client](https://github.com/Batmancpu/brrrBoard/blob/main/app/src/main/java/helium314/keyboard/latin/BrrSpeakRecordedAudioClient.kt)
- [Current brrSpeak wake provider](https://github.com/Batmancpu/Dictator-/blob/main/app/src/main/kotlin/dev/patrickgold/florisboard/dictate/recognition/BoardAudioWakeProvider.kt)
- [Current brrSpeak service](https://github.com/Batmancpu/Dictator-/blob/main/app/src/main/kotlin/dev/patrickgold/florisboard/dictate/recognition/BoardRecordedAudioService.kt)
- [Wake provider contract test](https://github.com/Batmancpu/Dictator-/blob/main/app/src/test/kotlin/dev/patrickgold/florisboard/dictate/recognition/BoardAudioWakeContractTest.kt)
- [brrBoard protocol contract test](https://github.com/Batmancpu/brrrBoard/blob/main/app/src/test/java/helium314/keyboard/latin/RecordedAudioHandoffContractTest.kt)

## 4. History: what was tried and what it established

This timeline separates the actual strategy from what its successful tests proved.

### Attempt 1 — Android SpeechRecognizer / Dictate RecognitionService

The initial integration attempted to use Android's standard speech-recognition framework to reach Dictate's `DictateRecognitionService`. This depended on the Android recognition-service lifecycle and its permission/capability model.

The Dictator repository records an Android 15 investigation in commit [`84adfa9`](https://github.com/Batmancpu/Dictator-/commit/84adfa995184ee7acfa293ce67dfa9a95ad551fc), associated with upstream issue #489. Its commit message records a reproduction on an Android 15 emulator: the framework bound a third-party RecognitionService using `BIND_AUTO_CREATE` without the capability propagation that had been available on Android 14. Dictate's process consequently could not use the microphone, and the framework's `RECORD_AUDIO` check returned `ERROR_INSUFFICIENT_PERMISSIONS`. A separate accessibility binding could change process importance, but was not an acceptable app architecture.

This finding concerns the Android **RecognitionService** route. It must not be incorrectly generalised to every ordinary exported bound service. The current `BoardRecordedAudioService` is a custom Messenger/Binder service and does not ask Android's SpeechRecognizer framework to grant microphone access. brrBoard itself captures audio in the foreground IME.

Related repository history:

- [Dictate RecognitionService Android 15 fix / issue #489 commit](https://github.com/Batmancpu/Dictator-/commit/84adfa995184ee7acfa293ce67dfa9a95ad551fc)
- [Dictate system voice-input API commit](https://github.com/Batmancpu/Dictator-/commit/a0dde14a3cfb34e42e11ef02316be398a4f8bf50)

**Conclusion:** The standard RecognitionService route encountered a distinct Android 15 permission/capability blocker. It is not the current design and should not be resurrected as the primary cold-start solution without compelling new evidence.

### Attempt 2 — `RecognizerIntent.EXTRA_AUDIO_SOURCE` with a PCM pipe

A brrSpeak experiment added parsing of caller-supplied audio through `RecognizerIntent.EXTRA_AUDIO_SOURCE`, with a separate-process probe activity. The experiment used a 16 kHz mono PCM16 pipe and reused Dictate's existing recognition/result handling.

Relevant commits:

- [Initial EXTRA_AUDIO_SOURCE receiver experiment](https://github.com/Batmancpu/Dictator-/commit/660d77ddd3ec3690775c3d0d8cb6e28c223d913d)
- [Separate-process two-tap probe](https://github.com/Batmancpu/Dictator-/commit/103f2f4bb1b82c01091505f291814f98dc5b1d5d)
- [Recognition startup, EOF, cancellation and probe hardening](https://github.com/Batmancpu/Dictator-/commit/49cb5d7bd70da5e9facf5cf41a802149c718a951)
- [Probe manifest/process refinement](https://github.com/Batmancpu/Dictator-/commit/3bef6e2db5c60151b5b81cedb71b87f154ec6ac2)
- [Experiment-only probe activity](https://github.com/Batmancpu/Dictator-/blob/main/app/src/experiment/kotlin/dev/patrickgold/florisboard/dictate/recognition/AudioSourceProbeActivity.kt)

The probe is explicitly a test-only activity, placed in a separate process and kept out of normal builds. It is not the current production route. Prior investigation notes supplied to this project described foreground/same-app success but an unsuccessful cross-UID/background RecognitionService case; those observations must be independently checked against preserved test evidence rather than treated as a current physical-device acceptance result.

Also verify Android's documented semantics for `EXTRA_AUDIO_SOURCE`: the receiving recognizer may ignore a caller-supplied source. Do not infer that the extra forces a third-party recognizer to consume the supplied PCM.

**Conclusion:** This experiment explored injected audio through the system speech framework. It does not establish that a normal bound service or a ContentProvider can cold-start brrSpeak on ColorOS. The probe's existence and CI build do not prove the current problem.

### Attempt 3 — Record-first direct bound service

The project then moved away from Android's RecognitionService path.

- brrSpeak added the custom exported `BoardRecordedAudioService` in [commit `a78cb9c`](https://github.com/Batmancpu/Dictator-/commit/a78cb9c0f902cff8e084ff680b981c72b4d9088f).
- brrBoard added the record-first sender using explicit `bindService()` and a read-only PFD in [commit `e13bdf5`](https://github.com/Batmancpu/brrrBoard/commit/e13bdf50fa8bfecc9477130793817f8592120fa2).
- A Kotlin Messenger callback-shadowing build error was corrected in [commit `746a7e1`](https://github.com/Batmancpu/brrrBoard/commit/746a7e18a5a5913d0cb9cea8697c6b102b242852).

The repository's record-first handoff note records the relevant owner-observed outcome: the custom server handoff worked with brrSpeak already open, but the cold/unavailable case failed. The cold-start issue was therefore not solved by simply adding `BIND_AUTO_CREATE` to the direct service bind on the tested OPPO setup.

Important distinction: the failure demonstrates that the initial direct-bind implementation was insufficient in that observed test condition. It does not prove that Android/AOSP universally forbids direct service cold starts, nor does it reveal which Oplus/ColorOS decision blocked or delayed the connection.

**Conclusion:** The actual product-specific cold-start blocker became visible with this implementation. Warm IPC/transcription success is not evidence of cold-start success.

### Attempt 4 — UID-verified ContentProvider wake-up followed by service binding

To address the cold-start failure without keeping a background service alive, brrSpeak added an exported ContentProvider that accepts only a no-data, caller-verified `ContentResolver.call()`.

- Provider implementation and contract: [`BoardAudioWakeProvider.kt`](https://github.com/Batmancpu/Dictator-/blob/main/app/src/main/kotlin/dev/patrickgold/florisboard/dictate/recognition/BoardAudioWakeProvider.kt)
- brrSpeak provider addition: [commit `600d1e6`](https://github.com/Batmancpu/Dictator-/commit/600d1e667ef1b42624962791166251e8e9f7c58a)
- brrBoard wake strategy: [commit `145fdd2`](https://github.com/Batmancpu/brrrBoard/commit/145fdd23bf35d6e5459b72fc0151ffbd6fdfdfb3)
- Stable provider client held through service connection: [commit `a662e29`](https://github.com/Batmancpu/brrrBoard/commit/a662e29143cde04ee117e72d014b1a45d81273dc)

The design assumes that Android's ContentResolver provider acquisition/call can create the target process, after which brrBoard can bind to the existing receiver. The provider accepts no audio, transcript, editor content, or clipboard information. It verifies the Binder calling UID resolves to `com.mangoloads.board`. The current brrBoard sender retains the provider client through the service-bind attempt to reduce the gap in which the provider-created process might otherwise be killed.

The provider's own comments describe why it was added: some OEMs may decline to create an exported bound-service process directly. That comment is design rationale, not measured proof of a specific Oplus rule. The current repository contains contract tests for authority/method/caller policy, but not an automated real-device proof that ColorOS creates or keeps the process alive.

The original cold-start notes explicitly say that real ColorOS cold-start still needed owner acceptance after swiping brrSpeak away, and warn against treating Force Stop as an ordinary process-death case.

**Conclusion:** This is the current implemented mitigation and the leading candidate. Its effectiveness on the target firmware is still the question to test.

## 5. What CI and existing tests actually prove

The brrSpeak experiment workflow currently builds an installable `com.mangoloads.speak` experiment APK, runs the configured unit-test task, checks the APK package identity, verifies that the wake provider and receiver appear in the manifest, uploads an artifact, and publishes a test release.

- [brrSpeak experiment workflow](https://github.com/Batmancpu/Dictator-/blob/main/.github/workflows/brrspeak-experiment-apk.yml)
- [Successful provider/receiver experiment run](https://github.com/Batmancpu/Dictator-/actions/runs/44506497690)
- [Successful brrBoard exact-main release workflow](https://github.com/Batmancpu/brrrBoard/actions/runs/52534906382)
- [brrBoard releases](https://github.com/Batmancpu/brrrBoard/releases)
- [brrSpeak experiment releases](https://github.com/Batmancpu/Dictator-/releases)

Current contract tests establish static protocol properties:

- brrBoard's tests verify the required brrSpeak receiver version, wire constants, format, and bounded PCM length.
- brrSpeak's wake contract tests verify the provider authority/method/response key and accept the expected caller package while rejecting an arbitrary or missing caller package.

These are useful tests. They do **not** create a cold secondary process, emulate Oplus start policy, test Auto-launch permissions, or demonstrate that brrSpeak's provider/service connects on CPH2531 after process death.

A CI-green APK is therefore only a necessary build gate. It is not a cold-start test result.

## 6. Known setup and test risks

### Signing and reinstall risk

The brrSpeak experiment workflow can use optional persistent signing secrets. When those secrets are absent, it falls back to debug signing. The workflow warns that a subsequent test APK may require reinstalling. Installing a differently signed build over an existing package may fail; uninstall/reinstall can reset or change ColorOS per-app Auto-launch/background/battery settings and may affect provider configuration.

Before any physical test build is installed:

1. Establish whether the current installed brrSpeak certificate matches the new APK.
2. Prefer a persistent signing identity for repeated experiments.
3. Record current ColorOS brrSpeak settings before any reinstall.
4. Do not uninstall merely to force an update without explaining the consequences and obtaining owner approval.

### Service readiness is not the same as process startup

A test must separate:
- provider acquisition;
- provider call execution and return;
- bind request result;
- service connection callback;
- service-side app/preference initialisation;
- audio descriptor acceptance;
- recognition engine initialisation;
- transcription completion;
- transcript callback;
- insertion into the original editor.

For example, a provider returning `ready=true` proves that the provider's call returned. It does not, by itself, prove that the later service binding succeeded or that the service is ready to transcribe.

Similarly, `bindService()` returning true is not equivalent to `onServiceConnected()`, and `onServiceConnected()` is not equivalent to successful transcription.

## 7. The exact unanswered questions

1. On unmodified AOSP Android 15, under which conditions does explicit binding to an exported service with `BIND_AUTO_CREATE` create the target app process when it has no process?
2. What is the distinction between an absent process, a cached process, an app removed from Recents, an Oplus-killed process, a package in Android's stopped state, and a force-stopped package?
3. Does OPPO ColorOS 15 apply proprietary start policy to cross-UID bound services, providers, or both?
4. Does provider acquisition alone start the process, or is the actual `call()` required?
5. Does retaining `ContentProviderClient` actually keep the provider process alive on this firmware, and for how long?
6. Can a provider be started while a direct service bind is rejected? Can the reverse happen?
7. Which OPPO settings, if any, change this behaviour, and do they apply to provider startup, service binding, or only background execution/battery management?
8. Is the IME's current foreground/visible state relevant to the process-start policy?
9. Can brrSpeak's exported service be created and become ready without creating an Activity?
10. Can the provider's process be created while application initialisation is still incomplete, and does that create any race with `preferenceStoreLoaded`?
11. Is there a supported, documented, repeatable app-only solution on this device, or is there an OEM limitation that requires user setup or makes the exact requirement impossible?
12. What is the correct practical boundary after Android Force Stop?

## 8. Required decisive experiment

The test must compare two independent modes. The current production client is provider-first, so a temporary diagnostic build or test switch is required to isolate the strategies; do not claim the current code already gives a clean A/B test.

- **Mode A — direct only:** explicit component bind with `BIND_AUTO_CREATE`, no provider acquisition/call.
- **Mode B — provider then bind:** acquire/call the UID-verified provider, retain the provider client, then bind exactly as production code does.

Test at least these target states:

| State | How to create it | What it distinguishes |
|---|---|---|
| Warm | brrSpeak visible/open | Known positive baseline; validates recognition/handoff |
| Activity backgrounded | Open brrSpeak, return to brrBoard without force-stop | Activity lifecycle from process lifetime |
| Removed from Recents | Swipe brrSpeak task away, then test | Task removal versus process death |
| Ordinary process death | Allow OS/Oplus to kill process without selecting Force Stop | True absent-process cold-start |
| Reboot/unlock | Reboot, unlock, do not manually open brrSpeak, then use brrBoard | Boot-time state and first external start |
| Force Stop | Explicitly force-stop brrSpeak through Settings | Negative control for Android stopped-package protection |

Do not assume that swiping Recents or Clear All necessarily force-stops a package. Record the exact action and state separately. Never try to bypass Force Stop.

Run repeated trials rather than one successful attempt. Ten cold trials per mode is a useful initial engineering screen; for a reliability claim, increase the sample and report the exact numerator/denominator and all observed failure modes. If practical, randomise or alternate A/B order to reduce state/order effects. Preserve the same installed APKs, settings, network/provider configuration, battery level range, and editor app during each pair.

### Privacy-safe stage telemetry

Use a random session identifier and content-free event codes only. Do not log audio, waveform samples, transcripts, text fields, editor content, credentials, or personal identifiers.

Required milestones:

- `PROVIDER_ACQUIRE_START`
- `PROVIDER_ACQUIRE_OK` / `PROVIDER_ACQUIRE_FAIL`
- `PROVIDER_CALL_START`
- `PROVIDER_CALL_READY` / `PROVIDER_CALL_FAIL`
- `BIND_START`
- `BIND_RETURN_TRUE` / `BIND_RETURN_FALSE` / `BIND_THROW`
- `SERVICE_CONNECTED` / `SERVICE_DISCONNECTED` / `NULL_BINDING` / `BINDING_DIED`
- `REQUEST_SENT`
- `RECEIVER_REQUEST_ACCEPTED` / `RECEIVER_REJECTED`
- `PREFERENCES_READY` / `PREFERENCES_TIMEOUT`
- `AUDIO_DESCRIPTOR_VALID` / `AUDIO_DESCRIPTOR_INVALID`
- `RECOGNITION_STARTED`
- `RESULT_RECEIVED` / `ENGINE_ERROR` / `RESULT_TIMEOUT`
- `EDITOR_COMMIT_ACCEPTED` / `EDITOR_COMMIT_DROPPED`

Record elapsed time between stages and safe numeric error categories. Do not place sensitive values in logs.

### Complete pass condition

A trial counts as a full success only when:

1. brrSpeak had no running process at the start of a cold-state trial, established independently by the strongest available non-ADB method; if this cannot be verified without ADB, disclose that limitation.
2. The brrSpeak activity did not open.
3. brrBoard remained the active keyboard.
4. The expected provider/bind stages completed for the selected mode.
5. The receiver accepted the PFD and recognition reached a terminal result.
6. Exactly one final transcript was inserted into the same original editor.
7. No clipboard was used.
8. The result was repeatable under the same initial state.

If the process-absence state cannot be independently verified using the no-ADB constraints, label the trial as “Recents-removed / presumed cold”, not “confirmed process-dead”.

## 9. Evidence quality and reporting rules

Use these labels consistently:

- **Verified from source:** current code or manifest proves the implementation fact.
- **Verified from repository history:** a commit or dated project note records the historical action or owner-observed result.
- **Official Android guarantee:** supported by current Android documentation or AOSP source.
- **OEM-specific evidence:** supported by OPPO documentation, ColorOS framework evidence, or reproducible device reports.
- **Community report:** useful but anecdotal; not a platform guarantee.
- **Hypothesis:** technically plausible but not verified.
- **Device-unverified:** requires an experiment on CPH2531.

Every external claim should have a dated source and version context. Compare the date the source was published with the Android/ColorOS version the evidence actually covers. Do not use an Android 12/13 forum anecdote as proof of ColorOS 15 behaviour.

Do not conflate:

- Android SpeechRecognizer / RecognitionService policy with ordinary app bound-service policy.
- Process death with Force Stop.
- ContentProvider launch with bound-service launch.
- `bindService()` returning true with `onServiceConnected()`.
- Service connection with service readiness.
- CI success with physical-device success.
- A provider acknowledgement with a complete end-to-end transcript insertion.

## 10. Research handoff

The comprehensive Google Research prompt is stored separately:

- [Google Research prompt — brrSpeak cold-start and adjacent causes](GOOGLE_RESEARCH_PROMPT_BRRSPEAK_COLD_START.md)

The prompt instructs the researcher to audit both repositories, reconstruct the experiment history, verify current Android/AOSP and ColorOS evidence, compare direct binding with provider-first binding, and deliver a device-specific experiment and decision.

## 11. Final engineering position

**Do not change the solved recording/transcription architecture while researching this issue.** Do not add a permanent background service, use hidden APIs, attempt to defeat Force Stop, introduce clipboard handoff, open brrSpeak's UI, or add network permission to brrBoard.

The next useful action is a controlled physical-device A/B test of direct-only binding versus the current provider-first/stable-provider-lease approach, with content-free stage telemetry and a force-stop negative control. If the required process state cannot be verified without ADB, report that limit honestly instead of presenting a presumed cold test as conclusive.

**Current conclusion: The custom Binder architecture is implemented; provider-assisted cold start is implemented; reliable cold start on OPPO CPH2531 / ColorOS 15 has not yet been demonstrated in the repository evidence.**
