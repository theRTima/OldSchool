package com.oldschool.player;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

public class KeepAlive {
    private static final int RATE = 44100;
    private static final int MIN_BUFFER = 4096;
    private static final int JOIN_MS = 200;

    private static volatile boolean running;
    private static Thread thread;

    public static synchronized void start() {
        if (running) return;
        running = true;
        thread = new Thread(new Runnable() {
            public void run() {
                AudioTrack track = null;
                try {
                    int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
                    int size = Math.max(min, MIN_BUFFER);
                    track = new AudioTrack(AudioManager.STREAM_MUSIC, RATE,
                            AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT,
                            size, AudioTrack.MODE_STREAM);
                    byte[] silence = new byte[1024];
                    track.play();
                    while (running) {
                        track.write(silence, 0, silence.length);
                    }
                } catch (Exception e) {
                } finally {
                    if (track != null) {
                        try { track.stop(); } catch (Exception e) { }
                        try { track.release(); } catch (Exception e) { }
                    }
                    running = false;
                }
            }
        });
        thread.start();
    }

    public static void stop() {
        running = false;
        Thread t = thread;
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(JOIN_MS);
            } catch (InterruptedException e) {
            }
        }
    }
}
