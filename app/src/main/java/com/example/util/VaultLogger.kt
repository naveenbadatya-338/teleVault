package com.example.util

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight in-memory ring-buffer diagnostic logger so users can inspect or export
 * upload / TDLib / background-service events directly from Account settings.
 */
object VaultLogger {
    private const val MAX_ENTRIES = 300
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val buffer = ArrayDeque<String>(MAX_ENTRIES)

    private val _entries = MutableStateFlow<List<String>>(emptyList())
    val entries: StateFlow<List<String>> = _entries.asStateFlow()

    @Synchronized
    fun log(tag: String, message: String, throwable: Throwable? = null) {
        val ts = fmt.format(Date())
        val line = if (throwable != null) {
            "$ts [$tag] $message — ${throwable.javaClass.simpleName}: ${throwable.message}"
        } else {
            "$ts [$tag] $message"
        }
        Log.d("TV:$tag", message, throwable)
        if (buffer.size >= MAX_ENTRIES) buffer.removeFirst()
        buffer.addLast(line)
        _entries.value = buffer.toList()
    }

    @Synchronized
    fun clear() {
        buffer.clear()
        _entries.value = emptyList()
    }

    @Synchronized
    fun exportToUri(context: Context, destUri: Uri): Result<Int> = runCatching {
        val text = buffer.joinToString(separator = "\n")
        context.contentResolver.openOutputStream(destUri)?.bufferedWriter()?.use { it.write(text) }
            ?: error("Could not open file for writing.")
        buffer.size
    }
}
