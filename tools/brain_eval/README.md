# BR Brain Offline Evaluation Harness

Reproducible off-phone evaluation criteria for Tier-1 unified EN+Hinglish prediction and encrypted `kNN-LM` personalization (Batch 10).

## Required Suites
1. **EN/Hinglish Homograph Collision Suite (≥28 cases):** disambiguating sentence contexts for `main`, `are`, `to`, `is`, `hi`, `mat`, `kal`, `bad`, and similar cross-language homographs.
2. **180-Day / 9-Persona Synthetic Personalization Simulator:** evolving vocabulary, recurring phrases, spelling habits, EN/Hinglish code-switching, repeated rejections, anti-bubble diversity check, and process-kill restart survival.
3. **Paired Baseline Gate:** every Tier-1 candidate must beat the Batch 05/07 baseline on paired Recall@3, top-1 accuracy, collision accuracy, and personalization slope without exceeding the ~45 MB APK asset budget.

## Privacy & Drift Contract
- Tag every `kNN-LM` record with `lm_epoch_hash` so retrained models never query stale hidden-state vectors.
- Exclude PAN, Aadhaar, IFSC, UPI, password, OTP, incognito, and no-learning surfaces.
- Keep zero raw chat logs; cap `next_slot_ptr` chains at ≤4 tokens with `count ≥ 2` across distinct sessions.
