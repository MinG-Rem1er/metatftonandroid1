package com.ming.tftmeta.model

enum class CompTier(val label: String) {
    S("S"), A("A"), B("B")
}

enum class UnitRole(val label: String) {
    AD_CARRY("Chủ lực Vật Lý"),
    AP_CARRY("Chủ lực Phép"),
    TANK("Chống Chịu Chính"),
    UTILITY("Đa Dụng / Phụ Trợ")
}

data class Champion(
    val id: String,
    val name: String,
    val cost: Int,
    val traits: List<String>,
    val role: UnitRole = UnitRole.AD_CARRY
)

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
    val coreTraits: List<String>,
    val augments: List<String>,
    val carouselPriority: List<String>,
    val earlyGameNote: String,
    val board: List<BoardUnit>
)

data class ChampionItemBuild(
    val champion: Champion,
    val bisItems: List<String>,
    val flexItems: List<String>,
    val top4Rate: Double,
    val avgPlaceDelta: String,
    val itemNote: String,
    val bestComps: List<String>
)

data class CompMatchResult(
    val comp: TeamComp,
    val matchedChampions: List<Champion>,
    val matchedItems: List<String>,
    val matchPercent: Int
)
