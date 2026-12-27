package com.oldschool.player;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

public class TestMain {
    private static int passed;
    private static int failed;
    private static String lastPath = "";
    private static String lastQuery = "";

    public static void main(String[] args) throws Exception {
        trackTests();
        albumInfoTests();
        mp4Tests();
        sortTests();
        remoteTrackTests();
        remoteFilesTests();
        jsonTests();
        serversTests();
        subsonicTests();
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

    private static void remoteTrackTests() throws Exception {
        Track local = new Track("/sdcard/Music/a/01 song.m4a", "Title", "Artist", "Album", 1000);
        check("local not remote", !local.isRemote());
        check("local server null", local.server == null && local.remoteId == null);

        String path = Track.remotePath("http://box:4533", "s1");
        Track r = new Track(path, "Song", "Band", "Record", 123000L, "http://box:4533", "s1", "al1", "flac");
        check("remote flag", r.isRemote());
        check("remote fields", "s1".equals(r.remoteId) && "al1".equals(r.coverId) && "flac".equals(r.suffix));
        check("remote name", "Song".equals(r.name()));
        check("remote path unique", "subsonic:http://box:4533#s1".equals(path));
        check("remote duration", Track.time(r.duration).equals("2:03"));

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ObjectOutputStream oos = new ObjectOutputStream(bos);
        oos.writeObject(r);
        oos.close();
        ObjectInputStream ois = new ObjectInputStream(new ByteArrayInputStream(bos.toByteArray()));
        Track copy = (Track) ois.readObject();
        check("remote serializable", copy.isRemote() && "s1".equals(copy.remoteId)
                && "Record".equals(copy.album) && copy.duration == 123000L && "flac".equals(copy.suffix));
        check("remote path copy", path.equals(copy.path));
    }

    private static void remoteFilesTests() {
        check("ext lower", "mp3".equals(RemoteFiles.ext("MP3")));
        check("ext null", "".equals(RemoteFiles.ext(null)));
        check("download ext native flac", "flac".equals(RemoteFiles.downloadExt("flac", RemoteFiles.QUALITY_NATIVE)));
        check("download ext native upper", "mp3".equals(RemoteFiles.downloadExt("MP3", RemoteFiles.QUALITY_NATIVE)));
        check("download ext native wav", "wav".equals(RemoteFiles.downloadExt("wav", RemoteFiles.QUALITY_NATIVE)));
        check("download ext native empty", "mp3".equals(RemoteFiles.downloadExt(null, RemoteFiles.QUALITY_NATIVE)));
        check("download ext mid flac -> mp3", "mp3".equals(RemoteFiles.downloadExt("flac", RemoteFiles.QUALITY_MID)));
        check("download ext fast ogg -> mp3", "mp3".equals(RemoteFiles.downloadExt("ogg", RemoteFiles.QUALITY_FAST)));
        check("sanitize chars", "a_b_c_d_e_f_g_h_i".equals(RemoteFiles.sanitize("a/b\\c:d*e?f\"g<h>i|j".replace("|j", ""))));
        check("sanitize trim", "name".equals(RemoteFiles.sanitize("  name  ")));
        check("sanitize control", "a_b".equals(RemoteFiles.sanitize("a\nb")));
        String longName = "0123456789012345678901234567890123456789012345678901234567890123456789012345678901234567890";
        check("sanitize limit", RemoteFiles.sanitize(longName).length() == 80);
        check("folder both", "Artist - Album".equals(RemoteFiles.folderName("Artist", "Album")));
        check("folder unknown artist", "Unknown artist - Album".equals(RemoteFiles.folderName("", "Album")));
        check("folder unknown album", "Artist - Unknown album".equals(RemoteFiles.folderName("Artist", null)));
        check("file name mid flac -> mp3", "Song.mp3".equals(RemoteFiles.fileName("Song", "id", "flac", RemoteFiles.QUALITY_MID)));
        check("file name native keeps flac", "Song.flac".equals(RemoteFiles.fileName("Song", "id", "flac", RemoteFiles.QUALITY_NATIVE)));
        check("file name native keeps mp3", "Song.mp3".equals(RemoteFiles.fileName("Song", "id", "mp3", RemoteFiles.QUALITY_NATIVE)));
        check("file name fallback id", "id.mp3".equals(RemoteFiles.fileName("", "id", "flac", RemoteFiles.QUALITY_MID)));
        check("file name fallback id native", "id.flac".equals(RemoteFiles.fileName("", "id", "flac", RemoteFiles.QUALITY_NATIVE)));
        check("file name fallback track", "track.mp3".equals(RemoteFiles.fileName("", "", "flac", RemoteFiles.QUALITY_MID)));
        check("file name sanitized", "My_Song.mp3".equals(RemoteFiles.fileName("My/Song", "id", "pdf", RemoteFiles.QUALITY_MID)));
    }

    private static void jsonTests() {
        Object v = Json.parse(" { \"a\" : [1, 2.5, \"x\\u0410\\n\\\"q\\\"\", true, false, null], \"b\": {\"c\": \"\"} } ");
        check("json map", v instanceof Map);
        Map<?, ?> m = (Map<?, ?>) v;
        List<?> a = (List<?>) m.get("a");
        check("json int", Long.valueOf(1L).equals(a.get(0)));
        check("json double", Double.valueOf(2.5).equals(a.get(1)));
        check("json string", "x\u0410\n\"q\"".equals(a.get(2)));
        check("json bool", Boolean.TRUE.equals(a.get(3)) && Boolean.FALSE.equals(a.get(4)));
        check("json null", a.get(5) == null);
        check("json nested", "".equals(((Map<?, ?>) m.get("b")).get("c")));
        check("json negative", Long.valueOf(-42L).equals(Json.parse("-42")));
        check("json exponent", Double.valueOf(1.0e2).equals(Json.parse("1e2")));
        boolean bad = false;
        try {
            Json.parse("{\"a\": }");
        } catch (Exception e) {
            bad = true;
        }
        check("json invalid", bad);
        check("json quote", "\"a\\\"b\\\\c\\n\\u0001\"".equals(Json.quote("a\"b\\c\n\u0001")));
        String cyr = "\u041a\u0430\u0431\u043b\u0443\u043a\u0438 \"q\"";
        check("json quote roundtrip", cyr.equals(Json.parse(Json.quote(cyr))));
    }

    private static void serversTests() {
        ArrayList<Server> list = new ArrayList<Server>();
        list.add(new Server("Home", "http://192.168.1.10:4533", "timur", "p\"ass\\1"));
        ArrayList<Server> empty = Servers.decode(Servers.encode(list));
        check("servers roundtrip count", empty.size() == 1);
        Server s = empty.get(0);
        check("servers roundtrip fields", "Home".equals(s.name) && "http://192.168.1.10:4533".equals(s.url)
                && "timur".equals(s.user) && "p\"ass\\1".equals(s.password));
        check("servers decode bad", Servers.decode("not json").size() == 0);
        check("servers decode empty", Servers.decode("[]").size() == 0);
        check("servers encode empty", "[]".equals(Servers.encode(new ArrayList<Server>())));
    }

    private static String md5hex(String s) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        byte[] b = md.digest(s.getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.length; i++) {
            int x = b[i] & 0xFF;
            if (x < 16) sb.append('0');
            sb.append(Integer.toHexString(x));
        }
        return sb.toString();
    }

