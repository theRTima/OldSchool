# OldSchool

Android music player. `main` is the rewrite for modern Android (minSdk 26), built around two
requirements: best possible sound quality and external DAC support. The old player for the
Android 2.3.6 phone lives on the `legacy_android` branch.

## Status — 0.3.0-dev

- Albums from the device library (MediaStore) as a list or a grid with covers, 2–4 per row; the
  list/grid toggle is a button in the top bar. Album page with cover, artist, album title and
  year (parsed from `Artist [Year] - Album` folder names).
- All tracks list with sorting (title, artist, album, length) that cycles on header tap, search
  screen, queue and playlists.
- Queue: long-press a track for Play next / Add to queue; the queue is cleared from the menu.
- Playlists: create one from the long-press menu of any track, add tracks, play, option to
  restore the playlist session.
- Gapless playback: one `AudioTrack` stays open for the whole run and the next track is decoded
  into the same stream when its format (rate, channels) matches. A rate or channel change opens
  a new output and lets the service continue.
- Playback service: foreground notification with controls, media session, audio focus, headset
  buttons, wake lock, repeat off/all/one, shuffle.
- Now playing screen: cover, title, artist, seek bar, prev / play / next.
- Volume buttons: hold to skip; double press with the screen off (option).
- Settings: album view, covers per row, lock screen player, shuffle, repeat, volume buttons
  track skip, keep audio output alive.
- Session restore: the last track and position come back paused on the next app start.
- Home screen widgets sized to the modern cell grid: 1×1 play/pause, 4×1 now playing, 4×2
  player with cover and progress, 2×2 spinning record (the cover rotates while playing).
- Fades on stream start and stop; optional keep-alive silent stream.
- Adaptive launcher icon (background, foreground, monochrome for themed icons) with the old artwork.
- Dark theme keyed to the icon: slate surfaces, orange accent.

Engine: `MediaExtractor` + `MediaCodec` decode loop, output through `AudioTrack` opened at the
source sample rate in low-latency mode.

## Build

Needs JDK 17+ and the Android SDK (compileSdk 37.2, build-tools 36+).

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Layout

- `engine/src/main/java/com/oldschool/engine/`
  - `AudioFile.kt`, `Album.kt` — models
  - `Library.kt` — MediaStore query, album grouping, sorting, search
  - `Covers.kt` — album art loader
  - `Decoder.kt` — MediaExtractor + MediaCodec decode loop, seek
  - `Player.kt` — playback thread, gapless chaining, AudioTrack at the source rate, fades
  - `KeepAlive.kt` — optional silent stream that keeps the output open
- `app/src/main/java/com/oldschool/player/`
  - `MainActivity.kt` — Compose app shell, navigation, mini player, theme
  - `Screens.kt` — albums, album, tracks, search, settings, now playing, playlists
  - `PlayerService.kt` — foreground service, MediaSession, notification, queue
  - `PlayerState.kt` — playback state for the UI
  - `Settings.kt` — preferences and saved session
  - `Playlists.kt` — playlists stored as JSON in preferences
  - `VolumeSkip.kt` — screen-off volume double press skip
  - `Widgets.kt`, `WidgetProviders.kt` — home screen widgets

## Next

- Higher-precision path (float / 24-bit) and the bit-perfect route on Android 14+.
- USB DAC output: native rate, then a direct USB Audio Class driver.
- DSP chain: preamp, parametric EQ, ReplayGain, and crossfeed.
- Resampling bridge so tracks with a different rate still join the gapless stream.
