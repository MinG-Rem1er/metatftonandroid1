package com.ming.tftmeta.data

import android.content.Context
import com.ming.tftmeta.model.*
import com.ming.tftmeta.util.TeamCode
import com.ming.tftmeta.util.TierCalculator
import com.ming.tftmeta.util.VietnameseText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** What changed between two meta data snapshots (shown as a banner in the app). */
data class MetaDiff(val oldPatch: String, val newPatch: String, val changes: List<String>)

/**
 * Single source of truth for the UI and the overlay. Parses both schema v2 and the legacy
 * schema, keeps immutable snapshots in StateFlows, and never loses the user's pinned comp.
 */
object MetaRepository {

    private const val PREFS_NAME = "tft_meta_user"
    private const val KEY_PIN = "pinned_comp_id"
    private const val KEY_LOCALE = "locale"

    private var prefs: android.content.SharedPreferences? = null

    private val _catalog = MutableStateFlow(MetaCatalog())
    val catalog: StateFlow<MetaCatalog> = _catalog.asStateFlow()

    private val _comps = MutableStateFlow<List<TeamComp>>(emptyList())
    val comps: StateFlow<List<TeamComp>> = _comps.asStateFlow()

    private val _profiles = MutableStateFlow<List<ChampionProfile>>(emptyList())
    val profiles: StateFlow<List<ChampionProfile>> = _profiles.asStateFlow()

    private val _pinnedComp = MutableStateFlow<TeamComp?>(null)
    val pinnedComp: StateFlow<TeamComp?> = _pinnedComp.asStateFlow()

    private val _syncInfo = MutableStateFlow(SyncInfo())
    val syncInfo: StateFlow<SyncInfo> = _syncInfo.asStateFlow()

    private val _metaDiff = MutableStateFlow<MetaDiff?>(null)
    val metaDiff: StateFlow<MetaDiff?> = _metaDiff.asStateFlow()

    fun clearMetaDiff() { _metaDiff.value = null }

    private val _locale = MutableStateFlow(AppLocale.VI)
    val locale: StateFlow<AppLocale> = _locale.asStateFlow()

    fun setLocale(locale: AppLocale) {
        _locale.value = locale
        prefs?.edit()?.putString(KEY_LOCALE, locale.code)?.apply()
    }

    fun setSyncing(syncing: Boolean) {
        _syncInfo.value = _syncInfo.value.copy(isSyncing = syncing)
    }

    /** Loads local data first so the app is never blank while the network is working. */
    suspend fun initialize(context: Context): Result<SyncResult> {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs?.getString(KEY_LOCALE, null)?.let { code ->
            AppLocale.values().firstOrNull { it.code == code }?.let { _locale.value = it }
        }
        val local = MetaSyncManager.loadCached(context) ?: MetaSyncManager.loadBootstrap(context)
        if (local != null) runCatching { hydrate(local) }
        return MetaSyncManager.sync(context).also { result ->
            result.onSuccess { sync ->
                if (runCatching { hydrate(sync.rawJson) }.isFailure) {
                    _syncInfo.value = _syncInfo.value.copy(error = "Dữ liệu tải về không đúng định dạng, dùng dữ liệu cũ")
                }
                val label = if (sync.fromCache) "Offline" else "Online"
                _syncInfo.value = SyncInfo(
                    statusText = "${catalog.value.setName} • Patch ${catalog.value.patch} • ${sync.sourceName} ($label)",
                    lastSyncMillis = System.currentTimeMillis(),
                    sources = sync.statuses,
                    isFromCache = sync.fromCache
                )
            }.onFailure { error ->
                _syncInfo.value = _syncInfo.value.copy(
                    statusText = "Offline • ${catalog.value.setName.ifBlank { "dữ liệu mặc định" }}",
                    error = error.message
                )
            }
        }
    }

    suspend fun refresh(context: Context): Result<SyncResult> {
        setSyncing(true)
        return try {
            MetaSyncManager.sync(context, force = true).also { result ->
                result.onSuccess { sync ->
                    runCatching { hydrate(sync.rawJson) }
                    _syncInfo.value = SyncInfo(
                        statusText = "${catalog.value.setName} • Patch ${catalog.value.patch} • ${sync.sourceName}",
                        lastSyncMillis = System.currentTimeMillis(),
                        sources = sync.statuses,
                        isFromCache = sync.fromCache
                    )
                }.onFailure { _syncInfo.value = _syncInfo.value.copy(error = it.message) }
            }
        } finally {
            setSyncing(false)
        }
    }

