# OldSchool

Android music player. `main` is the rewrite for modern Android (minSdk 26), built around two
requirements: best possible sound quality and external DAC support. The old player for the
Android 2.3.6 phone lives on the `legacy_android` branch.

## Status — 0.5.0-dev

- Library screen with two tabs: Albums and Tracks. Albums as a list or a grid with covers, 2–4
  per row; the list/grid toggle is a button in the top bar. Album page with cover, artist, album
  title, year (parsed from `Artist [Year] - Album` folder names) and a shuffle button; the
  Tracks tab has its own shuffle button that plays the whole library shuffled.
- All tracks list with sorting (title, artist, album, length) that cycles on header tap, search
  screen, queue and playlists.
- Music folders: pick folders with the system folder chooser, remove them again, and rescan the
  library from Settings (the scan is cached for 30 s). With no folder chosen the whole library
  is scanned.
- Now playing shows the track format line: file size, sample rate, bit depth, bitrate and
  container (e.g. "10.2 MB · 44.1 kHz · 16 bit · 1000 kbps · FLAC"). Sample rate and bit depth
  fall back to the decoder's rate and the file header (FLAC, WAV) when MediaStore has no value.
- Covers: memory LRU cache, decoded at a size that matches where they are shown (128–1024 px),
  and taken from the file's embedded artwork when the MediaStore thumbnail is too small.
- Queue: long-press a track for Play next / Add to queue; the queue is cleared from the menu.
- Playlists: create one from the long-press menu of any track, add tracks, play, option to
  restore the playlist session.
- Gapless playback: one `AudioTrack` stays open for the whole run and the next track is decoded
  into the same stream when its format (rate, channels) matches. A rate or channel change opens
  a new output and lets the service continue.
- Playback service: foreground notification with controls, media session, audio focus, headset
  buttons, wake lock, repeat off/all/one, shuffle.
- Now playing screen: cover, title, artist, seek bar, prev / play / next / stop, a "Bit-perfect"
  chip when the direct path is active, and an output line showing the actual routed device
  ("Output: USB DAC · <name>", "Speaker", "Bluetooth · <name>", …) taken from
  `AudioTrack.getRoutedDevice()` and updated when the route changes. Controls are icon buttons
  throughout.
- Volume buttons: hold to skip; double press with the screen off (option).
- Music servers (Subsonic API — Navidrome, Gonic, Airsonic, Subsonic): the Servers icon in the
  top bar lets you add a server (name, URL, user, password), browse its albums and tracks, and
  stream them. Files are read over HTTP range requests through a `MediaDataSource`, so remote
  tracks decode, seek and auto-advance like local ones; the stream asks for `format=raw` to keep
  the original quality. Remote covers load through the same image cache.
- MPD remote: a second tab in the Servers screen controls a Music Player Daemon on a computer
  over TCP 6600 — connect by host/port (remembered), see what is playing with state, elapsed
  and duration, play/pause/next/previous/stop, a volume slider, and browse the MPD library
  folder by folder to start any track. Playback stays on the MPD machine.
- Network discovery: "Find servers on network" scans the current subnet for Subsonic servers on
  port 4533 and MPD servers on port 6600 and fills in the found host/URL.
- USB DAC: when a USB audio device is connected, Now Playing shows a small DAC panel with the
  DAC's hardware volume (UAC Feature Unit volume through USB control transfers, dB readout) and
  the phone media volume; the media session is switched to remote volume so the volume keys
  move the DAC volume instead of the stream. Without a DAC the panel is hidden.
- Settings: card sections with icons — Appearance (theme: Dark / Black / Light, six accent
  colours), Library (album view, covers per row, track sort), Playback (shuffle, repeat, volume
  buttons, keep alive), Lock screen.
- Theming: three window themes and six accents, applied live; the widgets follow the theme and
  accent colour.
- Session restore: the last track and position come back paused on the next app start.
- Home screen widgets sized to the modern cell grid: 1×1 play/pause, 4×1 now playing, 4×2
  player with cover and progress, and a 2×2 circular turntable widget: a round disc with the
  track title on top, the cover as a spinning record with a spindle dot, a play/pause squircle
  at the bottom-left and a next button at the top-right. The disc follows the theme colour.
- Fades on stream start and stop; optional keep-alive silent stream.
- Adaptive launcher icon (background, foreground, monochrome for themed icons) with the old artwork.
- Dark theme keyed to the icon: slate surfaces, orange accent.

Engine: `MediaExtractor` + `MediaCodec` decode loop, output through `AudioTrack` opened at the
source sample rate in low-latency mode. On API 28+ the decoder is asked for float PCM output and
the `AudioTrack` is created with whatever encoding the decoder delivered (16-bit, float, 24-bit
packed, 32-bit). On Android 14+ (API 34) the player looks through the output devices for a
bit-perfect mixer attribute matching the stream (rate, channel mask, encoding) and sets it with
`AudioManager.setPreferredMixerAttributes`, so the output runs without the mixer resampling.

## Build

Needs JDK 17+ and the Android SDK (compileSdk 37.2, build-tools 36+).

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The build is signed with the shared key in `keystore/debug.jks` (alias `oldschool`, password
`oldschool`), used by both local builds and CI, so an update installs over an earlier build
without uninstalling. A crash writes its stack trace to `files/last_crash.txt` in the app's
private folder.

GitHub Actions (`.github/workflows/android.yml`) builds the debug APK on every push to `main`
and on pull requests; the APK is attached to the run as the `OldSchool-debug` artifact and to a
rolling pre-release tagged `latest`:

- latest APK: https://github.com/theRTima/OldSchool/releases/download/latest/OldSchool-debug.apk

Pushing a `v*` tag creates a normal release with the same APK attached.

## Layout

- `engine/src/main/java/com/oldschool/engine/`
  - `AudioFile.kt`, `Album.kt` — models
  - `Library.kt` — MediaStore query, album grouping, sorting, search
  - `Covers.kt` — album art loader
  - `Decoder.kt` — MediaExtractor + MediaCodec decode loop, seek
  - `Player.kt` — playback thread, gapless chaining, AudioTrack at the source rate, fades
  - `KeepAlive.kt` — optional silent stream that keeps the output open
- `app/src/main/java/com/oldschool/player/`
  - `MainActivity.kt` — Compose app shell, navigation, mini player
  - `Theme.kt` — window themes and accent colours
  - `Screens.kt` — albums, album, tracks, search, settings, now playing, playlists
  - `PlayerService.kt` — foreground service, MediaSession, notification, queue
  - `PlayerState.kt` — playback state for the UI
  - `Settings.kt` — preferences and saved session
  - `Playlists.kt` — playlists stored as JSON in preferences
  - `VolumeSkip.kt` — screen-off volume double press skip
  - `Widgets.kt`, `WidgetProviders.kt` — home screen widgets

## Next

- USB DAC output: pick the output device, native rate, then a direct USB Audio Class driver.
- DSP chain: preamp, parametric EQ, ReplayGain, and crossfeed (on the float path).
- Resampling bridge so tracks with a different rate still join the gapless stream.
- Bit-perfect indicator feedback for devices that reject the mixer attributes.
