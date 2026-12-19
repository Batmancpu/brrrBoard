<picture>
  <source media="(max-width: 640px)" srcset="art/brand/mangoloads/privacy-cover-mobile.webp">
  <img src="art/brand/mangoloads/privacy-cover.webp" width="100%" alt="brrBoard by MangoLoads. Zero internet permission. The running Android keyboard in dark mode, with a centered suggestion strip and blue return key.">
</picture>

# brrBoard

**100% on-device typing. Zero internet permission.** brrBoard predicts your next word, learns from corrections, and can transcribe English speech on your phone. No account, ads, or keyboard telemetry. You can check the permission yourself in the [Android manifest](app/src/main/AndroidManifest.xml).

[**Get the signed Full APK ↓**](https://github.com/Batmancpu/brrrBoard/releases/latest) · [Update with Obtainium](docs/OBTAINIUM.md) · [Privacy policy](PRIVACY_POLICY.md)

## English, Hinglish, and the way you type

Type *prepone*, *yaar*, or *doomscroll*. All three are in the shipped vocabulary. **BR Brain** combines US and British English dictionaries with Indian English, Roman Hindi, and a compact offline model that uses nearby words to rank suggestions.

- **When you undo a correction,** the keyboard can remember that choice in the same field for up to 30 seconds. You can keep typing without fighting the same correction again.
- **When a thumb lands between two keys,** adaptive touch uses patterns from confirmed taps to help choose a letter. The visible keys stay where you expect them.
- **When you swipe a word,** the bundled decoder reads the gesture locally. BR Brain can learn from confirmed corrections and reorder the alternatives after you lift your finger. [Set up swipe typing](#set-up-swipe-typing)

<details>
<summary>See the next-word prediction results</summary>

On a held-out replay of 23,326 English contexts, the expected next word appeared in the top three **17.40%** of the time with the context model, up from **14.16%** with the stock US dictionary. That measures next-word prediction on a fixed corpus. The project also publishes its mixed English/Roman Hindi results, methodology, and limitations. [Read the evaluation](docs/DICTIONARY_CONTEXT_RELEASE_2026_11_28.md)

</details>

## A glass keyboard you can tune

Choose **OG Frosted Glass**, **iOS Clear**, or **iOS Tinted**. The suggestion strip sits above the letters, and the action key changes with the field, from Return to Search or Send. Glass Studio previews separate light and dark settings. On devices that support Android window blur, the background shows through the keys. Other devices use a readable tint.

| On the keyboard | What it does |
| --- | --- |
| Hold the space bar | Turn the keyboard into a two-dimensional trackpad and slide the cursor into place. |
| Hold **123** | Open the large number pad. A tap still opens symbols. |
| Open Emoji search | Type *laughing with tears* to find 😂. The description stays in the keyboard. Add your own search phrases and preferred skin tone. |
| Hold Backspace | The suggestion row holds steady while you delete quickly, then refreshes when you pause. |

## Dictate in English, offline

<picture>
  <source media="(max-width: 640px)" srcset="art/brand/mangoloads/voice-signal-mobile.webp">
  <img src="art/brand/mangoloads/voice-signal.webp" width="100%" alt="Offline English dictation with Fluid Speech Pro and optional brrClean microphone noise reduction.">
</picture>

Tap the mic to start and tap again to finish, or hold it while speaking. brrBoard keeps listening across short processing batches, so you can dictate a paragraph. **Fluid Speech Pro by FluidVoice**, optimized INT8 (727.88 MB), handles recognition on the phone. Previously installed Parakeet models are retained only until a complete replacement dictation has been delivered and verified.

**brrClean** handles background noise locally. **Silero VAD** detects speech, and **Smart Turn** helps the keyboard decide whether a pause ends a phrase. If an app loses your dictation, a recovery card can offer it again for up to one minute in eligible fields with clipboard history enabled. That copy lives in memory.

The **Full installation** includes the offline speech model and is safe for a
fresh install or a skipped update. Select the ARM64 asset on most recent
Android phones, or the universal asset for other supported architectures.
For v1.0.548, Full ARM64 is 809.5 MB and universal is 830.0 MB.
The model adds about 728 MB. Allow space for the APK and an additional
792 MB for private model preparation, plus Android installation overhead. Open Settings and wait for model health to report
ready before switching to the lightweight track.

The separately named **Lightweight update** excludes the large speech weights
and reuses the verified private copy. In v1.0.548, lightweight ARM64 is
81.7 MB and universal is 102.2 MB. It is intended for devices already
prepared with Full. The normal Obtainium channel remains Full. If a lightweight
install lacks models, Settings offers the matching Full link and an offline
**Restore from full APK** document picker. The picker verifies the package
signer and pinned model bytes without installing or executing the selected APK.
Keep brrBoard installed to preserve your data. brrBoard never downloads models
or requests internet permission.

[View Full and lightweight releases](https://github.com/Batmancpu/brrrBoard/releases)

## A clipboard that remembers where you need something

Pin a daily check-in, give it the title **Morning update**, and choose the app where you use it. **Smart Snippets** can offer that title once per visit, daily until pasted, or with each keyboard opening. Tap the title to paste the saved text. Private fields are excluded.

**Smart Paste** handles one-off tasks too. Copy an address to open a map, strip tracking parameters from a supported link, or turn a date and time into an editable calendar event. A copied verification code can appear briefly in a matching code field. Password-manager suggestions come from your chosen Android Autofill provider.

<details>
<summary>More typing tools and controls</summary>

- **Clipboard** — Search history, pin text, preview copied images, and choose how long to keep entries. Manage snippet rules under **Tools → Clipboard → Smart snippets**.
- **Emoji** — Browse recent and suggested emoji, import a custom emoji font, or load your own search aliases. Eligible selections can improve local Smart Emoji suggestions.
- **Editing** — Undo and redo supported edits. Use templates with date, time, and cursor placeholders. Context actions can extract an email address or phone number for an explicit handoff.
- **Personalization** — Adjust keyboard size, layout, fonts, gesture trails, toolbar order, haptics, sound, and suggestion motion. Settings search takes you back to individual controls.
- **Voice controls** — Choose tap-to-record or hold-to-talk, adjust background-noise handling, and control send-on-release in eligible Send fields. One-session diagnostics record stages and timings without audio or transcripts.
- **BR Brain** — Inspect local learning activity, clear learned data, and choose per-app typing preferences. Incognito, protected fields, and editors that request no learning are excluded from personalization.

</details>

## Install brrBoard

1. On Android 7.0 or later, download **brrBoard.apk** from the [latest signed release](https://github.com/Batmancpu/brrrBoard/releases/latest). The release notes include the APK’s SHA-256 checksum.
2. Open the APK, then launch brrBoard. Choose **Enable brrBoard** and select it in Android’s keyboard picker.
3. For future releases, add this repository to [Obtainium](docs/OBTAINIUM.md), or install the next signed APK over the current app to keep your settings, dictionaries, and installed model.

<a id="before-using-voice-or-swipe"></a>

### Set up swipe typing

Gesture typing and its trail are enabled by default. The APK includes FUTO Swipe for English QWERTY and dictionary-backed geometric decoding for other layouts and unavailable results. To select an optional Google-compatible decoder, open **Gesture Typing Setup** and import a `.so` or a ZIP with a unique compatible `libjni_latinimegoogle.so` for the running keyboard ABI. The setup guide opens the download link in your browser.

A checksum-verified recovery copy helps keep the selected library available across updates. You can adjust the trail, clear learned swipe corrections, or remove the imported library. [Gesture setup source](app/src/main/java/helium314/keyboard/settings/screens/GestureTypingScreen.kt)

<details>
<summary>Privacy, permissions, and backups</summary>

The app manifest removes Android’s internet and network-state permissions and disables automatic app backup. Microphone access is for dictation. Contacts are optional for local name suggestions.

- **Incognito and secure apps** can suspend personal learning. Per-app profiles let you choose different typing behavior for different apps.
- **The clipboard text vault** offers device-bound encryption for saved clipboard text. New clipboard images use a separate encrypted store. Smart Snippet rules are encrypted and excluded from backup.
- **The BR Brain learning vault** uses an Android Keystore key to protect its local learning records.
- **Personal Vault** offers email addresses, names, and eligible explicitly labeled PINs after repeated accepted keyboard submissions. It stores those entries in a separately encrypted, app-private vault excluded from backup. Manage entries in the protected BR Brain dashboard.

Text you enter goes to the app you are using. That app, your Autofill provider, and any browser or map you choose to open have their own data practices. A backup you export yourself is an **unencrypted ZIP** and may include personal words and clipboard entries. [Read the privacy policy](PRIVACY_POLICY.md)

</details>

<details>
<summary>Moving from an older package</summary>

The current package is `com.mangoloads.board`. If your old install is `com.orion.frostkeys.brrrboard`, export its settings to a local backup, install brrBoard alongside it, and restore the backup. Check your words, preferences, and imports before removing the old app. [Migration and update guide](docs/OBTAINIUM.md)

</details>

<a id="made-possible-by-open-source"></a>

## Credits and source

brrBoard is maintained by [MangoLoads](https://batmancpu.github.io/mangoloads/). Its keyboard builds on [FrostKeys](https://github.com/AshwinSoni-01/FrostKeys), [HeliBoard](https://github.com/Helium314/HeliBoard), [OpenBoard](https://github.com/openboard-team/openboard), and AOSP LatinIME.

[Contribute](CONTRIBUTING.md) · [Engineering docs](docs/README.md) · [Build troubleshooting](docs/LOCAL_BUILD_NETWORK_FALLBACK.md) · [GPL license](LICENSE) · [Apache license](LICENSE-Apache-2.0) · [Asset license](LICENSE-CC-BY-SA-4.0) · [Notices](NOTICE)

### Architecture-specific releases

New releases offer standalone ARM64 (`brrBoard_arm64-v8a_<version>.apk`) and universal (`brrBoard_universal_<version>.apk`) editions, independently published after verification. Existing installations can update in place with the original signer. See [distribution and migration guidance](docs/ARM64_DISTRIBUTION.md).
