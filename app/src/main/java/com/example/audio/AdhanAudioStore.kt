package com.example.audio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/**
 * Holds the user-chosen Adhan recording as a private app copy, so playback never depends on
 * storage permissions or on the original file still existing.
 */
object AdhanAudioStore {
    private const val DIR = "adhan"
    private const val FILE_NAME = "adhan_audio"
    private const val PREFS = "adhan_audio_prefs"
    private const val KEY_NAME = "display_name"
    private const val MAX_BYTES = 30L * 1024 * 1024

    fun file(context: Context): File = File(File(context.filesDir, DIR), FILE_NAME)

    fun hasAdhan(context: Context): Boolean = file(context).let { it.exists() && it.length() > 0 }

    fun displayName(context: Context): String? =
        if (hasAdhan(context)) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_NAME, null)
                ?: FILE_NAME
        } else {
            null
        }

    /** Copies the picked audio into app storage. Returns the display name. */
    fun importFrom(context: Context, uri: Uri): String {
        val resolver = context.contentResolver
        val type = resolver.getType(uri).orEmpty()
        require(type.isEmpty() || type.startsWith("audio/") || type == "application/ogg") {
            "not an audio file"
        }
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            ?: "adhan"
        val target = file(context)
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "$FILE_NAME.tmp")
        var copied = 0L
        resolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    copied += read
                    require(copied <= MAX_BYTES) { "file too large" }
                    output.write(buffer, 0, read)
                }
            }
        } ?: error("cannot open file")
        require(copied > 0) { "empty file" }
        if (target.exists()) target.delete()
        check(temp.renameTo(target)) { "could not save file" }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_NAME, name).apply()
        return name
    }

    fun clear(context: Context) {
        file(context).delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_NAME).apply()
    }
}
