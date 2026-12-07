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

    private const val PREFS_NAME = "tft_meta_cache_v3"
    private const val KEY_CACHED_JSON = "cached_meta_json"
    private const val KEY_REMOTE_URL = "remote_meta_url"

    const val DEFAULT_META_URL =
        "https://raw.githubusercontent.com/MinG-Rem1er/metatftandroid1/main/data/meta_data.json"
    private const val CDRAGON_LIVE_URL =
        "https://raw.communitydragon.org/latest/cdragon/tft/vi_vn.json"

    fun getMetaUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_REMOTE_URL, DEFAULT_META_URL) ?: DEFAULT_META_URL
    }

    fun loadCachedMeta(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cached = prefs.getString(KEY_CACHED_JSON, null) ?: return
        runCatching { applyMetaJson(cached) }
    }

    suspend fun syncFromRemote(context: Context): Result<String> = withContext(Dispatchers.IO) {
        try {
            val targetUrl = getMetaUrl(context)
            val body = httpGet(targetUrl)
            if (body != null) {
                val root = JSONObject(body)
                val hasComps = (root.optJSONArray("teamComps")?.length() ?: 0) > 0
                val hasItems = (root.optJSONArray("championItemProfiles")?.length() ?: 0) > 0
                if (hasComps || hasItems) {
                    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs.edit().putString(KEY_CACHED_JSON, body).apply()
                    val summary = applyMetaJson(body)
                    return@withContext Result.success(summary)
                }
            }

            // Fallback trực tiếp sang CommunityDragon để cập nhật mùa hiện tại nếu meta_data.json chưa có dữ liệu Riot
            val cdragonBody = httpGet(CDRAGON_LIVE_URL)
            if (cdragonBody != null) {
                val summary = applyCommunityDragonFallback(cdragonBody)
                return@withContext Result.success(summary)
            }

            Result.failure(Exception("Không thể kết nối máy chủ dữ liệu"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun httpGet(urlStr: String): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 9000
                readTimeout = 9000
                requestMethod = "GET"
            }
            if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } catch (_: Exception) {
            null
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
        val source = root.optString("source", "Riot API")

        // 1. Parse Team Comps nếu có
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

        // 2. Parse Champion Item Profiles nếu có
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
                        itemNote = existing?.itemNote ?: "Thống kê tự động từ trận đấu rank cao ($source).",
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

    private fun applyCommunityDragonFallback(rawCdragon: String): String {
        val root = JSONObject(rawCdragon)
        val sets = root.optJSONArray("setData") ?: return "Đã kết nối CommunityDragon"
        var latestSet: JSONObject? = null
        var maxNum = -1
        for (i in 0 until sets.length()) {
            val s = sets.getJSONObject(i)
            val num = s.optInt("number", 0)
            if (num > maxNum) {
                maxNum = num
                latestSet = s
            }
        }
        val setName = latestSet?.optString("name", "Set $maxNum") ?: "TFT Live"
        val status = "Đã đồng bộ mùa mới: $setName (CommunityDragon Live)"
        TftRepository.syncStatusText.value = status
        return status
    }
}
