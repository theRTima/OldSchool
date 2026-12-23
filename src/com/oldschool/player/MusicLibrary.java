package com.oldschool.player;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;

public class MusicLibrary {

    private static ArrayList<Track> cached;

    public static synchronized ArrayList<Track> cached() {
        return cached;
    }

    public static synchronized ArrayList<Track> get(Context ctx) {
        if (cached != null) return cached;
        long t0 = SystemClock.uptimeMillis();
        ArrayList<Track> disk = readCache(ctx);
        if (disk != null && disk.size() > 0) {
            cached = disk;
            Log.i("OldSchool", "cache " + disk.size() + " tracks in " + (SystemClock.uptimeMillis() - t0) + " ms");
            return cached;
        }
        cached = scan(ctx);
        writeCache(ctx, cached);
        return cached;
    }

    public static synchronized void reset(Context ctx) {
        cached = null;
        albumsCached = null;
        File f = cacheFile(ctx);
        if (f.exists()) f.delete();
    }

    private static File cacheFile(Context ctx) {
        return new File(ctx.getFilesDir(), "library.tsv");
    }

    private static void writeCache(Context ctx, ArrayList<Track> list) {
        java.io.Writer w = null;
        try {
            w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(cacheFile(ctx)), "UTF-8");
            for (int i = 0; i < list.size(); i++) {
                Track t = list.get(i);
                w.write(clean(t.path) + "\t" + clean(t.title) + "\t" + clean(t.artist) + "\t"
                        + clean(t.album) + "\t" + t.duration + "\n");
            }
        } catch (Exception e) {
        } finally {
            if (w != null) try { w.close(); } catch (Exception e) {}
        }
    }

    private static String clean(String s) {
        if (s == null) return "";
        return s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    private static ArrayList<Track> readCache(Context ctx) {
        File f = cacheFile(ctx);
        if (!f.exists()) return null;
        ArrayList<Track> out = new ArrayList<Track>();
        java.io.BufferedReader r = null;
        try {
            r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t", 5);
                if (p.length < 5) continue;
                String path = p[0];
                if (!new File(path).exists()) continue;
                long dur = 0;
                try { dur = Long.parseLong(p[4]); } catch (Exception e) {}
                out.add(new Track(path, emptyToNull(p[1]), emptyToNull(p[2]), emptyToNull(p[3]), dur));
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (r != null) try { r.close(); } catch (Exception e) {}
        }
        return out;
    }

    private static String emptyToNull(String s) {
        return (s == null || s.length() == 0) ? null : s;
    }

    public static ArrayList<Track> scan(Context ctx) {
        long t0 = SystemClock.uptimeMillis();
        ArrayList<Track> out = new ArrayList<Track>();
        HashSet<String> seen = new HashSet<String>();
        String root = Environment.getExternalStorageDirectory().getAbsolutePath() + "/Music/";
        ContentResolver cr = ctx.getContentResolver();
        Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] cols = {
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION
        };
        Cursor c = null;
        try {
            c = cr.query(uri, cols, MediaStore.Audio.Media.DATA + " LIKE ?", new String[]{root + "%"}, null);
            if (c != null) {
                int iData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA);
                int iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
                int iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);
                int iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM);
                int iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
                while (c.moveToNext()) {
                    String path = c.getString(iData);
                    if (path == null) continue;
                    if (!seen.add(key(path, root))) continue;
                    String title = c.getString(iTitle);
                    String artist = c.getString(iArtist);
                    String album = c.getString(iAlbum);
                    if (isMp4(path)) {
                        Mp4Tags mt = Mp4Tags.read(path);
                        if (mt.title != null && mt.title.length() > 0) title = mt.title;
                        if (mt.artist != null && mt.artist.length() > 0) artist = mt.artist;
                        if (mt.album != null && mt.album.length() > 0) album = mt.album;
                    }
                    out.add(new Track(path, title, artist, album, c.getLong(iDur)));
                }
            }
        } catch (Exception e) {

        } finally {
            if (c != null) c.close();
        }
        walk(new File(root), out, seen, root);
        Log.i("OldSchool", "scan " + out.size() + " tracks in " + (SystemClock.uptimeMillis() - t0) + " ms");
        Collections.sort(out, new Comparator<Track>() {
            public int compare(Track a, Track b) {
                return a.name().compareToIgnoreCase(b.name());
            }
        });
        return out;
    }

    public static final int SORT_TITLE = 0;
    public static final int SORT_ARTIST = 1;
    public static final int SORT_ALBUM = 2;
    public static final int SORT_LENGTH = 3;

    public static ArrayList<Track> sortedBy(ArrayList<Track> src, final int mode) {
        ArrayList<Track> out = new ArrayList<Track>(src);
        Collections.sort(out, new Comparator<Track>() {
            public int compare(Track a, Track b) {
                int r;
                if (mode == SORT_ARTIST) {
                    r = a.artistName().compareToIgnoreCase(b.artistName());
                } else if (mode == SORT_ALBUM) {
                    r = albumOf(a).compareToIgnoreCase(albumOf(b));
                } else if (mode == SORT_LENGTH) {
                    r = a.duration < b.duration ? -1 : (a.duration > b.duration ? 1 : 0);
                } else {
                    r = a.name().compareToIgnoreCase(b.name());
                }
                if (r == 0) r = a.name().compareToIgnoreCase(b.name());
                return r;
            }
        });
        return out;
    }

    public static ArrayList<Track> search(ArrayList<Track> src, String query) {
        ArrayList<Track> out = new ArrayList<Track>();
        String q = query == null ? "" : query.trim().toLowerCase();
        if (q.length() == 0) return out;
        for (int i = 0; i < src.size(); i++) {
            Track t = src.get(i);
            if (has(t.name(), q) || has(t.artistName(), q) || has(t.album, q)) out.add(t);
        }
        return sortedBy(out, SORT_TITLE);
    }

    private static boolean has(String s, String q) {
        return s != null && s.toLowerCase().indexOf(q) >= 0;
    }

    private static String albumOf(Track t) {
        return t.album == null ? "" : t.album;
    }

    private static ArrayList<Album> albumsCached;

    public static synchronized ArrayList<Album> albums(Context ctx) {
        if (albumsCached == null) albumsCached = buildAlbums(get(ctx));
        return albumsCached;
    }

    public static synchronized ArrayList<Album> albumsCached() {
        return albumsCached;
    }

    private static ArrayList<Album> buildAlbums(ArrayList<Track> all) {
        ArrayList<Album> out = new ArrayList<Album>();
        HashMap<String, Album> byDir = new HashMap<String, Album>();
        for (int i = 0; i < all.size(); i++) {
            Track t = all.get(i);
            int slash = t.path.lastIndexOf('/');
            String dir = slash > 0 ? t.path.substring(0, slash) : t.path;
            Album a = byDir.get(dir);
            if (a == null) {
                a = new Album(dir, albumName(dir));
                a.coverPath = findCover(dir);
                fillAlbumInfo(a, dir);
                byDir.put(dir, a);
                out.add(a);
            }
            a.tracks.add(t);
        }
        for (int i = 0; i < out.size(); i++) {
            Collections.sort(out.get(i).tracks, new Comparator<Track>() {
                public int compare(Track a, Track b) {
                    return a.path.compareToIgnoreCase(b.path);
                }
            });
            fillAlbumFromTags(out.get(i));
        }
        Collections.sort(out, new Comparator<Album>() {
            public int compare(Album a, Album b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return out;
    }

    static void fillAlbumInfo(Album a, String dir) {
        String folder = albumName(dir);
        a.title = folder;
        a.artist = "";
        a.year = "";
        int open = folder.lastIndexOf(" [");
        if (open <= 0) return;
        int close = folder.indexOf(']', open);
        if (close != open + 6) return;
        String y = folder.substring(open + 2, close);
        if (year4(y) == null) return;
        int dash = folder.indexOf(" - ", close);
        if (dash < 0) return;
        String t = folder.substring(dash + 3).trim();
        if (t.length() == 0) return;
        a.artist = folder.substring(0, open).trim();
        a.title = t;
        a.year = y;
    }

    private static void fillAlbumFromTags(Album a) {
        if (a.tracks.isEmpty()) return;
        if (a.artist == null || a.artist.length() == 0) {
            for (int i = 0; i < a.tracks.size(); i++) {
                Track t = a.tracks.get(i);
                if (t.artist != null && t.artist.length() > 0 && !"<unknown>".equals(t.artist)) {
                    a.artist = t.artist;
                    break;
                }
            }
        }
        if (a.year == null || a.year.length() == 0) {
            Mp4Tags mt = Mp4Tags.read(a.tracks.get(0).path);
            String y = year4(mt.year);
            if (y != null) a.year = y;
        }
    }

    private static String year4(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.length() < 4) return null;
        for (int i = 0; i < 4; i++) {
            if (!Character.isDigit(s.charAt(i))) return null;
        }
        return s.substring(0, 4);
    }

    private static String albumName(String dir) {
        int i = dir.lastIndexOf('/');
        String n = i >= 0 ? dir.substring(i + 1) : dir;
        if (n.endsWith("_m4a")) n = n.substring(0, n.length() - 4);
        return n.trim();
    }

    private static String findCover(String dir) {
        File[] files = new File(dir).listFiles();
        if (files == null) return null;
        for (int i = 0; i < files.length; i++) {
            String n = files[i].getName().toLowerCase();
            if (n.equals("cover.jpg") || n.equals("cover.jpeg") || n.equals("cover.png")
                    || n.equals("folder.jpg") || n.equals("folder.png")) {
                return files[i].getAbsolutePath();
            }
        }
        return null;
    }

    private static String key(String path, String root) {
        if (path.startsWith(root)) return path.substring(root.length());
        int i = path.indexOf("/Music/");
        if (i >= 0) return path.substring(i + 7);
        return path;
    }

    private static void walk(File dir, ArrayList<Track> out, HashSet<String> seen, String root) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (f.isDirectory()) {
                walk(f, out, seen, root);
            } else if (isAudio(f.getName())) {
                String p = f.getAbsolutePath();
                if (seen.add(key(p, root))) {
                    String title = null, artist = null, album = null;
                    if (isMp4(p)) {
                        Mp4Tags mt = Mp4Tags.read(p);
                        title = mt.title;
                        artist = mt.artist;
                        album = mt.album;
                    }
                    out.add(new Track(p, title, artist, album, 0));
                }
            }
        }
    }

    private static boolean isMp4(String path) {
        String n = path.toLowerCase();
        return n.endsWith(".m4a") || n.endsWith(".m4b") || n.endsWith(".mp4");
    }

    private static boolean isAudio(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".mp3") || n.endsWith(".ogg") || n.endsWith(".oga") || n.endsWith(".wav")
                || n.endsWith(".m4a") || n.endsWith(".m4b") || n.endsWith(".mp4") || n.endsWith(".3gp")
                || n.endsWith(".aac") || n.endsWith(".amr") || n.endsWith(".awb") || n.endsWith(".mid")
                || n.endsWith(".midi") || n.endsWith(".xmf") || n.endsWith(".mxmf") || n.endsWith(".rtttl")
                || n.endsWith(".rtx") || n.endsWith(".ota") || n.endsWith(".imy") || n.endsWith(".smf");
    }
}
