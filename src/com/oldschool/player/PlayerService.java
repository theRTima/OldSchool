package com.oldschool.player;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.Collections;

public class PlayerService extends Service {
    public static final String TAG = "OldSchool";
    public static final String ACTION_STATE = "com.oldschool.player.STATE_CHANGED";
    public static final String ACTION_PLAY = "com.oldschool.player.PLAY";
    public static final String ACTION_TOGGLE = "com.oldschool.player.TOGGLE";
    public static final String ACTION_NEXT = "com.oldschool.player.NEXT";
    public static final String ACTION_PREV = "com.oldschool.player.PREV";
    public static final String ACTION_STOP = "com.oldschool.player.STOP";
    public static final String EXTRA_INDEX = "index";
    public static final String EXTRA_ALBUM = "album";
    public static final String EXTRA_ALL = "all";

    private static final int NOTIF_ID = 1;

    private static PlayerService instance;

    private MediaPlayer player;
    private final ArrayList<Track> playlist = new ArrayList<Track>();
    private int index = -1;
    private boolean playing = false;
    private boolean prepared = false;
    private boolean resumeOnFocus = false;
    private boolean autoStart = true;
    private int errorCount;
    private AudioManager audioManager;
    private Track artRequested;

    public static PlayerService get() {
        return instance;
    }

