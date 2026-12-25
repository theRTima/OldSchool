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
            dominantOf(bmp)
        } catch (e: Exception) {
            null
        } ?: return null
        if (colorCache.size > 200) colorCache.clear()
        colorCache[albumId] = color
        return color
    }

    private const val SAMPLE_SIZE = 48

    fun dominantOf(src: Bitmap): Int? {
        return try {
            val maxDim = maxOf(src.width, src.height)
            val sample = if (maxDim > SAMPLE_SIZE) {
                val w = maxOf(1, Math.round(src.width * SAMPLE_SIZE.toFloat() / maxDim))
                val h = maxOf(1, Math.round(src.height * SAMPLE_SIZE.toFloat() / maxDim))
                Bitmap.createScaledBitmap(src, w, h, true)
            } else src
            val pixels = IntArray(sample.width * sample.height)
            sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
            CoverPalette.dominantOf(pixels)
        } catch (e: Exception) {
            null
        }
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

/**
 * Pure-JVM album-art colour analysis, free of android.graphics so it can be unit-tested on the
 * JVM and shared by local and remote covers.
 *
 * Opaque pixels are quantised into a handful of clusters (median-cut, then a few Lloyd passes),
 * and the cluster with the best `count * (1 + 0.45 * saturation)` score wins. A pure count pick
 * lets a big white border or grey block bury a colour the eye reads as the artwork's main tint;
 * the mild saturation boost lets a 50/50 colour/white split resolve to the colour while a small
 * accent (e.g. 10% on black) still loses to the dominant tone. The winning cluster's true mean
 * RGB is returned unchanged — no hue, saturation or value is forced. When the winner is
 * achromatic (black-and-white / grey artwork) the overall opaque mean is returned instead, so
 * such covers still yield a neutral tone (black+white stripes -> mid grey) rather than null or a
 * fabricated hue.
 */
object CoverPalette {
    private const val COLOR_BOOST = 0.45f
    private const val NEUTRAL_SATURATION = 0.10f
    private const val MAX_CLUSTERS = 8
    private const val REFINE_PASSES = 4

    fun dominantOf(pixels: IntArray): Int? {
        val rgb = IntArray(pixels.size)
        var n = 0
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        for (px in pixels) {
            if (((px ushr 24) and 0xFF) < 128) continue
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            rgb[n++] = (r shl 16) or (g shl 8) or b
            sumR += r
            sumG += g
            sumB += b
        }
        if (n == 0) return null
        val points = if (n == rgb.size) rgb else rgb.copyOf(n)
        val meanR = (sumR / n).toInt()
        val meanG = (sumG / n).toInt()
        val meanB = (sumB / n).toInt()
        val mean = argb(meanR, meanG, meanB)

        val centers = cluster(points)
        if (centers.isEmpty()) return mean

        val counts = IntArray(centers.size)
        val sums = Array(centers.size) { LongArray(3) }
        for (p in points) {
            val ci = nearest(centers, p)
            counts[ci]++
            sums[ci][0] += ((p ushr 16) and 0xFF).toLong()
            sums[ci][1] += ((p ushr 8) and 0xFF).toLong()
            sums[ci][2] += (p and 0xFF).toLong()
        }

        var bestR = meanR
        var bestG = meanG
        var bestB = meanB
        var bestScore = -1f
        var bestCount = 0
        for (i in centers.indices) {
            val c = counts[i]
            if (c == 0) continue
            val r = (sums[i][0] / c).toInt()
            val g = (sums[i][1] / c).toInt()
            val b = (sums[i][2] / c).toInt()
            val score = c * (1f + COLOR_BOOST * saturationOf(r, g, b))
            if (score > bestScore) {
                bestScore = score
                bestCount = c
                bestR = r
                bestG = g
                bestB = b
            }
        }
        if (bestCount == 0) return mean
        return if (saturationOf(bestR, bestG, bestB) < NEUTRAL_SATURATION) mean else argb(bestR, bestG, bestB)
    }

    private fun argb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun saturationOf(r: Int, g: Int, b: Int): Float {
        val max = maxOf(r, g, b)
        if (max == 0) return 0f
        return (max - minOf(r, g, b)).toFloat() / max
    }

    /** Median-cut boxes in [start, end) of [work], then Lloyd refinement of their means. */
    private fun cluster(points: IntArray): List<FloatArray> {
        val work = points.copyOf()
        val boxes = ArrayList<IntArray>()
        boxes.add(intArrayOf(0, work.size))
        while (boxes.size < MAX_CLUSTERS) {
            var bestIdx = -1
            var bestRange = 0
            var bestCount = 0
            var bestShift = 16
            for (i in boxes.indices) {
                val start = boxes[i][0]
                val end = boxes[i][1]
                val count = end - start
                if (count < 2) continue
                val shift = widestChannel(work, start, end)
                val range = channelRange(work, start, end, shift)
                if (range == 0) continue
                if (range > bestRange || (range == bestRange && count > bestCount)) {
                    bestRange = range
                    bestCount = count
                    bestIdx = i
                    bestShift = shift
                }
            }
            if (bestIdx < 0) break
            val start = boxes[bestIdx][0]
            val end = boxes[bestIdx][1]
            sortRange(work, start, end, bestShift)
            val mid = (start + end) / 2
            boxes[bestIdx] = intArrayOf(start, mid)
            boxes.add(intArrayOf(mid, end))
        }
        val initial = boxes.map { meanOf(work, it[0], it[1]) }
        return refine(points, initial)
    }

    private fun refine(points: IntArray, initial: List<FloatArray>): List<FloatArray> {
        var centers = initial.map { it.copyOf() }
        repeat(REFINE_PASSES) {
            val sums = Array(centers.size) { LongArray(4) }
            for (p in points) {
                val idx = nearest(centers, p)
                sums[idx][0] += ((p ushr 16) and 0xFF).toLong()
                sums[idx][1] += ((p ushr 8) and 0xFF).toLong()
                sums[idx][2] += (p and 0xFF).toLong()
                sums[idx][3]++
            }
            val next = ArrayList<FloatArray>(centers.size)
            for (s in sums) {
                val count = s[3]
                if (count == 0L) continue
                next.add(floatArrayOf(s[0].toFloat() / count, s[1].toFloat() / count, s[2].toFloat() / count))
            }
            if (next.isEmpty()) return centers
            val settled = sameCenters(centers, next)
            centers = next
            if (settled) return centers
        }
        return centers
    }

    private fun nearest(centers: List<FloatArray>, px: Int): Int {
        val r = ((px ushr 16) and 0xFF).toFloat()
        val g = ((px ushr 8) and 0xFF).toFloat()
        val b = (px and 0xFF).toFloat()
        var best = 0
        var bestDist = Float.MAX_VALUE
        for (i in centers.indices) {
            val c = centers[i]
            val dr = r - c[0]
            val dg = g - c[1]
            val db = b - c[2]
            val d = dr * dr + dg * dg + db * db
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    private fun sameCenters(a: List<FloatArray>, b: List<FloatArray>): Boolean {
        if (a.size != b.size) return false
        for (i in a.indices) {
            for (k in 0 until 3) {
                if (kotlin.math.abs(a[i][k] - b[i][k]) >= 0.5f) return false
            }
        }
        return true
    }

    private fun channelRange(work: IntArray, start: Int, end: Int, shift: Int): Int {
        var min = 255
        var max = 0
        for (i in start until end) {
            val v = (work[i] ushr shift) and 0xFF
            if (v < min) min = v
            if (v > max) max = v
        }
        return max - min
    }

    private fun widestChannel(work: IntArray, start: Int, end: Int): Int {
        val r = channelRange(work, start, end, 16)
        val g = channelRange(work, start, end, 8)
        val b = channelRange(work, start, end, 0)
        return when {
            r >= g && r >= b -> 16
            g >= b -> 8
            else -> 0
        }
    }

    private fun sortRange(work: IntArray, start: Int, end: Int, shift: Int) {
        val sorted = work.copyOfRange(start, end).sortedBy { (it ushr shift) and 0xFF }
        for (i in sorted.indices) work[start + i] = sorted[i]
    }

    private fun meanOf(work: IntArray, start: Int, end: Int): FloatArray {
        var r = 0L
        var g = 0L
        var b = 0L
        for (i in start until end) {
            val p = work[i]
            r += (p ushr 16) and 0xFF
            g += (p ushr 8) and 0xFF
            b += p and 0xFF
        }
        val n = (end - start).toFloat()
        return floatArrayOf(r / n, g / n, b / n)
    }
}
