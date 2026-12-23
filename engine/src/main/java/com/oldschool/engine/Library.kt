package com.oldschool.engine

import android.content.Context
import android.provider.MediaStore

object Library {

    fun tracks(context: Context): List<AudioFile> {
        val out = ArrayList<AudioFile>()
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION
        )
        val selection = MediaStore.Audio.Media.IS_MUSIC + " != 0"
        val order = MediaStore.Audio.Media.TITLE + " COLLATE NOCASE"
        context.contentResolver.query(uri, projection, selection, null, order)?.use { c ->
            while (c.moveToNext()) {
                val path = c.getString(1) ?: continue
                out.add(
                    AudioFile(
                        id = c.getLong(0),
                        path = path,
                        title = c.getString(2) ?: path.substringAfterLast('/'),
                        artist = c.getString(3) ?: "",
                        album = c.getString(4) ?: "",
                        albumId = c.getLong(5),
                        duration = c.getLong(6)
                    )
                )
            }
        }
        return out
    }
}