    fun hydrate(rawJson: String) {
        val root = JSONObject(rawJson)
        val previousPinId = _pinnedComp.value?.id ?: prefs?.getString(KEY_PIN, null)
        val oldComps = _comps.value
        val oldPatch = _catalog.value.patch
        val oldSet = _catalog.value.setNumber

        val champions = parseChampions(root)
        val traits = parseTraits(root)
        val items = parseItems(root)
        val augments = parseAugments(root)

        val best = Triple(
            augments.maxOfOrNull { it.winRate } ?: 0.0,
            augments.maxOfOrNull { it.top4Rate } ?: 0.0,
            augments.maxOfOrNull { it.pickRate } ?: 0.0
        )
        val resolvedAugments = augments.map { aug ->
            if (aug.tier == AugmentTier.UNKNOWN) {
                aug.copy(tier = TierCalculator.tierFor(aug.winRate, aug.top4Rate, aug.pickRate, best))
            } else aug
        }

        val plannerObj = root.optJSONObject("planner")
        _catalog.value = MetaCatalog(
            schemaVersion = root.optInt("schemaVersion", 1),
            patch = root.optString("patch", ""),
            setNumber = root.optInt("setNumber", 0),
            setName = root.optString("setName", "TFT"),
            source = root.optString("source", ""),
            updatedAt = root.optString("updatedAt", ""),
            sampleSize = root.optInt("sampleSize", 0),
            champions = champions,
            traits = traits,
            items = items,
            augments = resolvedAugments,
            planner = PlannerMeta(
                setId = plannerObj?.optString("setId", "") ?: "",
                version = plannerObj?.optString("version", "") ?: "",
                digits = plannerObj?.optInt("digits", 0) ?: 0,
                available = plannerObj?.optBoolean("available", false) ?: false
            )
        )

        val comps = parseComps(root, champions)
        val profiles = parseProfiles(root, champions)
        // Never wipe a good in-memory list because a payload was partial.
        if (comps.isNotEmpty() || _comps.value.isEmpty()) _comps.value = comps
        if (profiles.isNotEmpty() || _profiles.value.isEmpty()) _profiles.value = profiles
        _pinnedComp.value = comps.firstOrNull { it.id == previousPinId }
            ?: comps.firstOrNull()
            ?: _pinnedComp.value

        // Tell the user what changed when a new patch/set arrives.
        val newPatch = root.optString("patch", "")
        val newSet = root.optInt("setNumber", 0)
        val patchChanged = newPatch.isNotBlank() && newPatch != oldPatch
        val setChanged = newSet > 0 && oldSet > 0 && newSet != oldSet
        if (oldComps.isNotEmpty() && comps.isNotEmpty() && (patchChanged || setChanged)) {
            _metaDiff.value = MetaDiff(oldPatch, newPatch, diffComps(oldComps, comps))
        }
    }

    /** Human-readable tier moves between two data snapshots. */
    private fun diffComps(old: List<TeamComp>, new: List<TeamComp>): List<String> {
        val oldById = old.associateBy { it.id }
        val newById = new.associateBy { it.id }
        val tierMoves = new.mapNotNull { comp ->
            val prev = oldById[comp.id] ?: return@mapNotNull null
            if (prev.tier == comp.tier) null
            else "${comp.name}: ${prev.tier.label} → ${comp.tier.label}"
        }
        val added = new.count { it.id !in oldById }
        val removed = old.count { it.id !in newById }
        return buildList {
            addAll(tierMoves.take(8))
            if (added > 0) add("+$added đội hình mới")
            if (removed > 0) add("-$removed đội hình cũ")
        }
    }

    // ---------------------------------------------------------------- parsing

