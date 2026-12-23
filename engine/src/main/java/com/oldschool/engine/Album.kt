package com.oldschool.engine

data class Album(
    val path: String,
    val name: String,
    val title: String,
    val artist: String,
    val year: String,
    val tracks: List<AudioFile>,
    val coverId: Long
)
