package com.oldschool.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

class VolumeSkip(private val ctx: Context, private val audioManager: AudioManager) {
    private val handler = Handler(Looper.getMainLooper())
    private var lastVolume = -1
    private var ignoreValue = -1
    private var burstDir = 0
    private var burstSteps = 0
    private var burstStartVolume = -1
    private var lastStepAt = 0L
    private var fired = false

    private val settle = Runnable { finishBurst() }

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
        val filter = IntentFilter(ACTION_VOLUME_CHANGED)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                ctx.registerReceiver(receiver, filter)
            }
        } catch (e: Exception) {
        }
    }

    fun stop() {
        resetBurst()
        try {
            ctx.unregisterReceiver(receiver)
        } catch (e: Exception) {
        }
    }

    private fun active(): Boolean {
        if (Settings.volumeGesture(ctx) != Settings.VOLUME_GESTURE_HOLD) return false
        if (PlayerService.instance == null) return false
        if (!PlayerState.playing) return false
        val pm = ctx.getSystemService(PowerManager::class.java)
        return pm != null && !pm.isInteractive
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
        if (!active()) {
            resetBurst()
            return
        }
        if (last < 0) return
        val delta = value - last
        if (delta == 0) return
        val dir = if (delta > 0) 1 else -1
        val steps = if (delta > 0) delta else -delta
        val now = SystemClock.uptimeMillis()
        if (dir != burstDir || burstSteps == 0 || now - lastStepAt > STEP_WINDOW_MS) {
            burstDir = dir
            burstSteps = 0
            burstStartVolume = last
            fired = false
        }
        burstSteps += steps
        lastStepAt = now
        if (!fired && burstSteps >= HOLD_STEPS) {
            fired = true
            val service = PlayerService.instance ?: return
            if (dir > 0) service.next() else service.prev()
        }
        handler.removeCallbacks(settle)
        handler.postDelayed(settle, SETTLE_MS)
    }

    private fun finishBurst() {
        val restore = fired
        val target = burstStartVolume
        val current = lastVolume
        resetBurst()
        if (!restore || target < 0) return
        val clamped = target.coerceIn(0, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
        ignoreValue = clamped
        lastVolume = clamped
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0)
        } catch (e: Exception) {
            ignoreValue = -1
            lastVolume = current
        }
    }

    private fun resetBurst() {
        handler.removeCallbacks(settle)
        burstDir = 0
        burstSteps = 0
        burstStartVolume = -1
        lastStepAt = 0L
        fired = false
    }

    companion object {
        private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val EXTRA_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        private const val EXTRA_PREV = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"
        private const val HOLD_STEPS = 3
        private const val STEP_WINDOW_MS = 800L
        private const val SETTLE_MS = 400L
    }
}
