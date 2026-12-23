package com.oldschool.player;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;

public class Covers {
    private static final int MAX_BYTES = 3 * 1024 * 1024;
    private static final int TARGET = 128;

    private static int bytes;

    private static final LinkedHashMap<String, Bitmap> cache =
            new LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    if (bytes <= MAX_BYTES) return false;
                    bytes -= sizeOf(eldest.getValue());
                    return true;
                }
            };

    private static final HashSet<String> tried = new HashSet<String>();
    private static final HashSet<String> missing = new HashSet<String>();

    private static int sizeOf(Bitmap b) {
        return b.getRowBytes() * b.getHeight();
    }

    public static void clear() {
        synchronized (cache) {
            cache.clear();
            bytes = 0;
            tried.clear();
            missing.clear();
        }
    }

    public static Bitmap peek(Album a) {
        if (a == null) return null;
        synchronized (cache) {
            return cache.get(a.path);
        }
    }

    public static void fetch(final Album a, final Handler h, final Runnable done) {
        if (a == null) return;
        synchronized (cache) {
            if (cache.containsKey(a.path)) return;
            if (missing.contains(a.path)) return;
            if (!tried.add(a.path)) return;
        }
        Bg.run(new Runnable() {
            public void run() {
                get(a);
                synchronized (cache) {
                    tried.remove(a.path);
                }
                if (h != null && done != null) h.post(done);
            }
        });
    }

    public static Bitmap get(Album a) {
        if (a == null) return null;
        synchronized (cache) {
            Bitmap b = cache.get(a.path);
            if (b != null) return b;
            if (missing.contains(a.path)) return null;
        }
        Bitmap b = load(a);
        synchronized (cache) {
            if (b != null) {
                bytes += sizeOf(b);
                cache.put(a.path, b);
            } else {
                missing.add(a.path);
            }
        }
        return b;
    }

    private static Bitmap load(Album a) {
        if (a.coverPath == null) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(a.coverPath, o);
            int s = 1;
            while (o.outWidth / (s * 2) >= TARGET && o.outHeight / (s * 2) >= TARGET) s *= 2;
            o.inSampleSize = s;
            o.inJustDecodeBounds = false;
            Bitmap b = BitmapFactory.decodeFile(a.coverPath, o);
            if (b == null) return null;
            int w = b.getWidth();
            int h = b.getHeight();
            if (w > TARGET || h > TARGET) {
                int max = Math.max(w, h);
                int dw = Math.round(w * (float) TARGET / max);
                int dh = Math.round(h * (float) TARGET / max);
                Bitmap scaled = Bitmap.createScaledBitmap(b, dw, dh, true);
                if (scaled != b) b.recycle();
                b = scaled;
            }
            return b;
        } catch (Exception e) {
            return null;
        }
    }
}
