package com.oldschool.player;

import android.content.Context;
import android.media.MediaScannerConnection;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

public class Downloads {
    public interface Listener {
        void onDownloadEvent();
    }

    private static final ExecutorService QUEUE = Executors.newSingleThreadExecutor(new ThreadFactory() {
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "downloads");
            t.setDaemon(true);
            return t;
        }
    });

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final HashSet<String> active = new HashSet<String>();
    private static volatile Listener listener;
    private static volatile String status = "";

    private Downloads() {
    }

    public static void setListener(Listener l) {
        listener = l;
    }

    public static String status() {
        return status;
    }

    public static File folderFor(RemoteAlbum album, Track t) {
        String artist = album != null && album.artist.length() > 0 ? album.artist : t.artist;
        String albumName = album != null && album.name.length() > 0 ? album.name : t.album;
        File music = new File(Environment.getExternalStorageDirectory(), "Music/OldSchool");
        return new File(music, RemoteFiles.folderName(artist, albumName));
    }

    public static File fileFor(Context ctx, RemoteAlbum album, Track t) {
        return fileFor(album, t, Settings.downloadQuality(ctx));
    }

    private static File fileFor(RemoteAlbum album, Track t, int quality) {
        return new File(folderFor(album, t), RemoteFiles.fileName(t.title, t.remoteId, t.suffix, quality));
    }

    public static boolean isDownloaded(Context ctx, RemoteAlbum album, Track t) {
        if (album == null || t == null) return false;
        try {
            return fileFor(ctx, album, t).exists();
        } catch (Exception e) {
            return false;
        }
    }

    public static void downloadTrack(final Context ctx, final Server server, final RemoteAlbum album, final Track t) {
        final Context app = ctx.getApplicationContext();
        final String key = key(server, t);
        synchronized (active) {
            if (!active.add(key)) return;
        }
        status = app.getString(R.string.downloading_track, t.name());
        notifyListener();
        QUEUE.execute(new Runnable() {
            public void run() {
                final String err = downloadOne(app, server, album, t);
                synchronized (active) {
                    active.remove(key);
                }
                status = "";
                if (err == null) {
                    toast(app, app.getString(R.string.saved_track, t.name()), Toast.LENGTH_SHORT);
                } else {
                    toast(app, app.getString(R.string.download_failed_track, t.name(), err), Toast.LENGTH_LONG);
                }
                invalidateLibrary(app);
                notifyListener();
            }
        });
    }

    public static void downloadAlbum(final Context ctx, final Server server, final RemoteAlbum album,
                                     final ArrayList<Track> tracks) {
        final Context app = ctx.getApplicationContext();
        final ArrayList<Track> todo = new ArrayList<Track>();
        synchronized (active) {
            for (int i = 0; i < tracks.size(); i++) {
                Track t = tracks.get(i);
                if (active.add(key(server, t))) todo.add(t);
            }
        }
        final int total = todo.size();
        if (total == 0) return;
        status = app.getString(R.string.downloading_album, total);
        notifyListener();
        toast(app, status, Toast.LENGTH_SHORT);
        QUEUE.execute(new Runnable() {
            public void run() {
                int ok = 0;
                String firstError = null;
                for (int i = 0; i < todo.size(); i++) {
                    Track t = todo.get(i);
                    status = app.getString(R.string.downloading_progress, i + 1, total, t.name());
                    notifyListener();
                    String err = downloadOne(app, server, album, t);
                    synchronized (active) {
                        active.remove(key(server, t));
                    }
                    if (err == null) {
                        ok++;
                    } else if (firstError == null) {
                        firstError = err;
                    }
                    notifyListener();
                }
                status = "";
                if (firstError == null) {
                    toast(app, app.getString(R.string.album_saved, ok), Toast.LENGTH_SHORT);
                } else {
                    toast(app, app.getString(R.string.album_failed, total - ok, total, firstError), Toast.LENGTH_LONG);
                }
                invalidateLibrary(app);
                notifyListener();
            }
        });
    }

    private static String key(Server server, Track t) {
        return server.url + "#" + t.remoteId;
    }

    private static String downloadOne(Context app, Server server, RemoteAlbum album, Track t) {
        if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
            return app.getString(R.string.download_error_storage);
        }
        File dir = folderFor(album, t);
        if (!dir.exists() && !dir.mkdirs()) return app.getString(R.string.download_error_folder);
        int quality = Settings.downloadQuality(app);
        File file = fileFor(album, t, quality);
        if (file.exists()) return null;
        File tmp = new File(dir, file.getName() + ".part");
        HttpURLConnection conn = null;
        InputStream in = null;
        FileOutputStream out = null;
        boolean ok = false;
        try {
            String url = new SubsonicClient(server).streamUrl(t.remoteId, quality);
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "OldSchool");
            int code = conn.getResponseCode();
            if (code != 200) return "HTTP " + code;
            in = conn.getInputStream();
            out = new FileOutputStream(tmp);
            byte[] buf = new byte[16384];
            while (true) {
                int n = in.read(buf);
                if (n < 0) break;
                out.write(buf, 0, n);
            }
            out.flush();
            out.close();
            out = null;
            in.close();
            in = null;
            if (!tmp.renameTo(file)) {
                return app.getString(R.string.download_error_write);
            }
            ok = true;
            final String path = file.getAbsolutePath();
            MAIN.post(new Runnable() {
                public void run() {
                    MediaScannerConnection.scanFile(app, new String[]{path}, null, null);
                }
            });
            return null;
        } catch (Exception e) {
            String m = e.getMessage();
            return m != null && m.length() > 0 ? m : app.getString(R.string.download_error_generic);
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception e) {
                }
            }
            if (in != null) {
                try {
                    in.close();
                } catch (Exception e) {
                }
            }
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Exception e) {
                }
            }
            if (!ok && tmp.exists()) tmp.delete();
        }
    }

    private static void invalidateLibrary(final Context app) {
        MAIN.post(new Runnable() {
            public void run() {
                MusicLibrary.reset(app);
                Covers.clear();
            }
        });
    }

    private static void toast(final Context app, final String text, final int duration) {
        MAIN.post(new Runnable() {
            public void run() {
                Toast.makeText(app, text, duration).show();
            }
        });
    }

    private static void notifyListener() {
        MAIN.post(new Runnable() {
            public void run() {
                Listener l = listener;
                if (l != null) l.onDownloadEvent();
            }
        });
    }
}
