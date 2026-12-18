# CineVault Classic 5.4 | Restore MovieBox playback

## Assignment for the next coding agent

Start in D:\Projects\CineVault-Classic. Read AGENTS.md, this file and the latest relevant HISTORY.md entry if present. Check git status and preserve all existing work. Continue through diagnosis, implementation, verification and delivery of one production-signed release APK. The owner has a backup. No separate test, debug or beta APK is requested. Building and public distribution are separate decisions.

## Baseline and evidence

- The restored Android app/build.gradle.kts declares 5.1 (17). Keep this working tree as the baseline. Do not reset it to GitHub main, replace it with the failed 5.3 tree or work in the older Classic - Copy folder.
- The owner reports Android playback stopped working and a later attempted fix played only about 15 minutes. Reproduce these symptoms separately. Do not assume the restored code contains the later change.
- Desktop 0.2.1 reportedly plays the full movie. Read-only reference source is D:\Projects\CineVault-Desktop. The installed program is C:\Users\Sabari Nadh S R\AppData\Local\CineVault\cinevault.exe. Matching version labels alone do not prove identical source. Leave Desktop and its settings untouched.
- Read relevant sections of CINEVAULT_5_1_DEBUG_PROGRESS.md, Desktop HANDOFF.md, PLAYER_FIX_REPORT.md and KNOWN_BUGS.md. Use any previous fix only as evidence. No root cause has been confirmed.

## Status (updated 2026-12-18)

### Done

- [x] Read `CINEVAULT_5_1_DEBUG_PROGRESS.md`, `HANDOFF.md`, `PLAYER_FIX_REPORT.md`, `KNOWN_BUGS.md`, `AGENTS.md`.
- [x] Traced Android `/stream/` and Desktop web playback paths; live-probed both provider contracts.
- [x] Wrote `MOVIEBOX_COMPARISON.md` with file/function references, observed values, checks and limits.
- [x] Classified current failure: mobile `play-info/v2` returns only a 23-second placeholder; Desktop web
  `play` returns full-length MP4 streams (duration 2376 s for an episode, 12147 s for a movie).
  The reported 15-minute cutoff was not reproduced; it is tracked under remaining work.
- [x] Implemented the proven web-contract fix in `MovieBoxWebResolver.kt` + `LocalMovieBoxServer.kt`,
  plus explicit no-stream failure handling in `MovieViewModel.kt`.
- [x] Added regression unit tests `MovieBoxWebResolverTest.kt`.
- [x] Version set to 5.4 / versionCode 19 (5.3 = 18 confirmed, 5.1 = 17, 5.0 = 16).
- [x] Created `HISTORY.md` and `MOVIEBOX_COMPARISON.md`.

### Done in final build / release

- [x] Run cloud release build + unit tests, verify certificate pin and SHA-256.
  Final build 3: `:app:assembleRelease` + `:app:testDebugUnitTest` passed (74 tests, 0 failures); cert pin matched;
  APK SHA-256 `cfc8c9dbcb0aeb36e02c5f08e30d24c4104b3c1cd6275595e9a27af8285b3fa8`, 8,162,669 B, 5.4 (19).
- [x] Deliver byte-identical `../CineVault-CloudBuilds/5.4/CineVault-5.4.apk`.
- [x] Install signed release over existing 5.1 (no uninstall, no data clear): `adb install -r` succeeded,
  firstInstallTime preserved and version 5.4 / 19 installed.
- [x] Device check of `Spider-Man: Brand New Day` main entry: web search detail-path fallback resolved,
  4 full streams, 2 captions, player showed 145:00 duration at 1080p. Provider byte range past 500 MB
  (~16 min) returned HTTP 206; mobile API still returned only the 23 s placeholder (15-minute cutoff not reproduced).
- [x] Public release authorized by owner on 2026-12-18: committed and pushed to `main` as `e40b0d7`,
  GitHub Release v5.4 published with `CineVault-v5.4.apk` and `CineVault.apk`, `version.json` updated to
  5.4 / 19, raw manifest and direct download links verified (both GitHub APK URLs return 200 with the
  pinned certificate and matching SHA-256; website script selects the v5.4 asset).
- [x] Stop Codespace after build and transfer.

### Untested / limits

- [ ] Continuous playback past minute 16 without seeking, seeks at 14/16/30 min and near end, download
  completion/offline playback, subtitle toggle, quality change, resume after restart and network recovery
  were not completed on device before release publication. A full movie/episode and other-provider checks
  remain manual verification items.

## 1. Trace the failure before changing code

1. Start with app/src/main/java/com/example/data/network/MovieBoxApi.kt and LocalMovieBoxServer.kt. Follow actual callers through title details, episode selection, media resolution, local serving and Media3 playback. Identify which path runs for the failing title.
2. Trace the corresponding Desktop flow in src, src-tauri and core. Compare supported API contracts, IDs, parsing, source classification, duration units, quality and audio selection, player configuration, caching, error recovery and resume behavior.
3. Use the same authorized full-length title, edition, episode, quality and comparable account access on both platforms. Record duration at the provider, selected source and player timeline where available. Note the first point where they differ. Distinguish a failed start from a successful start followed by early ending.
4. Collect sanitized evidence including player state, elapsed time, playback position, source type, status class and error category. Never log complete stream URLs, private headers, cookies, tokens, user data or signing material. Do not extract Desktop credentials or transfer sessions.
5. Write MOVIEBOX_COMPARISON.md with file/function references, observed values, hypotheses, checks and conclusions. Clearly label anything that could not be reproduced.

