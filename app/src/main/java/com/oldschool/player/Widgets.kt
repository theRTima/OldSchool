package com.oldschool.player

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.util.TypedValue
import android.os.Build
import android.widget.RemoteViews
import com.oldschool.engine.Covers

object Widgets {
    private const val ART_SIZE = 192
    private const val RECORD_SIZE = 384
    private const val RECORD_STEP = 15f

    private var artBitmap: Bitmap? = null
    private var artKey: Long = -1
    private val recordArts = HashMap<String, Bitmap>()
    private var recordAngle = 0f

    fun updateAll(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx)
        updateToggle(ctx, m)
        updateNowPlaying(ctx, m)
        updatePlayer(ctx, m)
        updateRecord(ctx, m)
    }

    fun updateProgress(ctx: Context) {
        updatePlayer(ctx, AppWidgetManager.getInstance(ctx))
    }

    fun rotateRecord(ctx: Context) {
        if (Build.VERSION.SDK_INT < 31) return
        val m = AppWidgetManager.getInstance(ctx)
        val ids = ids(m, ctx, WidgetRecordProvider::class.java)
        if (ids.isEmpty()) return
        recordAngle = (recordAngle + RECORD_STEP) % 360f
        val pv = RemoteViews(ctx.packageName, R.layout.widget_record)
        pv.setFloat(R.id.widget_record, "setRotation", recordAngle)
        for (id in ids) {
            try {
                m.partiallyUpdateAppWidget(id, pv)
            } catch (e: Exception) {
            }
        }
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
        rv.setImageViewResource(
            R.id.widget_play,
            if (PlayerState.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )
        rv.setOnClickPendingIntent(R.id.widget_prev, service(ctx, PlayerService.ACTION_PREV, 11))
        rv.setOnClickPendingIntent(R.id.widget_play, service(ctx, PlayerService.ACTION_TOGGLE, 12))
        rv.setOnClickPendingIntent(R.id.widget_next, service(ctx, PlayerService.ACTION_NEXT, 13))
        rv.setOnClickPendingIntent(R.id.widget_title, openApp(ctx, 14))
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
        val dur = PlayerState.duration
        if (dur > 0) rv.setProgressBar(R.id.widget_progress, dur, PlayerState.position.coerceIn(0, dur), false)
        else rv.setProgressBar(R.id.widget_progress, 1, 0, false)
        for (id in ids) m.updateAppWidget(id, rv)
    }

    private fun updateRecord(ctx: Context, m: AppWidgetManager) {
        for (id in ids(m, ctx, WidgetRecordProvider::class.java)) updateRecordWidget(ctx, m, id)
    }

    fun updateRecordWidget(ctx: Context, m: AppWidgetManager, id: Int) {
        val sizeDp = recordSizeDp(m, id)
        val density = ctx.resources.displayMetrics.density
        val px = (sizeDp * density).toInt().coerceAtLeast(64)
        val ink = 0xFFFFFFFF.toInt()
        val t = PlayerState.track
        val rv = RemoteViews(ctx.packageName, R.layout.widget_record)
        rv.setTextViewText(R.id.widget_title, t?.title ?: ctx.getString(R.string.app_name))
        rv.setTextColor(R.id.widget_title, ink)
        rv.setImageViewResource(R.id.widget_play, if (PlayerState.playing) R.drawable.ic_pause else R.drawable.ic_play)
        rv.setInt(R.id.widget_play, "setColorFilter", accentColor())
        rv.setInt(R.id.widget_next, "setColorFilter", ink)
        rv.setOnClickPendingIntent(R.id.widget_record, service(ctx, PlayerService.ACTION_TOGGLE, 21))
        rv.setOnClickPendingIntent(R.id.widget_play, service(ctx, PlayerService.ACTION_TOGGLE, 22))
        rv.setOnClickPendingIntent(R.id.widget_next, service(ctx, PlayerService.ACTION_NEXT, 23))
        rv.setOnClickPendingIntent(R.id.widget_title, openApp(ctx, 24))
        val circle = circleArt(ctx, t?.albumId ?: -1, px)
        if (circle != null) rv.setImageViewBitmap(R.id.widget_record, circle)
        if (Build.VERSION.SDK_INT >= 31) {
            rv.setViewLayoutWidth(R.id.widget_record, sizeDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            rv.setViewLayoutHeight(R.id.widget_record, sizeDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            rv.setFloat(R.id.widget_record, "setRotation", recordAngle)
        }
        m.updateAppWidget(id, rv)
    }

    private fun accentColor(): Int = Theme.accents.getOrElse(Theme.accent) { Theme.accents[0] }.color.toInt()

    private fun recordSizeDp(m: AppWidgetManager, id: Int): Int {
        val opts = m.getAppWidgetOptions(id)
        val w = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
        val h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
        val side = if (w <= 0 || h <= 0) 110 else minOf(w, h)
        return (side - 2).coerceIn(56, 320)
    }

    private fun art(ctx: Context, albumId: Long): Bitmap? {
        if (albumId <= 0) return null
        if (artBitmap != null && albumId == artKey) return artBitmap
        val b = Covers.load(ctx, albumId, ART_SIZE) ?: return null
        artBitmap = b
        artKey = albumId
        return b
    }

    private fun circleArt(ctx: Context, albumId: Long, px: Int): Bitmap? {
        if (albumId <= 0) return null
        val bucket = when {
            px <= 256 -> 256
            px <= 512 -> 512
            else -> 768
        }
        val key = "$albumId:$bucket"
        recordArts[key]?.let { return it }
        val src = Covers.load(ctx, albumId, bucket) ?: return null
        val side = minOf(src.width, src.height)
        val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val out = Bitmap.createBitmap(bucket, bucket, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val r = bucket / 2f
        canvas.drawCircle(r, r, r, paint)
        val hole = Paint(Paint.ANTI_ALIAS_FLAG)
        hole.color = 0xAA0E1116.toInt()
        canvas.drawCircle(r, r, bucket * 0.035f, hole)
        hole.color = 0x66FFFFFF
        canvas.drawCircle(r, r, bucket * 0.018f, hole)
        if (recordArts.size > 6) recordArts.clear()
        recordArts[key] = out
        return out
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
