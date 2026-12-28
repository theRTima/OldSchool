package com.oldschool.player

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import com.oldschool.engine.Covers
import java.util.concurrent.ConcurrentHashMap

object Widgets {
    private const val RECORD_SIZE = 1024
    private const val RECORD_STEP = 15f

    private val recordArts = ConcurrentHashMap<String, Bitmap>()
    private val roundedArts = ConcurrentHashMap<String, Bitmap>()
    private val placeholderCircles = ConcurrentHashMap<String, Bitmap>()
    private val recordLayouts = ConcurrentHashMap<Int, Int>()
    private var recordAngle = 0f

    private data class WidgetStyle(
        val light: Boolean,
        val bg: Int,
        val btn: Int,
        val text: Int,
        val dim: Int,
        val accent: Int,
        val placeholder: Int
    )

    private data class WidgetSize(val w: Int, val h: Int)

    fun updateAll(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx)
        try {
            updateToggle(ctx, m)
        } catch (e: Exception) {
        }
        try {
            updateNowPlaying(ctx, m)
        } catch (e: Exception) {
        }
        try {
            updatePlayer(ctx, m)
        } catch (e: Exception) {
        }
        try {
            updateRecord(ctx, m)
        } catch (e: Exception) {
        }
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
        for (id in ids) {
            val layout = recordLayouts[id] ?: R.layout.widget_record
            val pv = RemoteViews(ctx.packageName, layout)
            pv.setFloat(R.id.widget_record, "setRotation", recordAngle)
            try {
                m.partiallyUpdateAppWidget(id, pv)
            } catch (e: Exception) {
            }
        }
    }

    private fun ids(m: AppWidgetManager, ctx: Context, cls: Class<*>): IntArray =
        m.getAppWidgetIds(ComponentName(ctx, cls))

    private fun style(ctx: Context): WidgetStyle {
        val mode = Settings.theme(ctx)
        val light = mode == Theme.LIGHT
        val raw = accentOf(ctx)
        val accent = if (light) mix(raw, 0xFF000000.toInt(), 0.30f) else raw
        val bg = when (mode) {
            Theme.AMOLED -> R.drawable.widget_bg_amoled
            Theme.LIGHT -> R.drawable.widget_bg_light
            else -> R.drawable.widget_bg
        }
        val btn = if (light) R.drawable.widget_btn_circle_light else R.drawable.widget_btn_circle_dark
        val text = if (light) 0xFF14171C.toInt() else 0xFFFFFFFF.toInt()
        val dim = if (light) 0x9920242A.toInt() else 0xB3FFFFFF.toInt()
        val placeholder = if (light) 0x6620242A.toInt() else 0x80FFFFFF.toInt()
        return WidgetStyle(light, bg, btn, text, dim, accent, placeholder)
    }

    private fun accentOf(ctx: Context): Int {
        val index = Settings.accent(ctx)
        if (index == Theme.CUSTOM) return Settings.accentCustom(ctx)
        return Theme.accents.getOrElse(index) { Theme.accents[0] }.color.toInt()
    }

    private fun mix(color: Int, target: Int, amount: Float): Int {
        val inv = 1f - amount
        val r = (((color shr 16) and 0xFF) * inv + ((target shr 16) and 0xFF) * amount).toInt().coerceIn(0, 255)
        val g = (((color shr 8) and 0xFF) * inv + ((target shr 8) and 0xFF) * amount).toInt().coerceIn(0, 255)
        val b = ((color and 0xFF) * inv + (target and 0xFF) * amount).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun size(ctx: Context, m: AppWidgetManager, id: Int, defW: Int, defH: Int): WidgetSize {
        val o = m.getAppWidgetOptions(id)
        val minW = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val minH = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val maxW = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        val maxH = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
        val landscape = ctx.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val w = if (landscape) {
            when {
                maxW > 0 -> maxW
                minW > 0 -> minW
                else -> defW
            }
        } else {
            when {
                minW > 0 -> minW
                maxW > 0 -> maxW
                else -> defW
            }
        }
        val h = if (landscape) {
            when {
                minH > 0 -> minH
                maxH > 0 -> maxH
                else -> defH
            }
        } else {
            when {
                maxH > 0 -> maxH
                minH > 0 -> minH
                else -> defH
            }
        }
        return WidgetSize(w, h)
    }

    private fun toggleLayout(sz: WidgetSize): Int = when {
        sz.w < 100 || sz.h < 100 -> R.layout.widget_toggle
        sz.w >= 190 && sz.h >= 190 -> R.layout.widget_toggle_large
        else -> R.layout.widget_toggle_medium
    }

    private fun nowPlayingLayout(sz: WidgetSize): Int = when {
        sz.w >= 160 && sz.h >= 150 -> R.layout.widget_now_playing_large
        sz.w >= 170 -> R.layout.widget_now_playing
        sz.w >= 95 -> R.layout.widget_now_playing_small
        else -> R.layout.widget_now_playing_tiny
    }

    private fun playerLayout(sz: WidgetSize): Int = when {
        sz.w >= 220 && sz.h >= 170 -> R.layout.widget_player_large
        sz.h < 92 -> R.layout.widget_player_small
        sz.w < 125 || sz.h < 125 -> R.layout.widget_player_tiny
        else -> R.layout.widget_player
    }

    private fun recordLayout(sz: WidgetSize): Int = when {
        sz.w >= 200 && sz.h >= 200 -> R.layout.widget_record_large
        sz.w >= 160 && sz.h < 130 -> R.layout.widget_record_wide
        sz.w < 96 || sz.h < 96 -> R.layout.widget_record_tiny
        else -> R.layout.widget_record
    }

    private fun updateToggle(ctx: Context, m: AppWidgetManager) {
        val ids = ids(m, ctx, WidgetToggleProvider::class.java)
        if (ids.isEmpty()) return
        val st = style(ctx)
        val icon = if (PlayerState.playing) R.drawable.ic_pause else R.drawable.ic_play
        val track = PlayerState.track
        val title = track?.title ?: ctx.getString(R.string.app_name)
        val status = when {
            PlayerState.playing -> "Playing"
            track != null -> "Paused"
            else -> ctx.getString(R.string.widget_idle)
        }
        for (id in ids) {
            val layout = toggleLayout(size(ctx, m, id, 60, 60))
            val rv = RemoteViews(ctx.packageName, layout)
            rv.setInt(R.id.widget_root, "setBackgroundResource", st.bg)
            rv.setInt(R.id.widget_toggle_icon, "setBackgroundResource", st.btn)
            rv.setInt(R.id.widget_toggle_icon, "setColorFilter", st.accent)
            rv.setImageViewResource(R.id.widget_toggle_icon, icon)
            rv.setTextColor(R.id.widget_title, st.text)
            rv.setTextColor(R.id.widget_artist, st.dim)
            rv.setTextViewText(R.id.widget_title, title)
            rv.setTextViewText(R.id.widget_artist, status)
            rv.setOnClickPendingIntent(R.id.widget_root, service(ctx, PlayerService.ACTION_TOGGLE, 10))
            rv.setOnClickPendingIntent(R.id.widget_toggle_icon, service(ctx, PlayerService.ACTION_TOGGLE, 10))
            rv.setOnClickPendingIntent(R.id.widget_title, openApp(ctx, 25))
            m.updateAppWidget(id, rv)
        }
    }

    private fun styleNowPlaying(rv: RemoteViews, st: WidgetStyle) {
        rv.setInt(R.id.widget_root, "setBackgroundResource", st.bg)
        rv.setTextColor(R.id.widget_title, st.text)
        rv.setTextColor(R.id.widget_artist, st.dim)
        rv.setInt(R.id.widget_prev, "setColorFilter", st.dim)
        rv.setInt(R.id.widget_next, "setColorFilter", st.dim)
        rv.setInt(R.id.widget_play, "setBackgroundResource", st.btn)
        rv.setInt(R.id.widget_play, "setColorFilter", st.accent)
        tintProgress(rv, st)
    }

    private fun updateNowPlaying(ctx: Context, m: AppWidgetManager) {
        val ids = ids(m, ctx, WidgetNowPlayingProvider::class.java)
        if (ids.isEmpty()) return
        val st = style(ctx)
        val t = PlayerState.track
        val title = t?.title ?: ctx.getString(R.string.app_name)
        val artist = t?.artist?.ifEmpty { null } ?: ctx.getString(R.string.widget_idle)
        val icon = if (PlayerState.playing) R.drawable.ic_pause else R.drawable.ic_play
        for (id in ids) {
            val sz = size(ctx, m, id, 250, 60)
            val layout = nowPlayingLayout(sz)
            val rv = RemoteViews(ctx.packageName, layout)
            styleNowPlaying(rv, st)
            rv.setTextViewText(R.id.widget_title, title)
            rv.setTextViewText(R.id.widget_artist, artist)
            rv.setImageViewResource(R.id.widget_play, icon)
            rv.setProgressBar(R.id.widget_progress, 100, progressPercent(), false)
            rv.setOnClickPendingIntent(R.id.widget_prev, service(ctx, PlayerService.ACTION_PREV, 11))
            rv.setOnClickPendingIntent(R.id.widget_play, service(ctx, PlayerService.ACTION_TOGGLE, 12))
            rv.setOnClickPendingIntent(R.id.widget_next, service(ctx, PlayerService.ACTION_NEXT, 13))
            rv.setOnClickPendingIntent(R.id.widget_title, openApp(ctx, 14))
            rv.setOnClickPendingIntent(R.id.widget_root, openApp(ctx, 26))
            m.updateAppWidget(id, rv)
        }
    }

    private fun progressPercent(): Int {
        val dur = PlayerState.duration
        if (dur <= 0) return 0
        return ((PlayerState.position.coerceIn(0, dur) * 100L) / dur).toInt()
    }

    private fun stylePlayer(rv: RemoteViews, st: WidgetStyle) {
        rv.setInt(R.id.widget_root, "setBackgroundResource", st.bg)
        rv.setTextColor(R.id.widget_title, st.text)
        rv.setTextColor(R.id.widget_artist, st.dim)
        rv.setInt(R.id.widget_prev, "setColorFilter", st.dim)
        rv.setInt(R.id.widget_next, "setColorFilter", st.dim)
        rv.setInt(R.id.widget_play, "setBackgroundResource", st.btn)
        rv.setInt(R.id.widget_play, "setColorFilter", st.accent)
        rv.setInt(R.id.widget_art_placeholder, "setColorFilter", st.placeholder)
        tintProgress(rv, st)
    }

    private fun tintProgress(rv: RemoteViews, st: WidgetStyle) {
        if (Build.VERSION.SDK_INT < 31) return
        rv.setColorStateList(R.id.widget_progress, "setProgressTintList", ColorStateList.valueOf(st.accent))
        val track = if (st.light) 0x3314171C else 0x33FFFFFF
        rv.setColorStateList(R.id.widget_progress, "setProgressBackgroundTintList", ColorStateList.valueOf(track))
    }

    private fun updatePlayer(ctx: Context, m: AppWidgetManager) {
        val ids = ids(m, ctx, WidgetPlayerProvider::class.java)
        if (ids.isEmpty()) return
        val st = style(ctx)
        val t = PlayerState.track
        val title = t?.title ?: ctx.getString(R.string.app_name)
        val artist = listOfNotNull(t?.artist, t?.sourceLabel).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { ctx.getString(R.string.widget_idle) }
        val icon = if (PlayerState.playing) R.drawable.ic_pause else R.drawable.ic_play
        val dur = PlayerState.duration
        for (id in ids) {
            val layout = playerLayout(size(ctx, m, id, 250, 110))
            val rv = RemoteViews(ctx.packageName, layout)
            stylePlayer(rv, st)
            rv.setTextViewText(R.id.widget_title, title)
            rv.setTextViewText(R.id.widget_artist, artist)
            rv.setImageViewResource(R.id.widget_play, icon)
            if (dur > 0) rv.setProgressBar(R.id.widget_progress, dur, PlayerState.position.coerceIn(0, dur), false)
            else rv.setProgressBar(R.id.widget_progress, 1, 0, false)
            val art = roundedArt(ctx, t?.albumId ?: -1, if (layout == R.layout.widget_player_large) 512 else 256)
            if (art != null) {
                rv.setImageViewBitmap(R.id.widget_art, art)
                rv.setViewVisibility(R.id.widget_art, View.VISIBLE)
                rv.setViewVisibility(R.id.widget_art_placeholder, View.GONE)
            } else {
                rv.setViewVisibility(R.id.widget_art, View.GONE)
                rv.setViewVisibility(R.id.widget_art_placeholder, View.VISIBLE)
            }
            rv.setOnClickPendingIntent(R.id.widget_prev, service(ctx, PlayerService.ACTION_PREV, 16))
            rv.setOnClickPendingIntent(R.id.widget_play, service(ctx, PlayerService.ACTION_TOGGLE, 17))
            rv.setOnClickPendingIntent(R.id.widget_next, service(ctx, PlayerService.ACTION_NEXT, 18))
            rv.setOnClickPendingIntent(R.id.widget_art, openApp(ctx, 19))
            rv.setOnClickPendingIntent(R.id.widget_root, openApp(ctx, 28))
            m.updateAppWidget(id, rv)
        }
    }

    private fun updateRecord(ctx: Context, m: AppWidgetManager) {
        for (id in ids(m, ctx, WidgetRecordProvider::class.java)) updateRecordWidget(ctx, m, id)
    }

    fun updateRecordWidget(ctx: Context, m: AppWidgetManager, id: Int) {
        val st = style(ctx)
        val layout = recordLayout(size(ctx, m, id, 110, 110))
        recordLayouts[id] = layout
        val t = PlayerState.track
        val rv = RemoteViews(ctx.packageName, layout)
        rv.setInt(R.id.widget_root, "setBackgroundResource", st.bg)
        rv.setTextColor(R.id.widget_title, 0xFFFFFFFF.toInt())
        rv.setTextViewText(R.id.widget_title, t?.title ?: ctx.getString(R.string.app_name))
        rv.setImageViewResource(R.id.widget_play, if (PlayerState.playing) R.drawable.ic_pause else R.drawable.ic_play)
        rv.setInt(R.id.widget_play, "setBackgroundResource", st.btn)
        rv.setInt(R.id.widget_play, "setColorFilter", st.accent)
        rv.setInt(R.id.widget_next, "setColorFilter", 0xFFFFFFFF.toInt())
        rv.setOnClickPendingIntent(R.id.widget_root, service(ctx, PlayerService.ACTION_TOGGLE, 21))
        rv.setOnClickPendingIntent(R.id.widget_record, service(ctx, PlayerService.ACTION_TOGGLE, 21))
        rv.setOnClickPendingIntent(R.id.widget_play, service(ctx, PlayerService.ACTION_TOGGLE, 22))
        rv.setOnClickPendingIntent(R.id.widget_next, service(ctx, PlayerService.ACTION_NEXT, 23))
        rv.setOnClickPendingIntent(R.id.widget_title, openApp(ctx, 24))
        val circle = circleArt(ctx, t?.albumId ?: -1, RECORD_SIZE) ?: circlePlaceholder(ctx, RECORD_SIZE, st)
        if (circle != null) rv.setImageViewBitmap(R.id.widget_record, circle)
        if (Build.VERSION.SDK_INT >= 31) {
            rv.setFloat(R.id.widget_record, "setRotation", recordAngle)
        }
        m.updateAppWidget(id, rv)
    }

    private fun roundedArt(ctx: Context, albumId: Long, px: Int): Bitmap? {
        if (albumId <= 0) return null
        val bucket = if (px <= 256) 256 else 512
        val key = "$albumId:$bucket"
        roundedArts[key]?.let { return it }
        val src = Covers.load(ctx, albumId, bucket) ?: return null
        val side = minOf(src.width, src.height)
        if (side <= 0) return null
        val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val out = Bitmap.createBitmap(bucket, bucket, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val radius = bucket * 0.16f
        canvas.drawRoundRect(0f, 0f, bucket.toFloat(), bucket.toFloat(), radius, radius, paint)
        if (roundedArts.size > 8) roundedArts.clear()
        roundedArts[key] = out
        return out
    }

    private fun circlePlaceholder(ctx: Context, px: Int, st: WidgetStyle): Bitmap? {
        val key = if (st.light) "light" else "dark"
        placeholderCircles[key]?.let { return it }
        return try {
            val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val disc = Paint(Paint.ANTI_ALIAS_FLAG)
            disc.color = if (st.light) 0x14000000 else 0x1FFFFFFF
            val r = px / 2f
            canvas.drawCircle(r, r, r * 0.94f, disc)
            val icon = ctx.getDrawable(R.drawable.ic_album)?.mutate()
            if (icon != null) {
                icon.setTint(st.placeholder)
                val inset = (px * 0.30f).toInt()
                icon.setBounds(inset, inset, px - inset, px - inset)
                icon.draw(canvas)
            }
            if (placeholderCircles.size > 2) placeholderCircles.clear()
            placeholderCircles[key] = out
            out
        } catch (e: Exception) {
            null
        }
    }

    private fun circleArt(ctx: Context, albumId: Long, px: Int): Bitmap? {
        return try {
            circleArtInner(ctx, albumId, px)
        } catch (e: Exception) {
            null
        }
    }

    private fun circleArtInner(ctx: Context, albumId: Long, px: Int): Bitmap? {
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
        if (side <= 0) return null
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
