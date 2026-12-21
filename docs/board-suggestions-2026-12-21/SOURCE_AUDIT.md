# Source audit

Paths and call sites below describe the inspected working source. Tests and declarations are included.

## Directive file inventory

- `AGENTS.md` — `AGENTS.md`
- `AboutScreen.kt` — `app/src/main/java/helium314/keyboard/settings/screens/AboutScreen.kt`
- `AppProfileControls.kt` — `app/src/main/java/helium314/keyboard/settings/screens/AppProfileControls.kt`
- `BrContextPolicy.kt` — `app/src/main/java/helium314/keyboard/latin/brain/BrContextPolicy.kt`
- `Defaults.kt` — `app/src/main/java/helium314/keyboard/latin/settings/Defaults.kt`
- `DiagnosticExportActivity.kt` — `app/src/main/java/helium314/keyboard/latin/utils/DiagnosticExportActivity.kt`
- `DiagnosticExportFormat.kt` — `app/src/main/java/helium314/keyboard/latin/utils/DiagnosticExportFormat.kt`
- `DiagnosticReportPresenter.kt` — `app/src/main/java/helium314/keyboard/latin/utils/DiagnosticReportPresenter.kt`
- `InputAttributes.java` — `app/src/main/java/helium314/keyboard/latin/InputAttributes.java`
- `InputLogic.java` — `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java`
- `LatinIME.java` — `app/src/main/java/helium314/keyboard/latin/LatinIME.java`
- `PROJECT_CONTEXT.md` — `PROJECT_CONTEXT.md`
- `PredictionDiagnostics.java` — `app/src/main/java/helium314/keyboard/latin/utils/PredictionDiagnostics.java`
- `STATUS.md` — `docs/board-reliability-2026-12-19/STATUS.md`, `docs/board-suggestions-2026-12-21/STATUS.md`
- `SafeDiagnosticCopy.kt` — `app/src/main/java/helium314/keyboard/latin/utils/SafeDiagnosticCopy.kt`
- `SettingsValues.java` — `app/src/main/java/helium314/keyboard/latin/settings/SettingsValues.java`
- `SuggestionStripView.kt` — `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt`
- `TransitionDiagnostics.kt` — `app/src/main/java/helium314/keyboard/latin/utils/TransitionDiagnostics.kt`
- `WorkspaceSettings.kt` — `app/src/main/java/helium314/keyboard/settings/WorkspaceSettings.kt`
- `file_paths.xml` — `app/src/main/res/xml/file_paths.xml`
- `notes.json` — `docs/releases/notes.json`

## Decision and reporting references

Lookup can be required for correction alone. Visible presentation additionally
checks the user-facing suggestion setting and strip ownership. Commit-time
correction is separate from ordinary display recovery. In particular, the
commit-boundary lookup in InputLogic is correction-only, and the suggestion
engine checks display eligibility separately from lookup eligibility.

### needsToLookupSuggestions

- `app/src/main/java/helium314/keyboard/keyboard/KeyboardSwitcher.java:525`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:1091`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:1774`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:2470`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:2492`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:2763`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:2782`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4641`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4689`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4824`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:1625`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:2422`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:2476`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:2774`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:2915`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:2924`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3474`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3513`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3568`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3619`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3672`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3844`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:5079`
- `app/src/main/java/helium314/keyboard/latin/settings/SettingsValues.java:412`

### isSuggestionsEnabledPerUserSettings

- `app/src/main/java/helium314/keyboard/keyboard/KeyboardSwitcher.java:1272`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:2452`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:2472`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4034`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4037`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4051`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4429`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4689`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4767`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:5114`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:5116`
- `app/src/main/java/helium314/keyboard/latin/Suggest.kt:231`
- `app/src/main/java/helium314/keyboard/latin/Suggest.kt:541`
- `app/src/main/java/helium314/keyboard/latin/brain/BrSuggestionBrain.java:65`
- `app/src/main/java/helium314/keyboard/latin/brain/BrSuggestionBrain.java:190`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:1528`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:2377`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3215`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3217`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3648`
- `app/src/main/java/helium314/keyboard/latin/settings/SettingsValues.java:417`
- `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt:2016`
- `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt:2061`
- `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt:2063`
- `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt:2109`

### shouldReserveOrdinarySuggestionStrip

- `app/src/main/java/helium314/keyboard/keyboard/KeyboardSwitcher.java:1271`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:2453`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4033`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:5113`
- `app/src/main/java/helium314/keyboard/latin/settings/SettingsValues.java:425`
- `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt:2016`
- `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt:2060`

