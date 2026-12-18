# CineVault Classic 5.4 — session history

## 2026-12-18 — MovieBox playback restoration (in progress)

Task source: `Goal.md`. Baseline: `D:\Projects\CineVault-Classic` at `ed5e70a` (5.1, versionCode 17).
Desktop reference `D:\Projects\CineVault-Desktop` was read only and not modified.

### Evidence collected

- Live probe of Android mobile contract `api.inmoviebox.com/wefeed-mobile-bff/subject-api/play-info/v2`:
  for Ramayana [Hindi] (movie), Call Me Bae S1E1 and Panchayat S1E1, it returns only the 23-second
  placeholder MP4 on `macdn.aoneroom.com` (`b164fbfb4347792950bdfbfb563d39d9.mp4`, size 824720, duration 23).
- Live probe of Desktop web contract `h5-api.aoneroom.com/wefeed-h5api-bff/subject/play`:
  - Ramayana [Hindi] with movie `se=0&ep=0` -> 4 real MP4 streams, duration 12147 s (~202 min), up to 1080p.
  - Call Me Bae S1E1 original audio -> 3 real MP4 streams, duration 2376 s, 360/480/720p.
  - Call Me Bae S1E1 Hindi dub -> 2 real MP4 streams, duration 2376 s, 480/1080p (1080p = 967,294,189 B).
  - Panchayat S1E1 -> 2 real MP4 streams, duration 2116 s, 480/1080p.
- Real web media CDN: HTTP 206 with `Referer: https://movieboxhd.net/` for `bytes=0-1023` and
  `bytes=500000000-500000100` (~16 min into the 39.6 min file); HTTP 429 with no referer.
- Android `/stream/` handler currently detects the placeholder and runs UGC/sniffer recovery; it does
  not use the web contract or `detailUrl`, and player/download requests for MovieBox have no site referrer.
- Version history: 5.0 = code 16, 5.1 = code 17; 5.3 = code 18 confirmed from
  `../Wasted_CineVault-Classic/app/build.gradle.kts` and
  `../CineVault-CloudBuilds/logs/20261218-190438-release-build.log` (`CV_VERSION_CODE=18`, `CV_VERSION_NAME=5.3`).
  Therefore 5.4 uses versionCode 19.

### Changes made (before build)

- Added `app/src/main/java/com/example/data/network/MovieBoxWebResolver.kt` — `MovieBoxWebContract`
  port of Desktop's web stream/caption parsing, filtering and URL builders.
- Updated `app/src/main/java/com/example/data/network/LocalMovieBoxServer.kt` — web playback resolution
  first in `/stream/` (guest token, detail path from `detailUrl`, play request with detail referer,
  stream mapping with referrer cookie, per-stream captions), existing mobile path kept only if the web
  request itself fails; explicit no-resource/restricted result is not replaced by the placeholder.
- Updated `app/src/main/java/com/example/ui/viewmodel/MovieViewModel.kt` — clear user-facing error when
  MovieBox returns no streams; download options unavailable when no streams.
- Updated `app/build.gradle.kts` — versionName `5.4`, versionCode `19`.
- Added `app/src/test/java/com/example/data/network/MovieBoxWebResolverTest.kt` — sanitized fixtures:
  full+placeholder streams, preview-only placeholder, restricted/locked flags, malformed/unsupported
  responses, episode mismatch, play/caption path selection, caption filtering, detail path validation,
  referrer cookie and web token.
- Added `MOVIEBOX_COMPARISON.md`.
- No changes to Desktop, AniFam, Live TV, downloads engine, UI layout, signing config, `version.json`
  or public update manifest.

### Build 1 (2026-12-18 23:20)

- `:app:assembleRelease` succeeded; `:app:testDebugUnitTest` failed 1 of 72 tests. The failure was in my new
  `MovieBoxWebResolverTest` fixture only: it expected an HTTPS `.html` URL to be rejected, but the provider
  contract (same as Desktop) accepts any HTTPS stream URL. Removed that fixture row. No production code change.
- Log: `../CineVault-CloudBuilds/logs/20261218-232039-release-build.log`.

### Build 2 (2026-12-18 23:30) — passed

- `scripts/cloud-build.ps1 -BuildType Release -RunUnitTests -StopCodespace` -> Release build + all 72 tests passed.
- Package `app.cinevault.classic`, versionName 5.4, versionCode 19, signed, cert
  `58499559f1420b7ea6e34842f9b2340d49e6a90078992fdf1c43a402b0ed164e` (matches pin).
- APK `../CineVault-CloudBuilds/5.4/CineVault.apk` (8,162,669 B), SHA-256
  `2b836403f5a335d065c41898a31ea5b41bbcf3672e56f0602ce60e8e2b6612ec`.
- Byte-identical copy: `../CineVault-CloudBuilds/5.4/CineVault-5.4.apk` (same SHA-256).
- Installed with `adb install -r` over existing 5.1 (versionCode 17) -> Success; firstInstallTime preserved,
  versionCode 19 / versionName 5.4, no uninstall and no data clear.
- Log: `../CineVault-CloudBuilds/logs/20261218-232933-release-build.log`.

### Owner report after install: "Spider-Man: Brand New Day"

- Owner searched `Spider-Man: Brand New Day`: sometimes plays ~2 min, sometimes nothing.
- Live probe of the title explains both:
  - Mobile detail returns an EMPTY `detailUrl` for `Spider-Man: Brand New Day` (6026412232966389904) and its
    Hindi entry (7092118814179346392), so the first 5.4 web resolver could not get a detail path and fell back
    to the mobile placeholder path. Result: no full playback.
  - The separate provider entry `Spider-Man: Brand New Day[Hindi] [Full movie]` (1321879841695749848) has a
    mobile `detailUrl`, so the web flow played its provider streams; those streams are only 157 s (~2.6 min),
    360p/480p, 8 MB/32 MB. This is a provider listing for that entry (Desktop receives the same 157 s streams).
  - The real entries have web streams with `duration=8700` s (~145 min): 360p 418 MB, 480p 542 MB,
    1080p 2.83 GB, 2160p 7.46 GB, and byte range `500000000-500000100` returns HTTP 206.
