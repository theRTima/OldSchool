package com.oldschool.player;

public class Track implements java.io.Serializable {
    private static final long serialVersionUID = 1L;

    public final String path;
    public final String title;
    public final String artist;
    public final String album;
    public final long duration;
    public final String server;
    public final String remoteId;
    public final String coverId;
    public final String suffix;

    public Track(String path, String title, String artist, String album, long duration) {
        this(path, title, artist, album, duration, null, null, null, null);
    }

    public Track(String path, String title, String artist, String album, long duration,
                 String server, String remoteId, String coverId, String suffix) {
        this.path = path;
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.duration = duration;
        this.server = server;
        this.remoteId = remoteId;
        this.coverId = coverId;
        this.suffix = suffix;
    }

    public boolean isRemote() {
        return remoteId != null && remoteId.length() > 0;
    }

    public static String remotePath(String serverUrl, String id) {
        return "subsonic:" + serverUrl + "#" + id;
    }

    public String name() {
        if (title != null && title.length() > 0 && title.indexOf('\uFFFD') < 0) return title;
        int slash = path.lastIndexOf('/');
        String n = slash >= 0 ? path.substring(slash + 1) : path;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        return n;
    }

    public String artistName() {
        if (artist == null || artist.length() == 0 || "<unknown>".equals(artist)) return "Unknown artist";
        return artist;
    }

    public static String time(long ms) {
        long s = ms / 1000;
        long m = s / 60;
        s = s % 60;
        return m + ":" + (s < 10 ? "0" : "") + s;
    }
}
