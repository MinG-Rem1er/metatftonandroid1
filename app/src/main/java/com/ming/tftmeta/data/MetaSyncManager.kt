package com.ming.tftmeta.data

import android.content.Context
import com.ming.tftmeta.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object MetaSyncManager {

    private const val PREFS_NAME = "tft_meta_cache_v6"
    private const val KEY_CACHED_JSON = "cached_meta_json"

    const val DEFAULT_META_URL =
        "https://raw.githubusercontent.com/MinG-Rem1er/metatftonandroid1/main/data/meta_data.json"
    private const val API_META_URL =
        "https://api.github.com/repos/MinG-Rem1er/metatftonandroid1/contents/data/meta_data.json?ref=main"

    private data class HttpResponse(val code: Int, val body: String?, val error: String? = null)

    fun loadCachedMeta(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cached = prefs.getString(KEY_CACHED_JSON, null) ?: return false
        return runCatching { applyMetaJson(cached) }.isSuccess
    }

    suspend fun syncFromRemote(context: Context): Result<String> = withContext(Dispatchers.IO) {
        try {
            val freshRawUrl = "$DEFAULT_META_URL?t=${System.currentTimeMillis()}"
            val rawRes = httpGetWithStatus(freshRawUrl)
            if (rawRes.code == 200 && rawRes.body != null && isValidMetaJson(rawRes.body)) {
                saveCache(context, rawRes.body)
                val summary = applyMetaJson(rawRes.body)
                return@withContext Result.success(summary)
            }

            val apiRes = httpGetWithStatus(
                API_META_URL,
                acceptHeader = "application/vnd.github.v3.raw"
            )
            if (apiRes.code == 200 && apiRes.body != null && isValidMetaJson(apiRes.body)) {
                saveCache(context, apiRes.body)
                val summary = applyMetaJson(apiRes.body)
                return@withContext Result.success(summary)
            }

            // Fallback về dữ liệu cache (nếu có) hoặc dữ liệu mặc định trong TftRepository
            val hasCache = loadCachedMeta(context)
            val fallbackLabel = if (hasCache) "Dùng dữ liệu cache" else "Dùng dữ liệu mặc định"
            val errMsg = if (rawRes.code <= 0 && apiRes.code <= 0) {
                val reason = rawRes.error ?: apiRes.error ?: "Mất kết nối mạng"
                "Mất mạng ($reason) - $fallbackLabel"
            } else {
                "Lỗi HTTP (RAW:${rawRes.code} / API:${apiRes.code}) - $fallbackLabel"
            }
            TftRepository.syncStatusText.value = errMsg
            Result.failure(Exception(errMsg))
        } catch (e: Exception) {
            val hasCache = loadCachedMeta(context)
            val fallbackLabel = if (hasCache) "Dùng dữ liệu cache" else "Dùng dữ liệu mặc định"
            val errMsg = "Lỗi đồng bộ (${e.message ?: "Không xác định"}) - $fallbackLabel"
            TftRepository.syncStatusText.value = errMsg
            Result.failure(e)
        }
    }

    private fun isValidMetaJson(body: String): Boolean {
        return runCatching {
            val root = JSONObject(body)
            val hasComps = (root.optJSONArray("teamComps")?.length() ?: 0) > 0
            val hasItems = (root.optJSONArray("championItemProfiles")?.length() ?: 0) > 0
            hasComps || hasItems
        }.getOrDefault(false)
    }

    private fun saveCache(context: Context, body: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CACHED_JSON, body).apply()
    }

    private fun httpGetWithStatus(urlStr: String, acceptHeader: String = "application/json"): HttpResponse {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12000
                readTimeout = 12000
                requestMethod = "GET"
                useCaches = false
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "TFTMetaCompanion-Android")
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = conn.responseCode
            val text = if (code == 200) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
            HttpResponse(code, text)
        } catch (e: Exception) {
            HttpResponse(-1, null, e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val item = optString(i, "").trim()
                if (item.isNotEmpty() && item != "null") add(item)
            }
        }
    }

    private fun JSONObject.safeDouble(key: String, default: Double): Double {
        val v = optDouble(key, default)
        return if (v.isNaN() || v.isInfinite()) default else v
    }

    private fun applyMetaJson(rawJson: String): String {
        val root = JSONObject(rawJson)
        val setName = root.optString("setName", "TFT Set")
        val source = root.optString("source", "GitHub Sync")

        val compsArr = root.optJSONArray("teamComps")
        if (compsArr != null && compsArr.length() > 0) {
            val parsedComps = mutableListOf<TeamComp>()
            val seenCompIds = mutableSetOf<String>()
            for (i in 0 until compsArr.length()) {
                val cObj = compsArr.optJSONObject(i) ?: continue
                val tier = when (cObj.optString("tier", "A").uppercase()) {
                    "S" -> CompTier.S
                    "B" -> CompTier.B
                    else -> CompTier.A
                }
                val boardArr = cObj.optJSONArray("board") ?: JSONArray()
                val boardUnits = mutableListOf<BoardUnit>()
                for (b in 0 until boardArr.length()) {
                    val uObj = boardArr.optJSONObject(b) ?: continue
                    val champ = Champion(
                        id = uObj.optString("id", "unit_$b").ifBlank { "unit_$b" },
                        name = uObj.optString("name", "Unit").ifBlank { "Unit" },
                        cost = uObj.optInt("cost", 3).coerceIn(1, 5),
                        traits = uObj.optJSONArray("traits").toStringList()
                    )
                    boardUnits.add(
                        BoardUnit(
                            champion = champ,
                            row = uObj.optInt("row", 0).coerceIn(0, 3),
                            col = uObj.optInt("col", b % 7).coerceIn(0, 6),
                            isThreeStar = uObj.optBoolean("isThreeStar", false),
                            isCarry = uObj.optBoolean("isCarry", false),
                            items = uObj.optJSONArray("items").toStringList(),
                            flexItems = uObj.optJSONArray("flexItems").toStringList()
                        )
                    )
                }
                if (boardUnits.isNotEmpty()) {
                    val baseId = cObj.optString("id", "comp_$i").ifBlank { "comp_$i" }
                    val uniqueId = if (seenCompIds.add(baseId)) baseId else "${baseId}_$i"
                    parsedComps.add(
                        TeamComp(
                            id = uniqueId,
                            name = cObj.optString("name", "Đội hình Meta").ifBlank { "Đội hình Meta" },
                            tier = tier,
                            playstyle = cObj.optString("playstyle", "Fast 8"),
                            top4Rate = cObj.safeDouble("top4Rate", 53.0),
                            winRate = cObj.safeDouble("winRate", 12.5),
                            avgPlace = cObj.safeDouble("avgPlace", 4.15),
                            coreTraits = cObj.optJSONArray("coreTraits").toStringList(),
                            augments = cObj.optJSONArray("augments").toStringList(),
                            carouselPriority = cObj.optJSONArray("carouselPriority").toStringList(),
                            earlyGameNote = cObj.optString("earlyGameNote", ""),
                            board = boardUnits
                        )
                    )
                }
            }
            if (parsedComps.isNotEmpty()) {
                TftRepository.teamComps.clear()
                TftRepository.teamComps.addAll(parsedComps)
                TftRepository.pinnedComp.value = parsedComps.first()
            }
        }

        val profilesArr = root.optJSONArray("championItemProfiles")
        if (profilesArr != null && profilesArr.length() > 0) {
            val parsedBuilds = mutableListOf<ChampionItemBuild>()
            val seenChampIds = mutableSetOf<String>()
            for (i in 0 until profilesArr.length()) {
                val obj = profilesArr.optJSONObject(i) ?: continue
                val name = obj.optString("championName", "").trim()
                if (name.isBlank()) continue
                val rawId = obj.optString("championId", name.lowercase()).ifBlank { name.lowercase() }
                val uniqueId = if (seenChampIds.add(rawId)) rawId else "${rawId}_$i"
                val cost = obj.optInt("cost", 4).coerceIn(1, 5)
                val traits = obj.optJSONArray("traits").toStringList()
                val bisItems = obj.optJSONArray("bisItems").toStringList()
                val flexItems = obj.optJSONArray("flexItems").toStringList()
                val top4 = obj.safeDouble("top4Rate", 52.0)

                val existing = TftRepository.championItemBuilds.find {
                    it.champion.name.equals(name, ignoreCase = true)
                }
                parsedBuilds.add(
                    ChampionItemBuild(
                        champion = existing?.champion?.copy(id = uniqueId)
                            ?: Champion(uniqueId, name, cost, traits, UnitRole.AD_CARRY),
                        bisItems = bisItems.ifEmpty { existing?.bisItems ?: emptyList() },
                        flexItems = flexItems.ifEmpty { existing?.flexItems ?: emptyList() },
                        top4Rate = top4,
                        avgPlaceDelta = existing?.avgPlaceDelta ?: "-0.30",
                        itemNote = existing?.itemNote ?: "Thống kê tự động ($source).",
                        bestComps = existing?.bestComps ?: listOf(
                            TftRepository.teamComps.firstOrNull()?.name ?: "Đội hình Meta"
                        )
                    )
                )
            }
            if (parsedBuilds.isNotEmpty()) {
                TftRepository.championItemBuilds.clear()
                TftRepository.championItemBuilds.addAll(parsedBuilds)
            }
        }

        val status = "Đã đồng bộ: $setName ($source)"
        TftRepository.syncStatusText.value = status
        return status
    }
}
