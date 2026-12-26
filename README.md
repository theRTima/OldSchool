# OldSchool

Русская версия: [README.ru.md](README.ru.md)

Android music player (minSdk 26): sound quality first, external DACs supported. The old player for
the Android 2.3.6 phone lives on the `legacy_android` branch.

## Features

- local library: Albums and Tracks tabs; albums as a grid or a list; album page with cover, artist,
  year and shuffle; track sorting (title, artist, album, length); search; queue; playlists; folder
  picker and rescan. The top bar is a row of icons whose items, order and position (top or bottom)
  are set in Settings.
- servers: Subsonic (Navidrome, Gonic, Airsonic) and MPD control, LAN discovery, connection
  history, list/grid views, refresh, and a session that stays when you leave the tab. Remote
  tracks stream over HTTP and decode, seek and skip to the next like local ones.
- search runs over the local library, every saved Subsonic server and the connected MPD; result
  groups can be folded.
- formats: FLAC, WAV, MP3, AAC, ALAC, OGG, Opus through MediaExtractor and MediaCodec, plus DSF
  (DSD64), decoded by the app, from local files and server streams.
- now playing: cover, title, artist, format line (size, rate, bit depth, bitrate, container),
  seek bar, transport, output device, Bit-perfect chip, DAC panel. Tap the cover to see a
  spectrum graph in the cover's colours.
- USB DAC: hardware volume over USB Audio Class control transfers (dB, checked by read-back,
  remembered per device). While a DAC with volume control is the output it is the only gain
  stage: the phone stream is pinned to full volume, the volume keys move the DAC in 25 steps, and
  the DAC gets its old volume back on unplug.
- covers for local albums, Subsonic albums and MPD folders; album page and now playing follow the
  cover colour accurately, with a neutral scheme for black-and-white art (toggle in Settings).
- widgets: 1x1 play/pause, 4x1 now playing, 4x2 player, 2x2 turntable with the cover as a record.
- notification and lock screen: cover, "artist · source", controls, seek.
- Settings: theme (Dark, Black, Light, six accents), cover colours, covers per row, top bar
  position and order (drag or arrows), library folders and rescan, repeat, hold-volume-button track
  skip, keep-alive, lock screen. Holding volume up/down with the screen off changes the track and
  keeps the volume (optional).
- failures show a popup: unreachable servers, failed loads, downloads, MPD errors, unplayable
  tracks.

## Efficiency

- One worker thread decodes through MediaExtractor and MediaCodec into an AudioTrack opened at
  the source sample rate in low-latency mode. Float PCM is used when the decoder offers it, and
  on Android 14+ a bit-perfect mixer attribute matching the stream format is requested.
- Gapless: the same AudioTrack stays open across tracks and the next decoder joins it when rate,
  channels and encoding match.
- Remote tracks are read with HTTP range requests in 256 KB blocks, so seeking works without
  downloading the file; format=raw keeps the original quality.
- Caches: local library, Subsonic album and track lists, MPD folder listings (memory, with disk
  for the library and Subsonic lists); covers of local, remote and MPD albums in memory LRU plus
  disk, keyed by album or URL. Screens read the cache first; Refresh buttons bypass and renew it.
- DSF decoding is fixed point: four cascaded boxcar stages (CIC), decimation 16 to 176.4 kHz,
  blocks prefetched, nothing allocated per bit.
- MPD runs over one TCP connection with cached folder listings; album art is paged from the
  `albumart` command and cached.
- MediaStore scans, network calls and image decoding stay off the main thread; a cover load
  started for a previous track is dropped by key.

## Build

Needs JDK 17+ and the Android SDK (compileSdk 37.2, build-tools 36+).

```bash
./gradlew :app:assembleDebug
./gradlew test
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The build is signed with the shared key in `keystore/debug.jks` (alias `oldschool`, password
`oldschool`), used by local builds and CI too, so an update installs over an earlier build without
uninstalling. A crash writes its stack trace to `files/last_crash.txt` in the app's private
folder.

GitHub Actions (`.github/workflows/android.yml`) builds the debug APK and runs the unit tests on
every push to `main` and on pull requests; the APK is attached to the run as the `OldSchool-debug`
artifact and to a rolling pre-release tagged `latest`:

- latest APK: https://github.com/theRTima/OldSchool/releases/download/latest/OldSchool-debug.apk

Pushing a `v*` tag creates a normal release with the same APK attached.

## Layout

- `engine/src/main/java/com/oldschool/engine/`
  - `AudioFile.kt`, `Album.kt` - models
  - `Library.kt` - MediaStore query, album grouping, sorting, search, disk cache
  - `Covers.kt` - local album art loader and dominant colour extraction
  - `Decoder.kt` - decode loop and seek; hands DSF files to `Dsf.kt`
  - `Dsf.kt` - DSF container parser and DSD to PCM decoder
  - `HttpSource.kt` - HTTP range `MediaDataSource`
  - `Player.kt` - playback thread, gapless chaining, AudioTrack at the source rate, fades
  - `Spectrum.kt` - FFT spectrum for the graph
  - `Probe.kt` - bit depth probe from file headers
  - `KeepAlive.kt` - optional silent stream that keeps the output open
- `app/src/main/java/com/oldschool/player/`
  - `MainActivity.kt` - Compose app shell, navigation, mini player
  - `Screens.kt` - albums, album, tracks, search, settings, now playing, playlists
  - `RemoteScreens.kt` - servers screen (Subsonic, MPD), remote album and cover UI
  - `Subsonic.kt` - Subsonic client, server storage, remote cover cache
  - `Mpd.kt` - MPD client, discovery, session, cover cache, connection history
  - `PlayerService.kt` - foreground service, MediaSession, notification, queue
  - `Dac.kt` - USB DAC detection and UAC hardware volume
  - `Formats.kt` - duration, size, rate, container and output labels
  - `Theme.kt` - window themes, accents, cover-derived colour scheme
  - `PlayerState.kt` - playback state for the UI
  - `Settings.kt` - preferences and saved session
  - `Playlists.kt` - playlists stored as JSON in preferences
  - `VolumeSkip.kt` - screen-off volume hold skip
  - `Widgets.kt`, `WidgetProviders.kt` - home screen widgets
  - `OldSchoolApp.kt` - process start: attach cover caches

## Next

- DSP chain: preamp, parametric EQ, ReplayGain, crossfeed.
- Resampling bridge so tracks with a different rate still join the gapless stream.
- DFF (DSDIFF) container support alongside DSF.
