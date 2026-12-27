package com.oldschool.player;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class Servers {
    private static final String PREFS = "settings";
    private static final String KEY = "servers";

    private Servers() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static ArrayList<Server> all(Context c) {
        String raw = prefs(c).getString(KEY, null);
        if (raw == null) return new ArrayList<Server>();
        return decode(raw);
    }

    public static void save(Context c, ArrayList<Server> list) {
        prefs(c).edit().putString(KEY, encode(list)).apply();
    }

    public static void add(Context c, Server s) {
        ArrayList<Server> list = all(c);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).url.equals(s.url)) list.remove(i);
        }
        list.add(s);
        save(c, list);
    }

    public static void remove(Context c, String url) {
        ArrayList<Server> list = all(c);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).url.equals(url)) list.remove(i);
        }
        save(c, list);
    }

    public static Server find(Context c, String url) {
        if (url == null) return null;
        ArrayList<Server> list = all(c);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).url.equals(url)) return list.get(i);
        }
        return null;
    }

    public static String encode(ArrayList<Server> list) {
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        for (int i = 0; i < list.size(); i++) {
            Server s = list.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"name\":").append(Json.quote(s.name))
                    .append(",\"url\":").append(Json.quote(s.url))
                    .append(",\"user\":").append(Json.quote(s.user))
                    .append(",\"password\":").append(Json.quote(s.password))
                    .append('}');
        }
        sb.append(']');
        return sb.toString();
    }

    public static ArrayList<Server> decode(String raw) {
        ArrayList<Server> out = new ArrayList<Server>();
        if (raw == null) return out;
        try {
            Object parsed = Json.parse(raw);
            if (!(parsed instanceof List)) return out;
            List<?> a = (List<?>) parsed;
            for (int i = 0; i < a.size(); i++) {
                Object item = a.get(i);
                if (!(item instanceof Map)) continue;
                Map<?, ?> o = (Map<?, ?>) item;
                out.add(new Server(text(o.get("name")), text(o.get("url")), text(o.get("user")), text(o.get("password"))));
            }
        } catch (Exception e) {
        }
        return out;
    }

    private static String text(Object v) {
        return v instanceof String ? (String) v : "";
    }
}
