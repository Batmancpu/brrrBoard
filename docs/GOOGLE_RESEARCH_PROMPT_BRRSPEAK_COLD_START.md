# Google Research Prompt — brrSpeak Cold-Start Blocker

> Use this prompt for a research-only investigation. Do not modify either repository, create commits, open pull requests, change workflows, or publish APKs.

## Mission

Act as a senior Android platform engineer and OEM lifecycle researcher. Conduct a repository-grounded, source-level, current deep investigation into the one remaining blocker in the brrBoard + brrSpeak project:

**Can brrBoard reliably start brrSpeak's process on demand on OPPO ColorOS 15 when brrSpeak is not running, without opening brrSpeak's Activity, switching keyboards, maintaining a permanent background service, using the clipboard, or adding network permission to brrBoard?**

This is the main unresolved blocker. The owner considers the recording, audio handoff, recognition pipeline, output insertion, and other surrounding architecture resolved. Do not redesign those systems or spend the report re-litigating already-settled product decisions. Inspect them only where they affect process startup, service initialisation, or a correct diagnosis of cold-start failure.

The answer must be technically honest. AOSP documentation is not proof of OPPO behaviour. A successful build is not proof of process startup. A warm-process transcription is not proof of cold-start behaviour. One successful attempt is not proof of reliability.

## 1. First, audit both live GitHub repositories

Repositories:

- brrBoard: https://github.com/Batmancpu/brrrBoard
- brrSpeak fork: https://github.com/Batmancpu/Dictator-

At the start of research, re-fetch the live `main` branches and record their current HEAD SHAs. Do not assume that the commit SHAs below remain the latest.

Repository snapshot previously audited for this research:

- brrBoard `main`: `1193ffb09e4fd7417cb5105273581b363dd01021`
- Dictator-/brrSpeak `main`: `600d1e667ef1b42624962791166251e8e9f7c58a`

Those SHAs are a starting point, not a substitute for checking the live branches.

### Required repository-reading procedure

Read each repository's current:

1. `AGENTS.md`
2. `PROJECT_CONTEXT.md`
3. `README.md`
4. Relevant files under `docs/`
5. Current main manifest(s)
6. Current source files for the sender, receiver, provider and service startup path
7. Unit and instrumented tests related to the protocol
8. Git history for all relevant files, not just the current versions
9. Relevant GitHub Actions workflows and actual run results
10. Releases and APK metadata only to understand installability, package identity and signing continuity

Do not indiscriminately read unrelated keyboard UI, theme, dictionary or model assets. However, do inspect the full relevant source call chain, its dependencies, lifecycle, manifest merge result if available, Gradle target SDK, application initialisation, and all prior cold-start/recognition experiments.

Do not rely only on project documentation. Compare every historical claim with the code/commit/test that supports it. If documentation is stale or contradicted by live source, explicitly explain the discrepancy.

### Known brrBoard files to inspect

- `PROJECT_CONTEXT.md`
- `AGENTS.md`
- `docs/BRRSPEAK_COLD_START_AND_MIC_UI_2026_11_19.md`
- `docs/BRRSPEAK_CROSS_UID_SENDER_2026_11_19.md`
- `docs/RECORD_FIRST_VOICE_HANDOFF_2026_11_19.md`
- `docs/EXPERIMENT_LOG.md`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/helium314/keyboard/latin/BrrSpeakRecordedAudioClient.kt`
- `app/src/main/java/helium314/keyboard/latin/InlineDictation.kt`
- `app/src/main/java/helium314/keyboard/latin/KeyboardRecordedAudioSource.kt`
- `app/src/test/java/helium314/keyboard/latin/RecordedAudioHandoffContractTest.kt`
- Any related state machine, timeout, package-visibility and privacy-policy tests discovered from source references

### Known brrSpeak files to inspect

- `PROJECT_CONTEXT.md`
- `AGENTS.md`
- `docs/BRRBOARD_COLD_START_RECEIVER_2026_11_19.md`
- `docs/BRRBOARD_RECORD_FIRST_HANDOFF_2026_11_19.md`
- `docs/BRRSPEAK_EXTERNAL_AUDIO_PRIVACY_2026_11_19.md`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/kotlin/dev/patrickgold/florisboard/dictate/recognition/BoardAudioWakeProvider.kt`
- `app/src/main/kotlin/dev/patrickgold/florisboard/dictate/recognition/BoardRecordedAudioService.kt`
- `app/src/main/kotlin/dev/patrickgold/florisboard/dictate/recognition/DictateRecognitionService.kt`
- `app/src/main/kotlin/dev/patrickgold/florisboard/dictate/recognition/RecognitionSession.kt`
- `app/src/main/kotlin/dev/patrickgold/florisboard/dictate/recognition/RecognitionBridge.kt`
- `app/src/main/kotlin/dev/patrickgold/florisboard/dictate/recognition/RecognitionSink.kt`
- `app/src/main/kotlin/dev/patrickgold/florisboard/dictate/audio/RecordingController.kt`
- `app/src/experiment/AndroidManifest.xml`
- `app/src/experiment/kotlin/dev/patrickgold/florisboard/dictate/recognition/AudioSourceProbeActivity.kt`
- `app/src/test/kotlin/dev/patrickgold/florisboard/dictate/recognition/BoardAudioWakeContractTest.kt`
- `.github/workflows/brrspeak-experiment-apk.yml`
- `app/build.gradle.kts`
- `gradle.properties`

