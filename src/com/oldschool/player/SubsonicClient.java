package com.oldschool.player;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SubsonicClient {
    private static final String SALT = "oldschool";
    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 20000;

    private final Server server;
    private final String base;
    private final String token;

    public SubsonicClient(Server server) {
        this.server = server;
        this.base = normalizeUrl(server.url);
        this.token = md5(server.password + SALT);
    }

    public static String normalizeUrl(String url) {
        String u = url == null ? "" : url.trim();
        if (u.length() == 0) return "";
        if (u.indexOf("://") < 0) u = "http://" + u;
        while (u.length() > 1 && u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    private static String enc(String v) {
        try {
            return URLEncoder.encode(v == null ? "" : v, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    public String url(String method, String... params) {
        StringBuilder sb = new StringBuilder(base);
        sb.append("/rest/").append(method).append(".view?v=1.16.1&c=OldSchool&f=json&u=")
                .append(enc(server.user)).append("&t=").append(token).append("&s=").append(SALT);
        for (int i = 0; i + 1 < params.length; i += 2) {
            sb.append('&').append(params[i]).append('=').append(enc(params[i + 1]));
        }
        return sb.toString();
    }

    private Map<String, Object> call(String method, String... params) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url(method, params)).openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "OldSchool");
            int code = conn.getResponseCode();
            if (code != 200) throw new IllegalStateException("HTTP " + code);
            String text = new String(readAll(conn.getInputStream()), "UTF-8");
            Object parsed;
            try {
                parsed = Json.parse(text);
            } catch (Exception e) {
                throw new IllegalStateException("Bad response");
            }
            if (!(parsed instanceof Map)) throw new IllegalStateException("Bad response");
            Object respObj = ((Map<?, ?>) parsed).get("subsonic-response");
            if (!(respObj instanceof Map)) throw new IllegalStateException("Bad response");
            Map<String, Object> resp = castMap(respObj);
            if (!"ok".equals(str(resp, "status"))) {
                Map<String, Object> err = asMap(resp.get("error"));
                String msg = err != null ? str(err, "message") : "";
                throw new IllegalStateException(msg.length() > 0 ? msg : "Server error");
            }
            return resp;
        } finally {
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Exception e) {
                }
            }
        }
    }

    public String pingError() {
        try {
            Map<String, Object> r = call("ping");
            return "ok".equals(str(r, "status")) ? null : "Server error";
        } catch (Exception e) {
            String m = e.getMessage();
            return m != null && m.length() > 0 ? m : e.getClass().getSimpleName();
        }
    }

    public ArrayList<RemoteAlbum> albums(int offset, int size) throws Exception {
        Map<String, Object> r = call("getAlbumList2", "type", "alphabeticalByName",
                "size", String.valueOf(size), "offset", String.valueOf(offset));
        Map<String, Object> list = asMap(r.get("albumList2"));
        List<Object> arr = list == null ? null : asList(list.get("album"));
        ArrayList<RemoteAlbum> out = new ArrayList<RemoteAlbum>();
        if (arr == null) return out;
        for (int i = 0; i < arr.size(); i++) {
            Map<String, Object> o = asMap(arr.get(i));
            if (o == null) continue;
            out.add(new RemoteAlbum(str(o, "id"), str(o, "name"), str(o, "artist"), str(o, "coverArt")));
        }
        return out;
    }

    public ArrayList<Track> albumTracks(RemoteAlbum album) throws Exception {
        Map<String, Object> r = call("getAlbum", "id", album.id);
        Map<String, Object> a = asMap(r.get("album"));
        List<Object> arr = a == null ? null : asList(a.get("song"));
        ArrayList<Track> out = new ArrayList<Track>();
        if (arr == null) return out;
        for (int i = 0; i < arr.size(); i++) {
            Map<String, Object> o = asMap(arr.get(i));
            if (o == null) continue;
            String id = str(o, "id");
            if (id.length() == 0) continue;
            String title = str(o, "title");
            if (title.length() == 0) title = id;
            String artist = str(o, "artist");
            if (artist.length() == 0) artist = album.artist;
            String albumName = str(o, "album");
            if (albumName.length() == 0) albumName = album.name;
            String cover = str(o, "coverArt");
            if (cover.length() == 0) cover = album.coverId;
            out.add(track(server.url, o, id, title, artist, albumName, cover));
        }
        return out;
    }

    public ArrayList<Track> search(String query) throws Exception {
        Map<String, Object> r = call("search3", "query", query,
                "songCount", "40", "albumCount", "0", "artistCount", "0");
        Map<String, Object> sr = asMap(r.get("searchResult3"));
        List<Object> arr = sr == null ? null : asList(sr.get("song"));
        ArrayList<Track> out = new ArrayList<Track>();
        if (arr == null) return out;
        for (int i = 0; i < arr.size(); i++) {
            Map<String, Object> o = asMap(arr.get(i));
            if (o == null) continue;
            String id = str(o, "id");
            if (id.length() == 0) continue;
            String title = str(o, "title");
            if (title.length() == 0) title = id;
            out.add(track(server.url, o, id, title, str(o, "artist"), str(o, "album"), str(o, "coverArt")));
        }
        return out;
    }

    private Track track(String serverUrl, Map<String, Object> o, String id, String title, String artist,
                        String albumName, String cover) {
        long duration = asLong(o.get("duration")) * 1000L;
        String suffix = str(o, "suffix");
        return new Track(Track.remotePath(serverUrl, id), title, artist, albumName, duration,
                serverUrl, id, cover, suffix);
    }

    public String coverUrl(String coverId, int size) {
        return url("getCoverArt", "id", coverId, "size", String.valueOf(size));
    }

    public String streamUrl(String trackId, int quality) {
        if (quality == RemoteFiles.QUALITY_NATIVE) {
            return url("stream", "id", trackId, "format", "raw");
        }
        String bitrate = quality == RemoteFiles.QUALITY_FAST ? "96" : "192";
        return url("stream", "id", trackId, "format", "mp3", "maxBitRate", bitrate);
    }

    private static String md5(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] bytes = md.digest(input.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < bytes.length; i++) {
                int b = bytes[i] & 0xFF;
                if (b < 16) sb.append('0');
                sb.append(Integer.toHexString(b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            while (true) {
                int n = in.read(buf);
                if (n < 0) break;
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            try {
                in.close();
            } catch (Exception e) {
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object o) {
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> asList(Object o) {
        return o instanceof List ? (List<Object>) o : null;
    }

    private static String str(Map<String, Object> o, String key) {
        Object v = o.get(key);
        if (v == null) return "";
        if (v instanceof String) {
            String s = (String) v;
            return "null".equals(s) ? "" : s;
        }
        if (v instanceof Long) return v.toString();
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 9e15) return String.valueOf((long) d);
            return String.valueOf(d);
        }
        if (v instanceof Boolean) return v.toString();
        return "";
    }

    private static long asLong(Object v) {
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) {
            try {
                return Long.parseLong(((String) v).trim());
            } catch (Exception e) {
                return 0;
            }
        }
        return 0;
    }
}
