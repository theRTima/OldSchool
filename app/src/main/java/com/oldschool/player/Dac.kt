package com.oldschool.player

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object Dac {
    private const val ACTION_PERMISSION = "com.oldschool.player.DAC_PERMISSION"

    var present by mutableStateOf(false)
    var name by mutableStateOf("")
    var supported by mutableStateOf(false)
    var minRaw by mutableStateOf(0)
    var maxRaw by mutableStateOf(0)
    var currentRaw by mutableStateOf(0)
    var granted by mutableStateOf(false)

    private var device: UsbDevice? = null
    private var connection: UsbDeviceConnection? = null
    private var fuId = -1
    private var acInterface = -1
    private var receiver: BroadcastReceiver? = null
    private var originalRaw = 0
    private var deviceKey = ""
    private var prefs: SharedPreferences? = null

    const val UI_STEPS = 25

    val floorRaw: Int get() = maxOf(minRaw, -80 * 256)

    fun steps(): Int = if (supported && maxRaw > floorRaw) UI_STEPS else 0

    fun fraction(): Float {
        val lo = floorRaw
        val span = (maxRaw - lo).toFloat()
        if (span <= 0f) return 0f
        return ((currentRaw - lo) / span).coerceIn(0f, 1f)
    }

    fun db(): String = "%.1f dB".format(currentRaw / 256f)

    fun setFraction(ctx: Context, f: Float) {
        if (!supported) return
        val lo = floorRaw
        val target = (lo + ((maxRaw - lo) * f.coerceIn(0f, 1f)).toInt()).coerceIn(lo, maxRaw)
        setRaw(target)
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("dac_vol_" + deviceKey, currentRaw).apply()
    }

    private fun setRaw(value: Int): Boolean {
        val conn = connection ?: return false
        if (fuId < 0 || acInterface < 0) return false
        val target = value.coerceIn(minRaw, maxRaw)
        for (attempt in 0..1) {
            try {
                val data = byteArrayOf((target and 0xFF).toByte(), ((target shr 8) and 0xFF).toByte())
                val r = conn.controlTransfer(
                    0x21, 0x01,
                    (0x02 shl 8), (fuId shl 8) or acInterface,
                    data, 2, 200
                )
                if (r >= 0) {
                    val check = getParameter(0x81)
                    if (check != null) currentRaw = check
                    if (check == target) return true
                }
            } catch (e: Exception) {
            }
        }
        return false
    }

    fun refresh(ctx: Context, activity: Activity? = null) {
        val usb = ctx.getSystemService(Context.USB_SERVICE) as? UsbManager
        if (usb == null) {
            unavailable()
            return
        }
        val dev = findAudioDevice(usb)
        if (dev == null) {
            unavailable()
            return
        }
        present = true
        name = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB DAC"
        if (device != dev) {
            close()
            device = dev
            granted = usb.hasPermission(dev)
        }
        prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (connection == null && granted) open(usb, dev)
        if (connection == null && activity != null && !granted) requestPermission(usb, dev, activity)
    }

    private fun unavailable() {
        close()
        device = null
        present = false
        supported = false
        granted = false
        name = ""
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

    private fun requestPermission(usb: UsbManager, dev: UsbDevice, activity: Activity) {
        try {
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(
                activity, 0,
                Intent(ACTION_PERMISSION).setPackage(activity.packageName),
                flags or PendingIntent.FLAG_UPDATE_CURRENT
            )
            if (receiver == null) {
                val r = object : BroadcastReceiver() {
                    override fun onReceive(context: Context?, intent: Intent?) {
                        if (intent?.action == ACTION_PERMISSION) {
                            granted = true
                            refresh(context ?: return)
                        }
                    }
                }
                receiver = r
                val filter = IntentFilter(ACTION_PERMISSION)
                if (Build.VERSION.SDK_INT >= 33) {
                    activity.registerReceiver(r, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    activity.registerReceiver(r, filter)
                }
            }
            usb.requestPermission(dev, pi)
        } catch (e: Exception) {
        }
    }

    private fun open(usb: UsbManager, dev: UsbDevice) {
        try {
            val conn = usb.openDevice(dev) ?: return
            val raw = conn.rawDescriptors ?: return
            val fu = findFeatureUnit(raw)
            if (fu == null) {
                connection = conn
                supported = false
                return
            }
            connection = conn
            fuId = fu.first
            acInterface = fu.second
            val mn = getParameter(0x82)
            val mx = getParameter(0x83)
            val cur = getParameter(0x81)
            if (mn != null && mx != null && mx > mn) {
                minRaw = mn
                maxRaw = mx
                currentRaw = cur ?: mx
                originalRaw = currentRaw
                deviceKey = dev.vendorId.toString() + "_" + dev.productId.toString()
                supported = true
                val lo = floorRaw
                val saved = prefs?.getInt("dac_vol_" + deviceKey, Int.MIN_VALUE) ?: Int.MIN_VALUE
                val target = if (saved != Int.MIN_VALUE) saved.coerceIn(lo, mx) else (-12 * 256).coerceIn(lo, mx)
                setRaw(target)
            } else {
                supported = false
            }
        } catch (e: Exception) {
            supported = false
        }
    }

    private fun getParameter(request: Int): Int? {
        val conn = connection ?: return null
        if (fuId < 0 || acInterface < 0) return null
        return try {
            val data = ByteArray(2)
            val r = conn.controlTransfer(0xA1, request, 0x0200, (fuId shl 8) or acInterface, data, 2, 200)
            if (r >= 2) {
                (data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8)
            } else null
        } catch (e: Exception) {
            null
        }
    }

    private fun findFeatureUnit(raw: ByteArray): Pair<Int, Int>? {
        var i = 0
        var acInterface = -1
        while (i + 2 <= raw.size) {
            val len = raw[i].toInt() and 0xFF
            if (len == 0) break
            val type = raw[i + 1].toInt() and 0xFF
            if (i + len > raw.size) break
            if (type == 0x04 && len >= 9) {
                val intfNumber = raw[i + 2].toInt() and 0xFF
                val subClass = raw[i + 6].toInt() and 0xFF
                if (subClass == 0x01) acInterface = intfNumber
            }
            if (type == 0x24 && len >= 6) {
                val subType = raw[i + 2].toInt() and 0xFF
                if (subType == 0x06 && acInterface >= 0) {
                    val id = raw[i + 3].toInt() and 0xFF
                    val controls = (raw[i + 4].toInt() and 0xFF) or ((raw[i + 5].toInt() and 0xFF) shl 8)
                    if (controls and 0x02 != 0) return id to acInterface
                }
            }
            i += len
        }
        return null
    }

    private fun close() {
        if (connection != null && supported && fuId >= 0 && acInterface >= 0) {
            try {
                val restore = originalRaw.coerceIn(minRaw, maxRaw)
                if (restore != 0x8000 && restore != currentRaw) setRaw(restore)
            } catch (e: Exception) {
            }
        }
        try {
            connection?.close()
        } catch (e: Exception) {
        }
        connection = null
        fuId = -1
        acInterface = -1
        supported = false
        originalRaw = 0
        deviceKey = ""
    }
}
