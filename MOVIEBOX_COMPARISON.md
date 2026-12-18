# MovieBox Android 5.1 vs Desktop 0.2.1 — playback comparison

Date: 2026-12-18
Android tree: `D:\Projects\CineVault-Classic` (baseline commit `ed5e70a`, versionName 5.1 / versionCode 17)
Desktop reference (read-only): `D:\Projects\CineVault-Desktop` (version 0.2.1)
Installed Desktop binary (read-only): `C:\Users\Sabari Nadh S R\AppData\Local\CineVault\cinevault.exe`

## 1. Observed provider responses (live, 2026-12-18)

Sanitized probes sent the same requests the two clients send. No tokens, cookies, complete URLs or
account data are recorded here.

| Contract | Endpoint | Title | Result |
| --- | --- | --- | --- |
| Android mobile | `api.inmoviebox.com/wefeed-mobile-bff/subject-api/play-info/v2` | Ramayana [Hindi] (movie, se=0/ep=0) | 1 stream: host `macdn.aoneroom.com`, placeholder path marker `b164fbfb43...mp4`, `size=824720`, `duration=23`, `resolutions="480,720,1080"`, `codecName=hevc` |
| Android mobile | same | Call Me Bae S1E1 | same 23-second placeholder stream |
| Android mobile | same | Panchayat S1E1 | same 23-second placeholder stream |
| Android mobile | same | Call Me Bae S1E1 with mobile `resourceId` | same placeholder stream |
| Desktop web | `h5-api.aoneroom.com/wefeed-h5api-bff/subject/play` | Ramayana [Hindi] (se=0/ep=0) | 4 real MP4 streams (`bcdnxw...` / `sbcdn...` CDN), `duration=12147` s (~202 min), 360/480/720/1080p, sizes up to ~1.9 GB |
| Desktop web | same | Call Me Bae S1E1 (original audio) | 3 real MP4 streams, `duration=2376` s (~39.6 min), 360/480/720p |
| Desktop web | same | Call Me Bae S1E1 (Hindi dub) | 2 real MP4 streams, `duration=2376` s, 480/1080p, `size=967294189` for 1080p |
| Desktop web | same | Panchayat S1E1 | 2 real MP4 streams, `duration=2116` s, 480/1080p |

The mobile API's placeholder is the classic 23-second anti-piracy trap. It is also the exact URL
that Android's `LocalMovieBoxServer` and `MovieViewModel` already treat as a dummy
(`b164fbfb4347792950bdfbfb563d39d9.mp4`).

### Media byte checks

For the real web 1080p MP4 (`size=967294189`):

| Request headers | Result |
| --- | --- |
| `Referer: https://movieboxhd.net/` + Desktop Chrome UA, `Range: bytes=0-1023` | HTTP 206, `video/mp4`, `Content-Range: bytes 0-1023/967294189` |
| `Referer: https://movieboxhd.net/` + Android `MovieBoxPro/16.2.1` UA, same range | HTTP 206, same total |
| Same with `Range: bytes=500000000-500000100` (~16 min into the file) | HTTP 206, `bytes 500000000-500000100/967294189` |
| No `Referer` | HTTP 429 |

So the full file is served for the complete byte range; the CDN requires the site referrer.

## 2. Code paths

### Desktop (working)

- `core/src/moviebox.rs`
  - `MovieBox::mint()` — GET `/wefeed-h5api-bff/home` with `X-Client-Token: <s>,<md5(reversed s)>`, reads the guest bearer token from the `x-user` response header (30 min cache).
  - `MovieBox::details()` — GET `/wefeed-h5api-bff/detail?detailPath=...`; builds `Season`/`Episode` list from `resource.seasons` (`se`, `maxEp`, `allEp`).
  - `MovieBox::source()` — GET `/wefeed-h5api-bff/subject/play?subjectId=&se=&ep=&detailPath=&streamSignType=1` with `Referer: https://movieboxhd.net/detail/<detailPath>` and `Origin: https://movieboxhd.net`. For a movie, Desktop passes the feature episode's `season=0, number=0`.
  - `web_source()` — skips `vipLocked`, `drm`, unsupported codecs; picks HTTPS streams; labels by `resolutions`/`resolution`/`quality`/`height`; sorts highest resolution first; caps at 8.
  - `MovieBox::captions()` — GET `/wefeed-h5api-bff/subject/caption?subjectId=&id=<chosen stream id>` (episode/stream-specific captions).
  - `Source.referrer = Some("https://movieboxhd.net/")`.
- `src-tauri/src/desktop/player.rs` — sends `http-header-fields: Referer: https://movieboxhd.net/` and the Chrome UA to libmpv. `src-tauri/src/desktop/mod.rs` defines `MEDIA_USER_AGENT`.

### Android (before this change)

- `MovieBoxSignatureInterceptor` (`MovieBoxApi.kt`) rewrites Retrofit play-info requests to the local server `http://127.0.0.1:3000/stream/{subjectId}?season=&episode=&quality=&resource_id=`.
- `LocalMovieBoxServer.kt` `/stream/` handler:
  1. Fetches mobile detail via `makeOfficialRequest("/wefeed-mobile-bff/subject-api/get")`; reads `resourceDetectors`/`dubs`; does not read `detailUrl`.
  2. Calls mobile `/wefeed-mobile-bff/subject-api/play-info/v2`. Gets the 23-second placeholder.
  3. Detects the placeholder and runs a multi-endpoint "UGC BYPASS" / sniffer recovery (`ugc/video/first-by-subject`, `ugc/collection/download-list`, `ugc/video/download`, `subject-api/resource`, `sniff/config`).
  4. Returns `{url, streamList, subtitles}` from whatever recovery produced.
