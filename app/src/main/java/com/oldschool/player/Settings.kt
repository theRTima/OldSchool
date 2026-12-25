package com.oldschool.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object Settings {
    const val VIEW_LIST = 0
    const val VIEW_GRID = 1
    const val REPEAT_OFF = 0
    const val REPEAT_ALL = 1
    const val REPEAT_ONE = 2

    const val BAR_ALBUMS = "albums"
    const val BAR_TRACKS = "tracks"
    const val BAR_SEARCH = "search"
    const val BAR_PLAYLISTS = "playlists"
    const val BAR_SETTINGS = "settings"
    const val BAR_SERVERS = "servers"
    val barDefault = listOf(BAR_ALBUMS, BAR_TRACKS, BAR_SEARCH, BAR_PLAYLISTS, BAR_SERVERS, BAR_SETTINGS)

    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var topBarBottomState by mutableStateOf(false)

    fun topBarBottom(c: Context) = prefs(c).getBoolean("top_bar_bottom", false)
    fun setTopBarBottom(c: Context, on: Boolean) = prefs(c).edit().putBoolean("top_bar_bottom", on).apply()

    fun topBar(c: Context): List<String> {
        val raw = prefs(c).getString("top_bar", null) ?: return barDefault
        val out = raw.split(",").filter { it in barDefault }
        return out
    }

    fun setTopBar(c: Context, list: List<String>) =
        prefs(c).edit().putString("top_bar", list.joinToString(",")).apply()

    fun folders(c: Context): List<String> {
        val raw = prefs(c).getString("folders", null) ?: return emptyList()
        val out = ArrayList<String>()
        try {
            val a = org.json.JSONArray(raw)
            for (i in 0 until a.length()) out.add(a.optString(i))
        } catch (e: Exception) {
        }
        return out.filter { it.isNotEmpty() }
    }

    fun setFolders(c: Context, list: List<String>) {
        prefs(c).edit().putString("folders", org.json.JSONArray(list).toString()).apply()
    }

    fun theme(c: Context) = prefs(c).getInt("theme", 0)
    fun setTheme(c: Context, v: Int) = prefs(c).edit().putInt("theme", v).apply()

    fun accent(c: Context) = prefs(c).getInt("accent", 0)
    fun setAccent(c: Context, v: Int) = prefs(c).edit().putInt("accent", v).apply()

    fun view(c: Context) = prefs(c).getInt("view", VIEW_GRID)
    fun setView(c: Context, v: Int) = prefs(c).edit().putInt("view", v).apply()

    fun gridCols(c: Context) = prefs(c).getInt("grid_cols", 2)
    fun setGridCols(c: Context, n: Int) = prefs(c).edit().putInt("grid_cols", n).apply()

    fun serverView(c: Context) = prefs(c).getInt("server_view", VIEW_GRID)
    fun setServerView(c: Context, v: Int) = prefs(c).edit().putInt("server_view", v).apply()

    fun lockScreen(c: Context) = prefs(c).getBoolean("lockscreen", true)
    fun setLockScreen(c: Context, on: Boolean) = prefs(c).edit().putBoolean("lockscreen", on).apply()

    fun volumeSkip(c: Context) = prefs(c).getBoolean("volume_skip", true)
    fun setVolumeSkip(c: Context, on: Boolean) = prefs(c).edit().putBoolean("volume_skip", on).apply()

    fun repeat(c: Context) = prefs(c).getInt("repeat", REPEAT_ALL)
    fun setRepeat(c: Context, mode: Int) = prefs(c).edit().putInt("repeat", mode).apply()

    fun keepAlive(c: Context) = prefs(c).getBoolean("keep_alive", false)
    fun setKeepAlive(c: Context, on: Boolean) = prefs(c).edit().putBoolean("keep_alive", on).apply()

    fun coverTheme(c: Context) = prefs(c).getBoolean("cover_theme", true)
    fun setCoverTheme(c: Context, on: Boolean) = prefs(c).edit().putBoolean("cover_theme", on).apply()

    fun trackSort(c: Context) = prefs(c).getInt("track_sort", 0)
    fun setTrackSort(c: Context, mode: Int) = prefs(c).edit().putInt("track_sort", mode).apply()

    fun hasSession(c: Context) = prefs(c).getString("session_path", null) != null
    fun sessionAlbum(c: Context) = prefs(c).getString("session_album", null)
    fun sessionAll(c: Context) = prefs(c).getBoolean("session_all", false)
    fun sessionQuery(c: Context) = prefs(c).getString("session_query", null)
    fun sessionIndex(c: Context) = prefs(c).getInt("session_index", 0)
    fun sessionPos(c: Context) = prefs(c).getInt("session_pos", 0)
    fun sessionPlaylist(c: Context) = prefs(c).getString("session_playlist", null)

    fun saveSession(
        c: Context,
        album: String?,
        all: Boolean,
        query: String?,
        playlist: String?,
        index: Int,
        path: String,
        pos: Int
    ) {
        prefs(c).edit()
            .putString("session_album", album)
            .putBoolean("session_all", all)
            .putString("session_query", query)
            .putString("session_playlist", playlist)
            .putInt("session_index", index)
            .putString("session_path", path)
            .putInt("session_pos", pos)
            .apply()
    }

    fun clearSession(c: Context) {
        prefs(c).edit()
            .remove("session_album")
            .remove("session_all")
            .remove("session_query")
            .remove("session_playlist")
            .remove("session_index")
            .remove("session_path")
            .remove("session_pos")
            .apply()
    }
}
