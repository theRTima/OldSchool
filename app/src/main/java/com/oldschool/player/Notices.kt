package com.oldschool.player

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** One transient error / notice shown in the app-wide popup. */
data class Notice(val id: Long, val message: String, val at: Long = System.currentTimeMillis())

private const val STALE_NOTICE_MS = 15_000L

/**
 * App-wide error popup state. Call [show] from any thread to surface a failure; the
 * snackbar host in `App()` (MainActivity.kt) renders [current] above every screen.
 */
object Notices {
    private const val DEDUPE_MS = 2000L
    private const val MAX_KEYS = 32

    private val main = Handler(Looper.getMainLooper())
    private val recent = HashMap<String, Long>()
    private var nextId = 1L

    var current by mutableStateOf<Notice?>(null)
        private set

    /**
     * Queue a popup. Main-thread safe from any thread.
     *
     * @param key dedupe identity: a notice with the same key is ignored while one is
     *   still visible, and repeats within [minIntervalMs] are swallowed (use a longer
     *   interval to stop background loops / per-keystroke searches from spamming).
     */
    fun show(message: String, key: String = message, minIntervalMs: Long = DEDUPE_MS) {
        val text = message.trim()
        if (text.isEmpty()) return
        main.post {
            if (current?.message == text) return@post
            val now = SystemClock.uptimeMillis()
            val last = recent[key]
            if (last != null && now - last < minIntervalMs) return@post
            if (recent.size >= MAX_KEYS) recent.clear()
            recent[key] = now
            current = Notice(nextId++, text)
        }
    }

    /** Dismiss the notice with this id (no-op if a newer notice replaced it). */
    fun clear(id: Long) {
        if (current?.id == id) current = null
    }

    fun dismiss() {
        current = null
    }
}

/**
 * Renders [Notices.current] as a Material3 snackbar. The message is plain [Text], so it
 * shows up as text in a `uiautomator dump` for testing. Auto-dismisses after a few seconds.
 */
@Composable
fun NoticeHost(modifier: Modifier = Modifier) {
    val hostState = remember { SnackbarHostState() }
    val notice = Notices.current
    LaunchedEffect(notice?.id) {
        val n = notice ?: return@LaunchedEffect
        if (System.currentTimeMillis() - n.at > STALE_NOTICE_MS) {
            Notices.clear(n.id)
            return@LaunchedEffect
        }
        try {
            hostState.showSnackbar(message = n.message, duration = SnackbarDuration.Short)
        } finally {
            Notices.clear(n.id)
        }
    }
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        Snackbar(snackbarData = data)
    }
}