## 2. Classify the 15-minute symptom

| Observation | Check next |
| --- | --- |
| No playback starts | Check missing IDs, response schema changes, empty results, unsupported media and player errors. |
| Timeline is about 900 seconds immediately | Check preview flags, duration conversion, clipping, source selection and stale cached metadata. |
| Full duration appears but playback ends early | Compare end-of-stream vs errors. Check HLS playlist completeness, MP4 range handling and local server response lengths. |
| Failure follows elapsed time even after seeking | Check documented expiry and supported refresh behavior. Compare time since resolution with current media position. |
| Only a preview is authorized | Clearly label preview availability. Do not present it as a full movie or bypass restrictions. |

Use only supported, authorized media access. If the provider offers no authorized full source, document the limitation and finish independent player fixes. Never hardcode a temporary media link or mask a failed resolution as success.

## 3. Implement the smallest proven fix

- Change the first faulty layer. Adapt only relevant Desktop behavior to Kotlin and Media3. Preserve the existing provider interfaces and avoid unrelated dependency changes.
- Where applicable, distinguish trailers from full sources, handle missing fields, respect selected episodes and quality, and scope caches by title and episode. Keep preview progress separate from full movie progress.
- For recoverable errors use bounded retries, cancellation on navigation and supported refresh only. Restore position and track choices after recovery. Show actionable failures without infinite loading.
- Add regression tests with sanitized fixtures for the actual defect. Include preview-only, full-plus-preview, malformed response and episode mismatch cases where relevant. Keep release logs free of sensitive data.
- Preserve AniFam, Live TV, other providers, downloads and pause/resume, offline playback, subtitles and English preference, Continue Watching, favourites, history, gestures, lock, fullscreen, auto-next, intro, navigation, existing UI, updater and saved data.

## 4. Prepare one signed Android release

- Set versionName to 5.4. Check prior distributed APK metadata, release records, build-info files and any available installed version including 5.3. Choose a versionCode strictly above the highest confirmed previous code. Do not infer it from 5.1 alone. Record the evidence and flag any unresolved gap before claiming upgrade compatibility.
- Keep application ID app.cinevault.classic, original signing identity and existing release optimizations. No Test, Debug or Beta suffix. Do not change public version.json, publish a release, push commits or upload public assets.
- Review the local diff and build inputs. Keep Windows for source changes, lightweight checks and artifact retrieval. Do not run heavy local Gradle builds without explicit approval.

## 5. GitHub Codespaces build and signing

Use the existing itzSNSR/CineVault Codespace verbose-disco-4j4q7rjgpp9w3j5vq with checkout /workspaces/CineVault. Check the current script defaults and host availability first. Reuse its existing SDK, JDK, caches and signing setup. Do not create a replacement, push a branch or follow generic first-time setup instructions in CODESPACES.md.

Run from Windows PowerShell in the Classic root. If no other session needs the host, use the following command.

~~~powershell
Set-Location -LiteralPath 'D:\Projects\CineVault-Classic'
.\scripts\cloud-build.ps1 -BuildType Release -RunUnitTests -StopCodespace
~~~

- Unit tests are checks only. Deliver just the Release APK. If another session needs the host, omit -StopCodespace and coordinate shutdown. The switch is explicit in the current helper. Confirm host state after transfer or failure. Never delete the Codespace.
- The helper transfers a local snapshot without a GitHub push. Check the snapshot includes the intended changes. Verify archive integrity, build result, package, version, certificate pin and downloaded SHA-256 against build-info.txt. Inspect scripts/remote-verify-apk.sh if verification fails.
- Production signing stays inside the existing Codespace. Check secret availability by name only. Never display, upload or copy local release-key.jks, key.properties or secret values. Never substitute a new key, disable certificate checks or distribute an unsigned APK.
- If the host is unavailable, quota is exhausted, or signing verification fails, preserve the changes and report the precise blocker. Continue independent checks. Do not silently switch to local signing.
- Keep the helper output CineVault.apk and build-info.txt under D:\Projects\CineVault-CloudBuilds in the generated version directory. Make a byte-identical copy of the verified APK there named CineVault-5.4.apk. Compare SHA-256 hashes and report the exact path. Preserve prior artifacts.

## 6. Acceptance and handoff

- Verify metadata and signer against the previous release. A signature match alone does not prove installation or data retention. Do not uninstall, clear data or install on the owner's device without permission.
- On an authorized device with the signed release, check a full movie and an episode. Play continuously through at least minute 16 from the beginning. Separately seek to 14, 16, 30 minutes and near the end on a sufficiently long title. Check duration, audio, subtitles, quality changes, resume after restart and network recovery.
- Check preview-only behavior, another provider, offline playback and saved state. Record passes, failures and untested cases separately. A seek or successful compile does not establish continuous playback.
- Maintain HISTORY.md after milestones with changed files, failed attempts, evidence, build metadata, checks and remaining work. Keep this goal current. Never record secrets.
- Final response should explain the first confirmed difference, root cause if known, changes, remaining limits, exact APK path, version code, signature verification, SHA-256, tests and Codespace state. State whether the 15-minute issue was verified on device. Leave GitHub publication and updater distribution untouched.
