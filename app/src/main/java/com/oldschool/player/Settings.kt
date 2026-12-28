package com.oldschool.player

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.oldschool.engine.AutoEq
import com.oldschool.engine.AutoEqProfile
import com.oldschool.engine.BandType
import com.oldschool.engine.CrossfeedPreset
import com.oldschool.engine.CrossfeedSettings
import com.oldschool.engine.DspSettings
import com.oldschool.engine.EqBand
import com.oldschool.engine.ReplayGainConfig
import com.oldschool.engine.ReplayGainMode

data class AutoEqSaved(val name: String, val text: String)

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
    fun accentCustom(c: Context) = prefs(c).getInt("accent_custom", 0xFF4FC3D9.toInt())
    fun setAccentCustom(c: Context, v: Int) = prefs(c).edit().putInt("accent_custom", v).apply()

    fun view(c: Context) = prefs(c).getInt("view", VIEW_GRID)
    fun setView(c: Context, v: Int) = prefs(c).edit().putInt("view", v).apply()

    fun gridCols(c: Context) = prefs(c).getInt("grid_cols", 2)
    fun setGridCols(c: Context, n: Int) = prefs(c).edit().putInt("grid_cols", n).apply()

    fun serverView(c: Context) = prefs(c).getInt("server_view", VIEW_GRID)
    fun setServerView(c: Context, v: Int) = prefs(c).edit().putInt("server_view", v).apply()

    fun lockScreen(c: Context) = prefs(c).getBoolean("lockscreen", true)
    fun setLockScreen(c: Context, on: Boolean) = prefs(c).edit().putBoolean("lockscreen", on).apply()

    fun notificationPermissionGranted(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    const val VOLUME_GESTURE_OFF = 0
    const val VOLUME_GESTURE_DOUBLE = 1
    const val VOLUME_GESTURE_HOLD = 2

    fun volumeGesture(c: Context): Int {
        val p = prefs(c)
        if (p.contains("volume_gesture")) return p.getInt("volume_gesture", VOLUME_GESTURE_HOLD).coerceIn(0, 2)
        if (p.contains("volume_skip") && !p.getBoolean("volume_skip", true)) return VOLUME_GESTURE_OFF
        return VOLUME_GESTURE_HOLD
    }

    fun setVolumeGesture(c: Context, v: Int) = prefs(c).edit().putInt("volume_gesture", v.coerceIn(0, 2)).apply()

    fun audioDiag(c: Context) = prefs(c).getBoolean("audio_diag", false)
    fun setAudioDiag(c: Context, on: Boolean) = prefs(c).edit().putBoolean("audio_diag", on).apply()

    fun outputBits(c: Context) = prefs(c).getInt("output_bits", 1).coerceIn(0, 3)
    fun setOutputBits(c: Context, v: Int) = prefs(c).edit().putInt("output_bits", v.coerceIn(0, 3)).apply()
    fun dither(c: Context) = prefs(c).getBoolean("dither", true)
    fun setDither(c: Context, on: Boolean) = prefs(c).edit().putBoolean("dither", on).apply()

    fun repeat(c: Context) = prefs(c).getInt("repeat", REPEAT_ALL)
    fun setRepeat(c: Context, mode: Int) = prefs(c).edit().putInt("repeat", mode).apply()

    fun streamQuality(c: Context) = prefs(c).getInt("stream_quality", QUALITY_NATIVE).coerceIn(0, 2)
    fun setStreamQuality(c: Context, v: Int) = prefs(c).edit().putInt("stream_quality", v.coerceIn(0, 2)).apply()

    fun downloadQuality(c: Context) = prefs(c).getInt("download_quality", QUALITY_NATIVE).coerceIn(0, 2)
    fun setDownloadQuality(c: Context, v: Int) = prefs(c).edit().putInt("download_quality", v.coerceIn(0, 2)).apply()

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

    val eqFreqs = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
    const val EQ_Q = 1.41

    fun dspEnabled(c: Context) = prefs(c).getBoolean("dsp_enabled", false)
    fun setDspEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean("dsp_enabled", on).apply()

    fun dspPreamp(c: Context) = prefs(c).getFloat("dsp_preamp", 0f).toDouble()
    fun setDspPreamp(c: Context, db: Double) = prefs(c).edit().putFloat("dsp_preamp", db.toFloat()).apply()

    fun dspBalance(c: Context) = prefs(c).getFloat("dsp_balance", 0f).toDouble()
    fun setDspBalance(c: Context, v: Double) = prefs(c).edit().putFloat("dsp_balance", v.toFloat()).apply()

    fun dspMono(c: Context) = prefs(c).getBoolean("dsp_mono", false)
    fun setDspMono(c: Context, on: Boolean) = prefs(c).edit().putBoolean("dsp_mono", on).apply()

    fun dspGains(c: Context): DoubleArray {
        val out = DoubleArray(eqFreqs.size)
        val raw = prefs(c).getString("dsp_gains", null) ?: return out
        try {
            val a = org.json.JSONArray(raw)
            for (i in out.indices) out[i] = a.optDouble(i, 0.0)
        } catch (e: Exception) {
        }
        return out
    }

    fun setDspGains(c: Context, gains: DoubleArray) {
        val a = org.json.JSONArray()
        for (g in gains) a.put(g)
        prefs(c).edit().putString("dsp_gains", a.toString()).apply()
    }

    private fun encodeProfiles(list: List<AutoEqSaved>): String {
        val a = org.json.JSONArray()
        for (p in list) {
            val o = org.json.JSONObject()
            o.put("name", p.name)
            o.put("text", p.text)
            a.put(o)
        }
        return a.toString()
    }

    private fun decodeProfiles(raw: String?): ArrayList<AutoEqSaved> {
        val out = ArrayList<AutoEqSaved>()
        if (raw.isNullOrBlank()) return out
        try {
            val a = org.json.JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val n = o.optString("name", "")
                val t = o.optString("text", "")
                if (n.isNotBlank() && t.isNotBlank()) out.add(AutoEqSaved(n, t))
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun migrateLegacyAutoEq(c: Context, list: ArrayList<AutoEqSaved>) {
        val p = prefs(c)
        val oldText = p.getString("dsp_autoeq_text", "") ?: ""
        if (oldText.isBlank()) return
        val oldName = p.getString("dsp_autoeq_name", "") ?: ""
        val ed = p.edit().remove("dsp_autoeq_name").remove("dsp_autoeq_text")
        if (oldName.isNotBlank() && list.none { it.name == oldName }) {
            list.add(0, AutoEqSaved(oldName, oldText))
            ed.putString("dsp_autoeq_profiles", encodeProfiles(list))
            if ((p.getString("dsp_autoeq_active", "") ?: "").isBlank()) ed.putString("dsp_autoeq_active", oldName)
        }
        ed.apply()
    }

    fun dspAutoEqProfiles(c: Context): List<AutoEqSaved> {
        val list = decodeProfiles(prefs(c).getString("dsp_autoeq_profiles", null))
        migrateLegacyAutoEq(c, list)
        return list
    }

    fun saveDspAutoEq(c: Context, name: String, text: String) {
        val list = dspAutoEqProfiles(c).filter { it.name != name }.toMutableList()
        list.add(0, AutoEqSaved(name, text))
        prefs(c).edit().putString("dsp_autoeq_profiles", encodeProfiles(list)).putString("dsp_autoeq_active", name).apply()
    }

    fun setDspAutoEqActive(c: Context, name: String) {
        if (name.isBlank()) prefs(c).edit().remove("dsp_autoeq_active").apply()
        else prefs(c).edit().putString("dsp_autoeq_active", name).apply()
    }

    fun removeDspAutoEq(c: Context, name: String) {
        val list = dspAutoEqProfiles(c).filter { it.name != name }
        val ed = prefs(c).edit().putString("dsp_autoeq_profiles", encodeProfiles(list))
        if (dspAutoEqActiveName(c) == name) ed.remove("dsp_autoeq_active")
        ed.apply()
    }

    fun dspAutoEqActiveName(c: Context): String = prefs(c).getString("dsp_autoeq_active", "") ?: ""

    fun dspAutoEqProfile(c: Context): AutoEqProfile? {
        val active = dspAutoEqActiveName(c)
        if (active.isBlank()) return null
        val saved = dspAutoEqProfiles(c).firstOrNull { it.name == active } ?: return null
        return AutoEq.parseProfile(saved.name, saved.text)
    }

    fun dspSettings(c: Context): DspSettings {
        val profile = dspAutoEqProfile(c)
        val bands: List<EqBand>
        val preampDb: Double
        if (profile != null) {
            bands = profile.bands
            preampDb = profile.preampDb
        } else {
            val gains = dspGains(c)
            val list = ArrayList<EqBand>()
            for (i in eqFreqs.indices) {
                if (gains[i] == 0.0) continue
                list.add(EqBand(BandType.PEAKING, eqFreqs[i], gains[i], EQ_Q))
            }
            bands = list
            preampDb = dspPreamp(c)
        }
        return DspSettings(
            enabled = dspEnabled(c),
            preampDb = preampDb,
            bands = bands,
            balance = dspBalance(c),
            mono = dspMono(c),
            crossfeed = CrossfeedSettings(crossfeedEnabled(c), crossfeedPreset(c))
        )
    }

    fun rgMode(c: Context): ReplayGainMode {
        return when (prefs(c).getString("rg_mode", "off") ?: "off") {
            "auto" -> ReplayGainMode.AUTO
            "track" -> ReplayGainMode.TRACK
            "album" -> ReplayGainMode.ALBUM
            else -> ReplayGainMode.OFF
        }
    }

    fun setRgMode(c: Context, m: ReplayGainMode) {
        val s = when (m) {
            ReplayGainMode.AUTO -> "auto"
            ReplayGainMode.TRACK -> "track"
            ReplayGainMode.ALBUM -> "album"
            else -> "off"
        }
        prefs(c).edit().putString("rg_mode", s).apply()
    }

    fun rgPreventClipping(c: Context) = prefs(c).getBoolean("rg_clip", true)
    fun setRgPreventClipping(c: Context, on: Boolean) = prefs(c).edit().putBoolean("rg_clip", on).apply()
    fun rgConfig(c: Context) = ReplayGainConfig(rgMode(c), rgPreventClipping(c))

    fun crossfeedEnabled(c: Context) = prefs(c).getBoolean("cf_enabled", false)
    fun setCrossfeedEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean("cf_enabled", on).apply()

    fun crossfeedPreset(c: Context): CrossfeedPreset {
        return when (prefs(c).getInt("cf_preset", 1)) {
            0 -> CrossfeedPreset.LOW
            2 -> CrossfeedPreset.HIGH
            else -> CrossfeedPreset.MEDIUM
        }
    }

    fun setCrossfeedPreset(c: Context, p: CrossfeedPreset) {
        val i = when (p) {
            CrossfeedPreset.LOW -> 0
            CrossfeedPreset.MEDIUM -> 1
            CrossfeedPreset.HIGH -> 2
        }
        prefs(c).edit().putInt("cf_preset", i).apply()
    }

    const val WIDGET_THEME_APP = 0
    const val WIDGET_THEME_SYSTEM = 1
    const val WIDGET_THEME_CUSTOM = 2

    fun widgetRecordRecent(c: Context) = prefs(c).getBoolean("widget_record_recent", true)
    fun setWidgetRecordRecent(c: Context, on: Boolean) = prefs(c).edit().putBoolean("widget_record_recent", on).apply()

    fun widgetRecordControls(c: Context) = prefs(c).getBoolean("widget_record_controls", true)
    fun setWidgetRecordControls(c: Context, on: Boolean) = prefs(c).edit().putBoolean("widget_record_controls", on).apply()

    fun widgetRecordBg(c: Context) = prefs(c).getBoolean("widget_record_bg", false)
    fun setWidgetRecordBg(c: Context, on: Boolean) = prefs(c).edit().putBoolean("widget_record_bg", on).apply()

    fun widgetPlayerBg(c: Context) = prefs(c).getBoolean("widget_player_bg", true)
    fun setWidgetPlayerBg(c: Context, on: Boolean) = prefs(c).edit().putBoolean("widget_player_bg", on).apply()

    fun widgetRecordTheme(c: Context) = prefs(c).getInt("widget_record_theme", WIDGET_THEME_APP).coerceIn(0, 2)
    fun setWidgetRecordTheme(c: Context, v: Int) = prefs(c).edit().putInt("widget_record_theme", v.coerceIn(0, 2)).apply()

    fun widgetRecordColor(c: Context) = prefs(c).getInt("widget_record_color", 0xFFF26B9B.toInt())
    fun setWidgetRecordColor(c: Context, v: Int) = prefs(c).edit().putInt("widget_record_color", v).apply()

    fun widgetPlayerTheme(c: Context) = prefs(c).getInt("widget_player_theme", WIDGET_THEME_APP).coerceIn(0, 2)
    fun setWidgetPlayerTheme(c: Context, v: Int) = prefs(c).edit().putInt("widget_player_theme", v.coerceIn(0, 2)).apply()

    fun widgetPlayerColor(c: Context) = prefs(c).getInt("widget_player_color", 0xFF4FC3D9.toInt())
    fun setWidgetPlayerColor(c: Context, v: Int) = prefs(c).edit().putInt("widget_player_color", v).apply()

    fun recentAlbums(c: Context) = prefs(c).getString("recent_albums", "") ?: ""
    fun setRecentAlbums(c: Context, v: String) = prefs(c).edit().putString("recent_albums", v).apply()
}
