# brrBoard documentation

**AI read order:** [AGENTS.md](../AGENTS.md) and [PROJECT_CONTEXT.md](../PROJECT_CONTEXT.md) only by default. Use individual topic documents as needed; [historical engineering handoff](ENGINEERING_HANDOFF.md), [owner conversation](PROJECT_CONVERSATION.md), and [known issues](KNOWN_ISSUES.md) are on-demand historical references, not automatic context or live status. Dated plans may be superseded by the current checkpoint.

Start with the [main README](../README.md) for the app, install link and privacy overview. The documents below go deeper without turning the project's first GitHub screen into an engineering log.

- [BR Brain implementation directive and release order](br-brain-2026-12-17/README.md) · [Progress](br-brain-2026-12-17/PROGRESS.md) · B1–B6 shipped through v1.0.532; consult [PROJECT_CONTEXT.md](../PROJECT_CONTEXT.md) for current next work
- [WhatsApp Secret Code vault gesture](VAULT_GESTURE_2026_11_24.md) · active follow-up bug (still failing on device as of 2026-12-29)
- [Current Emoji, Toolbar, performance and model work plan](EMOJI_TOOLBAR_PERFORMANCE_AND_MODEL_PLAN_2026_11_21.md)
- [22 Nov ContextLM / Parakeet Ultra quality-gate re-evaluation and one-tap Emoji geometry report](QUALITY_GATE_REEVALUATION_2026_11_22.md)

## Install and update

- [Obtainium installation and signing continuity](OBTAINIUM.md)
- [Package identity migration notes](IDENTITY_MIGRATION_2026_11_17.md)
- [Official releases](https://github.com/Batmancpu/brrrBoard/releases)

## Privacy, data and input

- [Privacy policy](../PRIVACY_POLICY.md)
- [Keyboard provider and integration notes](IME_PROVIDER_INTEGRATIONS.md)
- [Current known issues](KNOWN_ISSUES.md)

## Research and feasibility

- [**Deep Researching the Feasibility of Our Project**](DEEP_RESEARCHING_THE_FEASIBILITY_OF_OUR_PROJECT.md) — repository-backed audit of the brrBoard ↔ brrSpeak architecture, the experiments already attempted, what each result proves, and the remaining OPPO ColorOS 15 cold-start blocker.
- [**Google Research prompt: brrSpeak cold-start blocker**](GOOGLE_RESEARCH_PROMPT_BRRSPEAK_COLD_START.md) — detailed, research-only prompt covering both repositories, Android/AOSP process-start semantics, Oplus/ColorOS restrictions, previous experiments, and a decisive CPH2531 test plan.

## Design and implementation

- [BR Context Intelligence implementation and acceptance notes](BR_CONTEXT_INTELLIGENCE_2026_11_29.md)

- [**Next GO master plan** — source baseline, full implementation order, objective intelligence and typing gates, iOS 27 research, and autonomous original-signed APK release protocol](NEXT_GO_MASTER_PLAN_2026_11_21.md)

- [**QuickType first-frame predictions and continuous suggestion animation** — signed v207 evidence, later repair candidate, Android CI gates, and reference Android device acceptance checklist](QUICKTYPE_FIRST_SUGGESTION_LOCAL_2026_11_21.md)
- [**BR Brain Voice & Noise Reduction Lab** — private phone/earbud microphone comparison, playback, offline scoring, source limitations and physical QA gates](BR_BRAIN_VOICE_NOISE_LAB_2026_11_21.md)
- [**iOS-style prediction glyph motion** — source implementation, evidence, timing limitations and one-APK acceptance matrix](IOS27_GLYPH_MOTION_IMPLEMENTATION_2026_11_20.md)
- [**Private blue-mic crash diagnostics and Android noise suppression** — owner reference Android device EXIT_SELF/255 evidence, real-session one-shot stages, privacy and accuracy testing](ONE_SHOT_VOICE_CRASH_DIAGNOSTICS_2026_11_20.md)
- [**BR Brain** — implementation-ready function-level contract, English/Hinglish next-word + swipe fusion and three Smart Emoji surfaces — **implementation started; neural weights pending**](BR_BRAIN_FUNCTIONAL_CODE_LEVEL_IMPLEMENTATION_PLAN_2026_11_20.md)
- [**BR Brain**: GO-authorized Smart Emoji integration (typing strip, Smart/Recent, Search), bilingual model design and dashboard — **code candidate; neural weights still pending tests**](BR_BRAIN_INTELLIGENCE_AND_DASHBOARD_IMPLEMENTATION_PLAN_2026_11_20.md)
- [Behavioral engineering master plan and active implementation ledger](BEHAVIORAL_ENGINEERING_MASTER_PLAN_2026_11_20.md)
- [Emoji per-session navigation reset and unresolved reference Android device top-gap diagnostic ledger](EMOJI_SESSION_AND_TOP_GAP_DIAGNOSTICS_2026_11_20.md)
- [Future Ultra offline voice, personal dictionary, and one-time full APK migration — **DEFERRED; latest owner chose to keep 110M**](ULTRA_OFFLINE_VOICE_INTEGRATION_AND_MIGRATION_PLAN_2026_11_20.md)
- [Current roadmap](BRR_BOARD_ROADMAP.md)
- [Current engineering handoff](ENGINEERING_HANDOFF.md)
- [Source architecture audit](SOURCE_ARCHITECTURE_AUDIT.md)
- [Launcher and in-app icon surface audit](ICON_SURFACE_AUDIT.md)
- [MangoLoads brand sources and usage](../art/brand/mangoloads/README.md)
- [Identity implementation ledger, evidence and pending QA](brand/IDENTITY_IMPLEMENTATION_LEDGER_2026_11_20.md)
- [Approved identity, README, animation and color plans](brand/README.md)

## Contribute and verify

- [Contributor guide](../CONTRIBUTING.md)
- [Project checkpoint for ongoing work](../PROJECT_CONTEXT.md)
- [Maintainer and agent handoff](../AGENTS.md)
- [Original-signed Obtainium release workflow](https://github.com/Batmancpu/brrrBoard/actions/workflows/obtainium-release.yml) (single coordinated verification and release workflow)
- [Release & verification skill](../.agents/skills/brrrboard-release-and-verify/SKILL.md)

Some date-stamped documents preserve historical engineering decisions. They should not be mistaken for a live promise that every experiment or proposed feature is released. The current signed APK and the latest successful exact-commit workflow are authoritative for installation.
