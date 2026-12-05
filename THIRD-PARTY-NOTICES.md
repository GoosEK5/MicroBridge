# Third-party software in MicBridge

| Component | Used in | Licence |
|---|---|---|
| [RNNoise 0.2](https://github.com/xiph/rnnoise) — Xiph.Org Foundation, Jean-Marc Valin, Mozilla, Amazon | Windows app: smart noise suppression (`rnnoise.dll`, embedded) | BSD 3-Clause — full text in `RNNOISE-LICENSE.txt` |
| [Concentus](https://github.com/lostromb/concentus) — Logan Stromberg; a port of [Opus](https://opus-codec.org/) (Xiph.Org, Skype, Microsoft, CSIRO, Jean-Marc Valin, Gregory Maxwell, Timothy B. Terriberry and others) | Android app: compressing the sound for Wi‑Fi; Windows app: decoding it | BSD 3-Clause — full text below |
| [NAudio](https://github.com/naudio/NAudio) — Mark Heath | Windows app: audio output | MIT |
| [QRCoder](https://github.com/codebude/QRCoder) | Windows app: pairing QR code | MIT |
| [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded) and [ZXing](https://github.com/zxing/zxing) | Android app: QR scanner | Apache 2.0 |
| AndroidX, Jetpack Compose, Kotlin, kotlinx.coroutines | Android app | Apache 2.0 |

Downloaded at the user's request, not bundled:

- **VB-CABLE** — VB-Audio Software (donationware), from vb-audio.com.
- **Android SDK Platform-Tools (ADB)** — Google, from dl.google.com, under the Android SDK terms.

## Concentus / Opus licence

```
Copyright (c) by various holding parties, including (but not limited to): 
Skype Limited, Xiph.Org Foundation, CSIRO, Microsoft Corporation,
Jean-Marc Valin, Gregory Maxwell, Mark Borgerding, Timothy B. Terriberry,
Logan Stromberg. All rights are reserved by their respective holders.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

* Redistributions of source code must retain the above copyright notice, this
  list of conditions and the following disclaimer.

* Redistributions in binary form must reproduce the above copyright notice,
  this list of conditions and the following disclaimer in the documentation
  and/or other materials provided with the distribution.

* Neither the name of Internet Society, IETF or IETF Trust, nor the
   names of specific contributors, may be used to endorse or promote
   products derived from this software without specific prior written
   permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.


This repository and its redistributable packages contain independently compiled
versions of the Opus C reference library, which is maintained by Xiph.org and the
Opus open-source contributors. The source code for these libraries is freely available
at https://gitlab.xiph.org/xiph/opus/-/tags/v1.5.2, and all binaries are being
redistributed to you under the same terms of the general Opus license dictated above.
```
