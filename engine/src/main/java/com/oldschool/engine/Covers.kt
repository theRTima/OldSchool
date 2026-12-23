package com.oldschool.engine

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri

object Covers {
    private const val ART_URI = "content://media/external/audio/albumart"

    fun load(context: Context, albumId: Long, sizePx: Int): Bitmap? {
        if (albumId <= 0) return null
        return try {
            val uri = ContentUris.withAppendedId(Uri.parse(ART_URI), albumId)
            context.contentResolver.openInputStream(uri)?.use { input ->
                val opts = BitmapFactory.Options()
                opts.inSampleSize = 1
                val bmp = BitmapFactory.decodeStream(input, null, opts) ?: return null
                val max = maxOf(bmp.width, bmp.height)
                if (max > sizePx) {
                    val w = Math.round(bmp.width * sizePx.toFloat() / max)
                    val h = Math.round(bmp.height * sizePx.toFloat() / max)
                    Bitmap.createScaledBitmap(bmp, maxOf(w, 1), maxOf(h, 1), true)
                } else bmp
            }
        } catch (e: Exception) {
            null
        }
    }
}
