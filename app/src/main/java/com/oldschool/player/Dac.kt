package com.oldschool.player

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object Dac {
    var present by mutableStateOf(false)
    var name by mutableStateOf("")
    var type by mutableStateOf(AudioDeviceInfo.TYPE_UNKNOWN)

    fun refresh(ctx: Context) {
        val am = ctx.getSystemService(AudioManager::class.java)
        val dev = try {
            am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
            }
        } catch (e: Exception) {
            null
        }
        present = dev != null
        type = dev?.type ?: AudioDeviceInfo.TYPE_UNKNOWN
        name = dev?.productName?.toString()?.takeIf { it.isNotBlank() } ?: if (dev != null) "USB DAC" else ""
    }
}