Follow references into `FlorisApplication`, preference-store initialisation, app startup, receiver/session creation, and provider dependencies. Determine whether a process created only to serve the provider can complete initialisation without any Activity.

## 2. Target environment and fixed product constraints

Physical target:

- OPPO Reno10 5G
- Model CPH2531
- Android 15
- ColorOS 15
- MediaTek Dimensity 7050
- No root, Shizuku, USB debugging, ADB, or PC requirement for the user's device-side test

Packages:

- brrBoard: `com.mangoloads.board`
- brrSpeak: `com.mangoloads.speak`

The required product behaviour:

1. User is already using brrBoard as the active Android keyboard.
2. brrBoard itself captures audio while its IME is visible/foreground.
3. It completes the recording before transferring it.
4. It triggers brrSpeak startup and sends the recording through the custom Binder service.
5. brrSpeak transcribes using its existing configured recognition pipeline.
6. Final text returns to brrBoard and is inserted into the same original editor.
7. Neither app displays a brrSpeak Activity during this operation.
8. The keyboard never switches.
9. Clipboard is never used.
10. brrBoard retains no `INTERNET` or `ACCESS_NETWORK_STATE` permission.
11. No permanent background service or keep-alive process is introduced.
12. No hidden APIs, root-only mechanisms, Accessibility tricks, notification hacks, or force-stop bypasses.

The owner has explicitly said that other project aspects have been resolved. Do not change the scope.

## 3. Establish the current exact implementation before analysing theories

### brrBoard currently records first

The current source has a record-first capture path:

- `KeyboardRecordedAudioSource.kt` uses foreground `AudioRecord`, `VOICE_RECOGNITION`, 16,000 Hz, mono, PCM16.
- It writes a temporary app-cache file.
- Maximum recording duration is 120 seconds / 3,840,000 bytes.
- The file is validated before IPC.
- The recording is captured by brrBoard, not by brrSpeak.
- No editor text, clipboard content, language hint, password, or input context is sent to brrSpeak.

### The custom bound receiver is the actual current transport

The receiver is:

`dev.patrickgold.florisboard.dictate.recognition.BoardRecordedAudioService`

It is an exported service in brrSpeak's main manifest. The sender connects through an explicit `ComponentName` and Messenger/Binder, then sends a read-only `ParcelFileDescriptor` plus positive session ID and fixed PCM metadata.

The receiver:
- verifies the system-provided `Message.sendingUid` via PackageManager and requires `com.mangoloads.board`;
- validates descriptor, byte count, even PCM16 length, 16 kHz, mono and maximum size;
- allows one active session;
- waits for `FlorisApplication.preferenceStoreLoaded` with a 15-second timeout;
- routes external PCM through `RecognitionSession` and the existing Dictate recognition pipeline;
- does not open its own microphone;
- sends final text or an integer error through Messenger;
- closes descriptors and handles cancellation / caller Binder death.

This is not Android's normal `SpeechRecognizer` / `RecognitionService` mechanism.

### The current brrBoard cold-start sequence is provider-first

Read the actual source. The current implementation is approximately:

