package com.oldschool.engine

data class AudioFile(
    val id: Long,
    val path: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val duration: Long,
    val size: Long = 0,
    val bitrate: Int = 0,
    val sampleRate: Int = 0,
    val bits: Int = 0,
    val mime: String = "",
    val cover: String = "",
    val source: String = ""
) {
    val isRemote: Boolean get() = path.startsWith("http")
    val sourceLabel: String get() = source.ifEmpty { if (isRemote) "Server" else "Local" }
}
