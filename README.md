# OldSchool

<p align="center">
  <a href="README.ru.md"><b>🇷🇺 Русская версия</b></a>
</p>

An Android music player (Android 8.0 and newer) for your own music: files on the phone,
Subsonic/Navidrome or MPD servers at home, USB DACs and DSD. The sound reaches the output
untouched unless you ask for otherwise. The player for the old Android 2.3.6 phone lives on the
`legacy_android` branch.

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

## Layout

- `engine/src/main/java/com/oldschool/engine/`
  - `AudioFile.kt`, `Album.kt` - models
  - `Library.kt` - MediaStore query, album grouping, sorting, search, disk cache
  - `Covers.kt` - local album art loader and dominant colour extraction
  - `Decoder.kt` - decode loop and seek; hands DSF files to `Dsf.kt`
  - `Dsf.kt` - DSF container parser and DSD to PCM decoder
  - `HttpSource.kt` - HTTP range `MediaDataSource`
  - `Player.kt` - playback thread, queue, gapless chaining, bit-perfect state
  - `Renderer.kt` - format conversion, channel map, resampling, DSP, output buffer
  - `Resampler.kt` - windowed-sinc polyphase resampler
  - `Dsp.kt` - preamp, biquad EQ, balance, mono
  - `AutoEq.kt` - AutoEQ index search and profile parsing
  - `Pcm.kt` - integer and float PCM conversion
  - `Sink.kt`, `AudioTrackSink.kt` - output interface and its AudioTrack implementation
  - `Spectrum.kt` - FFT spectrum for the graph
  - `Probe.kt` - bit depth probe from file headers
  - `KeepAlive.kt` - optional silent stream that keeps the output open
- `app/src/main/java/com/oldschool/player/`
  - `MainActivity.kt` - Compose app shell, navigation, mini player
  - `Screens.kt` - albums, album, tracks, search, settings, equalizer & DSP, now playing, playlists
  - `RemoteScreens.kt` - servers screen (Subsonic, MPD), remote album and cover UI
  - `Subsonic.kt` - Subsonic client, server storage, remote cover cache
  - `Mpd.kt` - MPD client, discovery, session, cover cache, connection history
  - `PlayerService.kt` - foreground service, MediaSession, notification, queue
  - `Dac.kt` - USB DAC detection
  - `Downloads.kt` - saving remote tracks and albums to the phone
  - `Formats.kt` - duration, size, rate, container and output labels
  - `Theme.kt` - window themes, accents, cover-derived colour scheme
  - `PlayerState.kt` - playback state for the UI
  - `Settings.kt` - preferences, saved session, AutoEQ profiles
  - `Playlists.kt` - playlists stored as JSON in preferences
  - `VolumeSkip.kt` - fallback volume-key track skip for older Android versions
  - `VolumeKeys.kt` - volume-key track skip through the media session (double-press / hold)
  - `Notices.kt` - app-wide error popup
  - `Widgets.kt`, `WidgetProviders.kt` - home screen widgets
  - `OldSchoolApp.kt` - process start: attach cover caches

## Next

- Direct USB Audio Class output (exclusive USB DAC access, hardware volume). UAC1/UAC2
  descriptor parsing is in place; isochronous streaming and the native layer are next.
- DFF (DSDIFF) alongside DSF, more formats (APE, WavPack, AIFF) and CUE sheets.