```text
Finish recording in brrBoard
  -> validate private PCM file
  -> on worker acquire ContentProviderClient
     for content://com.mangoloads.speak.boardaudio
  -> call "prepare-recorded-audio"
  -> retain the provider client temporarily
  -> post to main thread
  -> explicit bindService() to BoardRecordedAudioService
     with BIND_AUTO_CREATE
  -> if onServiceConnected, release provider client
  -> transfer read-only PFD through Messenger
  -> wait for final result
  -> commit only to the original editor
```

Important nuances to verify:

- The provider call is a no-data wake-up handshake; it does not carry the recording.
- The provider is exported but accepts only the specific call method.
- It checks `Binder.getCallingUid()` and maps that UID to `com.mangoloads.board`.
- Other ContentProvider operations (query, insert, update, delete, MIME lookup) are rejected.
- The service independently validates `Message.sendingUid`.
- brrBoard retains a `ContentProviderClient` through service binding, intending to avoid a short process-death gap.
- Provider failure does not prevent a direct bind attempt.
- The subsequent explicit service binding uses `Context.BIND_AUTO_CREATE`.
- Current source does not use `BIND_IMPORTANT`.
- brrBoard currently has a 150-second overall transcription deadline; inspect whether a separate bind connection timeout exists (the source audit did not find a short dedicated connection timeout).
- Current sender requires brrSpeak versionCode >= `142009`.
- brrSpeak target SDK is configured as 36 in the current repository's Gradle properties.
- brrSpeak provider/service declarations do not declare a separate process; inspect the merged manifest and actual process name rather than assuming.
- The service waits for app preferences to load, so a successful process start may still fail later in its readiness phase.

**Do not assume the provider is proven to wake ColorOS.** It is the current design, but its source comments describe a proposed OEM mitigation, not measured physical evidence.

## 4. Reconstruct every prior approach and its evidence

Create a history table with columns:
- Date and commit.
- Strategy.
- Exact implementation / APIs.
- Test context (AOSP emulator, same app process, separate process, cross UID, actual phone, CI only).
- Observed result.
- What that result proves.
- What it does not prove.
- Why the strategy was retained or abandoned.

At minimum investigate these stages:

### Stage A — Standard Dictate RecognitionService

Relevant history includes Dictate's system voice-input support commit:

- `a0dde14a3cfb34e42e11ef02316be398a4f8bf50`

and Android 15 failure investigation:

- `84adfa995184ee7acfa293ce67dfa9a95ad551fc`
- Upstream issue #489, if still available: https://github.com/DevEmperor/DictateKeyboard/issues/489

The Dictator commit states that Android 15 bound a third-party RecognitionService with `BIND_AUTO_CREATE` alone rather than the capabilities that had been propagated under the Android 14 behaviour, preventing the service process from using the microphone and yielding `ERROR_INSUFFICIENT_PERMISSIONS`. It also records that a different accessibility binding affected process importance. Verify the commit, issue, AOSP change and exact version details independently.

Be precise: this concerns SpeechRecognizer framework capability and microphone permission. Do not imply the same rule blocks all ordinary exported services.

### Stage B — `RecognizerIntent.EXTRA_AUDIO_SOURCE` and caller-provided PCM

Relevant commits:

- `660d77ddd3ec3690775c3d0d8cb6e28c223d913d`
- `103f2f4bb1b82c01091505f291814f98dc5b1d5d`
- `3bef6e2db5c60151b5b81cedb71b87f154ec6ac2`
- `49cb5d7bd70da5e9facf5cf41a802149c718a951`

Probe:
`app/src/experiment/kotlin/dev/patrickgold/florisboard/dictate/recognition/AudioSourceProbeActivity.kt`

Investigate:
- API 33+ caller audio source extra.
- PFD pipe consumption.
- Foreground caller versus background recognition service.
- Same-process versus separate-process versus cross-UID behaviour.
- Android 15 recognition service permission/capability checks.
- Whether the receiver is allowed to ignore the provided source and use its own microphone.
- Whether the current probe test result was recorded in source history, test artifacts, or merely in researcher notes.

Prior research notes for this project suggested foreground/same-app success but an unsuccessful cross-UID/background RecognitionService case. Treat those notes as a lead, not a verified physical test, until you find evidence. Do not use this test to conclude that custom Binder service cold start is blocked.

