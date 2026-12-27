# OldSchool

Русская версия: [README.ru.md](README.ru.md)

Music player for old Android phones. It was written for a TCT/Alcatel MTC 960
running Android 2.3.6: a single ARMv6 core, a 240x320 screen, 207 MB of RAM.

The code is plain Java against the Android SDK, no Gradle and no AndroidX. The APK is about 100 KB.

## Features

- album list from `/sdcard/Music`: one entry per folder with cover, name and track count (downloads land in `/sdcard/Music/OldSchool`);
  the MediaStore index plus a directory walk for files the index missed
- album list as a list or as a grid with big covers, 2, 3 or 4 per row (Settings)
- album screen: cover, artist, album name and year at the top, then the tracks of the album; tap a track to play the album from it
- all tracks: every track in the library, tap the header to sort by title, artist, album or length
- search: MENU, then Search; type to filter local tracks and search all saved servers at once
- servers: MENU, then Servers; add a Subsonic-compatible server (Navidrome, Gonic, Airsonic),
  test the connection and save it; tap a server to browse its albums and covers, open an album
  and play or queue its tracks like local ones
- remote playback and downloads: MP3/OGG/AAC/M4A/WAV streams play as they are, FLAC/other files
  are transcoded to MP3 by the server; "Download album" (MENU on an album) and "Download track"
  (long-press a track) save files to `/sdcard/Music/OldSchool/<artist> - <album>/`, skip files
  already there and rescan them into the local library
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

## Project layout

- `src/com/oldschool/player/MainActivity.java`: album list, list and grid views
- `src/com/oldschool/player/AlbumActivity.java`: tracks of one album
- `src/com/oldschool/player/TracksActivity.java`: all tracks list with sorting
- `src/com/oldschool/player/SearchActivity.java`: search screen
- `src/com/oldschool/player/TrackAdapter.java`: shared track list adapter
- `src/com/oldschool/player/VolumeSkip.java`: screen-off volume double-press skip
- `src/com/oldschool/player/KeepAlive.java`: optional silent track that keeps the audio output open
- `src/com/oldschool/player/Widgets.java`: home screen widget updates
- `src/com/oldschool/player/NowPlayingActivity.java`: now playing screen and lock screen player
- `src/com/oldschool/player/PlayerService.java`: MediaPlayer service, notification, lock screen trigger
- `src/com/oldschool/player/Settings.java`: settings storage
- `src/com/oldschool/player/SettingsActivity.java`: settings screen
- `src/com/oldschool/player/PlayerActivity.java`: volume key long-press handling
- `src/com/oldschool/player/MusicLibrary.java`: MediaStore scan, directory walk, scan cache, albums
- `src/com/oldschool/player/Mp4Tags.java`: m4a tag reader
- `src/com/oldschool/player/AlbumArt.java`: album art lookup and memory cache
- `src/com/oldschool/player/Covers.java`: album cover loader and memory cache
- `src/com/oldschool/player/Album.java`: album model
- `src/com/oldschool/player/MediaButtonReceiver.java`: headset media button receiver
- `src/com/oldschool/player/Bg.java`: one background worker for scans and art
- `src/com/oldschool/player/Track.java`: track model (local and remote)
- `src/com/oldschool/player/Json.java`, `Server.java`, `Servers.java`, `RemoteAlbum.java`, `RemoteFiles.java`, `SubsonicClient.java`: Subsonic API, saved servers, remote models and download naming helpers
- `src/com/oldschool/player/ServersActivity.java`, `ServerFormActivity.java`: server list and add/test form
- `src/com/oldschool/player/RemoteAlbumsActivity.java`, `RemoteAlbumActivity.java`, `Downloads.java`, `RemoteCovers.java`: remote albums, tracks, covers and downloads
- `res/layout/`: activity_main, activity_album, activity_search, activity_settings, activity_servers, activity_server_form, activity_remote_albums, activity_remote_album, row_album, row_header, grid_album, row_track, now_playing, notif_player, widget_toggle, widget_now_playing, widget_player