- `MovieScreens.kt` player sends `User-Agent: MovieBoxPro/16.2.1 ...` and only adds `Referer` for AniFam/media hosts; for a MovieBox CDN it sends no `Referer` unless the stream's `cookie` string contains `Referer=`/`Origin=`.
- `MovieViewModel.kt` `resolvePlayback()` set `playInfo` even when `streamList` was empty (no explicit failure message).
- Downloads call the same `repository.getPlayInfo()` path, so they inherit the same `/stream/` response and use `downloadHeaders()` which parses `Referer=`/`Origin=`/`User-Agent=` entries from the stream `cookie` string.

## 3. First confirmed difference and root cause

**First difference:** media resolution. For the same title and episode, Desktop's web
`play` endpoint returns full-length HTTPS MP4 streams (e.g. 2376 s for a 39.6 min episode,
12147 s for a 202 min movie) with `Referer: https://movieboxhd.net/`. Android's mobile
`play-info/v2` endpoint returns only a single 23-second placeholder on `macdn.aoneroom.com`
(824,720 bytes) for movies and series, including the original and dub subject IDs.

**Root cause of current playback failure:** the Android mobile play-info contract now serves
only the anti-piracy placeholder, and the local server's placeholder-recovery engines do not
recover a real stream for these titles. The app therefore has no playable full source.
The web contract Desktop uses still returns the real full-length streams.

**15-minute symptom:** not reproduced against the current provider. The current mobile API
returns a 23-second placeholder (not a 15-minute stream), and the web flow returns full
duration with valid byte ranges past 500 MB (~16 min of a 39.6 min, 967 MB file). No 900-second
clip/limit was found in the Android player code (`MovieScreens.kt`, `MovieViewModel.kt`,
`LocalMovieBoxServer.kt`, `MovieBoxApi.kt`). On-device continuous playback past minute 16 is
verified separately (see HISTORY.md / Goal.md) after the release build. If a title still ends
at 15 minutes, it must be a provider-side preview for that title/account and is not masked as
a full source.

## 4. Fix applied (CineVault-Classic only)

1. New `MovieBoxWebContract` (`app/src/main/java/com/example/data/network/MovieBoxWebResolver.kt`):
   pure port of Desktop's `web_source`/`quality_label`/`caption` parsing:
   - `detailPathFromDetailUrl()` extracts the safe path from mobile detail `detailUrl`
     (`https://movie-box.co/detail/<detailPath>`).
   - `buildPlayPath()` uses `se`/`ep` and `streamSignType=1`; movies use `se=0&ep=0`.
   - `parsePlay()` rejects `hasResource=false`, `limited`/`vipLocked`, `drm`, unsupported codecs,
     non-HTTPS URLs, placeholder/preview URLs and (when present) episode-mismatched streams;
     sorts highest resolution first and caps at 8 variants.
   - `parseCaptions()` parses the per-stream caption endpoint.
   - `MEDIA_COOKIE = "Referer=https://movieboxhd.net/;Origin=https://movieboxhd.net"` — the
     existing player, Cast proxy and download header parsers all understand these entries, so
     playback and downloads send the required referrer.
2. `LocalMovieBoxServer.kt`:
   - Added web guest token minting (`webBearer`), JSON GET with one token refresh (`webGetJson`),
     detail path lookup (`movieBoxDetailPath`) and `tryResolveWebPlayback(...)`.
   - In `/stream/`, the web flow runs first. Its streams are mapped into the existing stream
     response shape (quality/resolutions/resolution/size/signCookie/id/streamId) and its captions
     are merged into the existing episode-caption pipeline. If the web call itself fails
     (network/token/detail path), the previous mobile + recovery path is kept as fallback.
     If the web endpoint explicitly reports no full resource/restricted, the server returns no
     full stream instead of falling back to the 23-second placeholder.
   - Existing subtitle resolution, English preference, sorting and response format are kept.
3. `MovieViewModel.kt`:
   - `resolvePlayback()` now throws a clear user-facing error when MovieBox returns no streams,
     instead of opening a blank player.
   - `prepareDownloadOptions()` returns unavailable when no streams exist, so the download
     dialog cannot offer the placeholder.
4. Version: `versionName = "5.4"`, `versionCode = 19` (5.3 = 18 was confirmed from
   `../Wasted_CineVault-Classic/app/build.gradle.kts` and cloud build log
   `../CineVault-CloudBuilds/logs/20261218-190438-release-build.log`: `CV_VERSION_CODE=18`,
   `CV_VERSION_NAME=5.3`; 5.1 = 17, 5.0 = 16).

## 5. Checks and tests

- Added `MovieBoxWebResolverTest` (JVM unit tests, sanitized fixtures): full+placeholder streams,
  preview-only placeholder, restricted/locked flags, malformed/unsupported responses, episode
  mismatch, play/caption path selection, caption filtering/dedupe, detail path validation,
  referrer cookie and web token.
- Cloud release build with unit tests: see `HISTORY.md` for the build result, certificate pin,
  SHA-256 and device verification status.

## 6. Not reproduced / limitations

- The owner's reported "15-minute cutoff" was not reproduced from the current provider responses;
  current mobile requests return a 23-second placeholder and the web path returns full duration.
- Titles where the provider's web endpoint reports `hasResource=false` (for example, the
  Ramayana [Hindi] request with wrong season/episode arguments; with movie `se=0/ep=0` it
  returns 4 full streams) or restricted flags are shown as unavailable rather than played from
  a placeholder.
- DASH playback is not used; Desktop's web source also uses the MP4 `streams` list.
