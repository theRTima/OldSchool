package com.oldschool.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock

class VolumeSkip(private val ctx: Context, private val audioManager: AudioManager) {
    private var clickTime = 0L
    private var clickDir = 0
    private var volumeBefore = 0
    private var ignoreValue = -1
    private var lastVolume = -1

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent != null) handle(intent)
        }
    }

    fun start() {
        try {
            lastVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        } catch (e: Exception) {
            lastVolume = -1
        }
        val f = IntentFilter(ACTION_VOLUME_CHANGED)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                ctx.registerReceiver(receiver, f)
            }
        } catch (e: Exception) {
        }
    }

    fun stop() {
        try {
            ctx.unregisterReceiver(receiver)
        } catch (e: Exception) {
        }
    }

    private fun handle(intent: Intent) {
        if (intent.getIntExtra(EXTRA_STREAM, -1) != AudioManager.STREAM_MUSIC) return
        val value = intent.getIntExtra(EXTRA_VALUE, -1)
        val prev = intent.getIntExtra(EXTRA_PREV, -1)
        if (value < 0 || prev < 0) return
        val last = lastVolume
        lastVolume = value
        if (ignoreValue >= 0) {
            val expected = ignoreValue
            ignoreValue = -1
            if (value == expected) return
        }
        if (!Settings.volumeSkip(ctx)) return
        val service = PlayerService.instance ?: return
        if (!PlayerState.playing) return
        val pm = ctx.getSystemService(PowerManager::class.java)
        if (pm != null && pm.isInteractive) return
        // In the background (screen off, FGS) the system delays VOLUME_CHANGED_ACTION
        // deliveries by ~500 ms and tags them with a MOST_RECENT delivery group, so two
        // quick presses are coalesced into a single broadcast describing only the last
        // step. The difference from the last value we saw recovers the skipped steps.
        val delta = if (last >= 0) value - last else value - prev
        val dir: Int
        val steps: Int
        when {
            delta > 0 -> {
                dir = 1
                steps = delta
            }
            delta < 0 -> {
                dir = -1
                steps = -delta
            }
            last < 0 && value >= audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) -> {
                dir = 1
                steps = 1
            }
            last < 0 && value == 0 -> {
                dir = -1
                steps = 1
            }
            else -> {
                clickDir = 0
                clickTime = 0
                return
            }
        }
        val now = SystemClock.uptimeMillis()
        val doubleClick = clickDir == dir && now - clickTime <= DOUBLE_CLICK_MS
        if (doubleClick || steps >= 2) {
            val restore = if (doubleClick) volumeBefore else last
            clickDir = 0
            clickTime = 0
            if (dir > 0) service.next() else service.prev()
            if (restore >= 0) {
                ignoreValue = restore
                lastVolume = restore
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, restore, 0)
                } catch (e: Exception) {
                    ignoreValue = -1
                    lastVolume = value
                }
            }
        } else {
            clickDir = dir
            clickTime = now
            volumeBefore = prev
        }
    }

    companion object {
        private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val EXTRA_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        private const val EXTRA_PREV = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"
        private const val DOUBLE_CLICK_MS = 700L
    }
}
