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
    private var uac2 = false
    private var volChannels = intArrayOf(0)
    private var receiver: BroadcastReceiver? = null
    private var originalRaw = 0
    private var deviceKey = ""
    private var prefs: SharedPreferences? = null

    const val UI_STEPS = 25

    private class FeatureUnit(val unitId: Int, val iface: Int, val uac2: Boolean, val channels: IntArray)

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

    private fun s16(lo: Byte, hi: Byte): Int {
        return ((lo.toInt() and 0xFF) or ((hi.toInt() and 0xFF) shl 8)).toShort().toInt()
    }

    private fun ctrlIn(req: Int, value: Int, index: Int, buf: ByteArray): Int {
        val conn = connection ?: return -1
        return try {
            conn.controlTransfer(0xA1, req, value, index, buf, buf.size, 200)
        } catch (e: Exception) {
            -1
        }
    }

    private fun ctrlOut(req: Int, value: Int, index: Int, data: ByteArray): Int {
        val conn = connection ?: return -1
        return try {
            conn.controlTransfer(0x21, req, value, index, data, data.size, 200)
        } catch (e: Exception) {
            -1
        }
    }

    private fun wIndex(): Int = (fuId shl 8) or acInterface

    private fun readCur(cn: Int): Int? {
        val buf = ByteArray(2)
        val wv = (0x02 shl 8) or cn
        val r = if (uac2) ctrlIn(0x01, wv, wIndex(), buf) else ctrlIn(0x81, wv, wIndex(), buf)
        if (r >= 2) return s16(buf[0], buf[1])
        return null
    }

    private fun writeCur(cn: Int, value: Int): Boolean {
        val data = byteArrayOf((value and 0xFF).toByte(), ((value shr 8) and 0xFF).toByte())
        val wv = (0x02 shl 8) or cn
        return ctrlOut(0x01, wv, wIndex(), data) >= 0
    }

    private fun readRange(cn: Int): IntArray? {
        val wv = (0x02 shl 8) or cn
        val wi = wIndex()
        if (uac2) {
            val buf = ByteArray(64)
            val r = ctrlIn(0x02, wv, wi, buf)
            if (r < 8) return null
            val n = (buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8)
            if (n < 1) return null
            return intArrayOf(s16(buf[2], buf[3]), s16(buf[4], buf[5]))
        }
        val a = ByteArray(2)
        val b = ByteArray(2)
        if (ctrlIn(0x82, wv, wi, a) < 2) return null
        if (ctrlIn(0x83, wv, wi, b) < 2) return null
        return intArrayOf(s16(a[0], a[1]), s16(b[0], b[1]))
    }

    private fun setRaw(value: Int): Boolean {
        if (connection == null || fuId < 0 || acInterface < 0) return false
        val target = value.coerceIn(minRaw, maxRaw)
        for (attempt in 0..1) {
            var ok = true
            for (cn in volChannels) {
                if (!writeCur(cn, target)) ok = false
            }
            if (ok) {
                val check = readCur(volChannels[0])
                if (check != null) currentRaw = check
                if (check == target) return true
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
            val units = findFeatureUnits(raw)
            connection = conn
            try {
                conn.claimInterface(dev.getInterface(0), true)
            } catch (e: Exception) {
            }
            for (u in units) {
                fuId = u.unitId
                acInterface = u.iface
                uac2 = u.uac2
                volChannels = u.channels
                val range = readRange(u.channels[0])
                val cur = readCur(u.channels[0])
                if (range != null && range[1] > range[0]) {
                    minRaw = range[0]
                    maxRaw = range[1]
                    currentRaw = cur ?: maxRaw
                    originalRaw = currentRaw
                    deviceKey = dev.vendorId.toString() + "_" + dev.productId.toString()
                    supported = true
                    val lo = floorRaw
                    val saved = prefs?.getInt("dac_vol_" + deviceKey, Int.MIN_VALUE) ?: Int.MIN_VALUE
                    val target = if (saved != Int.MIN_VALUE) saved.coerceIn(lo, maxRaw) else (-12 * 256).coerceIn(lo, maxRaw)
                    setRaw(target)
                    return
                }
            }
            supported = false
        } catch (e: Exception) {
            supported = false
        }
    }

    private fun findFeatureUnits(raw: ByteArray): List<FeatureUnit> {
        val out = ArrayList<FeatureUnit>()
        var i = 0
        var curIface = -1
        var curUac2 = false
        while (i + 2 <= raw.size) {
            val len = raw[i].toInt() and 0xFF
            if (len == 0) break
            val type = raw[i + 1].toInt() and 0xFF
            if (i + len > raw.size) break
            if (type == 0x04 && len >= 9) {
                curIface = raw[i + 2].toInt() and 0xFF
                curUac2 = false
            }
            if (type == 0x24 && len >= 5 && curIface >= 0) {
                val sub = raw[i + 2].toInt() and 0xFF
                if (sub == 0x01 && len >= 6) {
                    val bcd = (raw[i + 3].toInt() and 0xFF) or ((raw[i + 4].toInt() and 0xFF) shl 8)
                    curUac2 = bcd >= 0x0200
                } else if (sub == 0x06) {
                    val unitId = raw[i + 3].toInt() and 0xFF
                    val chs = volumeChannels(raw, i, len, curUac2)
                    if (chs.isNotEmpty()) out.add(FeatureUnit(unitId, curIface, curUac2, chs))
                }
            }
            i += len
        }
        return out
    }

    private fun volumeChannels(raw: ByteArray, off: Int, len: Int, uac2: Boolean): IntArray {
        val out = ArrayList<Int>()
        if (uac2) {
            val count = (len - 6) / 4
            if (count < 1) return IntArray(0)
            for (k in 0 until count) {
                val p = off + 5 + k * 4
                if (p + 4 > raw.size) break
                val c = (raw[p].toInt() and 0xFF) or
                    ((raw[p + 1].toInt() and 0xFF) shl 8) or
                    ((raw[p + 2].toInt() and 0xFF) shl 16) or
                    ((raw[p + 3].toInt() and 0xFF) shl 24)
                if (c and 0x04 != 0) {
                    if (k == 0) return intArrayOf(0)
                    out.add(k)
                }
            }
        } else {
            if (len < 8) return IntArray(0)
            val size = raw[off + 5].toInt() and 0xFF
            if (size < 1) return IntArray(0)
            val count = ((len - 7) / size).coerceAtLeast(1)
            for (k in 0 until count) {
                val p = off + 6 + k * size
                if (p + 1 > raw.size) break
                val c = if (size == 1) {
                    raw[p].toInt() and 0xFF
                } else {
                    (raw[p].toInt() and 0xFF) or ((raw[p + 1].toInt() and 0xFF) shl 8)
                }
                if (c and 0x02 != 0) {
                    if (k == 0) return intArrayOf(0)
                    out.add(k)
                }
            }
        }
        return out.toIntArray()
    }

    private fun close() {
        if (connection != null && supported && fuId >= 0 && acInterface >= 0) {
            try {
                val restore = originalRaw.coerceIn(minRaw, maxRaw)
                if (restore != -32768 && restore != currentRaw) setRaw(restore)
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
        uac2 = false
        volChannels = intArrayOf(0)
        supported = false
        originalRaw = 0
        deviceKey = ""
    }
}