### Stage C — Record-first custom bound service

Relevant commits:

- brrSpeak receiver: `a78cb9c0f902cff8e084ff680b981c72b4d9088f`
- brrBoard sender: `e13bdf50fa8bfecc9477130793817f8592120fa2`
- Messenger callback correction: `746a7e18a5a5913d0cb9cea8697c6b102b242852`

Related docs:
- brrBoard `docs/RECORD_FIRST_VOICE_HANDOFF_2026_11_19.md`
- brrSpeak `docs/BRRBOARD_RECORD_FIRST_HANDOFF_2026_11_19.md`

The owner-observed warm-process handoff worked when brrSpeak was already open. The first direct bound service path failed with “brrSpeak service unavailable” when brrSpeak was not running, according to the dated repository notes. Establish the precise conditions from the notes and commit history.

This is the initial direct-bind cold-start failure that motivated the provider wake-up.

### Stage D — UID-verified ContentProvider wake-up

Relevant commits:

- brrSpeak provider: `600d1e667ef1b42624962791166251e8e9f7c58a`
- brrBoard provider-first client: `145fdd23bf35d6e5459b72fc0151ffbd6fdfdfb3`
- stable provider-client lease: `a662e29143cde04ee117e72d014b1a45d81273dc`

Related docs:
- brrBoard `docs/BRRSPEAK_COLD_START_AND_MIC_UI_2026_11_19.md`
- brrSpeak `docs/BRRBOARD_COLD_START_RECEIVER_2026_11_19.md`

The provider was created specifically because the direct service approach had failed on the owner's OPPO/ColorOS test. It returns a no-data ready acknowledgement after validating the caller UID. brrBoard then binds to the custom receiver while retaining the provider client.

The dated docs still mark real ColorOS cold-start acceptance as pending. Find any later evidence that supersedes this status. Do not assume the provider worked just because it was implemented and built successfully.

## 5. Central research question: process cold-start mechanics

Answer exactly:

**When brrSpeak has no running process, can a foreground brrBoard IME cause Android 15 / ColorOS 15 to create the brrSpeak process via the provider call and/or the explicit bound-service call, without launching an Activity?**

Separate each mechanism:

### A. Direct bound-service start

Investigate current Android/AOSP source and official documentation for:

- `Context.bindService()`
- Explicit `ComponentName`
- `Context.BIND_AUTO_CREATE`
- `BIND_IMPORTANT`
- Other applicable binding flags, with precise semantics
- ActivityManager service start / process creation path
- Service process importance
- `Service.onCreate()`, `onBind()`
- `ServiceConnection.onServiceConnected()`
- package stopped state
- background-start restrictions
- restrictions for cross-UID binds
- target SDK effects
- service export/permission/manifest requirements

Answer:
1. Does `BIND_AUTO_CREATE` normally create a target process when the service process is absent?
2. What conditions prevent or defer that creation?
3. What happens when target app is merely backgrounded or cached?
4. What happens after ordinary LMK/process death?
5. What happens after explicit Force Stop?
6. What does `bindService()` returning true actually guarantee?
7. When should `onServiceConnected()` arrive, and which failure callbacks matter?
8. Can service process startup happen with no target Activity?
9. Does the caller being the visible active IME alter eligibility?
10. Does brrSpeak targetSdk 36 change the outcome?
11. Does `BIND_IMPORTANT` affect only importance after bind, or could it affect eligibility? Do not assume it is a bypass.
12. Is there a relevant restriction on cross-app background activity starts that is mistakenly being confused with service binding? Distinguish them.

### B. ContentProvider-triggered process start

Investigate Android's actual provider lifecycle and process allocation semantics:

- `ContentResolver.acquireContentProviderClient()`
- `ContentResolver.call()`
- provider resolution and `ContentProvider.attachInfo/onCreate()`
- process creation for a provider in another package
- exported provider access and package visibility
- provider client reference counting / lease semantics
- `ContentProviderClient.release()` and `close()`
- whether retaining a stable provider client holds the provider process or provider connection alive
- whether process importance is elevated while the provider client is held
- whether a provider process can be killed while the client is retained
- binder death and provider disconnection behaviours
- background-start and stopped-package interactions

