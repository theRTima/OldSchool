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
        prefs(c).edit().putInt("view", v).commit();
    }

    public static int gridCols(Context c) {
        return prefs(c).getInt("grid_cols", 2);
    }

    public static void setGridCols(Context c, int n) {
        prefs(c).edit().putInt("grid_cols", n).commit();
    }

    public static boolean lockScreen(Context c) {
        return prefs(c).getBoolean("lockscreen", true);
    }

    public static void setLockScreen(Context c, boolean on) {
        prefs(c).edit().putBoolean("lockscreen", on).commit();
    }

    public static boolean shuffle(Context c) {
        return prefs(c).getBoolean("shuffle", false);
    }

    public static void setShuffle(Context c, boolean on) {
        prefs(c).edit().putBoolean("shuffle", on).commit();
    }

    public static boolean volumeSkip(Context c) {
        return prefs(c).getBoolean("volume_skip", true);
    }

    public static void setVolumeSkip(Context c, boolean on) {
        prefs(c).edit().putBoolean("volume_skip", on).commit();
    }

    public static int repeat(Context c) {
        return prefs(c).getInt("repeat", REPEAT_ALL);
    }

    public static void setRepeat(Context c, int mode) {
        prefs(c).edit().putInt("repeat", mode).commit();
    }

    public static boolean keepAlive(Context c) {
        return prefs(c).getBoolean("keep_alive", false);
    }

    public static void setKeepAlive(Context c, boolean on) {
        prefs(c).edit().putBoolean("keep_alive", on).commit();
    }

    public static int trackSort(Context c) {
        return prefs(c).getInt("track_sort", 0);
    }

    public static void setTrackSort(Context c, int mode) {
        prefs(c).edit().putInt("track_sort", mode).commit();
    }
}
