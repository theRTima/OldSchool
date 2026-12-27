# OldSchool

Русская версия: [README.ru.md](README.ru.md)

Music player for old Android phones. It was written for a TCT/Alcatel MTC 960
running Android 2.3.6: a single ARMv6 core, a 240x320 screen, 207 MB of RAM.

The repository has two branches:

- `legacy_android` (this one): the Android 2.3.6 (API 10) player in plain Java against the Android SDK,
  no Gradle and no AndroidX. The APK is about 100 KB.
- `main`: the modern player for Android 8.0 and newer: Kotlin, Compose UI, its own decoding engine,
  EQ/DSP, ReplayGain, crossfeed, USB DAC support, DSD, gapless playback and playlists.
  [README on main](https://github.com/theRTima/OldSchool/blob/main/README.md)

This branch is the small player for the old phone: local library, album art, widgets, lock screen
player, volume keys, plus Subsonic/Navidrome servers, remote search and downloads. It uses the
platform `MediaPlayer` and does not have the modern engine, so without server transcoding it only
plays formats Android 2.3 decodes itself.

## Features

- album list from `/sdcard/Music`: one entry per folder with cover, name and track count (downloads land in `/sdcard/Music/OldSchool`);
  the MediaStore index plus a directory walk for files the index missed
- album list as a list or as a grid with big covers, 2, 3 or 4 per row (Settings)
- album screen: cover, artist, album name and year at the top, then the tracks of the album; tap a track to play the album from it
- all tracks: every track in the library, tap the header to sort by title, artist, album or length
- search: MENU, then Search; type to filter local tracks and search all saved servers at once
- servers: MENU, then Servers; add a Subsonic-compatible server (Navidrome, Gonic, Airsonic),
  test the connection and save it; tap a server to browse its albums and covers, open an album
  and play or queue its tracks like local ones. Streaming from Navidrome on a PC was tested on
  the phone below, with a FLAC-only library.
- remote playback and downloads: MP3/OGG/AAC/M4A/WAV streams play as they are, FLAC/other files
  are transcoded to MP3 by the server (192 kbps cap); "Download album" (MENU on an album) and
  "Download track" (long-press a track) save files to `/sdcard/Music/OldSchool/<artist> - <album>/`,
  skip files already there and rescan them into the local library. A FLAC library plays and
  downloads as MP3: the phone itself never decodes FLAC.
- queue: long-press a track for "Play next" or "Add to queue"; queued tracks play before the rest
  of the album or list; MENU, then Clear queue empties it
- resume: the last track and its position are saved; opening the app again restores them paused
- tags are read from the m4a atoms as UTF-8, so Russian titles and artists show correctly
- plays what Android 2.3 decodes: MP3, OGG Vorbis, WAV, AAC in M4A/MP4/3GP, AMR, MIDI
- now playing screen: album art, title and artist, seek bar, prev/play/next
- lock screen: the now playing screen opens over the keyguard with cover and controls
  when the screen wakes while a track is loaded; a notification with art and buttons while playing
- settings: album view, covers per row, lock screen player on/off, shuffle album, repeat off/all/one, volume buttons track skip, keep audio output alive, rescan library
- volume buttons: tap for a volume step, hold VOLUME_UP for the next track, hold VOLUME_DOWN for the previous one
- headset button: play/pause; playback pauses when the headphones are unplugged
- home screen widgets: 1x1 play/pause button, 4x1 now playing bar with prev/play/next, and a 4x2 player with cover, progress bar and controls

## On the phone

Tested on a TCT/Alcatel MTC 960 (Android 2.3.6, single-core ARMv6, 240x320, 207 MB RAM):

- a library of 551 tracks in 35 folders scanned in about 2.8 s; later starts loaded the cached
  library in about 0.3 s
- the app kept about 7 MB of Dalvik heap (16 MB limit); covers are capped at 3 MB in memory
- the APK is about 100 KB and contains no native libraries
- streaming from a Navidrome PC over local Wi-Fi worked on the phone, including a FLAC-only
  library (the server transcodes FLAC to MP3; the phone decodes MP3). Server add/test, album
  covers, remote search, queue, album/track downloads and server removal were exercised against
  a mock Subsonic server on an emulator.

## Audio and battery

- the platform `MediaPlayer` decodes the file as it is: no equalizer, no effects, no
  transcoding; a track fades in and out for about 200 ms at its edges, which keeps the
  track change from popping
- Subsonic uses plain HTTP with token+salt auth; Android 2.3 has no TLS 1.2, so use an
  `http://` server address on the local network (FLAC/ALAC/Opus are not decodable on 2.3 and
  are streamed/downloaded as MP3 transcodes)
- audio focus is taken with `AUDIOFOCUS_GAIN`; if focus is lost for a moment the track
  pauses and resumes after
- the partial wake lock is requested with `MediaPlayer.setWakeMode` and is held only while
  the player is started; `pause()`, `stop()` and `release()` drop it
- the seek bar updates once a second, and only while a track plays with the screen on
- the scan result is cached in `library.tsv`; covers load on one background thread and stay
  in memory

## Build

Needs Android SDK build-tools 36.0.0, `platforms/android-10/android.jar` and JDK 21. Works on macOS and Linux;
set `ANDROID_HOME` if the SDK is not in a default location.

```bash
./build.sh                 # -> OldSchool.apk
./test.sh                  # plain-Java tests: tags, sorting, JSON, Subsonic API and download naming
```

## Install

```bash
adb install -r OldSchool.apk
```

## Controls

- tap an album to open its tracks; tap a track to play the album from it
- MENU on the album list: switch list/grid view, open all tracks, open search, open servers, open now playing, open settings
- servers: add a server with Test & save; tap it to open albums; long-press a server to remove it
- remote album: tap a track to play the album; MENU has Refresh and Download album
- in the all tracks list: tap the header to change the sort; tap a track to play the library from it
- long-press a track in an album, the all tracks list or search results: Play next / Add to queue
- prev / play-pause / next on the now playing screen and in the notification
- drag the seek bar to seek
- on the lock screen player: Back returns to the lock screen
- hold VOLUME_UP / VOLUME_DOWN to skip to the next / previous track
- with the screen off: press VOLUME_UP twice for the next track, VOLUME_DOWN twice for the previous one; the volume goes back to where it was
- tap VOLUME_UP / VOLUME_DOWN for a normal volume step
