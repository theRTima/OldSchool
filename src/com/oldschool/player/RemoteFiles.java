package com.oldschool.player;

public final class RemoteFiles {
    public static final int QUALITY_NATIVE = 0;
    public static final int QUALITY_MID = 1;
    public static final int QUALITY_FAST = 2;

    private RemoteFiles() {
    }

    public static String ext(String suffix) {
        return suffix == null ? "" : suffix.trim().toLowerCase();
    }

    public static String downloadExt(String suffix, int quality) {
        if (quality == QUALITY_NATIVE) {
            String e = ext(suffix);
            return e.length() > 0 ? e : "mp3";
        }
        return "mp3";
    }

    public static String sanitize(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        String t = s.trim();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c < 0x20 || c == '\\' || c == '/' || c == ':' || c == '*' || c == '?' || c == '"'
                    || c == '<' || c == '>' || c == '|') {
                sb.append('_');
            } else {
                sb.append(c);
            }
        }
        String out = sb.toString().trim();
        if (out.length() > 80) out = out.substring(0, 80).trim();
        return out;
    }

    public static String folderName(String artist, String album) {
        String a = sanitize(artist);
        if (a.length() == 0) a = "Unknown artist";
        String b = sanitize(album);
        if (b.length() == 0) b = "Unknown album";
        return a + " - " + b;
    }

    public static String fileName(String title, String id, String suffix, int quality) {
        String base = sanitize(title);
        if (base.length() == 0) base = sanitize(id);
        if (base.length() == 0) base = "track";
        return base + "." + downloadExt(suffix, quality);
    }
}
