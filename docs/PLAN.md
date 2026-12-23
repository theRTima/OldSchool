# OldSchool 2 — rewrite plan

Rewrite of OldSchool for modern Android. Two hard requirements drive every decision:

1. **Sound quality** — the audio path must not damage the signal: no hidden resampling, no
   forced volume scaling, DSP only when the user enables it, float64 processing.
2. **External DAC support** — USB DACs at their native sample rates, bit-perfect where the
   platform allows it, own USB Audio Class driver where it does not.

Inspiration: Neutron Music Player (64-bit float DSP, parametric EQ, crossfeed, ReplayGain,
gapless, direct USB driver, DSD, high-quality resampling).

The previous player for Android 2.3.6 is frozen on the `legacy_android` branch; this branch
starts clean.

## 1. Platform baseline

- **minSdk 26** (Android 8.0) — AAudio is available; covers most devices still in use.
- **targetSdk 35** (Android 15).
- Kotlin, Gradle (KTS), Jetpack Compose for UI, Media3 **only** for `MediaSession` /
  notification (not for the audio pipeline).
- NDK + CMake (C++20) for the engine.

25 (Android 7.1) could be a later backport if needed; AAudio (26) is the line.

## 2. Architecture

```
app        Compose UI, library screens, settings, media session service, widgets
 │
engine     Kotlin: queue, gapless scheduling, playback state, output device choice, JNI
 │
native     C++: decoder → DSP → resampler → dither → output backend
 │
 ├─ decode   FFmpeg (LGPL build): FLAC, ALAC, WAV, AIFF, MP3, AAC, Vorbis, Opus,
 │           WavPack, APE, DSF/DFF (DSD)
 ├─ dsp      float64: preamp, parametric EQ, crossfeed, balance, (later: convolution)
 ├─ resample libsoxr (only when the rate actually has to change)
 └─ output   AAudio (primary) · AudioTrack (fallback) · USB UAC driver (direct)
             · bit-perfect mixer attributes on Android 14+
```

Threads: decode → DSP → output, lock-free ring buffers, no allocations in the audio callback.
All processing is float64 until the last stage, where it is converted to the target format
(int16 / int24 / int32 / float32) with TPDF dither when precision is lost.

## 3. Audio pipeline rules

1. **Decode** to float64; integer formats (FLAC, ALAC, WAV PCM) are decoded through exact
   integers, so nothing is lost on the way in.
2. **Bypass (bit-perfect) path**: when no DSP is on, the output rate equals the source rate and
   the DAC accepts the source bit depth, integers go straight out — sample-identical to the file.
3. **Rate policy** (setting):
   - *Follow source* — open the output at the source rate (44.1 – 384 kHz), preferred default;
   - *DAC max* — resample everything to the DAC's maximum supported rate with soxr VHQ;
   - *Fixed* — resample everything to one chosen rate.
   Supported rates are read from `AudioManager.getDirectProfilesForAttributes()` (API 33+) and
   `PROPERTY_OUTPUT_SAMPLE_RATE` / `getNativeOutputSampleRate()` as a fallback.
4. **Dither**: TPDF at the target bit depth, only when going float → 16/24-bit and only if it
   is enabled in settings; the bit-perfect path has no dither because nothing is converted.
5. **Gapless**: the next track is decoded ahead and the decoder pipeline simply continues — the
   output stream is **never stopped between tracks**. This is also the fix for the legacy bug:
   the 2.3 phone popped on every track change because the output was torn down and reopened.
6. **Volume**: 64-bit gain applied in the DSP chain; system volume is used as-is (no extra
   attenuation); a "direct" mode can lock the stream volume.

## 4. Output backends

### 4.1 AAudio (default)

`AAudioStreamBuilder`: float or int32 format, explicit sample rate, `SHARING_MODE_EXCLUSIVE`
when the device allows it (fall back to shared), `PERFORMANCE_MODE_LOW_LATENCY` (or power
saving), usage `MEDIA`, content type `MUSIC`. Two or more periods in the buffer; underrun
handling and a small silence pre-fill.

### 4.2 AudioTrack (fallback / compatibility)

`AudioFormat.Builder` with `ENCODING_PCM_FLOAT` / `ENCODING_PCM_32BIT` /
`ENCODING_PCM_24BIT_PACKED`, built with `AudioTrack.Builder` (performance mode low latency).
Used when AAudio is unavailable or misbehaves on an OEM ROM, and for offload experiments later.

### 4.3 Bit-perfect on Android 14+ (API 34)

Android 14 added `AudioMixerAttributes`, which lets an app ask the mixer for a specific
sample rate / encoding / channel mask with a **bit-perfect** mixing rule. Flow:
`AudioManager.getSupportedMixerAttributes(device)` → pick the one matching the source rate and
bit depth → `AudioManager.setPreferredMixerAttributes(attributes, device, mixerAttributes)` →
open AAudio/AudioTrack at that rate. Exact method names to be re-checked against the SDK at
implementation time.

### 4.4 USB DAC — direct driver (bypassing AudioFlinger)

Below Android 14, and for anything the mixer does not expose (native rates above 48 kHz on
many devices, DSD/DoP, bypassing the system volume), the app talks to the DAC itself:

