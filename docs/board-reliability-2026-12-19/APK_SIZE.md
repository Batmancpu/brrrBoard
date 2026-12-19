# APK size experiments

[Run 50468394845](https://github.com/Batmancpu/brrrBoard/actions/runs/50468394845),
source `6f5e8981f485c941e1fc21921b858c695182d4c0`, attempt 1.
The separately built unsigned ARM64 APKs omit Fluid Pro. The downloaded
`size.json` artifact was verified against its GitHub SHA-256
`ab9b7a4ae7a72b92144a00043973af5beb06d5f8351082229fd9b981e00ded78`.
Native and model asset contents matched byte for byte across variants.
Generated ART profiles may change with the compiled DEX.

| Experiment | APK bytes | Change from baseline | Decision |
|---|---:|---:|---|
| Current packaging | 81,522,003 | — | Retain for shipping |
| R8 only | 72,101,091 | −9,420,912 | Runtime and reflection coverage still required |
| R8 and resource shrinking | 71,304,852 | −10,217,151 | Dynamic resources and accessibility still require verification |
| Native compression | 59,530,071 | −21,991,932 | Extraction, installed storage, startup and 16 KiB loading unverified |

The baseline contains 34,379,912 native bytes and 25,829,027 compressed
asset bytes. Native compression changes the installation and loading path.
The experiment did not measure device startup, memory, installed size, or
native inference. No experimental APK was signed or published. The 20–30 MB
target remains unproven. Fluid Pro is a separate 727,877,572-byte pack;
Full remains the compatible default. No model quantization or feature removal
was used.
