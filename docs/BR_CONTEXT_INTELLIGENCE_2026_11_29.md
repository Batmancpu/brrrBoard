# BR Context Intelligence

This document records the implementation of the approved 20-feature BR Context batch. It is updated with exact-source CI, signing, and release evidence after the final workflow run.

## Architecture and implementation map

`BrContextPolicy` provides immutable editor classification from bounded `EditorInfo` metadata. It does not inspect editor contents. `KeyboardId` includes the resulting content-free layout identity; `InputAttributes` uses the same snapshot for capitalization, spacing, autocorrection, suggestion eligibility, and learning.

`BrContextActions` contains the bounded decimal arithmetic parser, offline unit tables, static suffix/provider completions, local date resolution, list continuation, and bracket pairing. `LatinIME` reads only the existing bounded cursor suffix and displays one contextual action through the existing suggestion accessory. Taps validate editor generation, connection, selection, context, privacy state, and exact live suffix, then use `InputLogic`'s no-learning contextual edit path and `RichInputConnection`.

| Features | Implementation |
| --- | --- |
| 01 URL keyboard | URL-only classification requires URI variation plus strong URL metadata; the five-key row reuses `.com` TLD processing, long-press popups, and the host action key. Ambiguous/combined URI editors keep a space row. |
| 02 Email | Email metadata selects direct `@`, period, `.com`, and action keys. Static provider completion appends only the missing domain suffix. |
| 03 Username | High-confidence username hints select a row with `@`, `_`, `-`, and period. Automatic correction, capitalization, spacing, and personalized learning are suppressed. |
| 04 Search | Search metadata and IME action identify search. Search keeps space and useful predictions while disabling automatic capitalization/correction and double-space periods. |
| 05 Numeric | Integer, decimal, signed, phone, and PIN/OTP classes remain distinct. The stock four-by-four number geometry replaces inapplicable sign/decimal targets with a digit only when that exact stock shape is present; date/time and numpad layouts are not rewritten. |
| 06 Person names | Name metadata preserves native locale capitalization while suppressing automatic spelling replacement and personalized name learning. No names database is added. |
| 07 Date/time | Existing date/time variations and stock separators remain selected by host metadata; locale number punctuation is respected. No automatic submission or formatting mask edits. |
| 08 Identifiers | Explicit order, booking, ticket, tracking, and invoice metadata disables correction, spacing, capitalization normalization, and personalized learning. |
| 09 Calculations | A 96-character, depth-8, 16-operation decimal parser evaluates explicit complete arithmetic expressions with precedence and bounded output. Results append only after a deliberate tap. |
| 10 Conversions | Local deterministic length, mass, volume, time, and temperature conversions reject incompatible dimensions and impossible temperatures. No currency conversion or network access. |
| 11 Lists | Numbered, parenthesized, hyphen, asterisk, and bullet continuation are offered only as a one-tap action in multiline prose. Empty-item continuation is suppressed. |
| 12 Domain completion | Static common suffix completion appends only the missing suffix and rejects path/query/fragment contexts. Email provider hints use a separate list. |
| 13 Clipboard | `SmartPastePolicy.destination()` now maps the shared classifier to existing Smart Paste destinations. Uncertain/combined URI destinations preserve whole-message behavior; provider and clipboard accessories retain priority. |
| 14 Dates | Only an explicit whole-line `date: today|tomorrow|yesterday` request offers a localized date. Tapping replaces that verified phrase; ordinary prose is untouched. |
| 15 Selection tools | Existing `TextToolsController`, `ContextualTextActions`, and verified-edit selection infrastructure remain the only selection transformation surface. |
| 16 Punctuation | Existing user preferences remain active. Bounded token-local checks suppress automatic punctuation spacing and double-space periods after high-confidence structured tokens. |
| 17 Literal tokens | Bounded local detection protects URLs, email/handles, file-like and version tokens, IP strings, acronyms, and mixed-case identifiers without changing layout from typed text. |
| 18 Capitalization | Existing capitalization/correction paths use the shared token guard; explicit Shift/Caps Lock remains available. Locale casing and the user's auto-cap preference remain authoritative. |
| 19 Brackets/quotes | Existing selection wrapping remains the explicit path. In prose, opening brackets and selected paired quotation marks offer a verified closing-character action with the cursor placed inside. |
| 20 Correction recovery | Existing bounded correction-rejection and verified-edit systems remain authoritative; literal-token replacement is gated through `SmartCorrectionSafety` without adding persistent records. |

## Reused systems and privacy

The change reuses the current TLD processing and popup mechanism, native dictionaries and decoder, Smart Paste policies and clipboard entity extractor, suggestion accessory slot, editor generation, `RichInputConnection`, correction rejection receipts, and text tools. It adds no permissions, network calls, model, dependency, persistent editor-text storage, or raw-text diagnostics. New contextual actions are transient, bounded, and revoked by the existing accessory lifecycle and fresh-editor checks.

## Tests and release evidence

The exact-source debug workflow [46289830108](https://github.com/Batmancpu/brrrBoard/actions/runs/46289830108) passed for BR Context source commit `fcc7dd0e0401762ebf8391491e464212a4ccb22b`, including the full Android unit suite and repository privacy, packaging, and static gates. Focused BR Context tests cover classification, URI confidence, literal tokens, arithmetic, conversions, domains, dates, lists, and brackets; existing input, Smart Paste, cache identity, and accessory-policy tests remain in the suite. Combined address/search policy disables autocorrection; ambiguous URI retains natural-language spacing while token checks protect URL text.

The same-commit Obtainium workflow [46289830070](https://github.com/Batmancpu/brrrBoard/actions/runs/46289830070) passed its exact-SHA debug gate and the existing pinned certificate checks, then published [v1.0.400](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.400). The subsequently published cumulative [v1.0.401](https://github.com/Batmancpu/brrrBoard/releases/tag/v1.0.401) retains this BR Context source and includes the separate swipe diagnostics batch. Its exact-source debug workflow [46290799231](https://github.com/Batmancpu/brrrBoard/actions/runs/46290799231) passed the full unit suite and static gates; original-signed Obtainium workflow [46290799236](https://github.com/Batmancpu/brrrBoard/actions/runs/46290799236) passed signer verification and publication. The current single compatible APK is [brrBoard.apk](https://github.com/Batmancpu/brrrBoard/releases/download/v1.0.401/brrBoard.apk), 105,625,713 bytes, SHA-256 `62c1a512ccdd6f53436f1ee7b98dae2c7a3320391dc3e957f6a0208966731d75`.

The workspace could not fetch the Gradle 8.14.4 wrapper distribution, so local Gradle execution was unavailable; GitHub Actions performed the builds and verification. No physical-device or emulator run was available. Confirmed URL row geometry/touch targets, all themes, locale and orientation variants, host-owned list formatting, selection races, clipboard/autofill priority, and complete field-by-field user flows still need acceptance on the Reno10. CI evidence is not physical-device evidence.
