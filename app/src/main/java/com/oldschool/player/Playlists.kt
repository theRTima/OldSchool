package com.oldschool.player

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Playlist(val id: String, val name: String, val paths: List<String>)

object Playlists {
    private fun prefs(c: Context) = c.getSharedPreferences("playlists", Context.MODE_PRIVATE)

    fun list(c: Context): List<Playlist> {
        val raw = prefs(c).getString("list", null) ?: return emptyList()
        val out = ArrayList<Playlist>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val name = o.optString("name")
                val paths = ArrayList<String>()
                val pa = o.optJSONArray("paths") ?: JSONArray()
                for (j in 0 until pa.length()) paths.add(pa.optString(j))
                if (id.isNotEmpty()) out.add(Playlist(id, name, paths))
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun save(c: Context, items: List<Playlist>) {
        val arr = JSONArray()
        for (p in items) {
            val o = JSONObject()
            o.put("id", p.id)
            o.put("name", p.name)
            o.put("paths", JSONArray(p.paths))
            arr.put(o)
        }
        prefs(c).edit().putString("list", arr.toString()).apply()
    }

    fun byId(c: Context, id: String): Playlist? = list(c).firstOrNull { it.id == id }

    fun create(c: Context, name: String): Playlist {
        val items = list(c).toMutableList()
        val p = Playlist(System.currentTimeMillis().toString(36), name, emptyList())
        items.add(p)
        save(c, items)
        return p
    }

    fun add(c: Context, id: String, path: String): Boolean {
        val items = list(c).toMutableList()
        val i = items.indexOfFirst { it.id == id }
        if (i < 0) return false
        val p = items[i]
        if (p.paths.contains(path)) return false
        items[i] = p.copy(paths = p.paths + path)
        save(c, items)
        return true
    }

    fun removeTrack(c: Context, id: String, path: String) {
        val items = list(c).toMutableList()
        val i = items.indexOfFirst { it.id == id }
        if (i < 0) return
        items[i] = items[i].copy(paths = items[i].paths.filter { it != path })
        save(c, items)
    }

    fun delete(c: Context, id: String) {
        save(c, list(c).filter { it.id != id })
    }
}
