# ASR Status 2027

## Active Production Default
- **Fluid Speech Pro** (`fluid-speech-pro-int8-v1`) remains the sole active offline production ASR model (`bundle_fluid_pro=false` on default pushes).
- Worker thread priority raised from `THREAD_PRIORITY_BACKGROUND` to `THREAD_PRIORITY_DEFAULT` in `OfflineVoiceEngine.kt` so ONNX Runtime threads inherit fast cores instead of background efficiency cores.

## Skipped Challengers
- **Cohere Transcribe 2.0 Nano**: intentionally skipped for now due to ARM64 `MatMulNBits` garbage-output reports and `sherpa-onnx` `v2.0.2–v2.0.4` vs `master` prompt-format mismatch. Revisit only once a stable `sherpa-onnx v2.0.5+` AAR exists and passes matched Indian-English checks.
