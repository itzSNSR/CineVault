# Third-Party Open-Source Notices

CineVault incorporates and adapts native shader-based liquid glass rendering components,
interaction physics, and optical lens mathematics from the following open-source projects.
All original copyright and license notices are retained below and in the corresponding source files.

---

## 1. AndroidLiquidGlass (`backdrop`)

- **Repository:** https://github.com/Kyant0/AndroidLiquidGlass
- **Copyright:** Copyright 2025 Kyant
- **License:** Apache License, Version 2.0
- **Used in CineVault:** `app/src/main/java/com/example/ui/glass/` (adapted backdrop layer
  recording, combined backdrop composition, rounded-rect SDF refraction and chromatic
  dispersion AGSL shaders, curved edge specular highlight shader, outer/inner shadow layers,
  damped drag animation, interactive touch highlight, and bottom-tab / button design patterns).

---

## 2. Liquid Glass for Jetpack Compose

- **Repository:** https://github.com/ntvien/liquid-glass
- **Copyright:** Copyright 2026 ntvien
- **License:** Apache License, Version 2.0
- **Used in CineVault:** `app/src/main/java/com/example/ui/glass/` (device capability tiering
  `GlassTier` for Android 13+, Android 12, and legacy/low-RAM devices; folding vibrancy
  saturation into the refraction shader pass; cached `RuntimeShader` reuse; `RecordKey`
  layer caching so alpha-only press transitions do not re-record highlight/shadow layers).

---

## 3. PrismalAGSL

- **Repository:** https://github.com/styropyr0/PrismalAGSL
- **Copyright:** Copyright (c) 2026 Saurav Sajeev
- **License:** MIT License
- **Used in CineVault:** `app/src/main/java/com/example/ui/glass/GlassShaders.kt` (convex dome
  optical magnification mathematics adapted from `droplet_magnify.agsl`).

```
MIT License

Copyright (c) 2026 Saurav Sajeev

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

---

## 4. Poppins (Brand Wordmark Font)

- **Source:** https://fonts.google.com/specimen/Poppins (Google Fonts)
- **Copyright:** Copyright 2020 The Poppins Project Authors (https://github.com/itfoundry/Poppins)
- **License:** SIL Open Font License, Version 1.1 (full text in `assets/licenses/Poppins-OFL.txt`)
- **Used in CineVault:** `res/font/cinevault_brand_extrabold.ttf` (Poppins ExtraBold), used only for the
  CineVault wordmark logo.

---

## 5. CineVault 6.0 Seasonal & Notification Components

- **Santa walking sprite & Compose walker:** Adapted from the owner's `CineVault-Santa` reference package
  (`res/drawable-nodpi/santa_walk.png`, `SantaWalker.kt`).
- **MovieBox notification scheduling:** Opt-in release notifications use the WorkManager pattern credited in section 6.
- **Firebase Cloud Messaging:** Google Firebase Messaging SDK (Apache License 2.0) used purely as a client
  receiver for CineVault announcements; no administrative credentials are included.

---

## 6. CineVault 6.0 Music & Radio Components

- **AnyFilm (MIT License):** Notification scheduling, music playback service pattern (`MediaSessionService`), JioSaavn API
  integration pattern, Karaoke Mugen client pattern, and LRCLIB search client adapted from
  https://github.com/solo12345689/AnyFilm. Original copyright and MIT license terms apply.
- **BitChord (study reference):** Bitrate verification insight (`320kbps` catalog flag and query-safe
  rendition matching) re-implemented cleanly in CineVault's `JioSaavnNetworkClient`.
- **Radio Browser:** Public community radio directory API documented at
  https://docs.radio-browser.info/ accessed cleanly over HTTPS with mirror failover and click reporting.
- **LRCLIB:** Public lyrics metadata API (https://lrclib.net/) queried for synced and plain lyrics.
- **AndroidX Media3 (`media3-session`):** Apache License, Version 2.0.

---

## Apache License, Version 2.0 (Summary Reference)

Licensed under the Apache License, Version 2.0 (the "License"); you may not use the
Apache-licensed files except in compliance with the License. You may obtain a copy of the
License at:

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software distributed under the
License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND,
either express or implied. See the License for the specific language governing permissions
and limitations under the License.
