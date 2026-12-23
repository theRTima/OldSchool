package com.oldschool.player

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.oldschool.engine.Covers

object Widgets {
    private const val ART_SIZE = 192
    private var artBitmap: Bitmap? = null
    private var artKey: Long = -1

    fun updateAll(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx)
        updateToggle(ctx, m)
        updateNowPlaying(ctx, m)
        updatePlayer(ctx, m)
    }

    fun updateProgress(ctx: Context) {
        updatePlayer(ctx, AppWidgetManager.getInstance(ctx))
    }

    private fun ids(m: AppWidgetManager, ctx: Context, cls: Class<*>): IntArray =
        m.getAppWidgetIds(ComponentName(ctx, cls))

    private fun updateToggle(ctx: Context, m: AppWidgetManager) {
        val ids = ids(m, ctx, WidgetToggleProvider::class.java)
        if (ids.isEmpty()) return
        val rv = RemoteViews(ctx.packageName, R.layout.widget_toggle)
        rv.setImageViewResource(
            R.id.widget_toggle_icon,
            if (PlayerState.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )
        rv.setOnClickPendingIntent(R.id.widget_toggle_icon, service(ctx, PlayerService.ACTION_TOGGLE, 10))
        for (id in ids) m.updateAppWidget(id, rv)
    }

    private fun updateNowPlaying(ctx: Context, m: AppWidgetManager) {
        val ids = ids(m, ctx, WidgetNowPlayingProvider::class.java)
        if (ids.isEmpty()) return
        val t = PlayerState.track
        val rv = RemoteViews(ctx.packageName, R.layout.widget_now_playing)
        rv.setTextViewText(R.id.widget_title, t?.title ?: ctx.getString(R.string.app_name))
        rv.setTextViewText(R.id.widget_artist, t?.artist ?: ctx.getString(R.string.widget_idle))
        rv.setImageViewResource(
            R.id.widget_play,
            if (PlayerState.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )
        rv.setOnClickPendingIntent(R.id.widget_prev, service(ctx, PlayerService.ACTION_PREV, 11))
        rv.setOnClickPendingIntent(R.id.widget_play, service(ctx, PlayerService.ACTION_TOGGLE, 12))
        rv.setOnClickPendingIntent(R.id.widget_next, service(ctx, PlayerService.ACTION_NEXT, 13))
        for (id in ids) m.updateAppWidget(id, rv)
    }

    private fun updatePlayer(ctx: Context, m: AppWidgetManager) {
        val ids = ids(m, ctx, WidgetPlayerProvider::class.java)
        if (ids.isEmpty()) return
        val t = PlayerState.track
        val rv = RemoteViews(ctx.packageName, R.layout.widget_player)
        rv.setTextViewText(R.id.widget_title, t?.title ?: ctx.getString(R.string.app_name))
        rv.setTextViewText(R.id.widget_artist, t?.artist ?: ctx.getString(R.string.widget_idle))
        rv.setImageViewResource(
            R.id.widget_play,
            if (PlayerState.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )
        rv.setOnClickPendingIntent(R.id.widget_prev, service(ctx, PlayerService.ACTION_PREV, 16))
        rv.setOnClickPendingIntent(R.id.widget_play, service(ctx, PlayerService.ACTION_TOGGLE, 17))
        rv.setOnClickPendingIntent(R.id.widget_next, service(ctx, PlayerService.ACTION_NEXT, 18))
        rv.setOnClickPendingIntent(R.id.widget_art, openApp(ctx, 19))
        val art = art(ctx, t?.albumId ?: -1)
        if (art != null) rv.setImageViewBitmap(R.id.widget_art, art)
        else rv.setImageViewResource(R.id.widget_art, R.mipmap.ic_launcher)
        val dur = PlayerState.duration
        if (dur > 0) rv.setProgressBar(R.id.widget_progress, dur, PlayerState.position.coerceIn(0, dur), false)
        else rv.setProgressBar(R.id.widget_progress, 1, 0, false)
        for (id in ids) m.updateAppWidget(id, rv)
    }

    private fun art(ctx: Context, albumId: Long): Bitmap? {
        if (albumId <= 0) return null
        if (artBitmap != null && albumId == artKey) return artBitmap
        val b = Covers.load(ctx, albumId, ART_SIZE) ?: return null
        artBitmap = b
        artKey = albumId
        return b
    }

    private fun service(ctx: Context, action: String, req: Int): PendingIntent =
        PendingIntent.getService(
            ctx, req, Intent(ctx, PlayerService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun openApp(ctx: Context, req: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx, req,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
