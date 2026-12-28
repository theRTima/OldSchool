package com.oldschool.player

import android.content.Context
import com.oldschool.engine.AudioFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class RecentAlbum(val path: String, val albumId: Long, val title: String, val artist: String)

object RecentAlbums {
    private const val LIMIT = 3

    fun load(ctx: Context): List<RecentAlbum> {
        val raw = Settings.recentAlbums(ctx)
        if (raw.isEmpty()) return emptyList()
        val out = ArrayList<RecentAlbum>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val path = o.optString("path", "")
                if (path.isEmpty()) continue
                out.add(
                    RecentAlbum(
                        path = path,
                        albumId = o.optLong("albumId", 0L),
                        title = o.optString("title", ""),
                        artist = o.optString("artist", "")
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out.take(LIMIT)
    }

    fun record(ctx: Context, file: AudioFile) {
        if (file.isRemote) return
        val dir = try {
            File(file.path).parent
        } catch (e: Exception) {
            null
        } ?: return
        if (dir.isEmpty()) return
        val prev = load(ctx).filter { it.path != dir }
        val next = ArrayList<RecentAlbum>()
        next.add(RecentAlbum(dir, file.albumId, file.album.ifEmpty { File(dir).name }, file.artist))
        for (a in prev) {
            if (next.size >= LIMIT) break
            next.add(a)
        }
        val arr = JSONArray()
        for (a in next) {
            val o = JSONObject()
            o.put("path", a.path)
            o.put("albumId", a.albumId)
            o.put("title", a.title)
            o.put("artist", a.artist)
            arr.put(o)
        }
        Settings.setRecentAlbums(ctx, arr.toString())
    }
}
