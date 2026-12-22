package id.senryuu.midiroom.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

// Saves a generated .mid into the same public Downloads/MIDI ROOM folder the DownloadManager uses.
object SheetSaver {
    fun save(context: Context, name: String, bytes: ByteArray): Boolean {
        val clean = Downloader.sanitize(name)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, clean)
                    put(MediaStore.Downloads.MIME_TYPE, "audio/midi")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MIDI ROOM")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
                val ok = try {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) } != null
                } catch (_: Exception) {
                    false
                }
                if (!ok) {
                    resolver.delete(uri, null, null)
                    return false
                }
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MIDI ROOM")
                if (!dir.exists() && !dir.mkdirs()) return false
                val file = File(dir, clean)
                file.outputStream().use { it.write(bytes) }
                MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("audio/midi"), null)
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
