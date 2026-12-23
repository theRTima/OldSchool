package com.oldschool.player;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.widget.RemoteViews;

public class Widgets {
    private static final int ART_SIZE = 96;
    private static Bitmap artBitmap;
    private static String artKey;

    public static boolean hasAny(Context ctx) {
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        return ids(m, ctx, WidgetToggleProvider.class).length > 0
                || ids(m, ctx, WidgetNowPlayingProvider.class).length > 0
                || ids(m, ctx, WidgetPlayerProvider.class).length > 0;
    }

    private static int[] ids(AppWidgetManager m, Context ctx, Class<?> cls) {
        return m.getAppWidgetIds(new ComponentName(ctx, cls));
    }

    public static void updateAll(Context ctx) {
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        updateToggle(ctx, m);
        updateNowPlaying(ctx, m);
        updatePlayer(ctx, m);
    }

    public static void updateProgress(Context ctx) {
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        updatePlayer(ctx, m);
    }

    private static void updateToggle(Context ctx, AppWidgetManager m) {
        int[] ids = ids(m, ctx, WidgetToggleProvider.class);
        if (ids.length == 0) return;
        PlayerService s = PlayerService.get();
        boolean playing = s != null && s.isPlaying();
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_toggle);
        rv.setImageViewResource(R.id.widget_toggle_icon, playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        rv.setOnClickPendingIntent(R.id.widget_toggle_icon, service(ctx, PlayerService.ACTION_TOGGLE, 10));
        for (int i = 0; i < ids.length; i++) m.updateAppWidget(ids[i], rv);
    }

    private static void updateNowPlaying(Context ctx, AppWidgetManager m) {
        int[] ids = ids(m, ctx, WidgetNowPlayingProvider.class);
        if (ids.length == 0) return;
        PlayerService s = PlayerService.get();
        Track t = s != null ? s.getTrack() : null;
        boolean playing = s != null && s.isPlaying();
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_now_playing);
        rv.setTextViewText(R.id.widget_title, t != null ? t.name() : "OldSchool");
        rv.setTextViewText(R.id.widget_artist, t != null ? t.artistName() : ctx.getString(R.string.widget_idle));
        rv.setImageViewResource(R.id.widget_play, playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        rv.setOnClickPendingIntent(R.id.widget_prev, service(ctx, PlayerService.ACTION_PREV, 11));
        rv.setOnClickPendingIntent(R.id.widget_play, service(ctx, PlayerService.ACTION_TOGGLE, 12));
        rv.setOnClickPendingIntent(R.id.widget_next, service(ctx, PlayerService.ACTION_NEXT, 13));
        rv.setOnClickPendingIntent(R.id.widget_title, openPlayer(ctx, t != null, 14));
        rv.setOnClickPendingIntent(R.id.widget_artist, openPlayer(ctx, t != null, 15));
        for (int i = 0; i < ids.length; i++) m.updateAppWidget(ids[i], rv);
    }

    private static void updatePlayer(Context ctx, AppWidgetManager m) {
        int[] ids = ids(m, ctx, WidgetPlayerProvider.class);
        if (ids.length == 0) return;
        PlayerService s = PlayerService.get();
        Track t = s != null ? s.getTrack() : null;
        boolean playing = s != null && s.isPlaying();
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_player);
        rv.setTextViewText(R.id.widget_title, t != null ? t.name() : "OldSchool");
        rv.setTextViewText(R.id.widget_artist, t != null ? t.artistName() : ctx.getString(R.string.widget_idle));
        rv.setImageViewResource(R.id.widget_play, playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        rv.setOnClickPendingIntent(R.id.widget_prev, service(ctx, PlayerService.ACTION_PREV, 16));
        rv.setOnClickPendingIntent(R.id.widget_play, service(ctx, PlayerService.ACTION_TOGGLE, 17));
        rv.setOnClickPendingIntent(R.id.widget_next, service(ctx, PlayerService.ACTION_NEXT, 18));
        rv.setOnClickPendingIntent(R.id.widget_art, openPlayer(ctx, t != null, 19));
        Bitmap art = art(t);
        if (art != null) {
            rv.setImageViewBitmap(R.id.widget_art, art);
        } else {
            rv.setImageViewResource(R.id.widget_art, R.drawable.ic_launcher);
        }
        int dur = s != null ? s.getDuration() : 0;
        int pos = s != null ? s.getPosition() : 0;
        if (dur <= 0) {
            dur = 1;
            pos = 0;
        }
        rv.setProgressBar(R.id.widget_progress, dur, Math.min(pos, dur), false);
        for (int i = 0; i < ids.length; i++) m.updateAppWidget(ids[i], rv);
    }

    private static Bitmap art(Track t) {
        if (t == null) return null;
        String key = t.album != null ? t.album : t.path;
        Bitmap src = AlbumArt.peek(t);
        if (src == null) return null;
        if (artBitmap != null && key.equals(artKey)) return artBitmap;
        try {
            artBitmap = Bitmap.createScaledBitmap(src, ART_SIZE, ART_SIZE, true);
            artKey = key;
        } catch (Exception e) {
            return null;
        }
        return artBitmap;
    }

    private static PendingIntent service(Context ctx, String action, int req) {
        Intent i = new Intent(ctx, PlayerService.class);
        i.setAction(action);
        return PendingIntent.getService(ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent openPlayer(Context ctx, boolean hasTrack, int req) {
        Intent i = new Intent(ctx, hasTrack ? NowPlayingActivity.class : MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
