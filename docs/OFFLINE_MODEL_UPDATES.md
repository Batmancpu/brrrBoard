# Offline model updates

Keep executable native libraries in the signed APK. Never load executable code
from writable model storage. A missing or unverified dependency must leave basic
typing available.

Before changing a model or its consumer, record the following in the release
review, and retain a full compatible payload when the answer is unknown.

1. Identify changed bytes, metadata, tokenizer, scoring, preprocessing and
   native runtime interfaces. List each dependent reader and its ABI.
2. Record the exact manifest generation, lengths, SHA-256 values, upstream
   revision and license. Verify the actual packaged bytes.
3. Test every supported starting generation, including skipped updates,
   interrupted provisioning, low storage, locked storage and same-size damage.
4. Stage on the same private filesystem, verify the complete set, then activate.
   Keep prior compatible generations while readers use them.
5. Record synthetic inference results, release APK size, rollback behavior and
   a verified non-destructive recovery route. Keep the original signer and
   monotonic version. Never publish a thin asset whose required base is unknown.

The FUTO swipe contract is in
`app/src/main/assets/offline-futo-manifest.json`. Its source and runtime revisions
are pinned. Update all affected files together. The packaging verifier checks
both the signed manifest and upstream bytes. Fluid Pro retains its existing
pinned installer and delivery policy. Other model consumers require their own
compatibility evidence before any bytes can be omitted from a release.
