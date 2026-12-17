# Gesture refinement recovery checkpoint

Status: **unverified local candidate only**. No application changes from this checkpoint are installed on main or released. Do not apply the patch to production without completing the checks below.

Base: 878991ce12e4474b2b3ceb538aafc699a42e6587. The app source at that revision matches the v1.0.484 source eb7ad33d7c8eaef14d2adcf20ff13f0899673acb. The latest signed release at inspection was v1.0.484, with both ARM64 and universal assets. Its successful run was 49840131158. No queued, pending or in-progress runs were returned at inspection.

## Candidate

The adjacent patch is relative to the base above and includes the earlier recovered modifier changes with further edits. It also contains experimental progressive deletion, punctuation, preview, haptic, touch-center and opt-in hold timing changes, tests and proposed cumulative release notes. It has not been compiled against Android or reviewed on a device. Review every hunk before use.

The modifier path retains the original key for stationary taps after a layout switch and distinguishes physical pointer release from the queue's single-pointer optimization. The deletion candidate requires API 31+ absolute surrounding-text readback, rejects styled or unverified fields and stops on ambiguous writes. It currently declines selected-text and unsupported-host enhanced gestures. Review lifecycle, delayed selection acknowledgments, composition settlement, Unicode boundaries, undo receipt and multi-pointer behavior before shipping. Its conservative punctuation policy leaves ambiguous dots and quotes literal. Adaptive holds are session-only, opt-in, lengthen delays only and defer to explicitly stored timing.

## Evidence and limitations

- Patch application checked against a clean checkout of the exact base.
- Java syntax parsed with the JDK compiler API. Seven standalone modifier/timing policy test methods passed using local JUnit and Android-constant stubs. This is not an Android build or an execution of the Android test suite.
- Python tooling discovery ran 20 tests successfully. These do not exercise the IME.
- The Gradle wrapper could not download Gradle 8.14.4 because the network was unreachable. No Android SDK, adb or emulator was available locally. Git push authentication was unavailable; the authenticated GitHub connector remains available.
- No emulator, screenshots, motion recordings, latency, frame pacing, physical-device testing, APK or signature verification were obtained. The full Android suite, native replay and CI gates have not run on the candidate.

## Remaining work

Review and correct the candidate against the full execution handoff and directive. Complete actual pointer/editor instrumentation and API 35 visual and performance harness, test all specified privacy and gesture cases, and verify layout geometry, adaptive touch and timing behavior. Establish the candidate's actual compilation and regression results. Integrate a shared emulator gate into both independent publishers without weakening existing checks. Use exact-source CI and inspect actual synthetic captures before release. Update cumulative notes and documentation for the final verified source. Publish with the existing signer and verify the actual release assets and digests. No production release is authorized by this checkpoint.
