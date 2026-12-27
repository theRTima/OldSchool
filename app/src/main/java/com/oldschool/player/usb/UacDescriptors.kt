package com.oldschool.player.usb

data class UacAltFormat(
    val altSetting: Int,
    val channels: Int,
    val bitDepth: Int,
    val subslotBytes: Int,
    val rates: List<Int>,
    val endpointAddress: Int,
    val maxPacketSize: Int,
    val interval: Int,
    val syncType: Int,
    val feedbackAddress: Int,
    val samplingFreqControl: Boolean
)

data class UacFeatureUnit(
    val id: Int,
    val channels: Int,
    val volume: Boolean,
    val mute: Boolean
)

data class UacCaps(
    val version: Int,
    val acInterface: Int,
    val asInterface: Int,
    val formats: List<UacAltFormat>,
    val featureUnit: UacFeatureUnit?,
    val clockSourceId: Int,
    val clockSourceWritable: Boolean
) {
    val hasPlayback: Boolean
        get() = formats.isNotEmpty()

    fun supports(rateHz: Int, bitDepth: Int, channels: Int): UacAltFormat? {
        var best: UacAltFormat? = null
        for (f in formats) {
            if (f.channels != channels) continue
            if (f.rates.isNotEmpty() && f.rates.none { it == rateHz }) continue
            if (f.bitDepth < bitDepth) continue
            if (best == null || f.bitDepth < best.bitDepth) best = f
        }
        return best
    }
}

