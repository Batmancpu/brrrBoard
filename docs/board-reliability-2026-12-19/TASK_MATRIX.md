# Task evidence matrix

This is a conservative checkpoint index. **Verified** applies only to the evidence cited. **Candidate** means a related implementation exists and the complete task still needs acceptance. **Open** requires further implementation or evidence. Physical checks remain unmeasured unless explicitly recorded in [STATUS](STATUS.md).

## 00 · Baseline inventory and CI evidence

[Directive](00.md) · [STATUS](STATUS.md); [earlier requirements](REQUIREMENT_EVIDENCE.md)

Remaining evidence: Synthetic editor coverage and remaining gaps need review.

| Task | State |
|---|---|
| 00.01 | Verified |
| 00.02 | Verified |
| 00.03 | Candidate |
| 00.04 | Candidate |
| 00.05 | Verified |
| 00.06 | Verified |
| 00.07 | Candidate |
| 00.08 | Candidate |

## 01 · Safe report export and admission

[Directive](01.md) · SafeDiagnosticCopy, DiagnosticExportFormat, ClipboardDao and their tests

Remaining evidence: Rendered-chip and full copy-order acceptance remain open.

| Task | State |
|---|---|
| 01.01 | Candidate |
| 01.02 | Candidate |
| 01.03 | Candidate |
| 01.04 | Candidate |
| 01.05 | Candidate |
| 01.06 | Candidate |
| 01.07 | Candidate |
| 01.08 | Candidate |
| 01.09 | Candidate |
| 01.10 | Candidate |
| 01.11 | Candidate |

## 02 · Clipboard reconciliation and admission

[Directive](02.md) · ClipboardHistoryManager, ClipboardIssueDiagnostics, ClipboardAdmissionTest

Remaining evidence: Rendered refresh, process-death and stress coverage remain open.

| Task | State |
|---|---|
| 02.01 | Candidate |
| 02.02 | Candidate |
| 02.03 | Candidate |
| 02.04 | Candidate |
| 02.05 | Candidate |
| 02.06 | Candidate |
| 02.07 | Candidate |
| 02.08 | Candidate |
| 02.09 | Candidate |
| 02.10 | Candidate |
| 02.11 | Candidate |
| 02.12 | Candidate |
| 02.13 | Candidate |
| 02.14 | Candidate |
| 02.15 | Candidate |
| 02.16 | Candidate |

## 03 · Bounded recent paste and receipts

[Directive](03.md) · ClipboardPasteTransaction, ClipboardSyntheticSelfTest, ClipboardHistoryManager

Remaining evidence: Cross-editor continuity and physical host behavior remain unverified.

| Task | State |
|---|---|
| 03.01 | Candidate |
| 03.02 | Candidate |
| 03.03 | Candidate |
| 03.04 | Candidate |
| 03.05 | Candidate |
| 03.06 | Candidate |
| 03.07 | Candidate |
| 03.08 | Candidate |
| 03.09 | Candidate |
| 03.10 | Candidate |
| 03.11 | Candidate |
| 03.12 | Candidate |
| 03.13 | Candidate |
| 03.14 | Candidate |
| 03.15 | Candidate |
| 03.16 | Candidate |

## 04 · Contextual search policy

[Directive](04.md) · PredictionAvailabilityPolicy, InputAttributes and suggestion tests

Remaining evidence: Large-font, live host and accessibility measurements remain open.

| Task | State |
|---|---|
| 04.01 | Candidate |
| 04.02 | Candidate |
| 04.03 | Candidate |
| 04.04 | Candidate |
| 04.05 | Candidate |
| 04.06 | Candidate |
| 04.07 | Candidate |
| 04.08 | Candidate |
| 04.09 | Candidate |
| 04.10 | Candidate |
| 04.11 | Candidate |

## 05 · Host edit ownership, drafts and credentials

[Directive](05.md) · ChatGptVoiceSuggestionStability, DraftFixPolicy, BoardFooterView tests

Remaining evidence: Full action matrix, provider lifecycle and accessibility acceptance remain open.

| Task | State |
|---|---|
| 05.01 | Candidate |
| 05.02 | Candidate |
| 05.03 | Candidate |
| 05.04 | Candidate |
| 05.05 | Candidate |
| 05.06 | Candidate |
| 05.07 | Candidate |
| 05.08 | Candidate |
| 05.09 | Candidate |
| 05.10 | Candidate |
| 05.11 | Open |
| 05.12 | Open |
| 05.13 | Open |
| 05.14 | Open |
| 05.15 | Candidate |
| 05.16 | Candidate |
| 05.17 | Candidate |
| 05.18 | Candidate |
| 05.19 | Candidate |

## 06 · Instrumentation and lazy clipboard metadata

[Directive](06.md) · BoardPerfTrace, BrainPerformanceMetrics, ClipboardDao

