package com.oldschool.engine

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import java.io.File

object Covers {
    private const val ART_URI = "content://media/external/audio/albumart"
    private const val CACHE_BYTES = 48 * 1024 * 1024
    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "bmp")
    private val ART_NAMES = setOf("cover", "folder", "front", "album", "albumart", "artwork", "albumartsmall")

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun load(context: Context, albumId: Long, sizePx: Int): Bitmap? {
        if (albumId <= 0) return null
        val bucket = bucketOf(sizePx)
        val key = "$albumId:$bucket"
        cache.get(key)?.let { return it }
        val bytes = pickBytes(context, albumId, bucket) ?: return null
        val bmp = decode(bytes, bucket) ?: return null
        cache.put(key, bmp)
        return bmp
    }

    private val colorCache = java.util.concurrent.ConcurrentHashMap<Long, Int>()

    fun dominantColor(context: Context, albumId: Long): Int? {
        if (albumId <= 0) return null
        colorCache[albumId]?.let { return it }
        val bmp = load(context, albumId, 64) ?: return null
        val color = try {
            dominant(bmp)
        } catch (e: Exception) {
            null
        } ?: return null
        if (colorCache.size > 200) colorCache.clear()
        colorCache[albumId] = color
        return color
    }

    private fun dominant(src: Bitmap): Int? {
        val small = Bitmap.createScaledBitmap(src, 16, 16, true)
        val hsv = FloatArray(3)
        val counts = HashMap<Int, Int>()
        val sums = HashMap<Int, IntArray>()
        for (y in 0 until small.height) {
            for (x in 0 until small.width) {
                val px = small.getPixel(x, y)
                if (android.graphics.Color.alpha(px) < 128) continue
                android.graphics.Color.colorToHSV(px, hsv)
                if (hsv[2] < 0.12f) continue
                if (hsv[1] < 0.12f && hsv[2] > 0.9f) continue
                val r = android.graphics.Color.red(px)
                val g = android.graphics.Color.green(px)
                val b = android.graphics.Color.blue(px)
                val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                counts[key] = (counts[key] ?: 0) + 1
                val sum = sums[key] ?: IntArray(3)
                sum[0] += r
                sum[1] += g
                sum[2] += b
                sums[key] = sum
            }
        }
        if (counts.isEmpty()) return null
        var bestKey = -1
        var bestScore = -1f
        for ((key, n) in counts) {
            val sum = sums[key] ?: continue
            val px = android.graphics.Color.rgb(sum[0] / n, sum[1] / n, sum[2] / n)
            android.graphics.Color.colorToHSV(px, hsv)
            val score = n * (0.35f + hsv[1])
            if (score > bestScore) {
                bestScore = score
                bestKey = key
            }
        }
        if (bestKey < 0) return null
        val sum = sums[bestKey] ?: return null
        val n = counts[bestKey] ?: return null
        val px = android.graphics.Color.rgb(sum[0] / n, sum[1] / n, sum[2] / n)
        android.graphics.Color.colorToHSV(px, hsv)
        return android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], maxOf(hsv[1], 0.45f), 0.85f))
    }

    private fun bucketOf(sizePx: Int): Int = when {
        sizePx <= 128 -> 128
        sizePx <= 256 -> 256
        sizePx <= 512 -> 512
        sizePx <= 768 -> 768
        sizePx <= 1024 -> 1024
        else -> 1536
    }

    private fun pickBytes(context: Context, albumId: Long, bucket: Int): ByteArray? {
        var best: ByteArray? = null
        var bestDim = 0
        val sources: List<() -> ByteArray?> = listOf(
            { bytesFromFolder(context, albumId) },
            { bytesEmbedded(context, albumId) },
            { bytesFromStore(context, albumId) }
        )
        for (source in sources) {
            if (bestDim >= bucket) break
            val bytes = try {
                source()
            } catch (e: Exception) {
                null
            }
            if (bytes == null || bytes.isEmpty()) continue
            val dim = maxDim(bytes)
            if (dim > bestDim) {
                best = bytes
                bestDim = dim
            }
        }
        return best
    }

    private fun maxDim(bytes: ByteArray): Int {
        return try {
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            maxOf(bounds.outWidth, bounds.outHeight)
        } catch (e: Exception) {
            0
        }
    }

    private fun trackOf(context: Context, albumId: Long): AudioFile? =
        Library.tracks(context).firstOrNull { it.albumId == albumId }

    private fun bytesFromFolder(context: Context, albumId: Long): ByteArray? {
        val track = trackOf(context, albumId) ?: return null
        val dir = File(track.path.substringBeforeLast('/'))
        val files = dir.listFiles() ?: return null
        var best: File? = null
        for (f in files) {
            if (!f.isFile) continue
            val lower = f.name.lowercase()
            val base = lower.substringBeforeLast('.', "")
            val ext = lower.substringAfterLast('.', "")
            if (ext !in IMAGE_EXT) continue
            if (base !in ART_NAMES && !base.startsWith("cover") && !base.startsWith("folder")) continue
            if (best == null || f.length() > best.length()) best = f
        }
        return best?.let {
            try {
                it.readBytes()
            } catch (e: Exception) {
                null
            }
        }
    }

    private fun bytesEmbedded(context: Context, albumId: Long): ByteArray? {
        val track = trackOf(context, albumId) ?: return null
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(track.path)
            return mmr.embeddedPicture
        } catch (e: Exception) {
            return null
        } finally {
            try {
                mmr.release()
            } catch (e: Exception) {
            }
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
}
