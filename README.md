<p align="center">
  <a href="README.ru.md"><b>🇷🇺 Русская версия</b></a>
</p>

<h1 align="left">
  <img src="assets/logo.svg" alt="OldSchool logo" width="56" height="56" align="middle" />
  OldSchool
</h1>

An Android music player for your own music: files on the phone, Subsonic/Navidrome or MPD
servers at home, USB DACs and DSD. The sound reaches the output untouched unless you ask for
otherwise.

There are two branches:

- `main` (this one): the modern player for Android 8.0 and newer, with its own decoding engine,
  equalizer and DSP, USB DAC support, DSD, gapless playback and playlists.
- `legacy_android`: a separate small player for old Android 2.3.6 phones, written for the
  TCT/Alcatel MTC 960; APK about 100 KB.
  [README on legacy_android](https://github.com/theRTima/OldSchool/blob/legacy_android/README.md)

## Download

- Modern app (Android 8.0 and newer): [OldSchool-debug.apk](https://github.com/theRTima/OldSchool/releases/download/latest/OldSchool-debug.apk)
- Legacy app (Android 2.3.6): [OldSchool.apk](https://github.com/theRTima/OldSchool/releases/download/legacy-latest/OldSchool.apk)

## Music

- Local library: albums as a grid or a list, covers, sorting by title, artist, album or length,
  search, queue, playlists, folder picker and rescan.
- Servers: Subsonic (Navidrome, Gonic, Airsonic) and MPD. Servers are discovered on the local
  network, connection history is kept, albums open as a list or grid; remote tracks stream, seek
  and switch like local ones, and a track or a whole album can be downloaded to the phone.
  Streaming and download quality are set in Settings: Native (original file), Mid (MP3 192 kbps)
  or Fastest (MP3 96 kbps); streaming quality applies to the next remote track. In MPD, picking a
  track in an album plays that track and the rest of the album in order, then stops.
- Search runs over the local library, every saved Subsonic server and the connected MPD; result
  groups fold away.
- Gapless playback: an album plays through without gaps, even when its tracks have different
  sample rates.
- Formats: FLAC, WAV, MP3, AAC, ALAC, OGG, Opus, and DSF (DSD64) decoded by the app itself.
- Volume keys: with no USB DAC, single presses change Android's media volume and show the normal
  system panel; choose Off, Double-press or Hold under "Volume buttons" in Settings. Double-press
  changes track while OldSchool is open; Hold works anywhere (screen on, screen off, other apps) —
  in Hold mode Android adds a remote volume slider to its panel, in Double-press mode the panel
  stays the usual single slider. With a USB DAC connected the keys move the vertical Gain control
  on Now Playing (0–100, red at 100) and the Android volume panel stays hidden.
- Plays in the background: notification and lock screen with cover, "artist · source", controls
  and seek; an optional keep-alive stream holds the audio output open between tracks.

## Sound

- 10-band equalizer (31 Hz – 16 kHz) with preamp, balance and mono. Everything is off by default:
  DSP stays out of the way until you turn it on.
- AutoEQ: search the AutoEQ headphone database without leaving the app, download a correction
  profile for your headphones and apply it. Saved profiles stay on the phone, ready to switch or
  remove.
- USB DAC: when one is connected, pressing the volume keys brings up a vertical Gain slider on the
  right of Now playing for a couple of seconds (0–100, red at 100); drag it to set the gain. It is
  the gain stage for the DAC: the Android media stream is pinned to maximum while the DAC is
  connected, and the volume keys, the slider and the media session all move the same gain. The
  phone's previous media volume is restored when the DAC is unplugged. Below 100 the signal is
  attenuated in software; a direct USB driver with hardware volume is planned.
- ReplayGain: uses track or album tags in FLAC, Ogg Vorbis, Opus, MP3, M4A, WAV and DSF, with
  optional clipping protection. Tracks without tags are left alone.
- Crossfeed for headphones: three strengths (Low, Medium, High) that blend the channels a little
  for a more speaker-like stereo image.
- Output depth: 16-bit by default; 24-bit or 32-bit output with dither on Android 12+ for the
  equalizer and resampled path. Bit depth applies when the next track starts; dither applies
  immediately.
- Bit-perfect badge: shown when the track reaches the output untouched: original sample rate and
  channels, no EQ, ReplayGain or resampling, gain at 100 and media volume at maximum, and a wired
  or USB output. Any attenuation below the maximum, DSP, resampling, 24/32-bit output or Bluetooth
  turns it off.
- DSD: DSF (DSD64) files decode in the app, from local files and server streams.

## Interface

- Now playing: cover, title, artist, format line (size, rate, bit depth, bitrate, container),
  seek bar, transport, output device, bit-perfect chip and, with a USB DAC, the vertical Gain
  slider that appears when you press the volume keys. Tap the cover for a spectrum graph in the
  cover's colours.
- Colours follow the cover: the album page and now playing take their palette from the artwork,
  with a neutral scheme for black-and-white covers (toggle in Settings).
- Widgets: play/pause, now playing, player with cover and turntable. Each resizes from a single
  small tile to a large card (the layout adapts to the size) and uses rounded covers. The player
  widget gives the cover most of the card and has a background toggle; the turntable widget shows
  the last three played albums as round covers, has square play/pause and next buttons, and lets
  you toggle latest albums, controls and background. Both widgets have a theme setting: follow
  the app, follow system colours, or pick a custom colour.
- Settings: theme (Dark, AMOLED, Light), accent colour — six presets or any colour from a full
  spectrum picker, cover colours, covers per row, top bar position and order (drag or arrows),
  music folders and rescan, repeat, lock screen.
- Errors show up as popups: unreachable servers, failed loads or downloads, MPD errors,
  unplayable tracks.

## Legacy branch (Android 2.3.6)

`legacy_android` is a separate player for the TCT/Alcatel MTC 960 and other Android 2.3.6
phones. It is plain Java with no Gradle or AndroidX, and the APK is about 100 KB.

- What it does: local library from `/sdcard/Music` (album list or grid, covers, sorting, search,
  queue, session restore), lock screen player and notification, widgets, volume-key track skip,
  settings (including streaming and download quality); Subsonic/Navidrome servers with covers,
  server search, streaming and album/track downloads.
- What it lacks: local FLAC, ALAC, Opus and DSD playback, and the rest of the modern engine
  (equalizer, DSP, ReplayGain, crossfeed, USB DAC support, gapless playback, playlists, themes
  from cover colours and MPD). It uses the platform `MediaPlayer`.
- Navidrome: streaming and download quality can be Native (original file, highest quality), Mid
  (MP3 192 kbps, default) or Fastest (MP3 96 kbps). With the default Mid quality a FLAC-only
  library works on the phone: the server converts FLAC to MP3 on the fly, and downloads are saved
  as `.mp3` in `/sdcard/Music/OldSchool/<artist> - <album>/`. Native keeps original files, which
  means FLAC and Opus will not play on this phone. Server addresses must be plain `http://` on
  the local network, because Android 2.3 has no TLS 1.2.
- Tested on the TCT/Alcatel MTC 960 (Android 2.3.6, single-core ARMv6, 240x320, 207 MB RAM): a
  551-track library in 35 folders scanned in about 2.8 s, and later starts took about 0.3 s from
  cache. Memory use was about 7 MB, with covers capped at 3 MB. Streaming from Navidrome over
  local Wi-Fi worked; adding a server, covers, search, queue and downloads were tested against a
  mock Subsonic server on an emulator.
- To build: `git checkout legacy_android`, then `./build.sh` for `OldSchool.apk`; `./test.sh` runs
  the tests.

## Under the hood

- Decoding runs on one worker thread (MediaExtractor/MediaCodec) into a float pipeline:
  conversion, channel map, resampling, DSP, then an AudioTrack at the source sample rate. When
  nothing touches the signal, native 16-bit PCM goes to the output as is; the bit-perfect badge
  reports that.
- Gapless: the same output stream stays open across tracks; when the sample rate changes, a
  cached resampler bridges it.
- Remote tracks are read with HTTP range requests in 256 KB blocks, so seeking works without
  downloading the file; Native playback keeps the original file (`format=raw`), Mid and Fastest
  ask the server for MP3 at 192 and 96 kbps.
- DSF files decode in fixed point with a four-stage CIC filter, 16x decimation to 176.4 kHz and
  prefetched blocks.
- Caches: local library and Subsonic lists in memory and on disk, MPD folder listings in memory;
  covers in a memory LRU plus disk, keyed by album or URL. Refresh bypasses them.
- MPD uses one TCP connection; album art is fetched with the `albumart` command and cached.
- Scans, network calls and image decoding run in the background so the UI stays responsive.

## Build

Needs JDK 17+ and the Android SDK (compileSdk 37.2, build-tools 37+).

```bash
./gradlew :app:assembleDebug
./gradlew test
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The build is signed with a key kept outside the repository. Local builds read
`~/Library/Application Support/OldSchool/signing/signing.properties` (or the `OLDSCHOOL_KEYSTORE`,
`OLDSCHOOL_STORE_PASSWORD`, `OLDSCHOOL_KEY_ALIAS` and `OLDSCHOOL_KEY_PASSWORD` environment
variables); CI decodes the same keystore from encrypted repository secrets. Without a configured
key Gradle falls back to the standard Android debug key. Never commit a keystore or its passwords:
builds signed with different keys cannot update each other, so changing the key requires one
uninstall. A crash writes its stack trace to `files/last_crash.txt` in the app's private folder.

GitHub Actions (`.github/workflows/android.yml`) builds the debug APK and runs the unit tests on
every push to `main` and on pull requests; the APK is attached to the run as the `OldSchool-debug`
artifact and to the rolling `latest` pre-release (the modern download above). The `legacy_android`
branch has its own workflow that publishes the `legacy-latest` release.

Pushing a `v*` tag creates a normal release with the same APK attached.

## Next

- Direct USB Audio Class output (exclusive USB DAC access, hardware volume). UAC1/UAC2
  descriptor parsing is in place; isochronous streaming and the native layer are next.
- DFF (DSDIFF) alongside DSF, more formats (APE, WavPack, AIFF) and CUE sheets.
