package com.ming.tftmeta.data

/**
 * Maps CommunityDragon asset keys (e.g. "assets/ux/tft/championsplashes/tft_jinx_mobile.tex")
 * to directly loadable PNG URLs. Both `latest` and patch-pinned folders are supported;
 * Data Dragon 3-segment versions (16.23.1) are normalized to CDRagon's 2-segment folder (16.23).
 */
object AssetMapper {

    private const val CDN = "https://raw.communitydragon.org"
    private const val LATEST = "latest"

    fun normalizePatch(patch: String?): String {
        val parts = patch?.trim()?.split('.')?.filter { it.isNotEmpty() } ?: emptyList()
        return when {
            parts.size >= 2 -> "${parts[0]}.${parts[1]}"
            parts.size == 1 -> parts[0]
            else -> LATEST
        }
    }

    fun championIcon(iconKey: String?, patch: String? = null): String = url(iconKey, patch)
    fun championSquare(iconKey: String?, patch: String? = null): String = url(iconKey, patch)
    fun itemIcon(iconKey: String?, patch: String? = null): String = url(iconKey, patch)
    fun traitIcon(iconKey: String?, patch: String? = null): String = url(iconKey, patch)
    fun augmentIcon(iconKey: String?, patch: String? = null): String = url(iconKey, patch)
    fun championDefault(patch: String? = null): String =
        url("assets/ux/tft/championsplashes/tft_bluegolem_mobile.tex", patch)

    fun url(iconKey: String?, patch: String? = null): String {
        if (iconKey.isNullOrBlank()) return ""
        if (iconKey.startsWith("http://") || iconKey.startsWith("https://")) return iconKey
        val path = iconKey.trim()
            .trimStart('/')
            .removePrefix("game/")
            .substringBeforeLast(".tex") + ".png"
        val version = normalizePatch(patch)
        return "$CDN/$version/game/$path"
    }

    /** Used as a second attempt when a patch folder does not contain an icon. */
    fun fallbackUrl(url: String): String {
        if (url.isEmpty() || "/$LATEST/" in url) return url
        return url.replace(Regex("/[^/]+/game/"), "/$LATEST/game/")
    }
}
