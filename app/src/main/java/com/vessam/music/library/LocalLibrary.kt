package com.vessam.music.library

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

class LocalLibrary(private val context: Context) {
    fun changes() = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        context.contentResolver.registerContentObserver(MediaStore.AUTHORITY_URI, true, observer)
        trySend(Unit)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    fun read(): List<Track> = buildList {
        val fields = arrayOf(Media._ID, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.RELATIVE_PATH,
            Media.ALBUM_ID, Media.DURATION, Media.DISPLAY_NAME)
        for (volume in MediaStore.getExternalVolumeNames(context)) {
            val collection = Media.getContentUri(volume)
            val selection = "${Media.IS_PENDING}=0 AND ${Media.IS_RINGTONE}=0 AND ${Media.IS_ALARM}=0 AND ${Media.IS_NOTIFICATION}=0"
            val cursor = context.contentResolver.query(collection, fields, selection, null, null)
                ?: error("MediaStore unavailable")
            cursor.use {
                while (it.moveToNext()) {
                    fun metadata(column: Int) = it.getString(column).orEmpty().takeUnless { value ->
                        value == MediaStore.UNKNOWN_STRING
                    }.orEmpty()
                    val albumId = it.getLong(5)
                    add(Track(
                        ContentUris.withAppendedId(collection, it.getLong(0)).toString(),
                        metadata(1).ifBlank { metadata(7) }, metadata(2), metadata(3), metadata(4),
                        if (albumId > 0) "content://media/$volume/audio/albumart/$albumId" else null,
                        it.getLong(6)
                    ))
                }
            }
        }
    }
}