Answer:
1. Does acquiring a provider client start the target process?
2. Is executing `call()` required?
3. Does `call()` run in the provider process, and can it return before later service binding has completed?
4. Does a returned `ready=true` demonstrate anything beyond provider method execution?
5. Does a retained stable `ContentProviderClient` guarantee process survival? What does Android contractually promise versus what is merely implementation behaviour?
6. Can the provider call succeed and the following bind still fail?
7. Can provider start and service bind receive different OEM policies?
8. Does the provider need any special manifest permission, authority, exported state, process declaration, or grant flag?
9. Is there a documented risk that an exported provider is started by untrusted callers? Assess current UID checks and denial of CRUD.
10. Is the provider-first approach more reliable than direct binding on AOSP, ColorOS, or neither?

### C. Android stopped-package / force-stop state

Precisely distinguish:
- task removed from Recents;
- Activity stopped/destroyed;
- process still cached;
- process killed by low memory;
- process killed by OEM app management;
- package in the stopped state after install/boot/explicit user action;
- user Force Stop from Settings.

Research Android's package stopped-state flags, ActivityManager/package manager behaviour and documented launch restrictions. Determine which external IPC entry points can still activate a package in each state.

Do not advise bypassing Force Stop. If Force Stop prevents provider resolution and service start, treat it as a hard boundary requiring the user to launch brrSpeak again.

Do not equate swipe-away, Clear All, ordinary process death, and Force Stop. Confirm exact OPPO behaviour for the target firmware if possible.

## 6. The highest-priority OEM question: ColorOS/Oplus

Investigate OPPO ColorOS 15 specifically and Oplus framework behaviour relevant to the CPH2531 firmware.

Search for high-quality evidence in:
- OPPO official documentation/support pages;
- Oplus system/framework sources if available;
- package manager and ActivityManager customisations;
- Oplus app startup manager implementation/reverse-engineering;
- Android developer bug reports;
- reproducible logcat/source traces;
- developer communities and Reddit only as lower-confidence evidence.

Investigate, but do not presume, mechanisms such as:
- `OplusAppStartupManager`;
- background service start restrictions;
- cross-UID exported service binding restrictions;
- provider startup restrictions;
- app-start allowlists;
- Auto-launch / Auto-start;
- Associated launch;
- background activity launch permissions;
- battery optimisation;
- background freeze / process freezer;
- app standby / unused-app restrictions;
- vendor power management;
- restrictions after Recents removal or task swipe;
- restrictions after reboot before the app has been manually opened.

Prior community reports mention log patterns resembling:
- `prevent start ... Type bs`
- `Provider Reject`
- `Failed to find provider info`

Verify whether these strings and behaviours are real, identify their source and version, and explain exactly what they imply. Do not rely on an isolated forum post as proof.

### ColorOS settings research

Determine which settings, if present on this exact ColorOS generation/device/region, can affect brrSpeak's ability to be started by another app.

Potential labels to investigate, not assume:
- Allow Auto-launch / Auto-start;
- Associated launch;
- Allow background activity;
- Unrestricted battery usage / Don't optimise;
- Pause app activity if unused;
- background running permission;
- app freeze / power-saving controls.

For every setting:
1. Give verified menu route and exact UI label only if supported by a reliable source for ColorOS 15.
2. Explain whether it affects provider start, service binding, alarms, jobs, or only process survival after a start.
3. State whether it is necessary, optional, or unrelated.
4. Explain whether it helps after reboot and whether it applies before the first manual app launch.
5. State clearly that it does not override Force Stop unless official evidence demonstrates otherwise.

If OPPO has no public guarantee for this operation, say so. No invented menu names or generic advice presented as guaranteed fix.

## 7. Audit the service process's cold initialisation path

A cold-start test must distinguish the OS failing to start/connect the service from the app starting but failing internally.

Read the complete initialisation chain for:
- Application class and `Application.onCreate()`;
- process-specific application initialisation;
- dependency injection / singleton registration;
- DataStore / preference-store loading;
- `FlorisApplication.preferenceStoreLoaded`;
- recognition provider setup;
- model or native-library loading;
- service `onCreate()`, `onBind()`, and handler setup;
- coroutine dispatcher and main-thread assumptions;
- Activity-only initialisation or lifecycle-owned state;
- storage availability before first unlock;
- credential-encrypted storage after reboot;
- provider `onCreate()` dependency calls;
- any service/process crash on cold launch.

