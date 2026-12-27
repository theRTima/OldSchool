# OldSchool

<p align="center">
  <a href="README.ru.md"><b>🇷🇺 Русская версия</b></a>
</p>

An Android music player for your own music: files on the phone, Subsonic/Navidrome or MPD
servers at home, USB DACs and DSD. The sound reaches the output untouched unless you ask for
otherwise.

The repository has two branches:

- `main` (this one): the modern player for Android 8.0 and newer — Kotlin and Compose UI, its own
  decoding engine, and the features described below.
- `legacy_android`: a separate plain-Java player for Android 2.3.6 (API 10) with no external
  libraries, made for the TCT/Alcatel MTC 960 (single-core ARMv6, 240x320, 207 MB RAM); APK about
  100 KB. [README on legacy_android](https://github.com/theRTima/OldSchool/blob/legacy_android/README.md)

## Music

- Local library: albums as a grid or a list, covers, sorting by title, artist, album or length,
  search, queue, playlists, folder picker and rescan.
- Servers: Subsonic (Navidrome, Gonic, Airsonic) and MPD. Servers are found on the local network,
  connection history is kept, albums open as a list or a grid; remote tracks stream, seek and
  change tracks like local ones, and a track or a whole album can be downloaded to the phone.
- Search runs over the local library, every saved Subsonic server and the connected MPD; result
  groups fold away.
- Gapless playback: an album plays through without gaps, even when its tracks have different
  sample rates.
- Formats: FLAC, WAV, MP3, AAC, ALAC, OGG, Opus, and DSF (DSD64) decoded by the app itself.
- Volume keys: single presses always change Android's media volume and show the normal system
  panel. Choose Off, Double-press or Hold under "Volume buttons" in Settings. Double-press changes
  track while OldSchool is open; Hold works anywhere (screen on, screen off, other apps) — in Hold
  mode Android adds a remote volume slider to its panel, in Double-press mode the panel stays the
  usual single slider. While a USB DAC is connected the keys just change media volume.
- Plays in the background: notification and lock screen with cover, "artist · source", controls
  and seek; an optional keep-alive stream holds the audio output open between tracks.

## Sound

- 10-band equalizer (31 Hz – 16 kHz) with preamp, balance and mono. Everything is off by default:
  DSP stays out of the way until you turn it on.
- AutoEQ: search the AutoEQ headphone database without leaving the app, download a correction
  profile for your headphones and apply it. Saved profiles stay on the phone, ready to switch or
  remove.
- USB DAC: when a USB DAC is connected, Now playing shows a Media volume row with a dB readout.
  It is Android's own media volume for the USB output, so the system panel, the hardware keys and
  the in-app slider are always in sync; Android remembers the level per output type across unplug
  and replug. Below maximum Android attenuates in the mixer (no true DAC hardware volume yet — a
  direct USB driver is planned).
- ReplayGain: uses track or album ReplayGain tags in FLAC, Ogg Vorbis, Opus, MP3, M4A, WAV and
  DSF files (Opus R128 tags included), with optional clipping protection. Only tracks that carry
  tags are changed.
- Crossfeed for headphones: three amounts (Low, Medium, High) of BS2B-style channel blending for
  a more speaker-like stereo image.
- Output depth: 16-bit by default; 24-bit or 32-bit packed output with TPDF dither on Android
  12+ for the DSP/resampled path. Bit depth applies when the next track starts; dither applies
  immediately.
- Bit-perfect indicator: lights up when the track reaches the output untouched — native 16-bit
  PCM at the file's own sample rate and channels, no EQ, ReplayGain or resampling, media volume
  at maximum, and a wired or USB output. Below maximum Android attenuates in the mixer; DSP,
  rate conversion, 24/32-bit output, Bluetooth or any attenuation turn it off.
- DSD: DSF (DSD64) files decode in the app, from local files and server streams.

## Interface

- Now playing: cover, title, artist, format line (size, rate, bit depth, bitrate, container),
  seek bar, transport, output device, bit-perfect chip and, with a USB DAC, a media volume row.
  Tap the cover for a spectrum graph in the cover's colours.
- Colours follow the cover: the album page and now playing take their palette from the artwork,
  with a neutral scheme for black-and-white covers (toggle in Settings).
- Widgets: 1x1 play/pause, 4x1 now playing, 4x2 player, 2x2 turntable with the cover as a record.
- Settings: theme (Dark, AMOLED, Light), accent colour — six presets or any colour from a full
  spectrum picker, cover colours, covers per row, top bar position and order (drag or arrows),
  music folders and rescan, repeat, lock screen.
- Errors show up as popups: unreachable servers, failed loads or downloads, MPD errors,
  unplayable tracks.

## Legacy branch (Android 2.3.6)

`legacy_android` is not a stripped copy of this app: it is a separate plain-Java player built
against the Android 2.3 (API 10) SDK (no Gradle, no AndroidX) for the old phone.

- What it has: local library from `/sdcard/Music` (list/grid albums, covers, tags, all tracks and
  sorting, search, queue, session restore), lock screen player and notification, home screen
  widgets, volume-key track skip, settings; Subsonic/Navidrome servers with album browsing,
  covers, remote search, album/track downloads and remote streaming.
- What it does not have: the app's decoding engine, so no local FLAC/ALAC/Opus/DSD; no EQ, DSP,
  ReplayGain, crossfeed, 24/32-bit output, USB DAC support, gapless playback, playlists or
  cover-colour themes. It uses the platform `MediaPlayer` only.
- Navidrome: streaming from a Navidrome server on a PC works on the phone, even with a FLAC-only
  library. The app asks Navidrome for MP3 (`format=mp3`, up to 192 kbps) when the original is
  not playable on Android 2.3; the server transcodes FLAC to MP3 on the fly and the phone
  decodes MP3. Downloads from such a library are saved as `.mp3` under
  `/sdcard/Music/OldSchool/<artist> - <album>/`. Only plain `http://` server addresses work:
  Android 2.3 has no TLS 1.2, and MPD is not supported on that branch.
- Tested phone: TCT/Alcatel MTC 960, Android 2.3.6, single-core ARMv6, 240x320, 207 MB RAM.
  A 551-track, 35-folder library scanned in about 2.8 s; cached starts loaded in about 0.3 s;
  the app ran in about 7 MB of Dalvik heap (16 MB limit); cover cache is capped at 3 MB; the
  APK is about 100 KB and has no native libraries. Streaming from Navidrome on a PC worked over
  local Wi-Fi; servers, covers, search, queue and downloads were exercised against a mock
  Subsonic server on an emulator.
- Build: `git checkout legacy_android`, then `./build.sh` → `OldSchool.apk`; tests with
  `./test.sh`.

## Under the hood

- Decoding runs on one worker thread (MediaExtractor/MediaCodec) into a float pipeline —
  conversion, channel map, resampling, DSP (biquads in double precision) — and out through an
  AudioTrack opened at the source sample rate. When nothing touches the signal, native 16-bit
  PCM goes to the output as is; that is what the bit-perfect flag reports.
- Gapless: the same output stream stays open across tracks. The next track joins it directly;
  if its sample rate differs, a cached resampler bridges the rate.
- Remote tracks are read with HTTP range requests in 256 KB blocks, so seeking works without
  downloading the file; format=raw keeps the original quality.
- DSF is decoded in fixed point: four cascaded boxcar stages (CIC), decimation 16 to 176.4 kHz,
  blocks prefetched, nothing allocated per bit.
- Caches: local library and Subsonic lists in memory and on disk, MPD folder listings in memory;
  covers of local, remote and MPD albums in a memory LRU plus disk, keyed by album or URL.
  Screens read the cache first; Refresh bypasses and renews it.
- MPD runs over one TCP connection; album art is paged from the `albumart` command and cached.
- MediaStore scans, network calls and image decoding stay off the main thread; a cover load
  started for a previous track is dropped by key.

## Build

Needs JDK 17+ and the Android SDK (compileSdk 37.2, build-tools 37+).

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

## Next

- Direct USB Audio Class output (exclusive USB DAC access, hardware volume). UAC1/UAC2
  descriptor parsing is in place; isochronous streaming and the native layer are next.
- DFF (DSDIFF) alongside DSF, more formats (APE, WavPack, AIFF) and CUE sheets.
