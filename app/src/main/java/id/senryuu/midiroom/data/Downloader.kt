package id.senryuu.midiroom.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment

object Downloader {
    // Saves to public Downloads/MIDI ROOM via DownloadManager; the site counts
    // the download and logs it in the activity feed.
    fun enqueue(context: Context, item: MidiItem): Boolean {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return false
        val name = sanitize(item.fileName.ifBlank { item.title + ".mid" })
        val request = DownloadManager.Request(Uri.parse(MidiApi.downloadUrl(item.id)))
            .setTitle(item.title)
            .setDescription(if (item.composer.isNotBlank()) "MIDI/ROOM · ${item.composer}" else "MIDI/ROOM")
            .setMimeType("audio/midi")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "MIDI ROOM/$name")
        return try {
            manager.enqueue(request)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun sanitize(raw: String): String {
        val cleaned = raw.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.')
        val base = cleaned.ifBlank { "midi.mid" }
        val lower = base.lowercase()
        return if (lower.endsWith(".mid") || lower.endsWith(".midi")) base else "$base.mid"
    }
}