- `UsbManager` → `UsbDevice` with class 0x01 (audio) → `requestPermission` →
  `UsbDeviceConnection`, `claimInterface`.
- Parse the USB Audio descriptors: terminals, format types, alternate settings, sample rates.
- Set the sampling frequency by control transfer (`SET_CUR` on the endpoint).
- **Isochronous** OUT transfers: Android's `UsbDeviceConnection.bulkTransfer` only does bulk
  transfers, so isochronous needs the device file descriptor and `usbdevfs` ioctls
  (`USBDEVFS_SUBMITURB` with `USBDEVFS_URB_TYPE_ISO`) from native code. This is the part that
  takes real time and device quirks.
- UAC1 (synchronous/adaptive, up to 96 kHz usually) first, then UAC2 (asynchronous with a
  feedback endpoint, up to 768 kHz, native DSD/DoP).
- A quirks table per VID/PID, "release on close", clean handover back to the system when the
  app stops or the DAC is detached.

## 5. Formats

FFmpeg built **LGPL** (no `--enable-gpl`), dynamically linked: FLAC, ALAC, WAV, AIFF, MP3,
AAC (encoder not needed), Vorbis, Opus, WavPack, Monkey's Audio (APE), DSD (DSF/DFF demuxers,
DoP to the DAC). Metadata and embedded covers through FFmpeg or TagLib; ReplayGain tags read
from the files, analysis with libebur128.

## 6. Features

### v0.1 — a working audiophile player

- Library: MediaStore + SAF/folder scan, albums / artists / tracks, covers, search.
- Playback: FLAC, WAV, ALAC, MP3, AAC, Ogg/Opus; gapless; seek; queue / play next.
- Output: AAudio, device sample-rate following, output device list (speaker / USB DAC).
- Background: foreground service, MediaSession, lock screen / notification controls.
- DSP: 10-band parametric EQ, preamp, balance, ReplayGain (track/album gain).
- Settings: rate policy, buffer size, dither on/off, EQ, ReplayGain mode.

### v0.2 — audiophile tools

- Crossfeed, high-quality resampling (soxr VHQ / Ultra), convolution (impulse response files).
- DSD (DoP), USB direct driver (UAC1 → UAC2), bit-perfect mode on Android 14+.
- Spectrum analyser, "direct" output indicator (why the current path is or is not bit-perfect).

### Later

- Playlists (m3u), folder browser, tag editing.
- Network sources: HTTP, SMB, UPnP/DLNA.
- Widgets, themes, Russian localization.

## 7. Milestones

| # | Goal | Done when |
|---|------|-----------|
| M0 | Repo split, Gradle skeleton, CI | `main` builds, unit test job green |
| M1 | Native core: FFmpeg decode → AAudio out | a FLAC/WAV file plays from a test harness |
| M2 | Engine: queue, gapless, seek, JNI | gapless track change with no gap, verified by a test |
| M3 | App: Compose UI, library, MediaSession | play from the album list in the background |
| M4 | DSP: EQ, preamp, balance, ReplayGain | float64 chain tested numerically |
| M5 | USB: rate switching, device pick, bit-perfect (34+), UAC driver | plays 96/192 kHz on a USB DAC at native rate |
| M6 | DSD/DoP, convolution, DAC-max resampling | DSF file plays via DoP |
| M7 | Polish, battery, docs, localization | — |

## 8. Testing

- **Unit (JVM)**: EQ biquad coefficients and impulse response, gain staging, dither statistics,
  rate policy, tag parsing, queue logic.
- **Bit-exactness**: decode reference FLAC/WAV/ALAC files and compare output to a reference
  decoder (hash equality on the bypass path).
- **Native**: decoder tests on the host (CMake target runnable on Linux/macOS and in CI).
- **Instrumented**: service lifecycle, media session, permissions, SAF scanning.
- **Measurement**: loopback ADC (THD+N, frequency response) or a null test against the source
  file for the bit-perfect path.
- **Devices**: Android 8, 11, 13, 14, 15; USB DACs (UAC1 and UAC2), Bluetooth sanity.

## 9. Risks

- Android's mixer resamples below API 34 — no bit-perfect output without the own USB driver.
- Isochronous USB on Android means `usbdevfs` ioctls from native code; device quirks will eat
  time; UAC2 async feedback needs care.
- FFmpeg licensing: LGPL build, dynamic linking, no GPL flags, license text in the app.
- Battery: 64-bit DSP at 384 kHz costs CPU — "follow source" is the default, DSP off by default,
  NEON-optimised inner loops.
- Scoped storage: SAF + `READ_MEDIA_AUDIO`, no broad file permission.
- The legacy phone (Android 2.3.6) stays on `legacy_android`; no attempt to backport.

## 10. What comes over from `legacy_android`

- The folder-name convention `Artist [Year] - Album` as a fallback when tags are missing, with
  the artist/year fallback from tags (the `Mp4Tags` logic).
- The cover cache idea (byte budget, decode to display size) — reworked for modern sizes.
- The plain-Java test approach as a starting point; replaced by Gradle test tasks.
- The big lesson: never stop the output stream between tracks — that is what popped on the old
  phone.
