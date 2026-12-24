package com.oldschool.engine

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache

object Covers {
    private const val ART_URI = "content://media/external/audio/albumart"
    private const val CACHE_BYTES = 24 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun load(context: Context, albumId: Long, sizePx: Int): Bitmap? {
        if (albumId <= 0) return null
        val bucket = bucketOf(sizePx)
        val key = "$albumId:$bucket"
        cache.get(key)?.let { return it }
        var bmp = decode(bytesFromStore(context, albumId), bucket)
        if (bmp == null || maxOf(bmp.width, bmp.height) < bucket) {
            val hi = decode(bytesFromFile(context, albumId), bucket)
            if (hi != null) bmp = hi
        }
        if (bmp != null) cache.put(key, bmp)
        return bmp
    }

    private fun bucketOf(sizePx: Int): Int = when {
        sizePx <= 128 -> 128
        sizePx <= 256 -> 256
        sizePx <= 512 -> 512
        else -> 1024
    }

    private fun decode(bytes: ByteArray?, bucket: Int): Bitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        try {
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val max = maxOf(bounds.outWidth, bounds.outHeight)
            if (max <= 0) return null
            var sample = 1
            while (max / (sample * 2) >= bucket) sample *= 2
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            val m = maxOf(bmp.width, bmp.height)
            return if (m > bucket) {
                val w = Math.max(1, Math.round(bmp.width * bucket.toFloat() / m))
                val h = Math.max(1, Math.round(bmp.height * bucket.toFloat() / m))
                Bitmap.createScaledBitmap(bmp, w, h, true)
            } else bmp
        } catch (e: Exception) {
            return null
        }
    }

    private fun bytesFromStore(context: Context, albumId: Long): ByteArray? {
        try {
            val uri = ContentUris.withAppendedId(Uri.parse(ART_URI), albumId)
            return context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: Exception) {
            return null
        }
    }

    private fun bytesFromFile(context: Context, albumId: Long): ByteArray? {
        try {
            val track = Library.tracks(context).firstOrNull { it.albumId == albumId } ?: return null
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(track.path)
                return mmr.embeddedPicture
            } finally {
                try {
                    mmr.release()
                } catch (e: Exception) {
                }
            }
        } catch (e: Exception) {
            return null
        }
    }
}