Inspect whether provider and bound service run in the same process in the actual merged manifest. Identify any component-level `android:process`, `directBootAware`, `isolatedProcess`, `stopWithTask`, or foreground-service declarations and their effects.

Identify which failure conditions could look like a cold-start failure but actually occur after process creation:
- provider creation exception;
- provider call timeout;
- bind rejected;
- bind accepted but no callback;
- service process crash;
- service onCreate failure;
- preference initialization timeout;
- provider configuration absent;
- engine/native library initialisation failure;
- PFD unmarshalling/descriptor error;
- recognition timeout.

Do not modify application code. Recommend diagnostics that isolate these conditions.

## 8. Compare exact strategies and propose a controlled experiment

At minimum compare:

**Mode A — direct binding only**
`bindService(explicit ComponentName, BIND_AUTO_CREATE)`, no ContentProvider access.

**Mode B — provider wake then binding**
Acquire `ContentProviderClient`, call `prepare-recorded-audio`, retain stable client through explicit bind, release after `onServiceConnected`.

**Optional Mode C — provider call without retained lease**
Only include this if it provides useful causal information and can be isolated safely. It can determine whether the stable-client lease contributes anything beyond the provider call.

Do not let Mode B silently fall back to Mode A and then count it as provider success. Record whether the primary provider route or fallback direct bind produced the service connection.

The current production code is provider-first and falls back to direct binding on provider failure. A clean Mode A versus Mode B comparison therefore requires a temporary test-only mode selector or diagnostic build. Do not claim the existing production implementation already provides a clean A/B test.

### Device state matrix

Test each strategy in these states:

1. brrSpeak visible/open: warm positive baseline.
2. brrSpeak Activity backgrounded; process may remain alive.
3. brrSpeak task removed from Recents.
4. Target process killed normally, not Force Stopped, if it can be achieved without ADB.
5. Device rebooted and unlocked; do not open brrSpeak manually before testing.
6. brrSpeak explicitly Force Stopped through Android Settings: expected negative control.

For each, record the exact user action used to create the state. Do not label a state “confirmed process absent” when that cannot be independently observed without ADB. Use “Recents-removed / presumed cold” where appropriate.

Run paired/alternating trials to reduce order effects. At least 10 trials per primary state/mode is a practical first screen; use a larger sample for a strong reliability claim. Report the exact numerator, denominator, timing and errors. A single pass is not a solution.

Keep app versions, signing certificates, settings, battery state, connectivity/provider selection, and editor app constant during paired trials.

### Full pass definition

A cold trial is only a full pass when:
1. brrSpeak was genuinely not running at start, or the limitation in confirming this is explicitly reported.
2. No brrSpeak Activity appeared.
3. brrBoard remained the active keyboard.
4. The selected strategy's wake step behaved as expected.
5. The service bind completed and `onServiceConnected()` fired.
6. The receiver accepted the read-only descriptor and passed app initialisation.
7. Recognition produced a final result.
8. Exactly one transcript was committed to the same original editor.
9. No clipboard or other keyboard was involved.

Separate warm baseline success from all cold trials.

## 9. Design diagnostics that work without ADB

The owner does not use root, Shizuku, ADB, USB debugging, or a PC for device testing.

Design an app-level diagnostic path using a normal signed/experimental APK if possible:
- one bounded on-screen status/log view;
- opaque random session ID;
- event-stage codes only;
- timestamps / elapsed duration between events;
- numeric error category;
- no raw user content.

Required events:
- `PROVIDER_ACQUIRE_START`
- `PROVIDER_ACQUIRE_OK` / `PROVIDER_ACQUIRE_FAIL`
- `PROVIDER_CALL_START`
- `PROVIDER_CALL_READY` / `PROVIDER_CALL_FAIL`
- `BIND_START`
- `BIND_RETURN_TRUE` / `BIND_RETURN_FALSE` / `BIND_THROW`
- `SERVICE_CONNECTED`
- `SERVICE_DISCONNECTED`
- `NULL_BINDING`
- `BINDING_DIED`
- `REQUEST_SENT`
- `RECEIVER_ACCEPTED` / `RECEIVER_REJECTED`
- `PREFERENCES_READY` / `PREFERENCES_TIMEOUT`
- `PFD_VALID` / `PFD_INVALID`
- `RECOGNITION_STARTED`
- `RESULT_RECEIVED` / `ENGINE_ERROR` / `RESULT_TIMEOUT`
- `EDITOR_COMMIT_ACCEPTED` / `EDITOR_COMMIT_DROPPED`