Remaining evidence: Matched physical PSS, power, latency and voice measurements remain open.

| Task | State |
|---|---|
| 06.01 | Open |
| 06.02 | Candidate |
| 06.03 | Open |
| 06.04 | Candidate |
| 06.05 | Candidate |
| 06.06 | Open |
| 06.07 | Open |
| 06.08 | Open |
| 06.09 | Open |
| 06.10 | Candidate |
| 06.11 | Open |
| 06.12 | Candidate |
| 06.13 | Candidate |
| 06.14 | Open |

## 07 · Unsigned size inventory and isolated experiments

[Directive](07.md) · apk_entry_report.py, measure_apk_size.py, run-size-experiment.sh

Remaining evidence: Native startup, dynamic resources and installed-space measurements remain open.

| Task | State |
|---|---|
| 07.01 | Candidate |
| 07.02 | Candidate |
| 07.03 | Candidate |
| 07.04 | Candidate |
| 07.05 | Candidate |
| 07.06 | Open |
| 07.07 | Open |
| 07.08 | Candidate |

## 08 · Reviewed graph and private model verification

[Directive](08.md) · offline_model_graph.py, verify_offline_consumers.py, FutoModelStore, VoiceModelInstaller

Remaining evidence: Swipe staging now uses an isolated native probe on the emulator. Voice pre-activation is implemented for ARM64. Native ARM64 execution, crash injection and every activation boundary remain open.

| Task | State |
|---|---|
| 08.01 | Candidate |
| 08.02 | Candidate |
| 08.03 | Candidate |
| 08.04 | Candidate |
| 08.05 | Candidate |
| 08.06 | Candidate |
| 08.07 | Candidate |
| 08.08 | Candidate |
| 08.09 | Candidate |
| 08.10 | Candidate |
| 08.11 | Candidate |
| 08.12 | Candidate |
| 08.13 | Candidate |
| 08.14 | Open |
| 08.15 | Candidate |
| 08.16 | Candidate |
| 08.17 | Candidate |
| 08.18 | Open |

## 09 · Full and separate lightweight distribution

[Directive](09.md) · Workflow, OBTAINIUM.md, UpgradeDeviceTest, run-upgrade-emulator.sh

Remaining evidence: Exact-source replacement, publication and skipped-release paths require evidence.

| Task | State |
|---|---|
| 09.01 | Candidate |
| 09.02 | Candidate |
| 09.03 | Candidate |
| 09.04 | Candidate |
| 09.05 | Candidate |
| 09.06 | Candidate |
| 09.07 | Candidate |
| 09.08 | Candidate |
| 09.09 | Candidate |
| 09.10 | Open |
| 09.11 | Open |

## RECOVERY · Offline full import and Settings recovery

[Directive](RECOVERY.md) · BoardModelRecovery, FullApkModelImport, ModelRecoveryDialog

Remaining evidence: Full device matrix, process-death and accessibility acceptance remain open.

| Task | State |
|---|---|
| R01 | Candidate |
| R02 | Candidate |
| R03 | Candidate |
| R04 | Candidate |
| R05 | Candidate |
| R06 | Candidate |
| R07 | Candidate |
| R08 | Candidate |
| R09 | Candidate |
| R10 | Candidate |
| R11 | Candidate |
| R12 | Candidate |
| R13 | Candidate |
| R14 | Candidate |
| R15 | Candidate |
| R16 | Candidate |
| R17 | Candidate |
| R18 | Candidate |
| R19 | Open |
| R20 | Open |
| R21 | Candidate |
| R22 | Candidate |
| R23 | Candidate |
| R24 | Candidate |
| R25 | Candidate |
| R26 | Candidate |
| R27 | Candidate |
| R28 | Candidate |
| R29 | Candidate |
| R30 | Open |
| R31 | Open |

## 10 · Split emulator and shared exact-attempt verdict

[Directive](10.md) · CI_TIMINGS.md, build-emulator-inputs.sh, verify_ci_verdict.py

Remaining evidence: the 20% goal remains unproven. Run 50517376047 passed both emulator lanes and all four release verifications. The paired performance lane remains critical. See CI_TIMINGS.md.

| Task | State |
|---|---|
| 10.01 | Open |
| 10.02 | Candidate |
| 10.03 | Verified |
| 10.04 | Verified |
| 10.05 | Verified |
| 10.06 | Verified |
| 10.07 | Verified |
| 10.08 | Verified |
| 10.09 | Candidate |
| 10.10 | Candidate |
| 10.11 | Verified |
| 10.12 | Verified |
| 10.13 | Verified |
| 10.14 | Verified |
| 10.15 | Verified |
| 10.16 | Verified |
| 10.17 | Verified |
| 10.18 | Verified |
| 10.19 | Open |
| 10.20 | Verified |
