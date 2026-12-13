package com.vessam.music.lyrics

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.AtomicFile
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class LocalLyrics(context: Context, private val preferences: DataStore<Preferences>) {
    private val resolver = context.contentResolver
    private val directory = File(context.filesDir, "lyrics")
    private val revisions = MutableStateFlow(0)
    private val writes = Mutex()

    fun observe(id: String): Flow<Lyrics?> = flow {
        val track = localRead { trackLocation(id) }
        val folder = track?.let { preferences.data.map { prefs -> prefs[it.folderKey] } } ?: flowOf(null)
        emitAll(combine(folder.distinctUntilChanged(), revisions) { tree, _ ->
            writes.withLock { localRead { importedFile(id).openRead().use(::readDocument) } }
                ?: (if (track != null && tree != null) localRead { readSidecar(Uri.parse(tree), track.name) } else null)
                ?: localRead { resolver.openInputStream(Uri.parse(id))?.use(::readEmbeddedLyrics) }
        })
    }.flowOn(Dispatchers.IO)

    fun observeDelay(id: String): Flow<Int> {
        val key = delayKey(id)
        return preferences.data.map { it[key] ?: 0 }.distinctUntilChanged()
    }

    suspend fun adjustDelay(id: String, changeMs: Int) {
        val key = delayKey(id)
        preferences.edit { it[key] = ((it[key] ?: 0) + changeMs).coerceIn(-10000, 10000) }
    }

    suspend fun import(id: String, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val bytes = localRead { resolver.openInputStream(uri)?.use { it.readBounded(LYRICS_FILE_LIMIT) } }
            ?: return@withContext false
        if (decodeLyricText(bytes)?.let(::parseLyrics) == null) return@withContext false
        writes.withLock {
            localRead {
                directory.mkdirs()
                val file = importedFile(id)
                val output = file.startWrite()
                try {
                    output.write(bytes)
                    file.finishWrite(output)
                } catch (error: IOException) {
                    file.failWrite(output)
                    throw error
                }
                revisions.update { it + 1 }
                true
            } ?: false
        }
    }

    suspend fun linkFolder(id: String, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val track = localRead { trackLocation(id) } ?: return@withContext false
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            preferences.edit { it[track.folderKey] = uri.toString() }
            revisions.update { it + 1 }
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IOException) {
            false
        }
    }

    private data class Location(val name: String, val folderKey: Preferences.Key<String>)

    private fun trackLocation(id: String): Location? {
        val columns = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.VOLUME_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH)
        return resolver.query(Uri.parse(id), columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val name = cursor.getString(0) ?: return@use null
            val folder = cursor.getString(2) ?: return@use null
            Location(name, stringPreferencesKey("lyric_folder_" + digest("${cursor.getString(1)}:$folder")))
        }
    }

    private fun readSidecar(tree: Uri, audioName: String): Lyrics? {
        val base = audioName.substringBeforeLast('.')
        val root = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, root)
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val matches = arrayOfNulls<String>(2)
        resolver.query(children, columns, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1) ?: continue
                if (name.equals("$base.lrc", ignoreCase = true)) matches[0] = cursor.getString(0)
                if (name.equals("$base.txt", ignoreCase = true)) matches[1] = cursor.getString(0)
                if (matches.all { it != null }) break
            }
        }
        for (match in matches.filterNotNull()) {
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, match)
            localRead { resolver.openInputStream(uri)?.use(::readDocument) }?.let { return it }
        }
        return null
    }

    private fun importedFile(id: String) = AtomicFile(File(directory, digest(id)))
    private fun delayKey(id: String) = intPreferencesKey("lyric_delay_" + digest(id))
}

private fun readDocument(input: java.io.InputStream): Lyrics? =
    input.readBounded(LYRICS_FILE_LIMIT)?.let(::decodeLyricText)?.let(::parseLyrics)

private fun digest(value: String) = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

private inline fun <T> localRead(read: () -> T): T? = try {
    read()
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
} catch (_: IllegalArgumentException) {
    null
}
