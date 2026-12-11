package com.ming.tftmeta.util

/** One shop-pair suggestion: buying the shop copies moves this champion toward 2-star. */
data class ShopPairHint(
    val championId: String,
    val shopCount: Int,
    val ownedCount: Int
) {
    /** 1-star copies needed to reach 3 total (2-star). */
    val remainingToTwoStar: Int get() = maxOf(0, 3 - shopCount - ownedCount)
}

/**
 * Pure shop-pair math. A champion needs 3 one-star copies for 2-star, so we surface:
 *  - champions already owned that also appear in the shop (buying closes the gap), and
 *  - champions appearing 2+ times in the shop even if not owned yet.
 */
object ShopPairCalculator {

    fun hints(shopChampionIds: List<String>, ownedCounts: Map<String, Int>): List<ShopPairHint> =
        shopChampionIds.groupingBy { it }.eachCount().entries.mapNotNull { (id, shopCount) ->
            val owned = ownedCounts[id] ?: 0
            val total = shopCount + owned
            if ((owned > 0 && shopCount > 0 && total >= 2) || shopCount >= 2) {
                ShopPairHint(id, shopCount, owned)
            } else null
        }.sortedWith(
            compareByDescending<ShopPairHint> { it.shopCount + it.ownedCount }
                .thenByDescending { it.shopCount }
        ).take(3)
}