    private static void subsonicTests() throws Exception {
        HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/", new HttpHandler() {
            public void handle(HttpExchange ex) throws java.io.IOException {
                String path = ex.getRequestURI().getPath();
                String query = ex.getRequestURI().getRawQuery();
                lastPath = path;
                lastQuery = query == null ? "" : query;
                int code = 200;
                String body;
                if (query != null && query.contains("u=bad")) {
                    body = "{\"subsonic-response\":{\"status\":\"failed\",\"version\":\"1.16.1\",\"error\":{\"code\":40,\"message\":\"Wrong username or password\"}}}";
                } else if (query != null && query.contains("u=html")) {
                    body = "<html>no</html>";
                } else if (query != null && query.contains("u=err500")) {
                    code = 500;
                    body = "oops";
                } else if (path.endsWith("/ping.view")) {
                    body = "{\"subsonic-response\":{\"status\":\"ok\",\"version\":\"1.16.1\"}}";
                } else if (path.endsWith("/getAlbumList2.view")) {
                    body = "{\"subsonic-response\":{\"status\":\"ok\",\"albumList2\":{\"album\":["
                            + "{\"id\":\"al1\",\"name\":\"First\",\"artist\":\"Band\",\"coverArt\":\"c1\"},"
                            + "{\"id\":\"al2\",\"name\":\"Second\",\"artist\":\"Other\",\"coverArt\":null},"
                            + "{\"id\":\"al3\",\"name\":\"Third\",\"artist\":\"Third\",\"coverArt\":\"null\"}"
                            + "]}}}";
                } else if (path.endsWith("/getAlbum.view")) {
                    body = "{\"subsonic-response\":{\"status\":\"ok\",\"album\":{\"id\":\"al1\",\"name\":\"First\",\"artist\":\"Band\",\"song\":["
                            + "{\"id\":\"s1\",\"title\":\"One\",\"album\":\"First\",\"artist\":\"Band\",\"duration\":123,\"suffix\":\"flac\",\"size\":1000,\"bitRate\":900,\"coverArt\":\"\"},"
                            + "{\"id\":\"s2\",\"title\":\"Two\",\"album\":\"\",\"artist\":\"\",\"duration\":61,\"suffix\":\"MP3\",\"coverArt\":\"cc\"}"
                            + "]}}}";
                } else if (path.endsWith("/search3.view")) {
                    body = "{\"subsonic-response\":{\"status\":\"ok\",\"searchResult3\":{\"song\":["
                            + "{\"id\":\"s9\",\"title\":\"Found\",\"album\":\"Some\",\"artist\":\"Who\",\"duration\":200,\"suffix\":\"ogg\"}"
                            + "]}}}";
                } else {
                    body = "{\"subsonic-response\":{\"status\":\"failed\",\"error\":{\"message\":\"Unknown method\"}}}";
                }
                byte[] data = body.getBytes("UTF-8");
                ex.sendResponseHeaders(code, data.length);
                OutputStream os = ex.getResponseBody();
                os.write(data);
                os.close();
            }
        });
        http.start();
        try {
            String base = "http://127.0.0.1:" + http.getAddress().getPort();
            Server srv = new Server("Home", base + "/", "user", "secret");
            SubsonicClient c = new SubsonicClient(srv);
            check("normalize url", ("http://127.0.0.1:" + http.getAddress().getPort()).equals(SubsonicClient.normalizeUrl(base + "//")));
            check("normalize adds scheme", "http://box:4533".equals(SubsonicClient.normalizeUrl("box:4533")));
            check("ping ok", c.pingError() == null);
            check("ping path", "/rest/ping.view".equals(lastPath));
            String token = md5hex("secretoldschool");
            check("ping auth params", lastQuery.contains("u=user") && lastQuery.contains("t=" + token)
                    && lastQuery.contains("s=oldschool") && lastQuery.contains("c=OldSchool")
                    && lastQuery.contains("f=json") && lastQuery.contains("v=1.16.1"));

            check("ping wrong password", "Wrong username or password".equals(new SubsonicClient(new Server("", base, "bad", "x")).pingError()));
            check("ping html", "Bad response".equals(new SubsonicClient(new Server("", base, "html", "x")).pingError()));
            check("ping http 500", "HTTP 500".equals(new SubsonicClient(new Server("", base, "err500", "x")).pingError()));

            SubsonicClient albumsClient = new SubsonicClient(srv);
            ArrayList<RemoteAlbum> albums = albumsClient.albums(20, 30);
            check("albums count", albums.size() == 3);
            check("albums fields", "al1".equals(albums.get(0).id) && "First".equals(albums.get(0).name)
                    && "Band".equals(albums.get(0).artist) && "c1".equals(albums.get(0).coverId));
            check("albums null coverArt", "".equals(albums.get(1).coverId));
            check("albums string null coverArt", "".equals(albums.get(2).coverId));
            check("albums params", lastQuery.contains("type=alphabeticalByName") && lastQuery.contains("size=30")
                    && lastQuery.contains("offset=20"));

            ArrayList<Track> tracks = albumsClient.albumTracks(albums.get(0));
            check("album tracks count", tracks.size() == 2);
            Track t1 = tracks.get(0);
            check("track remote", t1.isRemote() && "s1".equals(t1.remoteId));
            check("track metadata", "One".equals(t1.title) && "Band".equals(t1.artist)
                    && "First".equals(t1.album) && t1.duration == 123000L && "flac".equals(t1.suffix));
            check("track cover fallback album", "c1".equals(t1.coverId) && srv.url.equals(t1.server));
            check("track path", Track.remotePath(srv.url, "s1").equals(t1.path));
            Track t2 = tracks.get(1);
            check("track fallbacks", "Band".equals(t2.artist) && "First".equals(t2.album)
                    && "cc".equals(t2.coverId) && "MP3".equals(t2.suffix) && t2.duration == 61000L);
            check("getAlbum param", lastPath.endsWith("/getAlbum.view") && lastQuery.contains("id=al1"));

            ArrayList<Track> found = albumsClient.search("song one");
            check("search result", found.size() == 1 && "s9".equals(found.get(0).remoteId)
                    && "Found".equals(found.get(0).title) && "ogg".equals(found.get(0).suffix));
            check("search params", lastPath.endsWith("/search3.view") && lastQuery.contains("query=song+one")
                    && lastQuery.contains("songCount=40") && lastQuery.contains("albumCount=0"));

            String raw = albumsClient.streamUrl("s1", RemoteFiles.QUALITY_NATIVE);
            check("stream native raw", raw.contains("/rest/stream.view") && raw.contains("id=s1")
                    && raw.contains("format=raw") && raw.contains("t=" + token));
            String mid = albumsClient.streamUrl("s1", RemoteFiles.QUALITY_MID);
            check("stream mid 192", mid.contains("format=mp3") && mid.contains("maxBitRate=192"));
            String fast = albumsClient.streamUrl("s1", RemoteFiles.QUALITY_FAST);
            check("stream fast 96", fast.contains("format=mp3") && fast.contains("maxBitRate=96"));
            String cover = albumsClient.coverUrl("c1", 256);
            check("cover url", cover.contains("/rest/getCoverArt.view") && cover.contains("id=c1") && cover.contains("size=256"));
        } finally {
            http.stop(0);
        }
    }
}
