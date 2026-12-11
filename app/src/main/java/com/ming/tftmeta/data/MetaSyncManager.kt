package com.ming.tftmeta.data

import android.content.Context
import com.ming.tftmeta.model.SourceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class SyncResult(
    val rawJson: String,
    val sourceName: String,
    val fromCache: Boolean,
    val statuses: List<SourceStatus>,
    val elapsedMillis: Long
)

/** Downloads meta_data.json with multiple independent sources plus an offline cache/bootstrap. */
object MetaSyncManager {

    private const val PREFS_NAME = "tft_meta_sync_v2"
    private const val KEY_LAST_SYNC = "last_sync_millis"
    private const val CACHE_FILE = "meta_cache.json"
    private const val BOOTSTRAP_ASSET = "meta_data_bootstrap.json"
    private const val SYNC_INTERVAL_MS = 24L * 60 * 60 * 1000

    private const val RAW_URL =
        "https://raw.githubusercontent.com/MinG-Rem1er/metatftonandroid1/main/data/meta_data.json"
    private const val API_URL =
        "https://api.github.com/repos/MinG-Rem1er/metatftonandroid1/contents/data/meta_data.json?ref=main"
    private const val CDN_URL =
        "https://cdn.jsdelivr.net/gh/MinG-Rem1er/metatftonandroid1@main/data/meta_data.json"

    private data class HttpResult(val code: Int, val body: String?, val error: String? = null)

    fun shouldSync(context: Context, force: Boolean): Boolean {
        if (force) return true
        val last = prefs(context).getLong(KEY_LAST_SYNC, 0L)
        return System.currentTimeMillis() - last >= SYNC_INTERVAL_MS
    }

    fun loadCached(context: Context): String? = runCatching {
        val file = File(context.filesDir, CACHE_FILE)
        if (!file.exists()) null else file.readText(Charsets.UTF_8).takeIf(::isValidMetaJson)
    }.getOrNull()

    fun loadBootstrap(context: Context): String? = runCatching {
        context.assets.open(BOOTSTRAP_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
            .takeIf(::isValidMetaJson)
    }.getOrNull()

    suspend fun sync(context: Context, force: Boolean = false): Result<SyncResult> = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val statuses = mutableListOf<SourceStatus>()

        if (!shouldSync(context, force) && !force) {
            val cached = loadCached(context)
            if (cached != null) {
                return@withContext Result.success(
                    SyncResult(cached, "Cache (còn hạn)", true, listOf(SourceStatus("Cache", "ok")), 0L)
                )
            }
        }

        val urls = listOf(
            Triple("GitHub Raw", RAW_URL, "application/json"),
            Triple("GitHub API", API_URL, "application/vnd.github.v3.raw"),
            Triple("jsDelivr", CDN_URL, "application/json")
        )
        for ((name, baseUrl, accept) in urls) {
            val url = if (name == "GitHub Raw") "$baseUrl?t=$started" else baseUrl
            var lastError = ""
            repeat(2) { attempt ->
                val res = httpGet(url, accept)
                if (res.code == 200 && res.body != null && isValidMetaJson(res.body)) {
                    saveCache(context, res.body)
                    statuses.add(SourceStatus(name, "ok", "HTTP 200"))
                    return@withContext Result.success(
                        SyncResult(res.body, name, false, statuses, System.currentTimeMillis() - started)
                    )
                }
                lastError = if (res.code > 0) "HTTP ${res.code}" else (res.error ?: "lỗi mạng")
                if (attempt == 0 && (res.code >= 500 || res.code <= 0)) delay(450L)
            }
            statuses.add(SourceStatus(name, "failed", lastError))
        }

        // Offline fallbacks never throw: cached file first, then the bundled asset.
        loadCached(context)?.let {
            statuses.add(SourceStatus("Cache", "ok", "dữ liệu đã lưu trước đó"))
            return@withContext Result.success(SyncResult(it, "Cache", true, statuses, System.currentTimeMillis() - started))
        }
        loadBootstrap(context)?.let {
            statuses.add(SourceStatus("Bundled asset", "ok", "dữ liệu đi kèm APK"))
            return@withContext Result.success(SyncResult(it, "Bundled asset", true, statuses, System.currentTimeMillis() - started))
        }

        val message = "Không tải được dữ liệu Meta (${statuses.joinToString(", ") { "${it.name}: ${it.detail}" }})"
        Result.failure(IllegalStateException(message))
    }

    internal fun isValidMetaJson(body: String): Boolean = runCatching {
        val root = JSONObject(body)
        val hasCatalog = (root.optJSONArray("champions")?.length() ?: 0) > 0
        val hasComps = (root.optJSONArray("teamComps")?.length() ?: 0) > 0
        val hasProfiles = (root.optJSONArray("championItemProfiles")?.length() ?: 0) > 0
        // A payload missing any section would wipe comps/profiles on hydrate.
        hasCatalog && hasComps && hasProfiles
    }.getOrDefault(false)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun saveCache(context: Context, body: String) {
        runCatching {
            val file = File(context.filesDir, CACHE_FILE)
            val tmp = File(context.filesDir, "$CACHE_FILE.tmp")
            tmp.writeText(body, Charsets.UTF_8)
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            // Only mark the cache as fresh once it really is on disk.
            prefs(context).edit().putLong(KEY_LAST_SYNC, System.currentTimeMillis()).apply()
        }
    }

    private fun httpGet(urlStr: String, accept: String): HttpResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 15_000
                requestMethod = "GET"
                useCaches = false
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "TFTMetaCompanion-Android/0.4")
                setRequestProperty("Accept", accept)
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = connection.responseCode
            val body = if (code == 200) connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else null
            HttpResult(code, body)
        } catch (e: Exception) {
            HttpResult(-1, null, e.javaClass.simpleName + ": " + (e.message ?: ""))
        } finally {
            connection?.disconnect()
        }
    }
}
