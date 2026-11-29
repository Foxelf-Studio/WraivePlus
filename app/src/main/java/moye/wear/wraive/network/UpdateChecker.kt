package moye.wear.wraive.network

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Distribution channel that hosts the release. */
enum class UpdateSource(val label: String) {
    GITHUB("GitHub"),
    GITEE("Gitee");

    companion object {
        const val REPO = "Foxelf-Studio/WraivePlus"

        fun releasesPage(source: UpdateSource): String = when (source) {
            GITHUB -> "https://github.com/$REPO/releases"
            GITEE -> "https://gitee.com/$REPO/releases"
        }
    }
}

/** One published build on one channel. */
data class UpdateRelease(
    val source: UpdateSource,
    val version: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String?,
    val apkSize: Long = 0L
)

data class UpdateInfo(
    val version: String,
    val notes: String,
    val releases: Map<UpdateSource, UpdateRelease>
) {
    /** Only sources that carry the same newest version are offered for download. */
    fun releaseFor(source: UpdateSource): UpdateRelease? =
        releases[source]?.takeIf { it.version == version }
}

sealed interface UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    /** At least one channel answered, but neither has a published release. */
    data object NoRelease : UpdateCheckResult
    /** Neither channel could be reached. */
    data object Unreachable : UpdateCheckResult
}

private data class SourceOutcome(val release: UpdateRelease?, val responded: Boolean)

/** Checks GitHub and Gitee release feeds and merges them into one update. */
object UpdateChecker {
    private const val TIMEOUT_SECONDS = 7L

    suspend fun fetch(client: OkHttpClient): UpdateCheckResult = withContext(Dispatchers.IO) {
        coroutineScope {
            val github = async { fetchQuietly(client, UpdateSource.GITHUB) }
            val gitee = async { fetchQuietly(client, UpdateSource.GITEE) }
            val outcomes = listOf(github.await(), gitee.await())
            val found = outcomes.mapNotNull(SourceOutcome::release)
            if (found.isEmpty()) {
                return@coroutineScope if (outcomes.any(SourceOutcome::responded)) {
                    UpdateCheckResult.NoRelease
                } else {
                    UpdateCheckResult.Unreachable
                }
            }
            val newest = found.reduce { left, right ->
                if (isNewer(right.version, left.version)) right else left
            }
            UpdateCheckResult.Available(
                UpdateInfo(
                    version = newest.version,
                    notes = newest.notes,
                    releases = found.associateBy(UpdateRelease::source)
                )
            )
        }
    }

    private fun fetchQuietly(client: OkHttpClient, source: UpdateSource): SourceOutcome =
        runCatching { fetchSource(client, source) }.getOrDefault(SourceOutcome(null, false))

    private fun fetchSource(client: OkHttpClient, source: UpdateSource): SourceOutcome {
        val http = client.newBuilder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

        var responded = false
        fun get(url: String): String? {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "WraivePlus-UpdateCheck")
                .get()
                .build()
            return runCatching {
                http.newCall(request).execute().use { response ->
                    responded = true
                    if (!response.isSuccessful) null else response.body?.string()
                }
            }.getOrNull()
        }

        val release = when (source) {
            UpdateSource.GITHUB -> fetchGitHub(::get)
            UpdateSource.GITEE -> fetchGitee(::get)
        }
        return SourceOutcome(release, responded)
    }

    private fun fetchGitHub(get: (String) -> String?): UpdateRelease? {
        val releases = get("https://api.github.com/repos/${UpdateSource.REPO}/releases?per_page=10")
            ?.let { runCatching { JsonParser.parseString(it).asJsonArray }.getOrNull() }
        val release = releases
            ?.mapNotNull { it.takeIf(JsonElement::isJsonObject)?.asJsonObject }
            ?.firstOrNull { obj ->
                obj.boolean("draft") != true && obj.boolean("prerelease") != true
            }
        if (release != null) {
            val version = normalizeVersion(release.string("tag_name")) ?: return null
            val page = release.string("html_url").orEmpty()
                .ifBlank { UpdateSource.releasesPage(UpdateSource.GITHUB) }
            val asset = apkAsset(release)
            return UpdateRelease(
                source = UpdateSource.GITHUB,
                version = version,
                notes = release.string("body").orEmpty().trim(),
                pageUrl = page,
                apkUrl = asset?.first,
                apkSize = asset?.second ?: 0L
            )
        }

        // No published release yet: fall back to the newest tag so the check
        // still has a version to compare (download stays unavailable).
        val tags = get("https://api.github.com/repos/${UpdateSource.REPO}/tags?per_page=1")
            ?.let { runCatching { JsonParser.parseString(it).asJsonArray }.getOrNull() }
        val tag = tags?.firstOrNull()?.takeIf(JsonElement::isJsonObject)?.asJsonObject
            ?.string("name") ?: return null
        val version = normalizeVersion(tag) ?: return null
        return UpdateRelease(
            source = UpdateSource.GITHUB,
            version = version,
            notes = "",
            pageUrl = UpdateSource.releasesPage(UpdateSource.GITHUB),
            apkUrl = null
        )
    }

    private fun fetchGitee(get: (String) -> String?): UpdateRelease? {
        val latest = get("https://gitee.com/api/v5/repos/${UpdateSource.REPO}/releases/latest")
            ?.let { runCatching { JsonParser.parseString(it).asJsonObject }.getOrNull() }
        val release = latest ?: get("https://gitee.com/api/v5/repos/${UpdateSource.REPO}/releases?per_page=1")
            ?.let { runCatching { JsonParser.parseString(it).asJsonArray }.getOrNull() }
            ?.firstOrNull()?.takeIf(JsonElement::isJsonObject)?.asJsonObject
            ?: return null
        val version = normalizeVersion(release.string("tag_name")) ?: return null
        val page = release.string("html_url").orEmpty()
            .ifBlank { UpdateSource.releasesPage(UpdateSource.GITEE) }
        val asset = apkAsset(release)
        return UpdateRelease(
            source = UpdateSource.GITEE,
            version = version,
            notes = release.string("body").orEmpty().trim(),
            pageUrl = page,
            apkUrl = asset?.first,
            apkSize = asset?.second ?: 0L
        )
    }

    private fun apkAsset(release: JsonObject): Pair<String, Long>? {
        val assets = release.get("assets")
            ?.takeIf(JsonElement::isJsonArray)
            ?.asJsonArray ?: return null
        for (element in assets) {
            val asset = element.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: continue
            val name = asset.string("name").orEmpty()
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val url = asset.string("browser_download_url") ?: continue
            val size = asset.get("size")?.takeIf(JsonElement::isJsonPrimitive)?.asLong ?: 0L
            return url to size
        }
        return null
    }

    private fun JsonObject.string(key: String): String? =
        get(key)?.takeIf(JsonElement::isJsonPrimitive)?.asString

    private fun JsonObject.boolean(key: String): Boolean? =
        get(key)?.takeIf(JsonElement::isJsonPrimitive)?.asBoolean

    private fun normalizeVersion(tag: String?): String? =
        tag?.trim()?.removePrefix("v")?.removePrefix("V")?.takeIf(String::isNotBlank)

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
