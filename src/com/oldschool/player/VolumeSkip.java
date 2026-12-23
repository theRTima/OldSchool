package com.oldschool.player;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.PowerManager;
import android.os.SystemClock;

public class VolumeSkip {
    private static final String ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION";
    private static final String EXTRA_VOLUME_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE";
    private static final String EXTRA_VOLUME_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE";
    private static final String EXTRA_VOLUME_PREV = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE";
    private static final long DOUBLE_CLICK_MS = 700;

    private final PlayerService service;
    private final AudioManager audioManager;
    private long clickTime;
    private int clickDir;
    private int volumeBefore;
    private int ignoreValue = -1;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) {
            handle(intent);
        }
    };

    public VolumeSkip(PlayerService service, AudioManager audioManager) {
        this.service = service;
        this.audioManager = audioManager;
    }

    public void start() {
        service.registerReceiver(receiver, new IntentFilter(ACTION_VOLUME_CHANGED));
    }

    public void stop() {
        try {
            service.unregisterReceiver(receiver);
        } catch (Exception e) {
        }
    }

    public void reset() {
        clickDir = 0;
    }

    private void handle(Intent intent) {
        if (ignoreValue >= 0) {
            int v = intent.getIntExtra(EXTRA_VOLUME_VALUE, -1);
            int expected = ignoreValue;
            ignoreValue = -1;
            if (v == expected) return;
        }
        if (!Settings.volumeSkip(service)) return;
        if (!service.isPlaying()) return;
        if (intent.getIntExtra(EXTRA_VOLUME_STREAM, -1) != AudioManager.STREAM_MUSIC) return;
        PowerManager pm = (PowerManager) service.getSystemService(Context.POWER_SERVICE);
        if (pm != null && pm.isScreenOn()) return;
        int value = intent.getIntExtra(EXTRA_VOLUME_VALUE, -1);
        int prev = intent.getIntExtra(EXTRA_VOLUME_PREV, -1);
        if (value < 0 || prev < 0) return;
        int dir;
        if (value > prev) {
            dir = 1;
        } else if (value < prev) {
            dir = -1;
        } else if (value >= audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) {
            dir = 1;
        } else if (value == 0) {
            dir = -1;
        } else {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (clickDir == dir && now - clickTime <= DOUBLE_CLICK_MS) {
            int restore = volumeBefore;
            clickDir = 0;
            clickTime = 0;
            if (dir > 0) service.next();
            else service.prevTrack();
            if (restore >= 0) {
                ignoreValue = restore;
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, restore, 0);
                } catch (Exception e) {
                    ignoreValue = -1;
                }
            }
        } else {
            clickDir = dir;
            clickTime = now;
            volumeBefore = prev;
        }
    }
}
