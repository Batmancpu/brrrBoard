# Install and update brrBoard in Obtainium

brrBoard's normal release channel is now a **small, unbundled update**. It keeps an already prepared Fluid Speech Pro model in private storage; it does not download or replace the large speech weights on every update.

## First-time installation with offline voice

For a fresh installation that needs offline Fluid Speech Pro dictation, install the signed model-inclusive bootstrap release first:

[Fluid Pro bootstrap v1.0.464](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.464)

In Obtainium, add `https://github.com/Batmancpu/brrrBoard`, then use this release title filter:

```text
^BRR board fluid pro engine$
```

Keep prereleases disabled and use `^brrBoard[.]apk$` as the APK filename filter. Install the model-inclusive APK, open brrBoard, and wait in Settings until offline model health reports **ready**. Do not choose a lightweight APK for a fresh setup.

The bootstrap is a one-time large download (the model is about 728 MB). Once prepared, routine updates reuse the installed private model. Install the newest regular Obtainium release after setup to receive current app changes.

## Routine updates (normal channel)

For normal updates, use the regular release title filter:

```text
^brrBoard Obtainium v1[.]0[.][0-9]+$
```

Use the matching APK filename filter for your device:

- ARM64: `^brrBoard_arm64-v8a_1[.]0[.][0-9]+[.]apk$`
- Universal: `^brrBoard_universal_1[.]0[.][0-9]+[.]apk$`

Keep prereleases disabled. Normal pushes intentionally omit Fluid Speech Pro weights and retain the verified private model already installed on the device. The package remains `com.mangoloads.board` and the production signing identity is unchanged, so updates install over the existing app and preserve its data.

For reference, v1.0.614's unbundled APKs were 81,745,114 bytes (ARM64) and 102,264,657 bytes (universal). The exact size varies by release.

## Optional Lightweight channel

A separate Lightweight release is published only when all of these are true: the run builds a model-inclusive Fluid Pro Full release, the model graph is approved, and the same-version Full APK has been independently verified for recovery.

When that paired release exists and the Full model is already prepared, use the title filter:

```text
^brrBoard Lightweight v1[.]0[.][0-9]+$
```

Then filter the APK filename:

- ARM64: `^brrBoard_light_arm64-v8a_1[.]0[.][0-9]+[.]apk$`
- Universal: `^brrBoard_light_universal_1[.]0[.][0-9]+[.]apk$`

Do not switch to this channel just because the workflow has run. Ordinary unbundled pushes already publish the compact update; they do not create a duplicate Lightweight release because there is no same-version model-inclusive Full recovery APK.

## Recovery and migration

If model preparation was skipped or interrupted, use the matching model-inclusive Full APK and follow the Settings recovery instructions. If Android declines a same-version reinstall, choose the downloaded APK under **Restore from full APK**; this imports only verified model data. A routine unbundled update cannot restore missing speech weights. Keep brrBoard installed and do not clear its data.

The current package ID is **`com.mangoloads.board`**. It can install alongside former `com.orion.frostkeys.brrrboard` APKs, but it **cannot** update that former package in place. To migrate, export a local ZIP from the old keyboard's Settings → Backup and restore, install the current brrBoard, restore the ZIP, verify personal settings and words plus any compatible gesture library, and enable the new keyboard in Android settings. Keep the older app until the restored setup works. Backup ZIPs are **unencrypted** and can contain sensitive words or Clipboard history.

## Signing and release verification

Signing is already enrolled for the production workflow. To recover or set up signing from a trusted computer, follow the repository's signing script and keep its private backup files outside the checkout:

```bash
gh auth login
bash tools/setup-obtainium-signing.bash /path/to/private-backup-directory
```

For a first-install/update test, install the model-inclusive bootstrap before testing a routine unbundled update. The workflow run number drives the increasing Android version code and matching version name and GitHub tag.

Check the [release workflow](https://github.com/Batmancpu/brrrBoard/actions/workflows/obtainium-release.yml) and the [official releases](https://github.com/Batmancpu/brrrBoard/releases). The workflow verifies package, version, signing certificate, artifact provenance, APK contents and published asset digests. App/build changes on `main` trigger publication; manual runs can explicitly request a model-inclusive Fluid Pro build.
