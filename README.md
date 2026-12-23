# OldSchool

Android music player. `main` is the rewrite for modern Android (minSdk 26), built around two
requirements: best possible sound quality and external DAC support. The old player for the
Android 2.3.6 phone lives on the `legacy_android` branch.

## Status — 0.1.0-dev

- Gradle project with two modules: `:engine` (Kotlin audio engine) and `:app` (Jetpack Compose UI).
- Library: tracks from MediaStore, list with title, artist and duration.
- Playback: `MediaExtractor` + `MediaCodec` decode loop, output through `AudioTrack` opened at the
  source sample rate in low-latency mode; the next track starts when the current one ends.
- Checked on an Android 15 phone (Xiaomi) and an API 37 emulator: 44.1 kHz AAC and 96 kHz FLAC
  each open the output at their own sample rate.

## Build

Needs JDK 17+ and the Android SDK (compileSdk 37.2, build-tools 36+).

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Layout

- `engine/src/main/java/com/oldschool/engine/`
  - `AudioFile.kt` — track model
  - `Library.kt` — MediaStore query
  - `Decoder.kt` — MediaExtractor + MediaCodec decode loop
  - `Player.kt` — playback thread, AudioTrack at the source rate
- `app/src/main/java/com/oldschool/player/MainActivity.kt` — Compose track list and player bar

## Next

- Playback service with a media session and notification so audio keeps playing in the background.
- Gapless: decode the next track ahead and feed one continuous output stream.
- Higher-precision path (float / 24-bit) and the bit-perfect route on Android 14+.
- USB DAC output: native rate, then a direct USB Audio Class driver.
- DSP chain: preamp, parametric EQ, ReplayGain, and crossfeed.
