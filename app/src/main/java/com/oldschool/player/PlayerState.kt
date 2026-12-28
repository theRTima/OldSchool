package com.oldschool.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.oldschool.engine.AudioFile

object PlayerState {
    var track by mutableStateOf<AudioFile?>(null)
    var playing by mutableStateOf(false)
    var position by mutableStateOf(0)
    var duration by mutableStateOf(0)
    var queueSize by mutableStateOf(0)
    var bitPerfect by mutableStateOf(false)
    var dspActive by mutableStateOf(false)
    var rate by mutableStateOf(0)
    var outputType by mutableStateOf(-1)
    var outputName by mutableStateOf("")
    var bits by mutableStateOf(0)
    var gain by mutableStateOf(100)
    var gainPulse by mutableStateOf(0)
    var volumeIndex by mutableStateOf(0)
    var volumeMin by mutableStateOf(0)
    var volumeMax by mutableStateOf(25)
    var volumeDb by mutableStateOf(0f)

    fun update(t: AudioFile?, isPlaying: Boolean, pos: Int, dur: Int, q: Int) {
        track = t
        playing = isPlaying
        position = pos
        duration = dur
        queueSize = q
    }
}
