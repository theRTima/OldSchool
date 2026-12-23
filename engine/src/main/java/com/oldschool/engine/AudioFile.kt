package com.oldschool.engine

data class AudioFile(
    val id: Long,
    val path: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val duration: Long
)
