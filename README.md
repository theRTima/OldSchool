<p align="center">
  <a href="README.ru.md"><b>🇷🇺 Русская версия</b></a>
</p>

<h1 align="left">
  <img src="assets/logo.svg" alt="OldSchool logo" width="56" height="56" align="middle" />
  OldSchool
</h1>

Music player for old Android phones, written for the TCT/Alcatel MTC 960 running Android 2.3.6.

The repository has two branches:

- `legacy_android` (this one): a small plain-Java player for Android 2.3.6 (API 10), no Gradle or
  AndroidX, APK about 100 KB.
- `main`: the modern player for Android 8.0 and newer, with its own decoding engine, equalizer and
  DSP, USB DAC support, DSD, gapless playback and playlists.
  [README on main](https://github.com/theRTima/OldSchool/blob/main/README.md)

This branch keeps the basics for the old phone: local library, album art, widgets, lock screen
player and volume keys, plus Subsonic/Navidrome servers, server search and downloads. It plays
through Android's `MediaPlayer`, so it only handles the formats Android 2.3 knows.

## Download

- Modern app (Android 8.0 and newer): [OldSchool-debug.apk](https://github.com/theRTima/OldSchool/releases/download/latest/OldSchool-debug.apk)
- Legacy app (Android 2.3.6): [OldSchool.apk](https://github.com/theRTima/OldSchool/releases/download/legacy-latest/OldSchool.apk)

## Features

- album list from `/sdcard/Music`: one entry per folder with cover, name and track count;
  downloads go to `/sdcard/Music/OldSchool`
- album list as a list or as a grid with big covers, 2, 3 or 4 per row (Settings)
- album screen: cover, artist, album name and year at the top, then the tracks; tap a track to
  play the album from it
- all tracks: the whole library, tap the header to sort by title, artist, album or length
- search: MENU, then Search; type to filter local tracks and search all saved servers at once
- servers and downloads: MENU, then Servers; add a Subsonic server (Navidrome, Gonic, Airsonic),
  test the connection and save it. Tap a server to browse albums and covers, then play or queue
  its tracks like local ones. "Download album" (MENU in a remote album) and "Download track"
  (long-press a track) save files to `/sdcard/Music/OldSchool/<artist> - <album>/`, skip files
  already there and add them to the local library. Settings → Server streaming and Downloads
  choose the quality: Native (original file, highest quality), Mid (MP3 192 kbps, default) or
  Fastest (MP3 96 kbps). Android 2.3 cannot decode FLAC or Opus itself, so Native FLAC/Opus
  won't play on the phone, while Mid and Fastest play; Native downloads keep the original
  extension. Use a plain `http://` address on your network: Android 2.3 has no TLS 1.2.
- queue: long-press a track for "Play next" or "Add to queue"; queued tracks play before the rest
  of the album or list; MENU, then Clear queue empties it
- resume: the last track and its position are saved; opening the app again restores them paused
- m4a tags, including Cyrillic, are read correctly
- plays MP3, OGG Vorbis, WAV, AAC in M4A/MP4/3GP, AMR and MIDI
- now playing screen: album art, title and artist, seek bar, prev/play/next
- lock screen: the now playing screen opens over the keyguard with cover and controls
  when the screen wakes while a track is loaded; a notification with art and buttons while playing
- settings: album view, covers per row, lock screen player on/off, shuffle album, repeat off/all/one, volume buttons track skip, keep audio output alive, server streaming quality, download quality, rescan library
- volume buttons: tap for a volume step, hold VOLUME_UP for the next track, hold VOLUME_DOWN for the previous one
- headset button: play/pause; playback pauses when the headphones are unplugged
- home screen widgets: 1x1 play/pause button, 4x1 now playing bar with prev/play/next, and a 4x2 player with cover, progress bar and controls

## On the phone

Tested on the TCT/Alcatel MTC 960 (Android 2.3.6, single-core ARMv6, 240x320, 207 MB RAM):

- a library of 551 tracks in 35 folders scanned in about 2.8 s; later starts loaded the saved
  list in about 0.3 s
- the app used about 7 MB of memory; cover cache is limited to 3 MB
- the APK is about 100 KB
- streaming from Navidrome on a PC over local Wi-Fi worked on the phone, including a FLAC-only
  library with the default Mid quality. The other server features (adding a server, covers,
  search, queue, downloads and removal) were tested against a mock Subsonic server on an
  emulator.

## Playback and battery

- local files play through the system `MediaPlayer` with no equalizer or effects; a track fades
  in and out for about 200 ms so track changes do not pop
- playback pauses when another app takes over the sound or headphones are unplugged, and resumes
  after a short interruption
- the CPU stays awake only while a track plays
- the seek bar updates once a second while the screen is on
- the library list is cached, so later starts are quicker; covers load in the background and stay in memory

## Build

Needs Android SDK build-tools 36.0.0, `platforms/android-10/android.jar` and JDK 21. Works on macOS and Linux;
set `ANDROID_HOME` if the SDK is not in a default location.

```bash
./build.sh                 # -> OldSchool.apk
./test.sh                  # plain-Java tests: tags, sorting, JSON, Subsonic API and download naming
```

The APK is signed with a key kept outside the repository. Local builds read
`~/Library/Application Support/OldSchool/signing/legacy-signing.properties` (or the `LEGACY_KEYSTORE`,
`LEGACY_STORE_PASSWORD`, `LEGACY_KEY_ALIAS` and `LEGACY_KEY_PASSWORD` environment variables); CI
decodes the same keystore from encrypted repository secrets. Never commit a keystore or its
passwords: builds signed with different keys cannot update each other, so changing the key requires
one uninstall.

Every push to `legacy_android` runs the tests, builds the APK and updates the `legacy-latest`
release used by the download link above.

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
