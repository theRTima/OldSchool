package com.oldschool.player;

import android.content.Context;
import android.content.SharedPreferences;

public class Settings {
    public static final int VIEW_LIST = 0;
    public static final int VIEW_GRID = 1;
    public static final int REPEAT_OFF = 0;
    public static final int REPEAT_ALL = 1;
    public static final int REPEAT_ONE = 2;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    public static int view(Context c) {
        return prefs(c).getInt("view", VIEW_GRID);
    }

    public static void setView(Context c, int v) {
        prefs(c).edit().putInt("view", v).apply();
    }

    public static int gridCols(Context c) {
        return prefs(c).getInt("grid_cols", 2);
    }

    public static void setGridCols(Context c, int n) {
        prefs(c).edit().putInt("grid_cols", n).apply();
    }

    public static boolean lockScreen(Context c) {
        return prefs(c).getBoolean("lockscreen", true);
    }

    public static void setLockScreen(Context c, boolean on) {
        prefs(c).edit().putBoolean("lockscreen", on).apply();
    }

    public static boolean shuffle(Context c) {
        return prefs(c).getBoolean("shuffle", false);
    }

    public static void setShuffle(Context c, boolean on) {
        prefs(c).edit().putBoolean("shuffle", on).apply();
    }

    public static boolean volumeSkip(Context c) {
        return prefs(c).getBoolean("volume_skip", true);
    }

    public static void setVolumeSkip(Context c, boolean on) {
        prefs(c).edit().putBoolean("volume_skip", on).apply();
    }

    public static int repeat(Context c) {
        return prefs(c).getInt("repeat", REPEAT_ALL);
    }

    public static void setRepeat(Context c, int mode) {
        prefs(c).edit().putInt("repeat", mode).apply();
    }

    public static boolean keepAlive(Context c) {
        return prefs(c).getBoolean("keep_alive", false);
    }

    public static void setKeepAlive(Context c, boolean on) {
        prefs(c).edit().putBoolean("keep_alive", on).apply();
    }

    public static int trackSort(Context c) {
        return prefs(c).getInt("track_sort", 0);
    }

    public static void setTrackSort(Context c, int mode) {
        prefs(c).edit().putInt("track_sort", mode).apply();
    }

    public static int streamQuality(Context c) {
        return prefs(c).getInt("stream_quality", RemoteFiles.QUALITY_MID);
    }

    public static void setStreamQuality(Context c, int quality) {
        prefs(c).edit().putInt("stream_quality", quality).apply();
    }

    public static int downloadQuality(Context c) {
        return prefs(c).getInt("download_quality", RemoteFiles.QUALITY_MID);
    }

    public static void setDownloadQuality(Context c, int quality) {
        prefs(c).edit().putInt("download_quality", quality).apply();
    }

    public static boolean hasSession(Context c) {
        return prefs(c).getString("session_path", null) != null;
    }

    public static String sessionPath(Context c) {
        return prefs(c).getString("session_path", null);
    }

    public static String sessionAlbum(Context c) {
        return prefs(c).getString("session_album", null);
    }

    public static boolean sessionAll(Context c) {
        return prefs(c).getBoolean("session_all", false);
    }

    public static String sessionQuery(Context c) {
        return prefs(c).getString("session_query", null);
    }

    public static int sessionIndex(Context c) {
        return prefs(c).getInt("session_index", 0);
    }

    public static int sessionPos(Context c) {
        return prefs(c).getInt("session_pos", 0);
    }

    public static void saveSession(Context c, String album, boolean all, String query, int index, String path, int pos) {
        prefs(c).edit()
                .putString("session_album", album)
                .putBoolean("session_all", all)
                .putString("session_query", query)
                .putInt("session_index", index)
                .putString("session_path", path)
                .putInt("session_pos", pos)
                .apply();
    }

    public static void clearSession(Context c) {
        prefs(c).edit()
                .remove("session_album")
                .remove("session_all")
                .remove("session_query")
                .remove("session_index")
                .remove("session_path")
                .remove("session_pos")
                .apply();
    }
}
