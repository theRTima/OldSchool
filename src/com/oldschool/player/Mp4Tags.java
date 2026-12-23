package com.oldschool.player;

import java.io.RandomAccessFile;

public class Mp4Tags {
    private static final int BUF_SIZE = 4096;
    public String title;
    public String artist;
    public String album;
    public String year;

    public static Mp4Tags read(String path) {
        Mp4Tags t = new Mp4Tags();
        RandomAccessFile f = null;
        try {
            f = new RandomAccessFile(path, "r");
            Buf b = new Buf(f);
            long len = f.length();
            long off = 0;
            while (off + 8 <= len) {
                b.seek(off);
                long size = b.u32();
                String type = b.type();
                long hdr = 8;
                if (size == 1) {
                    size = (b.u32() << 32) | b.u32();
                    hdr = 16;
                } else if (size == 0) {
                    size = len - off;
                }
                if (size < hdr) break;
                if ("moov".equals(type)) {
                    moov(b, off + hdr, Math.min(off + size, len), t);
                    return t;
                }
                off += size;
            }
            long ms = findMoovTail(f, len);
            if (ms >= 0) {
                b.seek(ms);
                long size = b.u32();
                String type = b.type();
                if ("moov".equals(type)) {
                    long hdr = 8;
                    if (size == 1) {
                        size = (b.u32() << 32) | b.u32();
                        hdr = 16;
                    }
                    long end = Math.min(ms + size, len);
                    if (end > ms + hdr) moov(b, ms + hdr, end, t);
                }
            }
        } catch (Exception e) {
        } finally {
            if (f != null) {
                try {
                    f.close();
                } catch (Exception e) {
                }
            }
        }
        return t;
    }

    private static long findMoovTail(RandomAccessFile f, long len) throws Exception {
        int chunk = 65536;
        long from = Math.max(0, len - chunk);
        byte[] buf = new byte[(int) (len - from)];
        f.seek(from);
        int n = f.read(buf);
        for (int i = 4; i + 4 <= n; i++) {
            if (buf[i] == 'm' && buf[i + 1] == 'o' && buf[i + 2] == 'o' && buf[i + 3] == 'v') {
                return from + i - 4;
            }
        }
        return -1;
    }

    private static void moov(Buf b, long start, long end, Mp4Tags t) throws Exception {
        long off = start;
        while (off + 8 <= end) {
            b.seek(off);
            long size = b.u32();
            String type = b.type();
            long hdr = 8;
            if (size == 1) {
                size = (b.u32() << 32) | b.u32();
                hdr = 16;
            } else if (size == 0) {
                size = end - off;
            }
            if (size < hdr) return;
            if ("udta".equals(type)) udta(b, off + hdr, off + size, t);
            off += size;
        }
    }

    private static void udta(Buf b, long start, long end, Mp4Tags t) throws Exception {
        long off = start;
        while (off + 8 <= end) {
            b.seek(off);
            long size = b.u32();
            String type = b.type();
            long hdr = 8;
            if (size == 1) {
                size = (b.u32() << 32) | b.u32();
                hdr = 16;
            } else if (size == 0) {
                size = end - off;
            }
            if (size < hdr) return;
            if ("meta".equals(type)) meta(b, off + hdr + 4, off + size, t);
            off += size;
        }
    }

    private static void meta(Buf b, long start, long end, Mp4Tags t) throws Exception {
        long off = start;
        while (off + 8 <= end) {
            b.seek(off);
            long size = b.u32();
            String type = b.type();
            long hdr = 8;
            if (size == 1) {
                size = (b.u32() << 32) | b.u32();
                hdr = 16;
            } else if (size == 0) {
                size = end - off;
            }
            if (size < hdr) return;
            if ("ilst".equals(type)) ilst(b, off + hdr, off + size, t);
            off += size;
        }
    }

    private static void ilst(Buf b, long start, long end, Mp4Tags t) throws Exception {
        long off = start;
        while (off + 8 <= end) {
            b.seek(off);
            long size = b.u32();
            byte[] tag = b.bytes(4);
            if (size < 8 || off + size > end) return;
            String name = new String(tag, "ISO-8859-1");
            b.seek(off + 8);
            long dataSize = b.u32();
            String dataType = b.type();
            if ("data".equals(dataType) && dataSize >= 16) {
                b.u32();
                b.u32();
                int valueLen = (int) (dataSize - 16);
                if (name.equals("\u00a9nam")) t.title = str(b, valueLen);
                else if (name.equals("\u00a9ART")) t.artist = str(b, valueLen);
                else if (name.equals("\u00a9alb")) t.album = str(b, valueLen);
                else if (name.equals("\u00a9day")) t.year = str(b, valueLen);
            }
            off += size;
        }
    }

    private static String str(Buf b, int len) throws Exception {
        if (len <= 0 || len > 65536) return null;
        byte[] v = b.bytes(len);
        int n = v.length;
        while (n > 0 && v[n - 1] == 0) n--;
        return new String(v, 0, n, "UTF-8");
    }

    private static class Buf {
        private final RandomAccessFile f;
        private final byte[] buf = new byte[BUF_SIZE];
        private long start;
        private int idx;
        private int end;

        Buf(RandomAccessFile f) {
            this.f = f;
        }

        void seek(long p) throws Exception {
            if (p >= start && p < start + end) {
                idx = (int) (p - start);
            } else {
                start = p;
                idx = 0;
                end = 0;
            }
        }

        private boolean fill() throws Exception {
            if (idx < end) return true;
            long next = start + end;
            f.seek(next);
            int n = f.read(buf, 0, buf.length);
            if (n <= 0) return false;
            start = next;
            idx = 0;
            end = n;
            return true;
        }

        int read() throws Exception {
            if (!fill()) return -1;
            return buf[idx++] & 0xff;
        }

        long u32() throws Exception {
            long v = 0;
            for (int i = 0; i < 4; i++) v = (v << 8) | read();
            return v;
        }

        String type() throws Exception {
            return new String(bytes(4), "ISO-8859-1");
        }

        byte[] bytes(int n) throws Exception {
            byte[] out = new byte[n];
            int k = 0;
            while (k < n) {
                if (!fill()) break;
                int take = Math.min(n - k, end - idx);
                System.arraycopy(buf, idx, out, k, take);
                idx += take;
                k += take;
            }
            return out;
        }
    }
}