object UacDescriptors {
    fun parse(raw: ByteArray): UacCaps? {
        if (raw.size < 9) return null
        var version = 0
        var acInterface = -1
        var asInterface = -1
        var asIfaceForFormat = -1
        var featureUnit: UacFeatureUnit? = null
        var clockId = -1
        var clockWritable = false
        var itChannels = 0
        val formats = ArrayList<UacAltFormat>()

        var ifaceNum = -1
        var ifaceAlt = 0
        var ifaceClass = -1
        var ifaceSub = -1
        var ifaceProto = -1

        var curChannels = 0
        var curBits = 0
        var curSubslot = 0
        var curFormatOk = false
        val curRates = ArrayList<Int>()
        var curSampleFreqCtl = false
        var outEpAddr = -1
        var maxPacket = 0
        var interval = 0
        var syncType = 0
        var fbAddr = -1

        fun resetAlt() {
            curChannels = 0
            curBits = 0
            curSubslot = 0
            curFormatOk = false
            curRates.clear()
            curSampleFreqCtl = false
            outEpAddr = -1
            maxPacket = 0
            interval = 0
            syncType = 0
            fbAddr = -1
        }

        fun flushAlt() {
            if (ifaceClass == 1 && ifaceSub == 2 && curFormatOk && outEpAddr >= 0) {
                val ch = if (curChannels > 0) curChannels else itChannels
                if (ch > 0) {
                    formats.add(
                        UacAltFormat(
                            altSetting = ifaceAlt,
                            channels = ch,
                            bitDepth = curBits,
                            subslotBytes = curSubslot,
                            rates = curRates.toList(),
                            endpointAddress = outEpAddr,
                            maxPacketSize = maxPacket,
                            interval = interval,
                            syncType = syncType,
                            feedbackAddress = fbAddr,
                            samplingFreqControl = curSampleFreqCtl
                        )
                    )
                    if (asIfaceForFormat < 0) asIfaceForFormat = ifaceNum
                }
            }
            resetAlt()
        }

        fun le3(at: Int): Int =
            (raw[at].toInt() and 0xFF) or ((raw[at + 1].toInt() and 0xFF) shl 8) or ((raw[at + 2].toInt() and 0xFF) shl 16)

        fun le4(at: Int): Int =
            (raw[at].toInt() and 0xFF) or ((raw[at + 1].toInt() and 0xFF) shl 8) or
                ((raw[at + 2].toInt() and 0xFF) shl 16) or ((raw[at + 3].toInt() and 0xFF) shl 24)

        var i = 0
        while (i + 1 < raw.size) {
            val len = raw[i].toInt() and 0xFF
            if (len < 2 || i + len > raw.size) {
                flushAlt()
                break
            }
            val type = raw[i + 1].toInt() and 0xFF
            if (type == 0x04 && len >= 9) {
                flushAlt()
                ifaceNum = raw[i + 2].toInt() and 0xFF
                ifaceAlt = raw[i + 3].toInt() and 0xFF
                ifaceClass = raw[i + 5].toInt() and 0xFF
                ifaceSub = raw[i + 6].toInt() and 0xFF
                ifaceProto = raw[i + 7].toInt() and 0xFF
                if (ifaceClass == 1 && ifaceSub == 1) {
                    if (acInterface < 0) {
                        acInterface = ifaceNum
                        version = when (ifaceProto) {
                            0x20 -> 2
                            0x30 -> 3
                            else -> 0
                        }
                    }
                } else if (ifaceClass == 1 && ifaceSub == 2) {
                    if (asInterface < 0) asInterface = ifaceNum
                }
            } else if (ifaceClass == 1 && ifaceSub == 1 && type == 0x24 && len >= 4) {
                val sub = raw[i + 2].toInt() and 0xFF
                when (sub) {
                    0x01 -> {
                        if (len >= 5) {
                            val bcd = (raw[i + 3].toInt() and 0xFF) or ((raw[i + 4].toInt() and 0xFF) shl 8)
                            if (bcd == 0x0200) version = maxOf(version, 2)
                            else if (bcd == 0x0100 && version == 0) version = 1
                        }
                    }
                    0x02 -> {
                        if (len >= 12) {
                            var off = 7
                            if (version >= 2 && len >= 17) off = 8
                            val ch = raw[i + off].toInt() and 0xFF
                            val termType = (raw[i + 4].toInt() and 0xFF) or ((raw[i + 5].toInt() and 0xFF) shl 8)
                            if (ch > 0 && termType == 0x0101) itChannels = ch
                        }
                    }
                    0x06 -> {
                        if (version >= 2) {
                            if (len >= 10) {
                                val id = raw[i + 3].toInt() and 0xFF
                                var mask = 0
                                for (b in 0 until 4) mask = mask or ((raw[i + 5 + b].toInt() and 0xFF) shl (8 * b))
                                val entries = (len - 6) / 4
                                val ch = (entries - 1).coerceAtLeast(0)
                                featureUnit = UacFeatureUnit(id, ch, (mask and 2) != 0, (mask and 1) != 0)
                            }
                        } else if (len >= 6) {
                            val id = raw[i + 3].toInt() and 0xFF
                            val ctlSize = raw[i + 5].toInt() and 0xFF
                            if (ctlSize in 1..4 && len >= 6 + ctlSize) {
                                var mask = 0
                                for (b in 0 until ctlSize) mask = mask or ((raw[i + 6 + b].toInt() and 0xFF) shl (8 * b))
                                val ch = ((len - 6) / ctlSize).coerceAtLeast(1) - 1
                                featureUnit = UacFeatureUnit(id, ch, (mask and 2) != 0, (mask and 1) != 0)
                            }
                        }
                    }
                    0x0A -> {
                        if (len >= 6) {
                            clockId = raw[i + 3].toInt() and 0xFF
                            val ctrl = raw[i + 5].toInt() and 0xFF
                            clockWritable = (ctrl and 0x03) == 0x03
                        }
                    }
                }
            } else if (ifaceClass == 1 && ifaceSub == 2) {
                when (type) {
                    0x24 -> {
                        val sub = raw[i + 2].toInt() and 0xFF
                        if (sub == 0x02) {
                            if (version >= 2) {
                                if (len >= 11 && (raw[i + 3].toInt() and 0xFF) == 1) {
                                    curSubslot = raw[i + 4].toInt() and 0xFF
                                    curBits = raw[i + 5].toInt() and 0xFF
                                    val ft = raw[i + 6].toInt() and 0xFF
                                    if (ft == 0) {
                                        if (len >= 15) {
                                            val min = le4(i + 7)
                                            val max = le4(i + 11)
                                            if (min > 0) curRates.add(min)
                                            if (max > min) curRates.add(max)
                                        }
                                    } else {
                                        var r = 0
                                        while (r < ft) {
                                            val at = i + 7 + r * 4
                                            if (at + 4 > i + len) break
                                            val v = le4(at)
                                            if (v > 0) curRates.add(v)
                                            r++
                                        }
                                    }
                                    curFormatOk = curBits > 0 && curSubslot > 0 && curRates.isNotEmpty()
                                }
                            } else {
                                if (len >= 8 && (raw[i + 3].toInt() and 0xFF) == 1) {
                                    curChannels = raw[i + 4].toInt() and 0xFF
                                    curSubslot = raw[i + 5].toInt() and 0xFF
                                    curBits = raw[i + 6].toInt() and 0xFF
                                    val ft = raw[i + 7].toInt() and 0xFF
                                    if (ft == 0) {
                                        if (len >= 14) {
                                            val min = le3(i + 8)
                                            val max = le3(i + 11)
                                            if (min > 0) curRates.add(min)
                                            if (max > min) curRates.add(max)
                                        }
                                    } else {
                                        var r = 0
                                        while (r < ft) {
                                            val at = i + 8 + r * 3
                                            if (at + 3 > i + len) break
                                            val v = le3(at)
                                            if (v > 0) curRates.add(v)
                                            r++
                                        }
                                    }
                                    curFormatOk = curBits > 0 && curSubslot > 0 && curRates.isNotEmpty()
                                }
                            }
                        }
                    }
                    0x05 -> {
                        if (len >= 7) {
                            val addr = raw[i + 2].toInt() and 0xFF
                            val attr = raw[i + 3].toInt() and 0xFF
                            val isIso = (attr and 0x03) == 0x01
                            if (isIso && (addr and 0x80) == 0 && outEpAddr < 0) {
                                outEpAddr = addr
                                maxPacket = ((raw[i + 4].toInt() and 0xFF) or ((raw[i + 5].toInt() and 0xFF) shl 8)) and 0x7FF
                                interval = raw[i + 6].toInt() and 0xFF
                                syncType = (attr shr 2) and 0x03
                            } else if (isIso && (addr and 0x80) != 0 && fbAddr < 0) {
                                fbAddr = addr
                            }
                        }
                    }
                    0x25 -> {
                        if (len >= 4 && (raw[i + 2].toInt() and 0xFF) == 0x01) {
                            curSampleFreqCtl = ((raw[i + 3].toInt() and 0xFF) and 0x01) != 0
                        }
                    }
                }
            }
            i += len
        }
        flushAlt()
        if (acInterface < 0) return null
        if (version == 0) version = if (clockId > 0) 2 else 1
        val asNum = if (asIfaceForFormat >= 0) asIfaceForFormat else asInterface
        return UacCaps(version, acInterface, asNum, formats, featureUnit, clockId, clockWritable)
    }
}
