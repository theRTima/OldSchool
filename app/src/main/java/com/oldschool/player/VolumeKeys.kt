package com.oldschool.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media.VolumeProviderCompat

class VolumeKeys(private val ctx: Context, private val am: AudioManager, private val onSkip: (Int) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var pressed = false
    private var pressUp = false
    private var pressHandled = false
    private var swallow = false

    private val holdTimer = Runnable {
        if (pressed && !pressHandled) {
            pressHandled = true
            onSkip(if (pressUp) 1 else -1)
        }
    }

    val provider: VolumeProviderCompat = object : VolumeProviderCompat(
        VolumeProviderCompat.VOLUME_CONTROL_ABSOLUTE,
        am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1),
        am.getStreamVolume(AudioManager.STREAM_MUSIC)
    ) {
        override fun onSetVolumeTo(volume: Int) {
            setVolume(volume)
        }

        override fun onAdjustVolume(direction: Int) {
            onAdjust(direction)
        }
    }

    private val mirror = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            if (intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) != AudioManager.STREAM_MUSIC) return
            syncNow()
        }
    }

    fun attach() {
        try {
            val filter = IntentFilter(ACTION_VOLUME_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(mirror, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                ctx.registerReceiver(mirror, filter)
            }
        } catch (e: Exception) {
        }
    }

    fun detach() {
        handler.removeCallbacks(holdTimer)
        try {
            ctx.unregisterReceiver(mirror)
        } catch (e: Exception) {
        }
    }

    fun syncNow() {
        try {
            provider.setCurrentVolume(am.getStreamVolume(AudioManager.STREAM_MUSIC))
        } catch (e: Exception) {
        }
    }

    private fun onAdjust(direction: Int) {
        when {
            direction > 0 -> down(true)
            direction < 0 -> down(false)
            else -> up()
        }
    }

    private fun down(up: Boolean) {
        if (pressed) {
            if (up == pressUp) {
                repeat(up)
                return
            }
            up()
        }
        pressed = true
        pressUp = up
        pressHandled = false
        swallow = false
        handler.removeCallbacks(holdTimer)
        handler.postDelayed(holdTimer, HOLD_MS)
    }

    private fun repeat(up: Boolean) {
        if (swallow) return
        if (!pressHandled) {
            pressHandled = true
            handler.removeCallbacks(holdTimer)
            onSkip(if (up) 1 else -1)
        }
    }

    private fun up() {
        if (!pressed) return
        pressed = false
        handler.removeCallbacks(holdTimer)
        if (swallow) {
            swallow = false
            return
        }
        if (pressHandled) return
        applyStep(pressUp)
    }

    private fun applyStep(up: Boolean) {
        try {
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )
        } catch (e: Exception) {
        }
        syncNow()
    }

    private fun setVolume(volume: Int) {
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, volume.coerceIn(0, max), AudioManager.FLAG_SHOW_UI)
        } catch (e: Exception) {
        }
        syncNow()
    }

    companion object {
        private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val HOLD_MS = 400L

        fun remoteEligible(): Boolean {
            if (Build.VERSION.SDK_INT >= 36) return true
            if (Build.VERSION.SDK_INT < 31) return false
            return try {
                val res = android.content.res.Resources.getSystem()
                val id = res.getIdentifier("config_volumeAdjustmentForRemoteGroupSessions", "bool", "android")
                id != 0 && res.getBoolean(id)
            } catch (e: Exception) {
                false
            }
        }
    }
}
