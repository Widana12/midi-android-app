package id.senryuu.midiroom.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

data class MidiItem(
    val id: String,
    val title: String,
    val composer: String,
    val genre: String,
    val mood: String,
    val bpm: Int?,
    val keySignature: String,
    val description: String,
    val tags: String,
    val fileName: String,
    val sizeBytes: Long,
    val createdAt: String,
    val downloadCount: Int,
    val featured: Boolean,
)

data class LibraryPage(
    val items: List<MidiItem>,
    val total: Int,
    val page: Int,
    val pageSize: Int,
    val hasMore: Boolean,
    val genres: List<String>,
    val moods: List<String>,
)

data class PlaylistSummary(
    val id: String,
    val title: String,
    val slug: String,
    val description: String,
    val count: Int,
)

data class PlaylistDetail(
    val id: String,
    val title: String,
    val slug: String,
    val description: String,
    val items: List<MidiItem>,
)

data class ComposerSummary(val name: String, val slug: String, val count: Int)

data class SiteNotices(
    val notificationText: String = "",
    val notificationActive: Boolean = false,
    val notificationLinkUrl: String = "",
    val notificationLinkLabel: String = "",
    val converterNotificationText: String = "",
    val converterNotificationActive: Boolean = false,
    val converterNotificationLinkUrl: String = "",
    val converterNotificationLinkLabel: String = "",
)

class NotFoundException(message: String) : Exception(message)

fun composerSlug(name: String): String {
    val decomposed = Normalizer.normalize(name, Normalizer.Form.NFKD)
    val stripped = decomposed.lowercase(Locale.ROOT).replace(Regex("\\p{M}+"), "")
    val dashed = stripped.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-')
    return dashed.take(64).ifBlank { "creator" }
}

object MidiApi {
    const val SITE = "https://midi.senryuu.my.id"
    private const val API = "$SITE/functions/v1/app"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private fun parseItem(obj: JSONObject) = MidiItem(
        id = obj.optString("id"),
        title = obj.optString("title"),
        composer = obj.optString("composer"),
        genre = obj.optString("genre"),
        mood = obj.optString("mood"),
        bpm = if (obj.isNull("bpm")) null else obj.optInt("bpm").takeIf { it > 0 },
        keySignature = obj.optString("keySignature"),
        description = obj.optString("description"),
        tags = obj.optString("tags"),
        fileName = obj.optString("fileName"),
        sizeBytes = obj.optLong("sizeBytes"),
        createdAt = obj.optString("createdAt"),
        downloadCount = obj.optInt("downloadCount"),
        featured = obj.optBoolean("featured"),
    )

    private fun parseItems(array: JSONArray?): List<MidiItem> {
        if (array == null) return emptyList()
        val list = ArrayList<MidiItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            list.add(parseItem(obj))
        }
        return list
    }

    private fun getJson(url: okhttp3.HttpUrl): JSONObject {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code == 404) throw NotFoundException("Not found")
            if (!response.isSuccessful) throw IllegalStateException("Server error ${response.code}")
            return JSONObject(body)
        }
    }

    suspend fun library(
        page: Int,
        pageSize: Int = 30,
        query: String = "",
        genre: String = "",
        sort: String = "newest",
        mood: String = "",
        composer: String = "",
        ids: Collection<String>? = null,
        featured: Boolean = false,
    ): LibraryPage = withContext(Dispatchers.IO) {
        val url = "$API/api/library".toHttpUrl().newBuilder()
            .addQueryParameter("page", page.toString())
            .addQueryParameter("pageSize", pageSize.toString())
            .addQueryParameter("sort", sort)
            .apply {
                if (query.isNotBlank()) addQueryParameter("q", query.trim())
                if (genre.isNotBlank()) addQueryParameter("genre", genre)
                if (mood.isNotBlank()) addQueryParameter("mood", mood)
                if (composer.isNotBlank()) addQueryParameter("composer", composer)
                if (ids != null) addQueryParameter("ids", ids.take(100).joinToString(","))
                if (featured) addQueryParameter("featured", "1")
            }
            .build()
        val json = getJson(url)
        LibraryPage(
            items = parseItems(json.optJSONArray("items")),
            total = json.optInt("total"),
            page = json.optInt("page", page),
            pageSize = json.optInt("pageSize", pageSize),
            hasMore = json.optBoolean("hasMore"),
            genres = json.optJSONArray("genres")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            } ?: emptyList(),
            moods = json.optJSONArray("moods")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            } ?: emptyList(),
        )
    }

    suspend fun related(id: String): List<MidiItem> = withContext(Dispatchers.IO) {
        val json = getJson("$API/api/library/$id/related".toHttpUrl())
        parseItems(json.optJSONArray("items"))
    }

    suspend fun playlists(): List<PlaylistSummary> = withContext(Dispatchers.IO) {
        val json = getJson("$API/api/playlists".toHttpUrl())
        val arr = json.optJSONArray("items") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            PlaylistSummary(
                id = obj.optString("id"),
                title = obj.optString("title"),
                slug = obj.optString("slug"),
                description = obj.optString("description"),
                count = obj.optInt("count"),
            )
        }
    }

    suspend fun playlist(slug: String): PlaylistDetail = withContext(Dispatchers.IO) {
        val json = getJson("$API/api/playlists/$slug".toHttpUrl())
        PlaylistDetail(
            id = json.optString("id"),
            title = json.optString("title"),
            slug = json.optString("slug"),
            description = json.optString("description"),
            items = parseItems(json.optJSONArray("items")),
        )
    }

    suspend fun composer(slug: String): ComposerSummary = withContext(Dispatchers.IO) {
        val json = getJson("$API/api/composers/$slug".toHttpUrl())
        ComposerSummary(
            name = json.optString("name"),
            slug = json.optString("slug"),
            count = json.optInt("count"),
        )
    }

    suspend fun notices(): SiteNotices = withContext(Dispatchers.IO) {
        val json = getJson("$API/api/settings".toHttpUrl())
        SiteNotices(
            notificationText = json.optString("notificationText"),
            notificationActive = json.optBoolean("notificationActive"),
            notificationLinkUrl = json.optString("notificationLinkUrl"),
            notificationLinkLabel = json.optString("notificationLinkLabel"),
            converterNotificationText = json.optString("converterNotificationText"),
            converterNotificationActive = json.optBoolean("converterNotificationActive"),
            converterNotificationLinkUrl = json.optString("converterNotificationLinkUrl"),
            converterNotificationLinkLabel = json.optString("converterNotificationLinkLabel"),
        )
    }

    suspend fun recordToolUse(tool: String) = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("tool", tool).toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder().url("$API/api/tool-use".toHttpUrl()).post(body).build()
            client.newCall(request).execute().use { it.body?.string() }
        } catch (_: Exception) {
            // Usage logging must never block the tool.
        }
    }

    // Preview flag skips the download counter and activity log on the site.
    suspend fun previewBytes(id: String): ByteArray = withContext(Dispatchers.IO) {
        val url = "$API/api/download/$id/file".toHttpUrl().newBuilder()
            .addQueryParameter("preview", "1")
            .build()
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Server error ${response.code}")
            response.body?.bytes() ?: throw IllegalStateException("Empty response")
        }
    }

    fun downloadUrl(id: String): String = "$API/api/download/$id/file"
}