Do not log audio, PCM values, transcripts, editor text, user typing, clipboard, passwords, API keys, provider credentials, or unique user/device identifiers.

Explain precisely what can and cannot be concluded without Android system logs. If the question “was the process truly absent?” cannot be proven without ADB or an OEM process inspector, state that constraint and propose the strongest legitimate no-ADB proxy. Do not claim more certainty than the available instrumentation supports.

### Test build and signing risk

Inspect current brrSpeak Actions workflow and signing configuration. The experiment release can fall back to debug signing if persistent signing secrets are not set. A changed signing key may require uninstall/reinstall, which can reset OPPO app-start/battery permissions and app configuration.

Before proposing an install:
- check whether persistent signing is configured;
- check whether the installed APK certificate can be preserved;
- explain whether an update-in-place is possible;
- avoid asking the owner to uninstall without clear necessity and consent;
- document ColorOS settings before and after any required reinstall.

Do not publish or push an APK as part of research.

## 10. Investigate the package/manifest/security edge cases

Inspect both merged manifests, not only source manifest snippets.

For brrBoard:
- package visibility query for `com.mangoloads.speak`;
- explicit component resolution;
- no `INTERNET` or `ACCESS_NETWORK_STATE` in final merged manifest;
- microphone permission remains user-granted and used by the foreground IME;
- whether explicit bind requires additional query/permission declarations on the targeted Android release.

For brrSpeak:
- provider authority and exported status;
- service exported status and any permission requirement;
- component class names;
- whether a service intent filter is absent (explicit bind);
- app's target SDK (currently configured as 36);
- any service/provider process attributes;
- application-level startup flags;
- boot/direct-boot behaviour.

Assess exported provider attack surface and caller verification. Verify whether the caller UID checks are sound when the apps have different signing certificates. Do not suggest making the provider or service less secure merely to get a successful bind.

## 11. Alternatives, only if both existing approaches fail

Do not prematurely redesign. If direct binding and provider-first binding both fail on ColorOS, investigate legitimate, supported alternatives and rank them by how many fixed constraints they preserve.

Potential directions to evaluate:
- OPPO Auto-launch/Associated-launch configuration;
- one-time explicit user setup or permission flow;
- a documented platform API or supported user-triggered entry point;
- different component/process initialisation;
- carefully scoped foreground interaction only while the IME is active;
- an alternative IPC topology that still keeps brrBoard active and avoids opening brrSpeak UI;
- moving recognition to brrBoard only if the separate app truly cannot be started under acceptable constraints.

For each option, evaluate:
- keyboard remains active;
- no brrSpeak Activity;
- no clipboard;
- no brrBoard Internet permission;
- no permanent service;
- ordinary process-death recovery;
- reboot recovery;
- force-stop boundary;
- privacy;
- battery impact;
- settings burden;
- reliability on CPH2531;
- OEM dependence;
- long-term maintenance.

Reject root, Shizuku, hidden APIs, force-stop bypasses, accessibility hacks, notification workarounds, and permanent keep-alive services as product solutions.

## 12. Source standards and freshness requirements

Use the most current sources available at research time. Prioritise:

1. Official Android developer documentation.
2. AOSP source code, framework commits and release branches.
3. Official OPPO/ColorOS documentation for the exact OS generation.
4. Verified Oplus implementation evidence.
5. Reproducible technical investigations with source/logs.
6. Credible Android developer bug reports and issue trackers.
7. Community/forum/Reddit reports only as anecdotal evidence.

For each important statement, report:
- exact claim;
- supporting source/link;
- date published or committed;
- Android/API level and OEM model/OS version covered;
- whether the source is official, source-code, experiment, or anecdote;
- whether it applies directly to CPH2531 / ColorOS 15;
- confidence classification.

Use these confidence labels:
- **Verified from source**
- **Official Android behaviour**
- **Strong technical evidence**
- **OEM-dependent evidence**
- **Community report**
- **Hypothesis**
- **Device-unverified**

