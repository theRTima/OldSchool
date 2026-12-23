package com.oldschool.player;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;

public class TestMain {
    private static int passed;
    private static int failed;

    public static void main(String[] args) throws Exception {
        trackTests();
        albumInfoTests();
        mp4Tests();
        sortTests();
        System.out.println("passed " + passed + ", failed " + failed);
        if (failed > 0) System.exit(1);
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    private static void trackTests() {
        Track t = new Track("/sdcard/Music/a/01 song.m4a", "Title", "Artist", "Album", 1000);
        check("name uses title", "Title".equals(t.name()));
        Track noTitle = new Track("/sdcard/Music/Artist [2020] - Album/04 Kabluki.m4a", null, null, null, 0);
        check("name falls back to file", "04 Kabluki".equals(noTitle.name()));
        Track badTitle = new Track("/x/y.m4a", "\uFFFD\uFFFD", null, null, 0);
        check("name drops broken title", "y".equals(badTitle.name()));
        check("artist unknown", "Unknown artist".equals(noTitle.artistName()));
        check("artist literal unknown", "Unknown artist".equals(new Track("/a.b", null, "<unknown>", null, 0).artistName()));
        check("artist kept", "Artist".equals(t.artistName()));
        check("time 0", "0:00".equals(Track.time(0)));
        check("time 65s", "1:05".equals(Track.time(65000)));
        check("time 59s", "0:59".equals(Track.time(59000)));
        check("time 10min", "10:00".equals(Track.time(600000)));
    }

    private static void albumInfoTests() {
        Album a = new Album("/m/x/Artist [2020] - Album Name", "");
        MusicLibrary.fillAlbumInfo(a, "/m/x/Artist [2020] - Album Name");
        check("folder artist", "Artist".equals(a.artist));
        check("folder year", "2020".equals(a.year));
        check("folder title", "Album Name".equals(a.title));

        Album b = new Album("/m/x/Tyler, The Creator [2021] - CALL ME IF YOU GET LOST (The Estate Sale)", "");
        MusicLibrary.fillAlbumInfo(b, "/m/x/Tyler, The Creator [2021] - CALL ME IF YOU GET LOST (The Estate Sale)");
        check("folder artist comma", "Tyler, The Creator".equals(b.artist));
        check("folder year 2", "2021".equals(b.year));
        check("folder title parens", "CALL ME IF YOU GET LOST (The Estate Sale)".equals(b.title));

        Album c = new Album("/m/x/OLD_STAFTAT", "");
        MusicLibrary.fillAlbumInfo(c, "/m/x/OLD_STAFTAT");
        check("plain folder title", "OLD_STAFTAT".equals(c.title));
        check("plain folder artist empty", "".equals(c.artist));
        check("plain folder year empty", "".equals(c.year));
    }

    private static void mp4Tests() throws Exception {
        File f = File.createTempFile("oldschool-test", ".m4a");
        f.deleteOnExit();
        write(f, m4a("\u041a\u0430\u0431\u043b\u0443\u043a\u0438", "SLAVA MARLOW", "\u0422\u0423\u0417\u0418\u041a", false));
        Mp4Tags t = Mp4Tags.read(f.getAbsolutePath());
        check("title cyrillic", "\u041a\u0430\u0431\u043b\u0443\u043a\u0438".equals(t.title));
        check("artist", "SLAVA MARLOW".equals(t.artist));
        check("album cyrillic", "\u0422\u0423\u0417\u0418\u041a".equals(t.album));

        File g = File.createTempFile("oldschool-tail", ".m4a");
        g.deleteOnExit();
        write(g, m4a("Late Moov", "Artist", "Album", true));
        Mp4Tags t2 = Mp4Tags.read(g.getAbsolutePath());
        check("moov at tail", "Late Moov".equals(t2.title) && "Artist".equals(t2.artist));

        Mp4Tags missing = Mp4Tags.read("/nonexistent/file.m4a");
        check("missing file no throw", missing.title == null && missing.artist == null);

        File junk = File.createTempFile("oldschool-junk", ".m4a");
        junk.deleteOnExit();
        write(junk, new byte[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9});
        check("junk file no throw", Mp4Tags.read(junk.getAbsolutePath()).title == null);
    }

    private static void sortTests() {
        ArrayList<Track> list = new ArrayList<Track>();
        list.add(new Track("/m/a/one.m4a", "Bravo", "Zed", "B album", 3000));
        list.add(new Track("/m/b/two.m4a", "alpha", "Bee", "A album", 1000));
        list.add(new Track("/m/c/three.m4a", "Charlie", "bee", "C album", 2000));
        ArrayList<Track> byTitle = MusicLibrary.sortedBy(list, MusicLibrary.SORT_TITLE);
        check("sort title", "alpha".equals(byTitle.get(0).title) && "Bravo".equals(byTitle.get(1).title));
        ArrayList<Track> byArtist = MusicLibrary.sortedBy(list, MusicLibrary.SORT_ARTIST);
        check("sort artist", "Bee".equals(byArtist.get(0).artist));
        ArrayList<Track> byAlbum = MusicLibrary.sortedBy(list, MusicLibrary.SORT_ALBUM);
        check("sort album", "A album".equals(byAlbum.get(0).album));
        ArrayList<Track> byLen = MusicLibrary.sortedBy(list, MusicLibrary.SORT_LENGTH);
        check("sort length", byLen.get(0).duration == 1000 && byLen.get(2).duration == 3000);
        check("sort keeps input", "Bravo".equals(list.get(0).title));
        check("search title", MusicLibrary.search(list, "alp").size() == 1);
        check("search artist", MusicLibrary.search(list, "zed").size() == 1);
        check("search album", MusicLibrary.search(list, "album").size() == 3);
        check("search empty", MusicLibrary.search(list, "  ").size() == 0);
        check("search none", MusicLibrary.search(list, "zzz").size() == 0);
        ArrayList<Track> found = MusicLibrary.search(list, "album");
        check("search sorted by title", "alpha".equals(found.get(0).title));
    }

    private static void write(File f, byte[] data) throws Exception {
        FileOutputStream out = new FileOutputStream(f);
        try {
            out.write(data);
        } finally {
            out.close();
        }
    }

    private static byte[] m4a(String title, String artist, String album, boolean moovLast) throws Exception {
        byte[] ilst = concat(
                atom("\u00a9nam", data(title)),
                atom("\u00a9ART", data(artist)),
                atom("\u00a9alb", data(album)));
        byte[] meta = atom("meta", concat(new byte[]{0, 0, 0, 0}, atom("hdlr", new byte[24]), atom("ilst", ilst)));
        byte[] moov = atom("moov", atom("udta", meta));
        byte[] ftyp = atom("ftyp", concat(ascii("M4A "), new byte[]{0, 0, 0, 0}, ascii("M4A mp42isom")));
        byte[] mdat = atom("mdat", new byte[32]);
        if (moovLast) return concat(ftyp, mdat, moov);
        return concat(ftyp, moov, mdat);
    }

    private static byte[] data(String s) throws Exception {
        byte[] v = s.getBytes("UTF-8");
        int size = 16 + v.length;
        byte[] out = new byte[size];
        out[0] = (byte) (size >> 24);
        out[1] = (byte) (size >> 16);
        out[2] = (byte) (size >> 8);
        out[3] = (byte) size;
        System.arraycopy(ascii("data"), 0, out, 4, 4);
        out[11] = 1;
        System.arraycopy(v, 0, out, 16, v.length);
        return out;
    }

    private static byte[] atom(String type, byte[] payload) throws Exception {
        int size = 8 + payload.length;
        byte[] out = new byte[size];
        out[0] = (byte) (size >> 24);
        out[1] = (byte) (size >> 16);
        out[2] = (byte) (size >> 8);
        out[3] = (byte) size;
        System.arraycopy(type.getBytes("ISO-8859-1"), 0, out, 4, 4);
        System.arraycopy(payload, 0, out, 8, payload.length);
        return out;
    }

    private static byte[] ascii(String s) throws Exception {
        return s.getBytes("ISO-8859-1");
    }

    private static byte[] concat(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        byte[] out = new byte[n];
        int k = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, k, p.length);
            k += p.length;
        }
        return out;
    }
}
