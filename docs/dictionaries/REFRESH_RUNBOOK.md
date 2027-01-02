# Offline Dictionary & Emoji Refresh Runbook

Reproducible off-device dictionary and semantic emoji refresh rules for brrBoard.

## Approved Core Sources & Licenses
- Unicode Emoji 18.0 `emoji-test.txt` (`Unicode-3.0`)
- Unicode CLDR 49 annotations: `en.xml`, `annotationsDerived/en.xml`, `en_IN.xml`, `hi_Latn.xml` (`Unicode-3.0`)
- Open English WordNet 2025 (`OEWN 2025`, `CC BY 4.0`)
- Segregated optional packs: `CC BY-SA 4.0` content must remain isolated from core MIT/Apache/GPL files.

## Disallowed / Banned Sources
- Emojipedia (Mar 2026 ToS restrictions)
- Urban Dictionary
- EmojiNet
- TweetEval
- ESR 2015
- `L3Cube-HingCorpus`
- Direct social-media scraping
- `IndicCorpV2` (unlicensed)

## 5-Check Anti-Noise Trend Durability Gate
1. Multi-source corroboration across independent corpora.
2. Minimum document frequency across distinct periods.
3. Word-boundary matching to avoid substring collisions (e.g., `chai` vs `chair`, `holi` vs `holiday`, `rizz` vs `grizzly`).
4. Zero personal/private/credential tokens (PAN, Aadhaar, IFSC, UPI, OTP, phone numbers).
5. Reproducible SHA-256 verification before Obtainium release bundling.
