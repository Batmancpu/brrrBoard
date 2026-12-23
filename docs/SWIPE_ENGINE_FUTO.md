# FUTO Swipe integration

brrBoard uses FUTO Swipe as its default gesture decoder for English QWERTY when its local models and dictionary trie are ready. The model and inference library are included in the APK; the IME performs no model downloads and adds no network permission.

The Android library AAR is pinned through the public FUTO Android-libs submodule. The model repository is pinned through Hugging Face Git LFS. The coordinated release workflow checks out the pinned submodules, then hydrates their LFS assets explicitly. The FUTO model repository excludes only `animations/swipe_demo_computer.gif`, a documentation demo that is also excluded from APK assets; all other pinned runtime model objects are fetched before model-packaging and runtime verification. The Android inference library submodule is hydrated independently. The app creates the decoder's GPL ITrie interface from the active main dictionary, using only local dictionary words and frequencies. Swipe paths and context are consumed in memory; the decoder clears context after each call.

The pinned model set uses the Honorable Sturgeon encoder, Magic Macaw decoder, and Chosen Planarian context model. FUTO decodes English QWERTY, including shifted layouts. The existing geometric path draws from available dictionaries across other layouts and recovers eligible alternatives. If the optional Google-compatible engine returns no main-dictionary candidate, brrBoard can try FUTO for an eligible gesture. The imported Google-compatible library remains user selectable in Gesture Typing settings. Attribution appears in that screen as required by the FUTO model terms.

FUTO's published test reports lower English Top-1 error than the Google-compatible library baseline used by HeliBoard, but the figures are vendor-run. They are not an independent brrBoard benchmark and do not establish accuracy, latency, memory, battery use or physical-device behavior for brrBoard. Reno10 acceptance remains a separate check.

CleverKeys publishes a smaller 2.9 MB CTC encoder with layout-agnostic geometric fallback. Its reported English results use its own traces and candidate inventory. The engine decision retains the existing pinned integration until both options can be compared on the same English and Roman Hindi traces, including memory and latency on a handset. [CleverKeys swipe specification](https://github.com/tribixbite/CleverKeys/blob/main/docs/wiki/specs/typing/swipe-typing-spec.md)

Sources:
- [FUTO Swipe project and benchmark](https://swipe.futo.tech/)
- [FUTO Swipe Android inference library](https://gitlab.futo.org/keyboard/swipe-library)
- [FUTO Swipe model repository](https://huggingface.co/futo-org/futo-swipe)