- Fix: `MovieBoxWebContract` now builds the web search request and extracts `detailPath` by exact subjectId
  match; `LocalMovieBoxServer.movieBoxDetailPath()` falls back to web search using the mobile detail title
  (exact title, then bracket-stripped title) when `detailUrl` is empty. Added 2 unit tests (search match,
  keyword/body building).

### Build 3 (2026-12-18 23:39–23:48) — final verified release

- Rebuilt with the detail-path search fallback: `:app:assembleRelease` and `:app:testDebugUnitTest` passed
  (74 unit tests, 0 failures; 11 in `MovieBoxWebResolverTest`).
- Log: `../CineVault-CloudBuilds/logs/20261218-233959-release-build.log`.
- Package `app.cinevault.classic`, versionName 5.4, versionCode 19, Release, signed, certificate
  `58499559f1420b7ea6e34842f9b2340d49e6a90078992fdf1c43a402b0ed164e` (matches pin).
- `../CineVault-CloudBuilds/5.4/CineVault.apk` and byte-identical `CineVault-5.4.apk`: size 8,162,669 B,
  SHA-256 `cfc8c9dbcb0aeb36e02c5f08e30d24c4104b3c1cd6275595e9a27af8285b3fa8`.
- Installed over existing 5.1 with `adb install -r` (no uninstall, no data clear); firstInstallTime preserved
  (`2026-12-18 22:56:55`), versionCode 19 / versionName 5.4. Installed again over 5.4 at 23:48:43.
- Device evidence (Vivo `10BF3U1J76001F7`): main `Spider-Man: Brand New Day`
  (`6026412232966389904`) log showed `Web search resolved detail path` (empty `detailUrl` fallback worked),
  `Web playback resolved ... 4 stream(s), restricted=false`, `Captions resolved for S0E0: verified=2`;
  player showed `2h 25m · 1080p · Original Audio · English`, timeline `53:14/145:00` and `00:04/145:00`,
  video/audio decoders initialized and AudioTrack active. This matches the live probe (duration 8700 s).
- Not verified on device: continuous playback for 16+ minutes without seeking, seeks to 14/16/30 min and near
  end, download completion/offline playback, subtitle toggle, quality change, AniFam/other-provider regression.
  Provider-side byte range `500000000-500000100` on the 1080p stream returned HTTP 206, and the player showed
  the 145-minute duration; the reported 15-minute cutoff was not reproduced (mobile API returned a 23 s placeholder).
- Note: the separate provider entry `Spider-Man: Brand New Day[Hindi] [Full movie]`
  (`1321879841695749848`) is a 157-second clip; the owner confirmed this was a wrong entry selection.

## 2026-12-18 — Public release v5.4 (authorized by owner)

- Git commit: `e40b0d78f729e794217e9fce187b0cbd74d1a938` on `main`; tag `v5.4` points to the same commit.
- GitHub Release: https://github.com/itzSNSR/CineVault/releases/tag/v5.4
  (published, not draft, not prerelease, marked Latest).
- Release assets (uploaded and verified): `CineVault-v5.4.apk` 8,162,669 B, `CineVault.apk` 8,162,669 B,
  plus `.sha256` files for both. Both APKs downloaded from GitHub have SHA-256
  `cfc8c9dbcb0aeb36e02c5f08e30d24c4104b3c1cd6275595e9a27af8285b3fa8`.
- Direct APK (manifest convention): https://github.com/itzSNSR/CineVault/releases/download/v5.4/CineVault-v5.4.apk
  -> HTTP 200, 8,162,669 B.
- Website direct link: https://github.com/itzSNSR/CineVault/releases/latest/download/CineVault.apk
  -> HTTP 200, 8,162,669 B, same SHA-256. The release includes `CineVault.apk`; previous v5.1 only had
  `CineVault-v5.1.apk`, so this link was 404 before this release.
- `version.json` updated to 5.4 / 19 with the owner's release notes and the v5.4 download URL. Raw manifest
  `https://raw.githubusercontent.com/itzSNSR/CineVault/main/version.json` verified 5.4 / 19; jsDelivr still served
  cached 5.1 at check time, and the app compares both endpoints and keeps the highest versionCode (19), so
  existing 5.1 (17) installs get the v5.4 update from the raw fallback. The manifest downloadUrl returns HTTP 200.
- Live website https://itzsnsr.github.io/CineVaultDownload/ (HTTP 200) fetches the GitHub latest release API
  and selects the exact asset `CineVault-v5.4.apk`; static fallback HTML still links v5.1 until the separate
  website repo is refreshed, but the page script replaces all download links with the latest v5.4 asset.
- In-app Check for Update dialog on a v5.1 install was not captured: the test device already has 5.4, and
  Android rejected `adb install -r -d` with `INSTALL_FAILED_VERSION_DOWNGRADE` for the non-debuggable release.
  No uninstall or data clear was done.
- Signing certificate verified: `58499559f1420b7ea6e34842f9b2340d49e6a90078992fdf1c43a402b0ed164e` (matches pin).
- Codespace `verbose-disco-4j4q7rjgpp9w3j5vq` state after build/transfer: `Shutdown`.
- No signing credentials or private configuration exposed. Release notes match the owner's text; no mention of AnyFilm.
