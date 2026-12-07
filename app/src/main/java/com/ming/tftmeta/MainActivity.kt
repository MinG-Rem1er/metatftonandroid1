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

    private const val PREFS_NAME = "tft_meta_cache_v5"
    private const val KEY_CACHED_JSON = "cached_meta_json"

    private const val RAW_META_URL =
        "https://raw.githubusercontent.com/MinG-Rem1er/metatftandroid1/main/data/meta_data.json"
    private const val API_META_URL =
        "https://api.github.com/repos/MinG-Rem1er/metatftandroid1/contents/data/meta_data.json?ref=main"

    fun loadCachedMeta(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cached = prefs.getString(KEY_CACHED_JSON, null) ?: return
        runCatching { applyMetaJson(cached) }
    }

    suspend fun syncFromRemote(context: Context): Result<String> = withContext(Dispatchers.IO) {
        try {
            // 1. Thử tải qua GitHub Contents API (trả về raw JSON trực tiếp, không dính cache CDN)
            val (apiCode, apiBody) = httpGetWithStatus(
                API_META_URL,
                acceptHeader = "application/vnd.github.v3.raw"
            )
            if (apiCode == 200 && apiBody != null && trySaveAndApply(context, apiBody) != null) {
                val summary = applyMetaJson(apiBody)
                return@withContext Result.success(summary)
            }

            // 2. Dự phòng sang raw.githubusercontent.com sạch (không gắn query string lạ)
            val (rawCode, rawBody) = httpGetWithStatus(RAW_META_URL)
            if (rawCode == 200 && rawBody != null && trySaveAndApply(context, rawBody) != null) {
                val summary = applyMetaJson(rawBody)
                return@withContext Result.success(summary)
            }

            val errMsg = "Lỗi tải GitHub (API:$apiCode / RAW:$rawCode) - Dùng offline"
            TftRepository.syncStatusText.value = errMsg
            Result.failure(Exception(errMsg))
        } catch (e: Exception) {
            val errMsg = "Lỗi kết nối: ${e.message ?: "Không xác định"}"
            TftRepository.syncStatusText.value = errMsg
            Result.failure(e)
        }
    }

    private fun trySaveAndApply(context: Context, body: String): String? {
        val root = JSONObject(body)
        val hasComps = (root.optJSONArray("teamComps")?.length() ?: 0) > 0
        val hasItems = (root.optJSONArray("championItemProfiles")?.length() ?: 0) > 0
        if (!hasComps && !hasItems) return null
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CACHED_JSON, body).apply()
        return body
    }

    private fun httpGetWithStatus(urlStr: String, acceptHeader: String = "application/json"): Pair<Int, String?> {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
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
            Pair(code, text)
        } catch (_: Exception) {
            Pair(-1, null)
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) add(getString(i))
        }
    }

    private fun applyMetaJson(rawJson: String): String {
        val root = JSONObject(rawJson)
        val setName = root.optString("setName", "TFT Set")
        val source = root.optString("source", "GitHub Sync")

        val compsArr = root.optJSONArray("teamComps")
        if (compsArr != null && compsArr.length() > 0) {
            val parsedComps = mutableListOf<TeamComp>()
            for (i in 0 until compsArr.length()) {
                val cObj = compsArr.getJSONObject(i)
                val tier = when (cObj.optString("tier", "A").uppercase()) {
                    "S" -> CompTier.S
                    "B" -> CompTier.B
                    else -> CompTier.A
                }
                val boardArr = cObj.optJSONArray("board") ?: JSONArray()
                val boardUnits = mutableListOf<BoardUnit>()
                for (b in 0 until boardArr.length()) {
                    val uObj = boardArr.getJSONObject(b)
                    val champ = Champion(
                        id = uObj.optString("id", "unit_$b"),
                        name = uObj.optString("name", "Unit"),
                        cost = uObj.optInt("cost", 3),
                        traits = uObj.optJSONArray("traits").toStringList()
                    )
                    boardUnits.add(
                        BoardUnit(
                            champion = champ,
                            row = uObj.optInt("row", 0),
                            col = uObj.optInt("col", b % 7),
                            isThreeStar = uObj.optBoolean("isThreeStar", false),
                            isCarry = uObj.optBoolean("isCarry", false),
                            items = uObj.optJSONArray("items").toStringList(),
                            flexItems = uObj.optJSONArray("flexItems").toStringList()
                        )
                    )
                }
                if (boardUnits.isNotEmpty()) {
                    parsedComps.add(
                        TeamComp(
                            id = cObj.optString("id", "comp_$i"),
                            name = cObj.optString("name", "Đội hình Meta"),
                            tier = tier,
                            playstyle = cObj.optString("playstyle", "Fast 8"),
                            top4Rate = cObj.optDouble("top4Rate", 53.0),
                            winRate = cObj.optDouble("winRate", 12.5),
                            avgPlace = cObj.optDouble("avgPlace", 4.15),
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
            for (i in 0 until profilesArr.length()) {
                val obj = profilesArr.getJSONObject(i)
                val name = obj.optString("championName", "")
                if (name.isBlank()) continue
                val id = obj.optString("championId", name.lowercase())
                val cost = obj.optInt("cost", 4)
                val traits = obj.optJSONArray("traits").toStringList()
                val bisItems = obj.optJSONArray("bisItems").toStringList()
                val flexItems = obj.optJSONArray("flexItems").toStringList()
                val top4 = obj.optDouble("top4Rate", 52.0)

                val existing = TftRepository.championItemBuilds.find {
                    it.champion.name.equals(name, ignoreCase = true)
                }
                parsedBuilds.add(
                    ChampionItemBuild(
                        champion = existing?.champion ?: Champion(id, name, cost, traits, UnitRole.AD_CARRY),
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
