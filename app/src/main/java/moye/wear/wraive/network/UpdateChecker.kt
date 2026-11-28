package moye.wear.wraive.network

import com.google.gson.JsonParser
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class UpdateInfo(
    val version: String,
    val notes: String,
    val url: String
)

/** Checks the GitHub release feed for a newer build. Uses the existing OkHttp client. */
object UpdateChecker {
    private const val REPO = "Foxelf-Studio/WraivePlus"
    private const val RELEASES = "https://api.github.com/repos/$REPO/releases?per_page=1"
    private const val TAGS = "https://api.github.com/repos/$REPO/tags?per_page=1"
    private const val RELEASES_PAGE = "https://github.com/$REPO/releases"

    suspend fun fetch(client: OkHttpClient): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val call = client.newBuilder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()

            fun getJson(url: String): String? {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "WraivePlus-UpdateCheck")
                    .get()
                    .build()
                call.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return null
                    return response.body?.string()
                }
            }

            // Prefer a real release; fall back to tags so the check still works before
            // the first release is published.
            val releases = getJson(RELEASES)?.let { JsonParser.parseString(it).asJsonArray }
            val release = releases?.firstOrNull()?.asJsonObject
            if (release != null) {
                val tag = release.get("tag_name")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: return@withContext null
                val url = release.get("html_url")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: RELEASES_PAGE
                val notes = release.get("body")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                return@withContext UpdateInfo(
                    version = tag.trim().removePrefix("v").removePrefix("V"),
                    notes = notes.trim(),
                    url = url
                )
            }

            val tags = getJson(TAGS)?.let { JsonParser.parseString(it).asJsonArray }
            val tag = tags?.firstOrNull()?.asJsonObject
                ?.get("name")?.takeIf { it.isJsonPrimitive }?.asString
                ?: return@withContext null
            UpdateInfo(
                version = tag.trim().removePrefix("v").removePrefix("V"),
                notes = "",
                url = RELEASES_PAGE
            )
        }.getOrNull()
    }

    /** Numeric, dot-separated comparison; non-numeric suffixes are ignored. */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(value: String) = value
            .substringBefore('-')
            .split('.')
            .map { segment -> segment.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (index in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(index) { 0 }
            val right = b.getOrElse(index) { 0 }
            if (left != right) return left > right
        }
        return false
    }
}
