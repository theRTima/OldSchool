package com.oldschool.player;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.provider.MediaStore;

import java.io.File;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;

public class AlbumArt {
    private static final int CACHE_SIZE = 8;
    private static final int TARGET = 160;

    private static final LinkedHashMap<String, Bitmap> cache =
            new LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    return size() > CACHE_SIZE;
                }
            };

    public static void fetch(final Context ctx, final Track t, final Handler h, final Runnable onDone) {
        Bg.run(new Runnable() {
            public void run() {
                get(ctx.getApplicationContext(), t);
                if (h != null && onDone != null) h.post(onDone);
            }
        });
    }

    private static final HashSet<String> missing = new HashSet<String>();

    public static Bitmap get(Context ctx, Track t) {
        if (t == null) return null;
        String key = key(t);
        synchronized (cache) {
            Bitmap b = cache.get(key);
            if (b != null) return b;
            if (!t.isRemote() && missing.contains(key)) return null;
        }
        Bitmap b = load(ctx, t);
        synchronized (cache) {
            if (b != null) {
                cache.put(key, b);
            } else if (!t.isRemote()) {
                missing.add(key);
            }
        }
        return b;
    }

    public static void clear() {
        synchronized (cache) {
            cache.clear();
            missing.clear();
            thumbKey = null;
            thumb = null;
        }
    }

    public static Bitmap peek(Track t) {
        if (t == null) return null;
        String key = key(t);
        synchronized (cache) {
            return cache.get(key);
        }
    }

    private static String thumbKey;
    private static Bitmap thumb;

    public static Bitmap thumb(Track t, int size) {
        if (t == null) return null;
        String key = key(t);
        synchronized (cache) {
            if (thumb != null && key.equals(thumbKey)) return thumb;
        }
        Bitmap src = peek(t);
        if (src == null) return null;
        Bitmap b = Bitmap.createScaledBitmap(src, size, size, true);
        synchronized (cache) {
            thumbKey = key;
            thumb = b;
        }
        return b;
    }

    private static String key(Track t) {
        if (t.isRemote()) {
            String server = t.server != null ? t.server : "";
            if (t.coverId != null && t.coverId.length() > 0) return "remote:" + server + ":" + t.coverId;
            return "remote:" + server + ":album:" + (t.album != null ? t.album : "");
        }
        int slash = t.path.lastIndexOf('/');
        return slash > 0 ? t.path.substring(0, slash) : t.path;
    }

    private static Bitmap load(Context ctx, Track t) {
        if (t.isRemote()) {
            Server srv = Servers.find(ctx, t.server);
            if (srv == null || t.coverId == null || t.coverId.length() == 0) return null;
            String url = new SubsonicClient(srv).coverUrl(t.coverId, 320);
            return RemoteCovers.get(url);
        }
        try {
            String artPath = albumArtPath(ctx, t);
            if (artPath != null) {
                Bitmap b = decodeFile(artPath);
                if (b != null) return b;
            }
        } catch (Exception e) {

        }
        MediaMetadataRetriever mmr = null;
        try {
            mmr = new MediaMetadataRetriever();
            mmr.setDataSource(t.path);
            byte[] data = mmr.getEmbeddedPicture();
            if (data != null && data.length > 0) {
                return decodeBytes(data);
            }
        } catch (Exception e) {

        } finally {
            if (mmr != null) {
                try { mmr.release(); } catch (Exception e) { }
            }
        }
        return null;
    }

    private static String albumArtPath(Context ctx, Track t) {
        if (t.album == null || t.album.length() == 0) return null;
        ContentResolver cr = ctx.getContentResolver();
        Cursor c = null;
        try {
            c = cr.query(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Audio.Albums.ALBUM_ART},
                    MediaStore.Audio.Albums.ALBUM + "=?",
                    new String[]{t.album}, null);
            if (c != null && c.moveToFirst()) {
                String p = c.getString(0);
                if (p != null && new File(p).exists()) return p;
            }
        } catch (Exception e) {

        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    private static Bitmap decodeFile(String path) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        o.inSampleSize = sample(o.outWidth, o.outHeight);
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(path, o);
    }

    private static Bitmap decodeBytes(byte[] data) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        o.inSampleSize = sample(o.outWidth, o.outHeight);
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o);
    }

    private static int sample(int w, int h) {
        int s = 1;
        while (w / s > TARGET || h / s > TARGET) s *= 2;
        return s;
    }
}
