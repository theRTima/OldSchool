package com.oldschool.player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Json {
    private Json() {
    }

    public static Object parse(String text) {
        if (text == null) throw new IllegalArgumentException("bad json");
        Parser p = new Parser(text);
        Object v = p.value();
        p.ws();
        if (p.i != p.s.length()) throw new IllegalArgumentException("bad json");
        return v;
    }

    public static String quote(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') sb.append("\\\"");
            else if (c == '\\') sb.append("\\\\");
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else if (c == '\t') sb.append("\\t");
            else if (c < 0x20) {
                sb.append("\\u");
                String h = Integer.toHexString(c);
                for (int j = h.length(); j < 4; j++) sb.append('0');
                sb.append(h);
            } else sb.append(c);
        }
        sb.append('"');
        return sb.toString();
    }

    private static final class Parser {
        final String s;
        int i;

        Parser(String s) {
            this.s = s;
        }

        void ws() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') i++;
                else break;
            }
        }

        Object value() {
            ws();
            if (i >= s.length()) throw new IllegalArgumentException("bad json");
            char c = s.charAt(i);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (c == 't') { lit("true"); return Boolean.TRUE; }
            if (c == 'f') { lit("false"); return Boolean.FALSE; }
            if (c == 'n') { lit("null"); return null; }
            return number();
        }

        void lit(String w) {
            if (!s.startsWith(w, i)) throw new IllegalArgumentException("bad json");
            i += w.length();
        }

        Map<String, Object> object() {
            i++;
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            ws();
            if (i < s.length() && s.charAt(i) == '}') {
                i++;
                return m;
            }
            while (true) {
                ws();
                if (i >= s.length() || s.charAt(i) != '"') throw new IllegalArgumentException("bad json");
                String k = string();
                ws();
                if (i >= s.length() || s.charAt(i) != ':') throw new IllegalArgumentException("bad json");
                i++;
                m.put(k, value());
                ws();
                if (i >= s.length()) throw new IllegalArgumentException("bad json");
                char c = s.charAt(i++);
                if (c == '}') return m;
                if (c != ',') throw new IllegalArgumentException("bad json");
            }
        }

        List<Object> array() {
            i++;
            List<Object> a = new ArrayList<Object>();
            ws();
            if (i < s.length() && s.charAt(i) == ']') {
                i++;
                return a;
            }
            while (true) {
                a.add(value());
                ws();
                if (i >= s.length()) throw new IllegalArgumentException("bad json");
                char c = s.charAt(i++);
                if (c == ']') return a;
                if (c != ',') throw new IllegalArgumentException("bad json");
            }
        }

        String string() {
            i++;
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (i >= s.length()) throw new IllegalArgumentException("bad json");
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (i >= s.length()) throw new IllegalArgumentException("bad json");
                    char e = s.charAt(i++);
                    if (e == '"' || e == '\\' || e == '/') sb.append(e);
                    else if (e == 'b') sb.append('\b');
                    else if (e == 'f') sb.append('\f');
                    else if (e == 'n') sb.append('\n');
                    else if (e == 'r') sb.append('\r');
                    else if (e == 't') sb.append('\t');
                    else if (e == 'u') {
                        if (i + 4 > s.length()) throw new IllegalArgumentException("bad json");
                        int code = 0;
                        for (int j = 0; j < 4; j++) {
                            int d = Character.digit(s.charAt(i + j), 16);
                            if (d < 0) throw new IllegalArgumentException("bad json");
                            code = code * 16 + d;
                        }
                        i += 4;
                        sb.append((char) code);
                    } else throw new IllegalArgumentException("bad json");
                } else {
                    sb.append(c);
                }
            }
        }

        Object number() {
            int start = i;
            if (i < s.length() && s.charAt(i) == '-') i++;
            int digits = 0;
            while (i < s.length() && Character.isDigit(s.charAt(i))) {
                i++;
                digits++;
            }
            if (digits == 0) throw new IllegalArgumentException("bad json");
            boolean frac = false;
            if (i < s.length() && s.charAt(i) == '.') {
                frac = true;
                i++;
                int f = 0;
                while (i < s.length() && Character.isDigit(s.charAt(i))) {
                    i++;
                    f++;
                }
                if (f == 0) throw new IllegalArgumentException("bad json");
            }
            if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                frac = true;
                i++;
                if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
                int e = 0;
                while (i < s.length() && Character.isDigit(s.charAt(i))) {
                    i++;
                    e++;
                }
                if (e == 0) throw new IllegalArgumentException("bad json");
            }
            String t = s.substring(start, i);
            try {
                if (!frac) return Long.valueOf(Long.parseLong(t));
                return Double.valueOf(Double.parseDouble(t));
            } catch (Exception ex) {
                throw new IllegalArgumentException("bad json");
            }
        }
    }
}