    private fun parseChampions(root: JSONObject): List<Champion> {
        val arr = root.optJSONArray("champions") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id", "").ifBlank { return@mapNotNull null }
            Champion(
                id = id,
                nameVi = o.optString("nameVi", o.optString("name", id)),
                nameEn = o.optString("nameEn", o.optString("nameVi", o.optString("name", id))),
                cost = o.optInt("cost", 3).coerceIn(1, 7),
                traits = o.optJSONArray("traits").toStringList(),
                icon = o.optString("icon", o.optString("squareIcon", "")),
                squareIcon = o.optString("squareIcon", o.optString("icon", "")),
                plannerCode = o.optInt("plannerCode", 0),
                role = parseRole(o.optString("role", "")),
                top4Rate = safeDouble(o, "top4Rate"),
                winRate = safeDouble(o, "winRate"),
                pickRate = safeDouble(o, "pickRate"),
                avgPlace = safeDouble(o, "avgPlace")
            )
        }
    }

    private fun parseTraits(root: JSONObject): List<TraitInfo> {
        val arr = root.optJSONArray("traits") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id", "").ifBlank { return@mapNotNull null }
            TraitInfo(
                id = id,
                nameVi = o.optString("nameVi", o.optString("name", id)),
                nameEn = o.optString("nameEn", o.optString("nameVi", o.optString("name", id))),
                icon = o.optString("icon", "")
            )
        }
    }

    private fun parseItems(root: JSONObject): List<ItemInfo> {
        val arr = root.optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id", "").ifBlank { return@mapNotNull null }
            ItemInfo(
                id = id,
                nameVi = o.optString("nameVi", o.optString("name", id)),
                nameEn = o.optString("nameEn", o.optString("nameVi", o.optString("name", id))),
                icon = o.optString("icon", ""),
                components = o.optJSONArray("components").toStringList(),
                isAugment = o.optBoolean("isAugment", false)
            )
        }
    }

    private fun parseAugments(root: JSONObject): List<AugmentInfo> {
        val arr = root.optJSONArray("augments") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id", "").ifBlank { return@mapNotNull null }
            val rank = when (o.optString("rank", "gold").lowercase()) {
                "silver" -> AugmentRank.SILVER
                "prismatic" -> AugmentRank.PRISMATIC
                else -> AugmentRank.GOLD
            }
            val win = safeDouble(o, "winRate")
            val top4 = safeDouble(o, "top4Rate")
            val pick = safeDouble(o, "pickRate")
            val tierName = o.optString("tier", "").uppercase()
            val sampleSize = o.optInt("sampleSize", 0)
            // Keep the tier when the source provides a real sample, even if this
            // augment has no comp-level win/top4 breakdown.
            val tier = if (sampleSize <= 0 && win <= 0.0 && top4 <= 0.0 && pick <= 0.0) AugmentTier.UNKNOWN
            else runCatching { AugmentTier.valueOf(tierName) }.getOrDefault(AugmentTier.UNKNOWN)
            AugmentInfo(
                id = id,
                nameVi = o.optString("nameVi", o.optString("name", id)),
                nameEn = o.optString("nameEn", o.optString("nameVi", o.optString("name", id))),
                icon = o.optString("icon", ""),
                rank = rank,
                tier = tier,
                winRate = win,
                top4Rate = top4,
                pickRate = pick,
                avgPlace = safeDouble(o, "avgPlace"),
                sampleSize = sampleSize
            )
        }
    }

    private fun parseComps(root: JSONObject, champions: List<Champion>): List<TeamComp> {
        val arr = root.optJSONArray("teamComps") ?: return emptyList()
        val byId = champions.associateBy { it.id }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val boardArr = o.optJSONArray("board") ?: JSONArray()
            val board = (0 until boardArr.length()).mapNotNull { b ->
                val u = boardArr.optJSONObject(b) ?: return@mapNotNull null
                val id = u.optString("id", "").ifBlank { return@mapNotNull null }
                val champion = byId[id] ?: Champion(
                    id = id,
                    nameVi = u.optString("name", id),
                    nameEn = u.optString("name", id),
                    cost = u.optInt("cost", 3).coerceIn(1, 7),
                    traits = u.optJSONArray("traits").toStringList()
                )
                BoardUnit(
                    champion = champion,
                    row = u.optInt("row", 0).coerceIn(0, 3),
                    col = u.optInt("col", b % 7).coerceIn(0, 6),
                    isThreeStar = u.optBoolean("isThreeStar", false),
                    isCarry = u.optBoolean("isCarry", false),
                    items = u.optJSONArray("items").toStringList(),
                    flexItems = u.optJSONArray("flexItems").toStringList()
                )
            }
            if (board.isEmpty()) return@mapNotNull null
            TeamComp(
                id = o.optString("id", "comp_$i").ifBlank { "comp_$i" },
                name = o.optString("name", "Đội hình Meta").ifBlank { "Đội hình Meta" },
                tier = parseTier(o.optString("tier", "A")),
                playstyle = o.optString("playstyle", "Fast 8"),
                top4Rate = safeDouble(o, "top4Rate"),
                winRate = safeDouble(o, "winRate"),
                avgPlace = safeDouble(o, "avgPlace"),
                pickRate = safeDouble(o, "pickRate"),
                coreTraits = o.optJSONArray("coreTraits").toStringList(),
                augments = o.optJSONArray("augments").toStringList(),
                carouselPriority = o.optJSONArray("carouselPriority").toStringList(),
                earlyGameNote = o.optString("earlyGameNote", ""),
                board = board,
                sampleSize = o.optInt("sampleSize", 0),
                teamCode = o.optString("teamCode", "")
            )
        }
    }

    private fun parseProfiles(root: JSONObject, champions: List<Champion>): List<ChampionProfile> {
        val arr = root.optJSONArray("championItemProfiles") ?: return emptyList()
        val byId = champions.associateBy { it.id }
        val byName = champions.associateBy { VietnameseText.normalize(it.nameVi) }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("championId", "")
            val name = o.optString("championName", "")
            val champion = byId[id] ?: byName[VietnameseText.normalize(name)]
            val combosArr = o.optJSONArray("itemCombos") ?: JSONArray()
            val combos = (0 until combosArr.length()).mapNotNull { c ->
                val co = combosArr.optJSONObject(c) ?: return@mapNotNull null
                ItemComboStat(
                    items = co.optJSONArray("items").toStringList(),
                    winRate = safeDouble(co, "winRate"),
                    pickRate = safeDouble(co, "pickRate"),
                    games = co.optInt("games", 0)
                )
            }.filter { it.items.isNotEmpty() }
            ChampionProfile(
                championId = id.ifBlank { champion?.id ?: name },
                championName = name.ifBlank { champion?.nameVi ?: id },
                cost = o.optInt("cost", champion?.cost ?: 3).coerceIn(1, 7),
                traits = o.optJSONArray("traits").toStringList().ifEmpty { champion?.traits ?: emptyList() },
                top4Rate = safeDouble(o, "top4Rate", champion?.top4Rate ?: 0.0),
                winRate = safeDouble(o, "winRate", champion?.winRate ?: 0.0),
                pickRate = safeDouble(o, "pickRate", champion?.pickRate ?: 0.0),
                avgPlace = safeDouble(o, "avgPlace"),
                bisItems = o.optJSONArray("bisItems").toStringList(),
                flexItems = o.optJSONArray("flexItems").toStringList(),
                itemCombos = combos
            )
        }
    }

    private fun parseTier(value: String): CompTier = when (value.uppercase()) {
        "S" -> CompTier.S
        "B" -> CompTier.B
        "C" -> CompTier.C
        "D" -> CompTier.D
        else -> CompTier.A
    }

    private fun parseRole(value: String): UnitRole = when (value.uppercase()) {
        "AP_CARRY", "AP", "CASTER", "MAGE", "SPELLWEAVER" -> UnitRole.AP_CARRY
        "TANK", "JUGGERNAUT", "WARDEN", "BRUISER", "VANGUARD" -> UnitRole.TANK
        "UTILITY", "SUPPORT" -> UnitRole.UTILITY
        else -> UnitRole.AD_CARRY
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val value = optString(i, "").trim()
                if (value.isNotEmpty() && value != "null") add(value)
            }
        }
    }

    private fun safeDouble(obj: JSONObject, key: String, default: Double = 0.0): Double {
        val value = obj.optDouble(key, default)
        return if (value.isNaN() || value.isInfinite()) default else value
    }

    // ---------------------------------------------------------------- lookups

    fun champion(id: String): Champion? = catalog.value.champions.firstOrNull { it.id == id }

    fun item(idOrName: String): ItemInfo? = catalog.value.items.firstOrNull {
        it.id == idOrName || VietnameseText.normalize(it.nameVi) == VietnameseText.normalize(idOrName) ||
            VietnameseText.normalize(it.nameEn) == VietnameseText.normalize(idOrName)
    }

    fun augment(idOrName: String): AugmentInfo? = catalog.value.augments.firstOrNull {
        it.id == idOrName || VietnameseText.normalize(it.nameVi) == VietnameseText.normalize(idOrName) ||
            VietnameseText.normalize(it.nameEn) == VietnameseText.normalize(idOrName)
    }

    fun displayItem(idOrName: String, locale: AppLocale = _locale.value): String =
        item(idOrName)?.name(locale) ?: idOrName

    fun displayTrait(idOrName: String, locale: AppLocale = _locale.value): String =
        catalog.value.traits.firstOrNull {
            it.id == idOrName || VietnameseText.normalize(it.nameVi) == VietnameseText.normalize(idOrName) ||
                VietnameseText.normalize(it.nameEn) == VietnameseText.normalize(idOrName)
        }?.name(locale) ?: idOrName.replaceFirst(Regex("^\\d+\\s+"), "")

    fun profileFor(championId: String): ChampionProfile? =
        profiles.value.firstOrNull {
            it.championId == championId ||
                VietnameseText.normalize(it.championName) == VietnameseText.normalize(champion(championId)?.nameVi ?: "")
        }

    fun compsForChampion(championId: String): List<TeamComp> {
        val champ = champion(championId) ?: return emptyList()
        val exact = comps.value
            .filter { comp -> comp.board.any { it.champion.id == championId } }
            .sortedBy { it.avgPlace }
        if (exact.isNotEmpty()) return exact
        // 7-cost / unlockable units may not appear in the sampled boards:
        // suggest the strongest comps that activate the same traits.
        val traitIds = champ.traits.toSet()
        return comps.value
            .filter { comp -> comp.board.any { unit -> unit.champion.traits.any { it in traitIds } } }
            .sortedBy { it.avgPlace }
            .take(4)
    }

    fun isExactCompForChampion(comp: TeamComp, championId: String): Boolean =
        comp.board.any { it.champion.id == championId }

    fun championFromOcr(name: String): Champion? {
        val key = VietnameseText.normalizeOcr(name)
        if (key.isEmpty()) return null
        return catalog.value.champions.firstOrNull { champion ->
            VietnameseText.normalizeOcr(champion.nameVi) == key ||
                VietnameseText.normalizeOcr(champion.nameEn) == key ||
                champion.id.equals(name, ignoreCase = true)
        } ?: catalog.value.champions.firstOrNull { champion ->
            val a = VietnameseText.normalizeOcr(champion.nameVi)
            val b = VietnameseText.normalizeOcr(champion.nameEn)
            (a.length >= 4 && (a.contains(key) || key.contains(a))) ||
                (b.length >= 4 && (b.contains(key) || key.contains(b)))
        }
    }

    fun augmentFromOcr(name: String): AugmentInfo? = augmentMatchFromOcr(name)?.first

    /**
     * Fuzzy-matches OCR text from an augment card against the catalog.
     * The card usually contains the augment name plus a long description, so
     * token coverage (how many name tokens appear in the OCR text) is weighted
     * above raw string similarity. Returns the best augment and its score.
     */
    fun augmentMatchFromOcr(name: String): Pair<AugmentInfo, Double>? {
        val raw = name.trim()
        if (raw.length < 3) return null
        val augments = catalog.value.augments
        if (augments.isEmpty()) return null
        augments.firstOrNull { it.id.equals(raw, ignoreCase = true) }?.let { return it to 1.0 }
        val match = com.ming.tftmeta.util.AugmentMatcher.bestMatch(
            raw,
            augments.map { listOf(it.nameVi, it.nameEn) }
        ) ?: return null
        return augments[match.index] to match.score
    }

    // ---------------------------------------------------------------- actions

    /** Builds the in-game Team Planner code locally (fallback when `teamCode` is absent). */
    fun teamCodeFor(comp: TeamComp): String {
        if (comp.teamCode.isNotBlank()) return comp.teamCode
        val planner = _catalog.value.planner
        if (!planner.available || planner.version.isBlank() || planner.digits <= 0) return ""
        val fmt = "%0${planner.digits}x"
        val parts = comp.board.mapNotNull { unit ->
            unit.champion.plannerCode.takeIf { it > 0 }?.let { fmt.format(it) }
        }.distinct().take(10)
        if (parts.isEmpty()) return ""
        val pad = "0".repeat(planner.digits)
        return planner.version + (parts + List(10 - parts.size) { pad }).joinToString("") + planner.setId
    }

    fun pin(comp: TeamComp) {
        _pinnedComp.value = comp
        prefs?.edit()?.putString(KEY_PIN, comp.id)?.apply()
    }

    /** Finds the comp that best matches a Team Planner code pasted from the game. */
    fun compForTeamCode(raw: String): TeamComp? {
        val parsed = TeamCode.parse(raw) ?: return null
        val wanted = parsed.championCodes.mapNotNull { code ->
            catalog.value.champions.firstOrNull { it.plannerCode == code }?.id
        }.toSet()
        if (wanted.isEmpty()) return null
        return comps.value.maxByOrNull { comp -> comp.board.count { it.champion.id in wanted } }
            ?.takeIf { comp -> comp.board.any { it.champion.id in wanted } }
    }

    fun cyclePinnedComp(delta: Int): TeamComp? {
        val list = _comps.value
        if (list.isEmpty()) return null
        val current = list.indexOfFirst { it.id == _pinnedComp.value?.id }.coerceAtLeast(0)
        val next = list[(current + delta + list.size) % list.size]
        pin(next)
        return next
    }

    fun recommendComps(selectedChampIds: Set<String>, selectedItems: Set<String>): List<CompMatchResult> {
        val comps = _comps.value
        if (comps.isEmpty()) return emptyList()
        // Drop stale OCR ids so a Set change can never break the pivot math.
        val validChamps = _catalog.value.champions.map { it.id }.toSet()
        val picks = selectedChampIds.intersect(validChamps)
        val selectedItemIds = selectedItems.mapNotNull { raw -> item(raw)?.id }.toSet()
        if (picks.isEmpty() && selectedItemIds.isEmpty()) {
            return comps.sortedBy { it.avgPlace }
                .map { comp ->
                    CompMatchResult(
                        comp = comp,
                        matchedChampions = emptyList(),
                        matchedItems = emptyList(),
                        missingChampions = comp.board.map { it.champion }.distinctBy { it.id },
                        matchPercent = 0,
                        itemHolder = null
                    )
                }
        }

        return comps.mapNotNull { comp ->
            val boardChamps = comp.board.map { it.champion }.distinctBy { it.id }
            if (boardChamps.isEmpty()) return@mapNotNull null
            val matchedChamps = boardChamps.filter { it.id in picks }
            val allItems = comp.board.flatMap { it.items + it.flexItems }
                .mapNotNull { item(it)?.id }.toSet()
            val matchedItemKeys = selectedItemIds.filter { it in allItems }

            val champScore = if (picks.isEmpty()) 0.0
            else matchedChamps.size.toDouble() / boardChamps.size.toDouble() * 65.0
            val itemScore = if (selectedItemIds.isEmpty()) 0.0
            else matchedItemKeys.size.toDouble() / selectedItemIds.size.toDouble() * 35.0

            val percent = when {
                picks.isNotEmpty() && selectedItemIds.isNotEmpty() -> champScore + itemScore
                picks.isNotEmpty() -> matchedChamps.size.toDouble() / boardChamps.size.toDouble() * 100.0
                selectedItemIds.isNotEmpty() -> matchedItemKeys.size.toDouble() / selectedItemIds.size.toDouble() * 100.0
                else -> 0.0
            }.toInt().coerceIn(0, 100)

            val missing = boardChamps.filter { it.id !in picks }
            val itemHolder = matchedChamps.firstOrNull { it.cost <= 3 }

            CompMatchResult(
                comp = comp,
                matchedChampions = matchedChamps,
                matchedItems = matchedItemKeys.map { displayItem(it) },
                missingChampions = missing,
                matchPercent = percent,
                itemHolder = itemHolder
            )
        }.sortedWith(compareByDescending<CompMatchResult> { it.matchPercent }.thenBy { it.comp.avgPlace })
    }
}
