package com.oldschool.player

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
    val ext = t.path.substringAfterLast('.', "").lowercase()
    return when {
        m.contains("flac") || ext == "flac" -> "FLAC"
        m.contains("mpeg") || ext == "mp3" -> "MP3"
        m.contains("opus") || ext == "opus" -> "OPUS"
        m.contains("ogg") || m.contains("vorbis") || ext == "ogg" || ext == "oga" -> "OGG"
        m.contains("mp4") || m.contains("m4a") || ext == "m4a" || ext == "m4b" -> "M4A"
        m.contains("aac") -> "AAC"
        m.contains("wav") || ext == "wav" -> "WAV"
        ext.isNotEmpty() -> ext.uppercase()
        else -> ""
    }
}
