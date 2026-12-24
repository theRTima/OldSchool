package com.oldschool.player

import android.media.AudioDeviceInfo
import com.oldschool.engine.AudioFile

fun formatDuration(ms: Long): String {
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

fun formatSize(bytes: Long): String {
    val mb = bytes / 1048576.0
    if (mb >= 1.0) return "%.1f MB".format(mb)
    return "${bytes / 1024} KB"
}

fun formatRate(rate: Int): String {
    val s = if (rate % 1000 == 0) "${rate / 1000}" else "%.1f".format(rate / 1000.0)
    return "$s kHz"
}

fun formatName(t: AudioFile): String {
    val m = t.mime.lowercase()
    val ext = if (t.path.startsWith("http://") || t.path.startsWith("https://")) "" else t.path.substringAfterLast('.', "").lowercase()
    return when {
        m.contains("flac") || ext == "flac" -> "FLAC"
        m.contains("dsf") || ext == "dsf" -> "DSF"
        m.contains("dff") || ext == "dff" -> "DFF"
        m.contains("mpeg") || ext == "mp3" -> "MP3"
        m.contains("opus") || ext == "opus" -> "OPUS"
        m.contains("ogg") || m.contains("vorbis") || ext == "ogg" || ext == "oga" -> "OGG"
        m.contains("mp4") || m.contains("m4a") || ext == "m4a" || ext == "m4b" -> "M4A"
        m.contains("aac") -> "AAC"
        m.contains("wav") || ext == "wav" -> "WAV"
        ext.isNotEmpty() -> ext.uppercase()
        m.isNotEmpty() && m.length <= 5 -> m.uppercase()
        else -> ""
    }
}

fun outputLabel(type: Int, name: String): String {
    val kind = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Headset"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Headphones"
        AudioDeviceInfo.TYPE_LINE_ANALOG -> "Line out"
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Line out (digital)"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB DAC"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB audio"
        AudioDeviceInfo.TYPE_AUX_LINE -> "AUX"
        AudioDeviceInfo.TYPE_DOCK -> "Dock"
        AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE"
        else -> ""
    }
    val n = name.trim()
    if (type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) {
        return kind
    }
    return when {
        kind.isEmpty() && n.isEmpty() -> ""
        kind.isEmpty() -> n
        n.isEmpty() || n.equals(kind, true) -> kind
        else -> "$kind · $n"
    }
}
