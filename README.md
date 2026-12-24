# OldSchool

Android music player (minSdk 26) for sound quality and external DACs. The original player for the
Android 2.3.6 phone lives on the `legacy_android` branch.

## Functionality

- Library: Albums and Tracks tabs; album grid or list with covers; album page with cover, artist,
  year and shuffle; track sorting (title, artist, album, length); search; queue; playlists; music
  folders picker; rescan. The top bar is a row of icons whose order and visibility are set in
  Settings.
- Servers: Subsonic API (Navidrome, Gonic, Airsonic, Subsonic) and an MPD controller, with network
  discovery, connection history, list/grid views, refresh, and sessions that survive leaving the
  tab. Remote tracks stream over HTTP and decode, seek and auto-advance like local ones.
- Search covers the local library, every saved Subsonic server and the connected MPD; result
  sections can be collapsed.
- Formats: whatever `MediaExtractor`/`MediaCodec` handles (FLAC, WAV, MP3, AAC, ALAC, OGG, Opus)
  plus DSF (DSD64), decoded by the app itself. DSF plays from local files and server streams.
- Now playing: cover, title, artist, format line (size, rate, bit depth, bitrate, container),
  seek bar, transport, output device line, bit-perfect chip, DAC panel. Tapping the cover shows a
  cover-coloured spectrum graph.
- USB DAC: hardware volume over USB Audio Class control transfers (dB, read-back verification,
  per-device memory). While a volume-controllable DAC is the output, it is the only gain stage:
  the phone stream is pinned to full volume, volume keys drive the DAC in 25 steps, the original
  DAC volume is restored on detach.
- Covers for local albums, Subsonic albums and MPD folders; album pages and now playing are tinted
  with the cover's dominant colour (toggle in Settings).
- Home screen widgets: 1×1 play/pause, 4×1 now playing, 4×2 player, 2×2 turntable (cover as a
  spinning record).
- Playback service: foreground notification with cover and "artist · source", media session,
  lock screen controls, audio focus, headset buttons, repeat, shuffle, fades, optional keep-alive.
- Settings: theme (Dark / Black / Light, six accents), top bar order, library, playback (shuffle,
  repeat, volume-button skip, keep alive), lock screen content.

## Efficiency

- One worker thread decodes `MediaExtractor` → `MediaCodec` into an `AudioTrack` opened at the
  source sample rate in low-latency mode; float PCM is requested when the decoder offers it, and
  on Android 14+ a bit-perfect mixer attribute matching the stream format is requested.
- Gapless: the `AudioTrack` stays open across tracks and the next decoder chains into the same
  stream when rate, channels and encoding match.
- Remote audio is read with HTTP range requests in 256 KB blocks behind a `MediaDataSource`, so
  seeking works without downloading the file; `format=raw` keeps the original quality.
- Caching: local library, Subsonic album/track lists and MPD folder listings are cached (memory,
  and disk for the library and Subsonic lists); local, remote and MPD covers have memory LRU plus
  disk caches keyed by album/URL; refresh buttons bypass and renew the caches.
- DSF decoding is fixed-point: four cascaded boxcar stages (CIC) with decimation 16 to 176.4 kHz,
  block-wise prefetch, no per-bit allocation.
- MPD is controlled over a single TCP connection with cached directory listings; album art is
  paged from the `albumart` command and cached.
- All I/O (MediaStore scan, network, image decode) runs off the main thread; cover loads for a
  previous track are discarded by key.

## Build

Needs JDK 17+ and the Android SDK (compileSdk 37.2, build-tools 36+).

```bash
./gradlew :app:assembleDebug
./gradlew test
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The build is signed with the shared key in `keystore/debug.jks` (alias `oldschool`, password
`oldschool`), used by both local builds and CI, so an update installs over an earlier build
without uninstalling. A crash writes its stack trace to `files/last_crash.txt` in the app's
private folder.

GitHub Actions (`.github/workflows/android.yml`) builds the debug APK and runs the unit tests on
every push to `main` and on pull requests; the APK is attached to the run as the
`OldSchool-debug` artifact and to a rolling pre-release tagged `latest`:

- latest APK: https://github.com/theRTima/OldSchool/releases/download/latest/OldSchool-debug.apk

Pushing a `v*` tag creates a normal release with the same APK attached.

## Layout

- `engine/src/main/java/com/oldschool/engine/`
  - `AudioFile.kt`, `Album.kt` — models
  - `Library.kt` — MediaStore query, album grouping, sorting, search, disk cache
  - `Covers.kt` — local album art loader and dominant-colour extraction
  - `Decoder.kt` — decode loop and seek; delegates to `Dsf.kt` for DSF files
  - `Dsf.kt` — DSF container parser and DSD → PCM decoder
  - `HttpSource.kt` — HTTP range `MediaDataSource`
  - `Player.kt` — playback thread, gapless chaining, AudioTrack at the source rate, fades
  - `Spectrum.kt` — FFT spectrum for the graph
  - `Probe.kt` — bit depth probe from file headers
  - `KeepAlive.kt` — optional silent stream that keeps the output open
- `app/src/main/java/com/oldschool/player/`
  - `MainActivity.kt` — Compose app shell, navigation, mini player
  - `Screens.kt` — albums, album, tracks, search, settings, now playing, playlists
  - `RemoteScreens.kt` — servers screen (Subsonic, MPD), remote album/cover UI
  - `Subsonic.kt` — Subsonic client, server storage, remote cover cache
  - `Mpd.kt` — MPD client, discovery, session, cover cache, connection history
  - `PlayerService.kt` — foreground service, MediaSession, notification, queue
  - `Dac.kt` — USB DAC detection and UAC hardware volume
  - `Formats.kt` — duration, size, rate, container and output labels
  - `Theme.kt` — window themes, accents, cover-derived colour scheme
  - `PlayerState.kt` — playback state for the UI
  - `Settings.kt` — preferences and saved session
  - `Playlists.kt` — playlists stored as JSON in preferences
  - `VolumeSkip.kt` — screen-off volume double press skip
  - `Widgets.kt`, `WidgetProviders.kt` — home screen widgets
  - `OldSchoolApp.kt` — process start: attach cover caches

## Next

- DSP chain: preamp, parametric EQ, ReplayGain, crossfeed.
- Resampling bridge so tracks with a different rate still join the gapless stream.
- DFF (DSDIFF) container support alongside DSF.
