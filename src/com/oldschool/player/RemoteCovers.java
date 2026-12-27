package com.oldschool.player;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;

public class RemoteCovers {
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int TARGET = 160;
    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 20000;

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

    public static Bitmap peek(String url) {
        if (url == null || url.length() == 0) return null;
        synchronized (cache) {
            return cache.get(url);
        }
    }

    public static void fetch(final String url, final Handler h, final Runnable done) {
        if (url == null || url.length() == 0) return;
        synchronized (cache) {
            if (cache.containsKey(url) || missing.contains(url)) return;
            if (!tried.add(url)) return;
        }
        Bg.run(new Runnable() {
            public void run() {
                get(url);
                synchronized (cache) {
                    tried.remove(url);
                }
                if (h != null && done != null) h.post(done);
            }
        });
    }

    public static Bitmap get(String url) {
        if (url == null || url.length() == 0) return null;
        synchronized (cache) {
            Bitmap b = cache.get(url);
            if (b != null) return b;
            if (missing.contains(url)) return null;
        }
        Bitmap b = load(url);
        synchronized (cache) {
            if (b != null) {
                bytes += sizeOf(b);
                cache.put(url, b);
            } else {
                missing.add(url);
            }
        }
        return b;
    }

    private static Bitmap load(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "OldSchool");
            if (conn.getResponseCode() != 200) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            InputStream in = conn.getInputStream();
            try {
                byte[] buf = new byte[8192];
                while (true) {
                    int n = in.read(buf);
                    if (n < 0) break;
                    out.write(buf, 0, n);
                    if (out.size() > 4 * 1024 * 1024) return null;
                }
            } finally {
                try {
                    in.close();
                } catch (Exception e) {
                }
            }
            byte[] data = out.toByteArray();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int s = 1;
            while (o.outWidth / (s * 2) >= TARGET && o.outHeight / (s * 2) >= TARGET) s *= 2;
            o.inSampleSize = s;
            o.inJustDecodeBounds = false;
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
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
        } finally {
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Exception e) {
                }
            }
        }
    }
}
