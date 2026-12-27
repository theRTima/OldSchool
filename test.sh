#!/bin/sh
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
OUT="$HERE/build/test"
mkdir -p "$OUT"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
JAR=$(ls "$SDK"/platforms/android-*/android.jar 2>/dev/null | tail -1)
if [ -z "$JAR" ]; then
    echo "no android.jar under $SDK" >&2
    exit 1
fi
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$JAR" \
    "$HERE/src/com/oldschool/player/Track.java" \
    "$HERE/src/com/oldschool/player/Album.java" \
    "$HERE/src/com/oldschool/player/Mp4Tags.java" \
    "$HERE/src/com/oldschool/player/MusicLibrary.java" \
    "$HERE/src/com/oldschool/player/Json.java" \
    "$HERE/src/com/oldschool/player/Server.java" \
    "$HERE/src/com/oldschool/player/Servers.java" \
    "$HERE/src/com/oldschool/player/RemoteAlbum.java" \
    "$HERE/src/com/oldschool/player/RemoteFiles.java" \
    "$HERE/src/com/oldschool/player/SubsonicClient.java" \
    "$HERE/test/TestMain.java"
java -cp "$OUT:$JAR" com.oldschool.player.TestMain
