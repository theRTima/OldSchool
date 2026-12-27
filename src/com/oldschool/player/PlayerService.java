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
import android.util.Log;
import android.view.KeyEvent;
import android.widget.RemoteViews;
import android.widget.Toast;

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
    public static final String ACTION_ENQUEUE = "com.oldschool.player.ENQUEUE";
    public static final String ACTION_RESTORE = "com.oldschool.player.RESTORE";
    public static final String EXTRA_INDEX = "index";
    public static final String EXTRA_ALBUM = "album";
    public static final String EXTRA_ALL = "all";
    public static final String EXTRA_QUERY = "query";
    public static final String EXTRA_PATH = "path";
    public static final String EXTRA_NEXT = "next";
    public static final String EXTRA_TRACKS = "tracks";

    private static final int NOTIF_ID = 1;

    private static final int LOCK_DELAY_MS = 400;
    private static final long DOUBLE_CLICK_MS = 700;
    private static final int WIDGET_TICK_MS = 5000;
    private static final int RESTART_MS = 3000;
    private static final int FADE_IN_STEPS = 6;
    private static final int FADE_IN_STEP_MS = 30;
    private static final int FADE_OUT_STEPS = 5;
    private static final int FADE_OUT_STEP_MS = 60;
    private static final int FADE_OUT_LEAD_MS = 300;
    private static final int MIN_FADE_DURATION_MS = 1200;

    private static PlayerService instance;

    private MediaPlayer player;
    private final ArrayList<Track> playlist = new ArrayList<Track>();
    private final ArrayList<Track> queue = new ArrayList<Track>();
    private int index = -1;
    private boolean playing = false;
    private boolean prepared = false;
    private boolean resumeOnFocus = false;
    private boolean autoStart = true;
    private int pendingSeek = -1;
    private int errorCount;
    private AudioManager audioManager;
    private Track artRequested;
    private String srcAlbum;
    private boolean srcAll;
    private String srcQuery;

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
    private VolumeSkip volumeSkip;

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) {
            if (playing) pause();
        }
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                if (volumeSkip != null) volumeSkip.reset();
                handler.removeCallbacks(showLockScreen);
                handler.postDelayed(showLockScreen, LOCK_DELAY_MS);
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
        volumeSkip = new VolumeSkip(this, audioManager);
        volumeSkip.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String a = intent.getAction();
            if (ACTION_PLAY.equals(a)) {
                String albumPath = intent.getStringExtra(EXTRA_ALBUM);
                String query = intent.getStringExtra(EXTRA_QUERY);
                if (intent.hasExtra(EXTRA_TRACKS)) {
                    java.io.Serializable extra = intent.getSerializableExtra(EXTRA_TRACKS);
                    if (extra instanceof ArrayList) playTracks(castTracks(extra), intent.getIntExtra(EXTRA_INDEX, 0));
                } else if (albumPath != null) {
                    playAlbum(albumPath, intent.getIntExtra(EXTRA_INDEX, 0));
                } else if (query != null) {
                    playSearch(query, intent.getIntExtra(EXTRA_INDEX, 0));
                } else if (intent.getBooleanExtra(EXTRA_ALL, false)) {
                    playAll(intent.getIntExtra(EXTRA_INDEX, 0));
                } else {
                    playAt(intent.getIntExtra(EXTRA_INDEX, 0));
                }
            } else if (ACTION_ENQUEUE.equals(a)) {
                boolean next = intent.getBooleanExtra(EXTRA_NEXT, false);
                java.io.Serializable extra = intent.getSerializableExtra(EXTRA_TRACKS);
                if (extra instanceof Track) enqueueTrack((Track) extra, next);
                else enqueue(intent.getStringExtra(EXTRA_PATH), next);
            } else if (ACTION_RESTORE.equals(a)) {
                restore();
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
            if (volumeSkip != null) volumeSkip.stop();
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

    public void playAlbum(final String albumPath, final int index) {
        ArrayList<Album> albums = MusicLibrary.albumsCached();
        if (albums == null) {
            Bg.run(new Runnable() {
                public void run() {
                    MusicLibrary.albums(getApplicationContext());
                    handler.post(new Runnable() {
                        public void run() {
                            playAlbum(albumPath, index);
                        }
                    });
                }
            });
            return;
        }
        for (int i = 0; i < albums.size(); i++) {
            if (albums.get(i).path.equals(albumPath)) {
                srcAlbum = albumPath;
                srcAll = false;
                srcQuery = null;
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
        srcAlbum = null;
        srcAll = true;
        srcQuery = null;
        playlist.clear();
        playlist.addAll(MusicLibrary.sortedBy(lib, Settings.trackSort(this)));
        playAt(arrange(index));
    }

    @SuppressWarnings("unchecked")
    private static ArrayList<Track> castTracks(java.io.Serializable s) {
        return (ArrayList<Track>) s;
    }

    public void playTracks(ArrayList<Track> tracks, int index) {
        if (tracks == null || tracks.isEmpty()) return;
        srcAlbum = null;
        srcAll = false;
        srcQuery = null;
        Settings.clearSession(this);
        playlist.clear();
        playlist.addAll(tracks);
        playAt(arrange(index));
    }

    public void playSearch(final String query, final int index) {
        ArrayList<Track> lib = MusicLibrary.cached();
        if (lib == null) {
            Bg.run(new Runnable() {
                public void run() {
                    MusicLibrary.get(getApplicationContext());
                    handler.post(new Runnable() {
                        public void run() {
                            playSearch(query, index);
                        }
                    });
                }
            });
            return;
        }
        srcAlbum = null;
        srcAll = false;
        srcQuery = query;
        playlist.clear();
        playlist.addAll(MusicLibrary.search(lib, query));
        if (playlist.isEmpty()) return;
        playAt(arrange(index));
    }

    public void enqueue(String path, boolean next) {
        Track t = findTrack(path);
        if (t == null) return;
        if (next) queue.add(0, t);
        else queue.add(t);
        notifyState();
    }

    private void enqueueTrack(Track t, boolean next) {
        if (t == null) return;
        if (next) queue.add(0, t);
        else queue.add(t);
        notifyState();
    }

    public int queueSize() {
        return queue.size();
    }

    public void clearQueue() {
        queue.clear();
        notifyState();
    }

    private Track findTrack(String path) {
        if (path == null) return null;
        for (int i = 0; i < playlist.size(); i++) {
            if (playlist.get(i).path.equals(path)) return playlist.get(i);
        }
        ArrayList<Track> lib = MusicLibrary.cached();
        if (lib != null) {
            for (int i = 0; i < lib.size(); i++) {
                if (lib.get(i).path.equals(path)) return lib.get(i);
            }
        }
        return null;
    }

    private boolean playQueued() {
        if (queue.isEmpty()) return false;
        Track t = queue.remove(0);
        if (index + 1 <= playlist.size()) playlist.add(index + 1, t);
        else playlist.add(t);
        playAt(index + 1);
        return true;
    }

    public void restore() {
        if (player != null || !playlist.isEmpty()) return;
        final String album = Settings.sessionAlbum(this);
        final boolean all = Settings.sessionAll(this);
        final String query = Settings.sessionQuery(this);
        if (album == null && !all && query == null) return;
        boolean ready = album != null ? MusicLibrary.albumsCached() != null : MusicLibrary.cached() != null;
        if (!ready) {
            Bg.run(new Runnable() {
                public void run() {
                    MusicLibrary.get(getApplicationContext());
                    MusicLibrary.albums(getApplicationContext());
                    handler.post(new Runnable() {
                        public void run() {
                            restore();
                        }
                    });
                }
            });
            return;
        }
        srcAlbum = album;
        srcAll = all;
        srcQuery = query;
        pendingSeek = Settings.sessionPos(this);
        if (album != null) {
            ArrayList<Album> albums = MusicLibrary.albumsCached();
            for (int i = 0; i < albums.size(); i++) {
                if (albums.get(i).path.equals(album)) {
                    playlist.addAll(albums.get(i).tracks);
                    break;
                }
            }
        } else if (all) {
            playlist.addAll(MusicLibrary.sortedBy(MusicLibrary.cached(), Settings.trackSort(this)));
        } else {
            playlist.addAll(MusicLibrary.search(MusicLibrary.cached(), query));
        }
        if (playlist.isEmpty()) return;
        autoStart = false;
        playAt(Settings.sessionIndex(this));
    }

    private void saveSession() {
        Track t = getTrack();
        if (t == null || t.isRemote()) return;
        Settings.saveSession(this, srcAlbum, srcAll, srcQuery, index, t.path, getPosition());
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
        final Track track = playlist.get(idx);
        releasePlayer();
        String source = track.path;
        if (track.isRemote()) {
            Server srv = Servers.find(this, track.server);
            if (srv == null) {
                Log.w(TAG, "missing server for remote track " + track.remoteId);
                Toast.makeText(this, R.string.server_not_found, Toast.LENGTH_SHORT).show();
                errorCount++;
                if (errorCount >= playlist.size()) {
                    errorCount = 0;
                    pause();
                } else {
                    next();
                }
                return;
            }
            source = new SubsonicClient(srv).streamUrl(track.remoteId, Settings.streamQuality(this));
            Log.i(TAG, "play remote " + (srv.name.length() > 0 ? srv.name : srv.url) + " " + track.remoteId);
        }
        player = new MediaPlayer();
        player.setAudioStreamType(AudioManager.STREAM_MUSIC);
        player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        try {
            if (!track.isRemote()) Log.i(TAG, "play " + track.path);
            player.setDataSource(source);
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
                        if (pendingSeek > 0) {
                            try { mp.seekTo(pendingSeek); } catch (Exception e) { }
                        }
                        pendingSeek = -1;
                        updateNotification();
                        notifyState();
                    }
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) {
                    if (playQueued()) return;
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
            Log.w(TAG, "cannot play " + (track.isRemote() ? "remote " + track.remoteId : track.path), e);
            errorCount++;
            if (errorCount >= playlist.size()) {
                errorCount = 0;
                pause();
            } else {
                next();
            }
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
        if (Widgets.hasAny(this)) handler.postDelayed(widgetTick, WIDGET_TICK_MS);
        updateNotification();
        saveSession();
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
        saveSession();
        notifyState();
    }

    private final Runnable widgetTick = new Runnable() {
        public void run() {
            if (!playing) return;
            Widgets.updateProgress(getApplicationContext());
            handler.postDelayed(this, WIDGET_TICK_MS);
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
        if (getPosition() > RESTART_MS) {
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
        fade(mp, 0f, 1f, FADE_IN_STEPS, FADE_IN_STEP_MS);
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
        if (d < MIN_FADE_DURATION_MS) return;
        handler.postDelayed(new Runnable() {
            public void run() {
                if (player != mp || !playing) return;
                fade(mp, 1f, 0f, FADE_OUT_STEPS, FADE_OUT_STEP_MS);
            }
        }, d - FADE_OUT_LEAD_MS);
    }

    public void stop() {
        pause();
        Settings.clearSession(this);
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
