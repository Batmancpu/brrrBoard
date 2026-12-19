# Install and update brrBoard in Obtainium

## Full installation and normal updates

1. In Obtainium, add `https://github.com/Batmancpu/brrrBoard`.
2. Set the release title filter to `^(brr+Board Obtainium|BRR board fluid pro engine$)`.
   Leave prereleases disabled. On ARM64, filter APK filenames with
   `^brrBoard_arm64-v8a_1[.]0[.][0-9]+[.]apk$`. Use
   `^brrBoard_universal_1[.]0[.][0-9]+[.]apk$` for universal.
3. Install Full, open Settings and wait for offline model health to be ready.
   The large speech model is copied into private storage. For v1.0.548,
   allow about 810 MB for the ARM64 APK and 792 MB for staging, plus Android
   installation overhead. The universal APK is about 830 MB.

## Optional lightweight updates

After Full is ready, change the title filter to
`^brrBoard Lightweight v1[.]0[.][0-9]+$` and the APK filename filter to
`^brrBoard_light_arm64-v8a_1[.]0[.][0-9]+[.]apk$` on ARM64. Use
`^brrBoard_light_universal_1[.]0[.][0-9]+[.]apk$` for universal. Keep
prereleases disabled. The package and signing identity remain unchanged. The v1.0.548
lightweight APKs are about 81.7 MB ARM64 and 102.2 MB universal.

A skipped or interrupted preparation can leave voice files missing. Open
Settings for the matching Full download link. If Android declines a
same-version reinstall, select the downloaded Full APK under **Restore from
full APK**. This imports only verified model data. Keep the keyboard installed
and do not clear its data. The next higher Full release can also update it.

The current package ID is **`com.mangoloads.board`**. It can install alongside former `com.orion.frostkeys.brrrboard` APKs, but it **cannot** update the former package in place. To migrate, export a local ZIP from the old keyboard's Settings → Backup and restore, install the current brrBoard, restore the ZIP there, verify personal settings/words and any compatible gesture library, and enable the new keyboard in Android settings. Keep the older app until the restored setup works. Backup ZIPs are **unencrypted** and can contain sensitive words or Clipboard history.

## Set up signing once

On a trusted computer with GitHub CLI, a JDK and OpenSSL, open the repository checkout and run:

```bash
gh auth login
bash tools/setup-obtainium-signing.bash /path/to/private-backup-directory
```

Use a private backup directory outside the checkout. The script generates a key and password, saves them to that directory, uploads them as GitHub Actions secrets, pins the public certificate fingerprint, and starts the first release. Keep both backup files in secure storage. Repeat with the same original files to recover a setup. The script rejects a different signer if a fingerprint is already pinned.

For manual enrollment, add `OBTAINIUM_KEYSTORE_BASE64` and `OBTAINIUM_KEYSTORE_PASSWORD` under Actions Secrets. Set `OBTAINIUM_CERT_SHA256` under Actions Variables or Secrets. If both exist, the variable takes precedence. Paste the 64-character lowercase fingerprint without colons.

For a first-install/update test, install the first Obtainium release before starting a new workflow run on `main`. Rerunning an old run keeps the same version. Older debug and Jules APKs use other package IDs.

Check the [release workflow](https://github.com/Batmancpu/brrrBoard/actions/workflows/obtainium-release.yml) and the release asset. After a second build, verify that Obtainium updates the first install in place. Keep the same package and signer. The workflow run number drives the increasing Android version code and the matching version name and GitHub tag.

App/build changes to `main` trigger publication automatically. Manual runs are also available on `main`. The signed release workflow checks the APK's certificate, package and version. The separate debug workflow reports unit tests.
