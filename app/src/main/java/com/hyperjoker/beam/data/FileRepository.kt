package com.hyperjoker.beam.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.io.File

/**
 * Inbox history. It is small, so it lives in SharedPreferences as one JSON list.
 * File bytes are never kept here.
 */
class FileRepository(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _files = MutableStateFlow<List<BeamFile>>(emptyList())
    val files: StateFlow<List<BeamFile>> = _files.asStateFlow()

    /** Emits only for files that arrive over the network while the app is open. */
    private val _arrivals = MutableSharedFlow<BeamFile>(
        extraBufferCapacity = 32,
    )
    val arrivals: SharedFlow<BeamFile> = _arrivals.asSharedFlow()

    /** Reads the saved history. Call this from a background thread. */
    fun load() {
        synchronized(lock) {
            val stored = readFromPrefs()
            val existing = stored.filter { file ->
                if (file.uri.startsWith("file:")) {
                    val path = runCatching { Uri.parse(file.uri).path }.getOrNull()
                    path != null && File(path).exists()
                } else {
                    true
                }
            }
            _files.value = existing
            if (existing.size != stored.size) saveToPrefs(existing)
        }
    }

    fun snapshot(): List<BeamFile> = _files.value

    fun add(file: BeamFile) {
        synchronized(lock) {
            val updated = (listOf(file) + _files.value.filterNot { it.id == file.id }).take(MAX_HISTORY)
            _files.value = updated
            saveToPrefs(updated)
        }
        _arrivals.tryEmit(file)
    }

    fun remove(id: String): BeamFile? {
        synchronized(lock) {
            val current = _files.value
            val removed = current.firstOrNull { it.id == id } ?: return null
            val updated = current.filterNot { it.id == id }
            _files.value = updated
            saveToPrefs(updated)
            return removed
        }
    }

    fun removeAll(): List<BeamFile> {
        synchronized(lock) {
            val old = _files.value
            if (old.isNotEmpty()) {
                _files.value = emptyList()
                saveToPrefs(emptyList())
            }
            return old
        }
    }

    private fun readFromPrefs(): List<BeamFile> {
        val raw = prefs.getString(KEY_FILES, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            val result = ArrayList<BeamFile>(array.length())
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                BeamFile.fromJson(item)?.let { result += it }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveToPrefs(files: List<BeamFile>) {
        val array = JSONArray()
        for (file in files) {
            runCatching { array.put(file.toJson()) }
        }
        prefs.edit().putString(KEY_FILES, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "beam_inbox"
        private const val KEY_FILES = "files"
        private const val MAX_HISTORY = 500
    }
}