### suppressWordSuggestions

- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:255`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:324`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:973`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:994`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:1060`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:1092`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:2677`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4002`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4614`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4673`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4684`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4742`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3296`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3502`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3567`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3618`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3664`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3844`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:4489`

### restoreSuggestionStripForTyping

- `app/src/main/java/helium314/keyboard/keyboard/KeyboardSwitcher.java:1269`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:2435`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4035`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4713`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4771`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:5115`

### setNeutralSuggestionStrip

- `app/src/main/java/helium314/keyboard/latin/ClipboardHistoryManager.kt:1119`
- `app/src/main/java/helium314/keyboard/latin/ClipboardHistoryManager.kt:2183`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:2484`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:2883`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4653`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4663`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4872`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:5079`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:5111`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:334`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:796`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:970`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:1282`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:1426`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:2632`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:2689`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:2914`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3534`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3684`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3711`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3728`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:4192`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:4415`
- `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripViewAccessor.java:15`

### setSuggestions

- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:1189`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:3982`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4063`
- `app/src/main/java/helium314/keyboard/latin/LatinIME.java:4602`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3361`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3422`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3487`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3492`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3521`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3591`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3646`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:3851`
- `app/src/main/java/helium314/keyboard/latin/inputlogic/InputLogic.java:4424`
- `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt:229`
- `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt:1298`
- `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripView.kt:1932`
- `app/src/main/java/helium314/keyboard/latin/suggestions/SuggestionStripViewAccessor.java:16`

### reportText

- `app/src/main/java/helium314/keyboard/latin/utils/ReportSnapshot.kt:16`
- `app/src/main/java/helium314/keyboard/latin/utils/TransitionDiagnostics.kt:125`
- `app/src/test/java/helium314/keyboard/latin/utils/TransitionDiagnosticsTest.kt:36`

### SafeDiagnosticCopy

- `app/src/main/java/helium314/keyboard/latin/utils/SafeDiagnosticCopy.kt:16`
- `app/src/main/java/helium314/keyboard/settings/screens/ClipboardIssueDiagnosticsScreen.kt:12`
- `app/src/main/java/helium314/keyboard/settings/screens/ClipboardIssueDiagnosticsScreen.kt:67`
- `app/src/main/java/helium314/keyboard/settings/screens/GestureTypingScreen.kt:59`
- `app/src/main/java/helium314/keyboard/settings/screens/GestureTypingScreen.kt:243`
- `app/src/main/java/helium314/keyboard/settings/screens/ReportIssueScreen.kt:100`
- `app/src/test/java/helium314/keyboard/latin/utils/TransitionDiagnosticsTest.kt:36`

### SAVE_LOG

- `app/src/main/java/helium314/keyboard/settings/SettingsContainer.kt:369`
- `app/src/main/java/helium314/keyboard/settings/WorkspaceSettings.kt:40`
- `app/src/main/java/helium314/keyboard/settings/screens/AboutScreen.kt:79`
- `app/src/main/java/helium314/keyboard/settings/screens/AboutScreen.kt:249`

### Links.ISSUES

No tracked reference remains. The issue composer uses a fixed public URL.

### DiagnosticExportActivity

- `app/src/main/AndroidManifest.xml:68`
- `app/src/main/java/helium314/keyboard/latin/utils/DiagnosticExportActivity.kt:12`
- `app/src/main/java/helium314/keyboard/latin/utils/DiagnosticExportActivity.kt:40`
- `app/src/main/java/helium314/keyboard/settings/screens/ReportIssueScreen.kt:105`
- `app/src/main/java/helium314/keyboard/settings/screens/ReportIssueScreen.kt:106`