    private final AudioManager.OnAudioFocusChangeListener focusListener = new AudioManager.OnAudioFocusChangeListener() {
        public void onAudioFocusChange(int focusChange) {
            if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
                pause();
            } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                if (playing) {
                    resumeOnFocus = true;
                    pause();
                }
            } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
                if (resumeOnFocus) {
                    resumeOnFocus = false;
                    start();
                }
            }
        }
    };

    private final Handler handler = new Handler();

    private ComponentName mediaButton;

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) {
            if (playing) pause();
        }
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                volumeClickDir = 0;
                handler.removeCallbacks(showLockScreen);
                handler.postDelayed(showLockScreen, 400);
            }
        }
    };

    private static final String ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION";
    private static final String EXTRA_VOLUME_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE";
    private static final String EXTRA_VOLUME_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE";
    private static final String EXTRA_VOLUME_PREV = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE";

    private long volumeClickTime;
    private int volumeClickDir;
    private int volumeBefore;
    private int ignoreVolumeValue = -1;

    private final BroadcastReceiver volumeReceiver = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) {
            if (ignoreVolumeValue >= 0) {
                int v = intent.getIntExtra(EXTRA_VOLUME_VALUE, -1);
                int expected = ignoreVolumeValue;
                ignoreVolumeValue = -1;
                if (v == expected) return;
            }
            if (!Settings.volumeSkip(PlayerService.this)) return;
            if (!playing) return;
            if (intent.getIntExtra(EXTRA_VOLUME_STREAM, -1) != AudioManager.STREAM_MUSIC) return;
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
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
            if (volumeClickDir == dir && now - volumeClickTime <= 700) {
                int restore = volumeBefore;
                volumeClickDir = 0;
                volumeClickTime = 0;
                if (dir > 0) next();
                else prevTrack();
                if (restore >= 0) {
                    ignoreVolumeValue = restore;
                    try {
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, restore, 0);
                    } catch (Exception e) {
                        ignoreVolumeValue = -1;
                    }
                }
            } else {
                volumeClickDir = dir;
                volumeClickTime = now;
                volumeBefore = prev;
            }
        }
    };

    private final Runnable showLockScreen = new Runnable() {
        public void run() {
            if (!Settings.lockScreen(PlayerService.this)) return;
            if (index < 0 || playlist.isEmpty()) return;
            KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            if (km == null || !km.inKeyguardRestrictedInputMode()) return;
            Intent np = new Intent(PlayerService.this, NowPlayingActivity.class);
            np.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
            np.putExtra(NowPlayingActivity.EXTRA_LOCKSCREEN, true);
            startActivity(np);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        mediaButton = new ComponentName(this, MediaButtonReceiver.class);
        registerReceiver(screenReceiver, new IntentFilter(Intent.ACTION_SCREEN_ON));
        registerReceiver(noisyReceiver, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        registerReceiver(volumeReceiver, new IntentFilter(ACTION_VOLUME_CHANGED));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String a = intent.getAction();
            if (ACTION_PLAY.equals(a)) {
                String albumPath = intent.getStringExtra(EXTRA_ALBUM);
                if (albumPath != null) {
                    playAlbum(albumPath, intent.getIntExtra(EXTRA_INDEX, 0));
                } else if (intent.getBooleanExtra(EXTRA_ALL, false)) {
                    playAll(intent.getIntExtra(EXTRA_INDEX, 0));
                } else {
                    playAt(intent.getIntExtra(EXTRA_INDEX, 0));
                }
            } else if (ACTION_TOGGLE.equals(a)) {
                toggle();
            } else if (ACTION_NEXT.equals(a)) {
                next();
            } else if (ACTION_PREV.equals(a)) {
                prev();
            } else if (ACTION_STOP.equals(a)) {
                stop();
            }
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(showLockScreen);
        handler.removeCallbacks(widgetTick);
        KeepAlive.stop();
        releasePlayer();
        if (audioManager != null) audioManager.abandonAudioFocus(focusListener);
        try {
            unregisterReceiver(screenReceiver);
            unregisterReceiver(noisyReceiver);
            unregisterReceiver(volumeReceiver);
        } catch (Exception e) {

        }
        if (audioManager != null) audioManager.unregisterMediaButtonEventReceiver(mediaButton);
        instance = null;
        Widgets.updateAll(this);
        super.onDestroy();
    }

    public boolean isPlaying() { return playing; }
    public Track getTrack() { return (index >= 0 && index < playlist.size()) ? playlist.get(index) : null; }

    public int getPosition() {
        try {
            return (player != null && prepared) ? player.getCurrentPosition() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    public int getDuration() {
        try {
            if (player != null && prepared) {
                int d = player.getDuration();
                if (d > 0) return d;
            }
        } catch (Exception e) {

        }
        Track t = getTrack();
        return t != null ? (int) t.duration : 0;
    }

    public void playAlbum(String albumPath, int index) {
        ArrayList<Album> albums = MusicLibrary.albumsCached();
        if (albums == null) albums = MusicLibrary.albums(this);
        for (int i = 0; i < albums.size(); i++) {
            if (albums.get(i).path.equals(albumPath)) {
                playlist.clear();
                playlist.addAll(albums.get(i).tracks);
                playAt(arrange(index));
                return;
            }
        }
        playAt(index);
    }

    public void playAll(int index) {
        ArrayList<Track> lib = MusicLibrary.cached();
        if (lib == null) {
            final int i = index;
            Bg.run(new Runnable() {
                public void run() {
                    MusicLibrary.get(getApplicationContext());
                    handler.post(new Runnable() {
                        public void run() {
                            playAll(i);
                        }
                    });
                }
            });
            return;
        }
        playlist.clear();
        playlist.addAll(MusicLibrary.sortedBy(lib, Settings.trackSort(this)));
        playAt(arrange(index));
    }

    private int arrange(int index) {
        if (!Settings.shuffle(this) || playlist.size() <= 1) return index;
        Track picked = (index >= 0 && index < playlist.size()) ? playlist.get(index) : null;
        Collections.shuffle(playlist);
        if (picked != null) {
            int pos = playlist.indexOf(picked);
            if (pos > 0) Collections.swap(playlist, 0, pos);
        }
        return 0;
    }

    public void playAt(final int i) {
        if (playlist.isEmpty()) {
            ArrayList<Track> lib = MusicLibrary.cached();
            if (lib == null) {
                Bg.run(new Runnable() {
                    public void run() {
                        MusicLibrary.get(getApplicationContext());
                        handler.post(new Runnable() {
                            public void run() {
                                playAt(i);
                            }
                        });
                    }
                });
                return;
            }
            playlist.addAll(lib);
        }
        if (playlist.isEmpty()) return;
        int idx = i;
        if (idx < 0) idx = 0;
        if (idx >= playlist.size()) idx = 0;
        index = idx;
        releasePlayer();
        player = new MediaPlayer();
        player.setAudioStreamType(AudioManager.STREAM_MUSIC);
        player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        try {
            Log.i(TAG, "play " + playlist.get(idx).path);
            player.setDataSource(playlist.get(idx).path);
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer mp) {
                    prepared = true;
                    errorCount = 0;
                    if (autoStart) {
                        try { mp.setVolume(0f, 0f); } catch (Exception e) { }
                        start();
                        fadeIn(mp);
                        scheduleFadeOut(mp);
                    } else {
                        autoStart = true;
                        playing = false;
                        try { mp.setVolume(1f, 1f); } catch (Exception e) { }
                        updateNotification();
                        notifyState();
                    }
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) {
                    int rep = Settings.repeat(PlayerService.this);
                    if (rep == Settings.REPEAT_ONE) {
                        try { mp.setVolume(0f, 0f); } catch (Exception e) { }
                        seekTo(0);
                        start();
                        fadeIn(mp);
                        scheduleFadeOut(mp);
                    } else if (rep == Settings.REPEAT_OFF && index >= playlist.size() - 1) {
                        autoStart = false;
                        playAt(0);
                    } else {
                        next();
                    }
                }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    Log.w(TAG, "MediaPlayer error " + what + "/" + extra + " " + (getTrack() != null ? getTrack().path : ""));
                    errorCount++;
                    if (errorCount >= playlist.size()) {
                        errorCount = 0;
                        pause();
                        return true;
                    }
                    next();
                    return true;
                }
            });
            player.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "cannot play " + playlist.get(idx).path, e);
            next();
        }
    }

    public void start() {
        if (player == null || !prepared) return;
        if (audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            return;
        }
        try {
            player.start();
            playing = true;
            audioManager.registerMediaButtonEventReceiver(mediaButton);
        } catch (Exception e) {
            Log.w(TAG, "start failed", e);
        }
        if (playing && Settings.keepAlive(this)) KeepAlive.start();
        handler.removeCallbacks(widgetTick);
        if (Widgets.hasAny(this)) handler.postDelayed(widgetTick, 5000);
        updateNotification();
        notifyState();
    }

    public void pause() {
        if (player != null && playing) {
            try {
                player.pause();
            } catch (Exception e) {

            }
        }
        playing = false;
        handler.removeCallbacks(widgetTick);
        KeepAlive.stop();
        updateNotification();
        notifyState();
    }

    private final Runnable widgetTick = new Runnable() {
        public void run() {
            if (!playing) return;
            Widgets.updateProgress(getApplicationContext());
            handler.postDelayed(this, 5000);
        }
    };

    public void onMediaButton(int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_HEADSETHOOK || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            toggle();
        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) {
            next();
        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            prev();
        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_STOP) {
            pause();
        }
    }

    public void toggle() {
        if (playing) {
            pause();
        } else if (player != null) {
            start();
        } else {
            playAt(index < 0 ? 0 : index);
        }
    }

    public void next() {
        if (playlist.isEmpty()) return;
        playAt((index + 1) % playlist.size());
    }

    public void prev() {
        if (playlist.isEmpty()) return;
        if (getPosition() > 3000) {
            seekTo(0);
        } else {
            playAt((index - 1 + playlist.size()) % playlist.size());
        }
    }

    public void prevTrack() {
        if (playlist.isEmpty()) return;
        playAt((index - 1 + playlist.size()) % playlist.size());
    }

    public void seekTo(int ms) {
        if (player != null && prepared) {
            try {
                player.seekTo(ms);
            } catch (Exception e) {

            }
        }
    }

    private void fadeIn(final MediaPlayer mp) {
        fade(mp, 0f, 1f, 6, 30);
    }

    private void fade(final MediaPlayer mp, final float from, final float to, int steps, int stepMs) {
        for (int i = 1; i <= steps; i++) {
            final float v = from + (to - from) * i / steps;
            handler.postDelayed(new Runnable() {
                public void run() {
                    if (player != mp) return;
                    try {
                        mp.setVolume(v, v);
                    } catch (Exception e) {
                    }
                }
            }, i * stepMs);
        }
    }

    private void scheduleFadeOut(final MediaPlayer mp) {
        int d;
        try {
            d = mp.getDuration();
        } catch (Exception e) {
            return;
        }
        if (d < 1200) return;
        handler.postDelayed(new Runnable() {
            public void run() {
                if (player != mp || !playing) return;
                fade(mp, 1f, 0f, 5, 60);
            }
        }, d - 300);
    }

    public void stop() {
        pause();
        releasePlayer();
        stopForeground(true);
        stopSelf();
    }

    private void releasePlayer() {
        prepared = false;
        playing = false;
        if (player != null) {
            try {
                player.release();
            } catch (Exception e) {

            }
            player = null;
        }
    }

    private void updateNotification() {
        Track t = getTrack();
        if (t == null) return;
        RemoteViews rv = new RemoteViews(getPackageName(), R.layout.notif_player);
        rv.setTextViewText(R.id.notif_title, t.name());
        rv.setTextViewText(R.id.notif_artist, t.artistName());
        rv.setImageViewResource(R.id.notif_play,
                playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        rv.setOnClickPendingIntent(R.id.notif_prev, servicePending(ACTION_PREV, 1));
        rv.setOnClickPendingIntent(R.id.notif_play, servicePending(ACTION_TOGGLE, 2));
        rv.setOnClickPendingIntent(R.id.notif_next, servicePending(ACTION_NEXT, 3));
        Bitmap b = AlbumArt.peek(t);
        if (b != null) {
            rv.setImageViewBitmap(R.id.notif_art, AlbumArt.thumb(t, 48));
        } else {
            rv.setImageViewResource(R.id.notif_art, android.R.drawable.ic_media_play);
            if (artRequested != t) {
                artRequested = t;
                loadArtForNotification(t);
            }
        }
        Intent open = new Intent(this, NowPlayingActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification(android.R.drawable.ic_media_play, t.name(), System.currentTimeMillis());
        n.contentView = rv;
        n.contentIntent = pi;
        n.flags |= Notification.FLAG_ONGOING_EVENT | Notification.FLAG_NO_CLEAR;
        startForeground(NOTIF_ID, n);
        Widgets.updateAll(this);
    }

    private PendingIntent servicePending(String action, int req) {
        Intent i = new Intent(this, PlayerService.class);
        i.setAction(action);
        return PendingIntent.getService(this, req, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void loadArtForNotification(final Track t) {
        AlbumArt.fetch(this, t, handler, new Runnable() {
            public void run() {
                if (getTrack() == t) updateNotification();
            }
        });
    }

    private void notifyState() {
        sendBroadcast(new Intent(ACTION_STATE));
    }
}
