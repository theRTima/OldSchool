package com.oldschool.player;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

public class KeepAlive {
    private static volatile boolean running;

    public static synchronized void start() {
        if (running) return;
        running = true;
        Thread t = new Thread(new Runnable() {
            public void run() {
                AudioTrack track = null;
                try {
                    int rate = 44100;
                    int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_CONFIGURATION_STEREO, AudioFormat.ENCODING_PCM_16BIT);
                    int size = Math.max(min, 4096);
                    track = new AudioTrack(AudioManager.STREAM_MUSIC, rate,
                            AudioFormat.CHANNEL_CONFIGURATION_STEREO, AudioFormat.ENCODING_PCM_16BIT,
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
        t.start();
    }

    public static void stop() {
        running = false;
    }
}
