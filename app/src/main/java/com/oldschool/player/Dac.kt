package com.oldschool.player

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object Dac {
    var present by mutableStateOf(false)
    var name by mutableStateOf("")

    fun refresh(ctx: Context) {
        val usb = ctx.getSystemService(Context.USB_SERVICE) as? UsbManager
        val dev = usb?.let { findAudioDevice(it) }
        if (dev == null) {
            present = false
            name = ""
            return
        }
        present = true
        name = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB DAC"
    }

    private fun findAudioDevice(usb: UsbManager): UsbDevice? {
        for (d in usb.deviceList.values) {
            try {
                for (i in 0 until d.interfaceCount) {
                    if (d.getInterface(i).interfaceClass == UsbConstants.USB_CLASS_AUDIO) return d
                }
            } catch (e: Exception) {
            }
        }
        return null
    }
}