Compare source publication dates with the date of the event or Android release described. Do not call older forum discussions “current ColorOS 15 documentation”.

Relevant starting points include:
- Android `Context.bindService` and Service documentation;
- Android `ContentProvider`, `ContentResolver` and `ContentProviderClient` documentation;
- ActivityManager / PackageManager AOSP source;
- Android 15 background execution and process lifecycle changes;
- Android RecognitionService capability changes relevant only to the abandoned Stage A path;
- the Android source change discussed by Dictate commit `84adfa995184ee7acfa293ce67dfa9a95ad551fc`;
- OPPO/ColorOS Auto-launch and battery management documentation;
- Oplus startup-manager reverse-engineering evidence, where verifiable.

Cite every non-trivial technical conclusion. Do not cite a source that does not actually support the statement.

## 13. Required deliverable structure

Produce a deep technical report with these exact top-level sections:

### 1. Executive verdict
Answer whether the current architecture can cold-start brrSpeak on CPH2531 / ColorOS 15. Choose one:
- supported and demonstrated;
- supported but requires a specific user setting;
- OEM-dependent and not yet demonstrated;
- blocked by a specific platform/OEM policy;
- impossible under the fixed constraints.

State what evidence justifies the verdict.

### 2. Repository baseline and source map
List audited SHAs, relevant files and exact live implementation. Call out discrepancies between docs and current source.

### 3. Complete experiment timeline
Every tested approach, relevant commits, exact context, result and evidential limitations.

### 4. Android/AOSP process-start analysis
Direct service binding, provider acquisition/call, process lifecycle, package stopped state and Force Stop.

### 5. ColorOS/Oplus analysis
Exact OEM policy evidence, settings, device/version applicability and unknowns.

### 6. Service readiness and app-initialisation audit
Separate OS process creation from provider/service connection and internal recognition readiness.

### 7. Strategy comparison
Direct bind only versus provider-first with stable lease, with a grounded recommendation.

### 8. Failure-stage diagnosis matrix
For each stage, possible root causes, observable signals, tests and next action.

### 9. CPH2531 device test plan
A/B mode details, state matrix, no-ADB instrumentation, repeated trials, signing precautions and full pass/fail criteria.

### 10. Practical fix or setup
Give the smallest supported configuration/code change if evidence establishes one. If no guaranteed app-only solution exists, say so and identify the least-bad legitimate user setup.

### 11. Hard boundaries
Force Stop, user privacy, OEM control, unsupported assumptions, and limits of no-ADB diagnosis.

### 12. Implementation recommendation
Give one exact next step. Separate what can safely be changed now from what requires physical testing and owner approval.

### 13. Evidence ledger and references
Provide dated links and confidence labels for every key claim.

## 14. Required final decision table

Conclude with a compact table:

| Question | Finding | Evidence class | Verified on CPH2531? |
|---|---|---|---|
| Direct BIND_AUTO_CREATE cold start | | | |
| Provider acquisition cold start | | | |
| Provider call cold start | | | |
| Stable provider-client lease | | | |
| ColorOS Auto-launch setting effect | | | |
| Service initialisation without Activity | | | |
| Reboot/unlock behaviour | | | |
| Recents swipe behaviour | | | |
| Force Stop behaviour | | | |

Then give one final statement with four separate clauses:

1. What AOSP officially supports.
2. What ColorOS/Oplus is known to restrict.
3. What has actually been observed on the owner's device.
4. The one experiment that will settle the remaining uncertainty.

## 15. Research-only safety boundary

This task is research and diagnosis, not implementation authorization.

- Do not modify either repository.
- Do not create commits, branches, tags, releases, issues or PRs.
- Do not change the manifest, service, provider, app startup or signing.
- Do not upload or publish an APK.
- Do not ask the user to uninstall anything without first stating the exact signing/data/settings consequences.
- Do not claim a physical-device test was run unless it was.
- Do not claim the cold-start blocker is fixed based on AOSP documentation or CI.
- Do not try to bypass Android Force Stop.
- Preserve the existing product constraints throughout the report.

The research succeeds only when it reduces the uncertainty around one thing: **whether and how the non-running brrSpeak process can be activated reliably by the currently active brrBoard IME on the owner's OPPO Reno10 5G / Android 15 / ColorOS 15, without violating the fixed interaction, privacy, permission and lifecycle requirements.**
