# FUTO Swipe integration

brrBoard uses FUTO Swipe as its default gesture decoder for English QWERTY when its local models and dictionary trie are ready. The model and inference library are included in the APK; the IME performs no model downloads and adds no network permission.

The Android library AAR is pinned through the public FUTO Android-libs submodule. The model repository is pinned through Hugging Face Git LFS. Both workflows check out recursive submodules and LFS. The app creates the decoder's GPL ITrie interface from the active main dictionary, using only local dictionary words and frequencies. Swipe paths and context are consumed in memory; the decoder clears context after each call.

FUTO's decoder and context language model are currently paired to English/QWERTY. Other languages or key layouts, a failed model initialization, or an explicitly selected Google-compatible decoder continue through brrBoard's existing gesture path. The imported Google-compatible library remains user selectable in Gesture Typing settings. Attribution appears in that screen as required by the FUTO model terms.

FUTO's published test reports lower English Top-1 error than the Google-compatible library baseline used by HeliBoard, but the figures are vendor-run. They are not an independent brrBoard benchmark and do not establish accuracy, latency, memory, battery use or physical-device behavior for brrBoard. Reno10 acceptance remains a separate check.

Sources:
- [FUTO Swipe project and benchmark](https://swipe.futo.tech/)
- [FUTO Swipe Android inference library](https://gitlab.futo.org/keyboard/swipe-library)
- [FUTO Swipe model repository](https://huggingface.co/futo-org/futo-swipe)
