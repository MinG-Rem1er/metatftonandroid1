package com.ming.tftmeta.model

import com.ming.tftmeta.util.VietnameseText

/** Text language used for names shown in the UI. */
enum class AppLocale(val code: String, val label: String) {
    VI("vi_vn", "Tiếng Việt"),
    EN("en_us", "English")
}

enum class CompTier(val label: String) {
    S("S"), A("A"), B("B"), C("C"), D("D")
}

/** Tier of an augment, computed from real win/top4/pick rates (or "unknown" without a sample). */
enum class AugmentTier(val label: String, val colorHex: String) {
    S("S", "#FFC83D"),
    A("A", "#A855F7"),
    B("B", "#22C55E"),
    C("C", "#9CA3AF"),
    D("D", "#8B5E3C"),
    UNKNOWN("?", "#6B7280")
}

enum class UnitRole(val label: String) {
    AD_CARRY("Chủ lực Vật Lý"),
    AP_CARRY("Chủ lực Phép"),
    TANK("Chống Chịu Chính"),
    UTILITY("Đa Dụng / Phụ Trợ")
}

enum class AugmentRank(val label: String) {
    SILVER("Bạc"), GOLD("Vàng"), PRISMATIC("Kim Cương")
}

enum class ScreenKind { UNKNOWN, BOARD_OR_SHOP, AUGMENT_SELECTION, LOBBY }

data class Champion(
    val id: String,
    val nameVi: String,
    val nameEn: String,
    val cost: Int,
    val traits: List<String>,
    val icon: String = "",
    val squareIcon: String = "",
    val plannerCode: Int = 0,
    val role: UnitRole = UnitRole.AD_CARRY,
    val top4Rate: Double = 0.0,
    val winRate: Double = 0.0,
    val pickRate: Double = 0.0,
    val avgPlace: Double = 0.0
) {
    fun name(locale: AppLocale): String = if (locale == AppLocale.VI) nameVi else nameEn

    /** Normalized token used by OCR matching and non-accented search. */
    val searchKey: String get() = VietnameseText.normalize(nameVi) + " " + VietnameseText.normalize(nameEn)
}

data class TraitInfo(
    val id: String,
    val nameVi: String,
    val nameEn: String,
    val icon: String = ""
) {
    fun name(locale: AppLocale): String = if (locale == AppLocale.VI) nameVi else nameEn
}

data class ItemInfo(
    val id: String,
    val nameVi: String,
    val nameEn: String,
    val icon: String = "",
    val components: List<String> = emptyList(),
    val isAugment: Boolean = false
) {
    fun name(locale: AppLocale): String = if (locale == AppLocale.VI) nameVi else nameEn
}

data class AugmentInfo(
    val id: String,
    val nameVi: String,
    val nameEn: String,
    val icon: String = "",
    val rank: AugmentRank = AugmentRank.GOLD,
    val tier: AugmentTier = AugmentTier.UNKNOWN,
    val winRate: Double = 0.0,
    val top4Rate: Double = 0.0,
    val pickRate: Double = 0.0,
    val avgPlace: Double = 0.0,
    val sampleSize: Int = 0
) {
    fun name(locale: AppLocale): String = if (locale == AppLocale.VI) nameVi else nameEn
    val searchKey: String get() = VietnameseText.normalize(nameVi) + " " + VietnameseText.normalize(nameEn)
}

data class BoardUnit(
    val champion: Champion,
    val row: Int,
    val col: Int,
    val isThreeStar: Boolean = false,
    val isCarry: Boolean = false,
    val items: List<String> = emptyList(),
    val flexItems: List<String> = emptyList()
)

data class TeamComp(
    val id: String,
    val name: String,
    val tier: CompTier,
    val playstyle: String,
    val top4Rate: Double,
    val winRate: Double,
    val avgPlace: Double,
    val pickRate: Double = 0.0,
    val coreTraits: List<String> = emptyList(),
    val augments: List<String> = emptyList(),
    val carouselPriority: List<String> = emptyList(),
    val earlyGameNote: String = "",
    val board: List<BoardUnit> = emptyList(),
    val sampleSize: Int = 0,
    val teamCode: String = ""
)

data class ItemComboStat(
    val items: List<String>,
    val winRate: Double,
    val pickRate: Double,
    val games: Int
)

data class ChampionProfile(
    val championId: String,
    val championName: String,
    val cost: Int,
    val traits: List<String>,
    val top4Rate: Double = 0.0,
    val winRate: Double = 0.0,
    val pickRate: Double = 0.0,
    val avgPlace: Double = 0.0,
    val bisItems: List<String> = emptyList(),
    val flexItems: List<String> = emptyList(),
    val itemCombos: List<ItemComboStat> = emptyList()
)

data class PlannerMeta(
    val setId: String = "",
    val version: String = "",
    val digits: Int = 0,
    val available: Boolean = false
)

data class MetaCatalog(
    val schemaVersion: Int = 1,
    val patch: String = "",
    val setNumber: Int = 0,
    val setName: String = "",
    val source: String = "",
    val updatedAt: String = "",
    val sampleSize: Int = 0,
    val champions: List<Champion> = emptyList(),
    val traits: List<TraitInfo> = emptyList(),
    val items: List<ItemInfo> = emptyList(),
    val augments: List<AugmentInfo> = emptyList(),
    val planner: PlannerMeta = PlannerMeta()
)

data class CompMatchResult(
    val comp: TeamComp,
    val matchedChampions: List<Champion>,
    val matchedItems: List<String>,
    val missingChampions: List<Champion>,
    val matchPercent: Int,
    val itemHolder: Champion?
)

data class SourceStatus(val name: String, val status: String, val detail: String = "")

data class SyncInfo(
    val statusText: String = "Chưa đồng bộ",
    val isSyncing: Boolean = false,
    val isFromCache: Boolean = false,
    val lastSyncMillis: Long = 0L,
    val sources: List<SourceStatus> = emptyList(),
    val error: String? = null
)
