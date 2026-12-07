package com.ming.tftmeta.model

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf

object TftRepository {

    val pinnedComp = mutableStateOf<TeamComp?>(null)
    val syncStatusText = mutableStateOf("Dữ liệu Meta offline sẵn sàng")

    val champions = mutableStateListOf(
        Champion("jinx", "Jinx", 5, listOf("Nổi Loạn", "Phục Kích"), UnitRole.AD_CARRY),
        Champion("caitlyn", "Caitlyn", 5, listOf("Cảnh Binh", "Bắn Tỉa"), UnitRole.AD_CARRY),
        Champion("sevika", "Sevika", 5, listOf("Hóa Chủ", "Võ Sĩ Lồng Sắt"), UnitRole.AD_CARRY),
        Champion("ekko", "Ekko", 4, listOf("Ánh Lửa", "Tái Chế", "Phục Kích"), UnitRole.UTILITY),
        Champion("illaoi", "Illaoi", 4, listOf("Nổi Loạn", "Vệ Binh"), UnitRole.TANK),
        Champion("zoe", "Zoe", 4, listOf("Nổi Loạn", "Phù Thủy"), UnitRole.AP_CARRY),
        Champion("heimer", "Heimerdinger", 4, listOf("Học Viện", "Tiên Tri"), UnitRole.AP_CARRY),
        Champion("corki", "Corki", 4, listOf("Tái Chế", "Pháo Binh"), UnitRole.AD_CARRY),
        Champion("ambessa", "Ambessa", 4, listOf("Chinh Phạt", "Sứ Giả"), UnitRole.AD_CARRY),
        Champion("garen", "Garen", 4, listOf("Sứ Giả", "Giám Sát"), UnitRole.TANK),
        Champion("silco", "Silco", 4, listOf("Hóa Chủ", "Thống Trị"), UnitRole.AP_CARRY),
        Champion("mundo", "Dr. Mundo", 4, listOf("Thí Nghiệm", "Thống Trị"), UnitRole.TANK),
        Champion("vi", "Vi", 4, listOf("Cảnh Binh", "Võ Sĩ Lồng Sắt"), UnitRole.AD_CARRY),
        Champion("ezreal", "Ezreal", 3, listOf("Học Viện", "Nổi Loạn", "Pháo Binh"), UnitRole.AD_CARRY),
        Champion("kogmaw", "Kog'Maw", 3, listOf("Cỗ Máy Tự Động", "Bắn Tỉa"), UnitRole.AP_CARRY),
        Champion("scar", "Scar", 3, listOf("Ánh Lửa", "Giám Sát"), UnitRole.TANK),
        Champion("irelia", "Irelia", 1, listOf("Nổi Loạn", "Vệ Binh"), UnitRole.TANK),
        Champion("sett", "Sett", 2, listOf("Nổi Loạn", "Đấu Sĩ"), UnitRole.TANK),
        Champion("akali", "Akali", 2, listOf("Nổi Loạn", "Sát Thủ"), UnitRole.UTILITY),
        Champion("vander", "Vander", 2, listOf("Gia Đình", "Giám Sát"), UnitRole.TANK)
    )

    private fun champ(id: String) = champions.first { it.id == id }

    val championItemBuilds = mutableStateListOf(
        ChampionItemBuild(
            champion = champ("jinx"),
            bisItems = listOf("Vô Cực Kiếm", "Cung Xanh", "Diệt Khổng Lồ"),
            flexItems = listOf("Ngọn Giáo Shojin", "Kiếm Tử Thần", "Bùa Đỏ"),
            top4Rate = 61.5,
            avgPlaceDelta = "-0.48",
            itemNote = "Cần Cung Xanh để xuyên giáp tuyến trước trước khi Jinx xả tên lửa diện rộng.",
            bestComps = listOf("7 Nổi Loạn - Jinx & Zoe", "Phục Kích Cảnh Binh")
        ),
        ChampionItemBuild(
            champion = champ("zoe"),
            bisItems = listOf("Ngọn Giáo Shojin", "Găng Bảo Thạch", "Mũ Phù Thủy"),
            flexItems = listOf("Nanh Nashor", "Quyền Trượng Thiên Thần", "Bùa Xanh"),
            top4Rate = 59.2,
            avgPlaceDelta = "-0.39",
            itemNote = "Shojin giúp Zoe ném bong bóng liên tục vào hàng sau của địch.",
            bestComps = listOf("7 Nổi Loạn - Jinx & Zoe", "4 Phù Thủy Nổi Loạn")
        ),
        ChampionItemBuild(
            champion = champ("heimer"),
            bisItems = listOf("Bùa Xanh", "Nanh Nashor", "Quyền Trượng Thiên Thần"),
            flexItems = listOf("Ngọn Giáo Shojin", "Găng Bảo Thạch", "Kiếm Súng Hextech"),
            top4Rate = 58.7,
            avgPlaceDelta = "-0.44",
            itemNote = "Năng lượng tối đa thấp nên Bùa Xanh + Nanh Nashor tối ưu tốc độ tích tên lửa.",
            bestComps = listOf("Học Viện Vệ Binh - Heimerdinger")
        ),
        ChampionItemBuild(
            champion = champ("illaoi"),
            bisItems = listOf("Giáp Máu Warmog", "Thú Tượng Thạch Giáp", "Nỏ Sét"),
            flexItems = listOf("Áo Choàng Lửa", "Vuốt Rồng", "Trái Tim Kiên Định"),
            top4Rate = 57.9,
            avgPlaceDelta = "-0.35",
            itemNote = "Đặt Illaoi đơn độc hàng đầu để kích tối đa Giáp/Kháng Phép từ Thú Tượng.",
            bestComps = listOf("7 Nổi Loạn - Jinx & Zoe", "Học Viện Vệ Binh - Heimerdinger")
        ),
        ChampionItemBuild(
            champion = champ("corki"),
            bisItems = listOf("Vô Cực Kiếm", "Cung Xanh", "Diệt Khổng Lồ"),
            flexItems = listOf("Bùa Đỏ", "Kiếm Tử Thần", "Ngọn Giáo Shojin"),
            top4Rate = 55.4,
            avgPlaceDelta = "-0.31",
            itemNote = "Tận dụng mảnh đồ lẻ từ Tái Chế để tự nâng cấp trang bị thành đồ hoàn chỉnh.",
            bestComps = listOf("4 Sứ Giả - Ambessa & Corki", "Học Viện Vệ Binh - Heimerdinger")
        ),
        ChampionItemBuild(
            champion = champ("ambessa"),
            bisItems = listOf("Huyết Kiếm", "Áo Choàng Bóng Tối", "Vô Cực Kiếm"),
            flexItems = listOf("Quyền Năng Khổng Lồ", "Móng Vuốt Sterak", "Bàn Tay Công Lý"),
            top4Rate = 54.8,
            avgPlaceDelta = "-0.29",
            itemNote = "Bắt buộc có Áo Choàng Bóng Tối để thoát sốc sát thương khi lao vào tuyến sau.",
            bestComps = listOf("4 Sứ Giả - Ambessa & Corki", "Chinh Phạt Sứ Giả")
        ),
        ChampionItemBuild(
            champion = champ("silco"),
            bisItems = listOf("Ngọn Giáo Shojin", "Nanh Nashor", "Găng Bảo Thạch"),
            flexItems = listOf("Quyền Trượng Thiên Thần", "Mũ Phù Thủy", "Quỷ Thư Morello"),
            top4Rate = 54.1,
            avgPlaceDelta = "-0.33",
            itemNote = "Càng đánh lâu Silco càng cộng dồn SMPT từ Thống Trị, ưu tiên hồi năng lượng nhanh.",
            bestComps = listOf("Thống Trị Thí Nghiệm - Silco")
        ),
        ChampionItemBuild(
            champion = champ("mundo"),
            bisItems = listOf("Giáp Máu Warmog", "Vuốt Rồng", "Giáp Gai"),
            flexItems = listOf("Thú Tượng Thạch Giáp", "Áo Choàng Lửa", "Dây Chuyền Chuộc Tội"),
            top4Rate = 53.6,
            avgPlaceDelta = "-0.27",
            itemNote = "Kỹ năng của Mundo hồi máu theo % Máu tối đa nên Giáp Máu Warmog là trấn phái.",
            bestComps = listOf("Thống Trị Thí Nghiệm - Silco")
        ),
        ChampionItemBuild(
            champion = champ("garen"),
            bisItems = listOf("Giáp Máu Warmog", "Thú Tượng Thạch Giáp", "Vuốt Rồng"),
            flexItems = listOf("Giáp Gai", "Áo Choàng Lửa", "Lời Thề Hộ Vệ"),
            top4Rate = 55.0,
            avgPlaceDelta = "-0.25",
            itemNote = "Sứ Giả chia sẻ máu tối đa cho đồng minh liền kề, nên đặt cạnh Carry hoặc Tank phụ.",
            bestComps = listOf("4 Sứ Giả - Ambessa & Corki", "Học Viện Vệ Binh - Heimerdinger")
        ),
        ChampionItemBuild(
            champion = champ("kogmaw"),
            bisItems = listOf("Cuồng Đao Guinsoo", "Quyền Trượng Thiên Thần", "Diệt Khổng Lồ"),
            flexItems = listOf("Kiếm Súng Hextech", "Găng Bảo Thạch", "Bùa Đỏ"),
            top4Rate = 52.3,
            avgPlaceDelta = "-0.41",
            itemNote = "Cần lên 3 sao ở cấp 7 và có dàn Giám Sát câu giờ đủ lâu để tích tốc độ đánh.",
            bestComps = listOf("Giám Sát Bắn Tỉa - Kog'Maw Reroll")
        ),
        ChampionItemBuild(
            champion = champ("ekko"),
            bisItems = listOf("Áo Choàng Bóng Tối", "Huyết Kiếm", "Nỏ Sét"),
            flexItems = listOf("Găng Bảo Thạch", "Bàn Tay Công Lý", "Vương Miện Hoàng Gia"),
            top4Rate = 56.2,
            avgPlaceDelta = "-0.22",
            itemNote = "Nỏ Sét giúp Ekko giảm kháng phép diện rộng cho Zoe/Jinx dứt điểm.",
            bestComps = listOf("7 Nổi Loạn - Jinx & Zoe", "4 Sứ Giả - Ambessa & Corki")
        ),
        ChampionItemBuild(
            champion = champ("scar"),
            bisItems = listOf("Thú Tượng Thạch Giáp", "Giáp Máu Warmog", "Nỏ Sét"),
            flexItems = listOf("Áo Choàng Lửa", "Vuốt Rồng", "Giáp Gai"),
            top4Rate = 51.9,
            avgPlaceDelta = "-0.34",
            itemNote = "Khi roll 3 sao cùng Kog'Maw, Scar là lá chắn bất tử ở tuyến đầu.",
            bestComps = listOf("Giám Sát Bắn Tỉa - Kog'Maw Reroll")
        )
    )

    val popularCompletedItems = listOf(
        "Vô Cực Kiếm", "Cung Xanh", "Diệt Khổng Lồ", "Huyết Kiếm", "Áo Choàng Bóng Tối",
        "Ngọn Giáo Shojin", "Bùa Xanh", "Nanh Nashor", "Găng Bảo Thạch", "Mũ Phù Thủy",
        "Quyền Trượng Thiên Thần", "Cuồng Đao Guinsoo", "Giáp Máu Warmog",
        "Thú Tượng Thạch Giáp", "Vuốt Rồng", "Giáp Gai", "Nỏ Sét", "Áo Choàng Lửa"
    )

    val teamComps = mutableStateListOf(
        TeamComp(
            id = "rebel_7",
            name = "7 Nổi Loạn - Jinx & Zoe",
            tier = CompTier.S,
            playstyle = "Fast 8 (Lên cấp 8 ở 4-2)",
            top4Rate = 58.4,
            winRate = 16.2,
            avgPlace = 3.82,
            coreTraits = listOf("7 Nổi Loạn", "2 Phục Kích", "2 Vệ Binh", "2 Phù Thủy"),
            augments = listOf("Huy Hiệu Nổi Loạn", "Khảm Bảo Thạch", "Đầu Tư Kiên Định"),
            carouselPriority = listOf("Kiếm B.F.", "Gậy Quá Khổ", "Nước Mắt"),
            earlyGameNote = "Giữ máu đầu game bằng khung Irelia + Sett + Akali + Ezreal cầm đồ hộ Jinx/Zoe.",
            board = listOf(
                BoardUnit(
                    champ("illaoi"), row = 0, col = 3, isCarry = true,
                    items = listOf("Giáp Máu Warmog", "Thú Tượng Thạch Giáp", "Nỏ Sét"),
                    flexItems = listOf("Áo Choàng Lửa", "Vuốt Rồng")
                ),
                BoardUnit(champ("irelia"), row = 0, col = 2),
                BoardUnit(champ("sett"), row = 0, col = 4),
                BoardUnit(
                    champ("ekko"), row = 1, col = 2,
                    items = listOf("Áo Choàng Bóng Tối", "Huyết Kiếm"),
                    flexItems = listOf("Nỏ Sét", "Bàn Tay Công Lý")
                ),
                BoardUnit(champ("akali"), row = 1, col = 4),
                BoardUnit(champ("ezreal"), row = 3, col = 0),
                BoardUnit(
                    champ("zoe"), row = 3, col = 5, isCarry = true,
                    items = listOf("Ngọn Giáo Shojin", "Găng Bảo Thạch", "Mũ Phù Thủy"),
                    flexItems = listOf("Nanh Nashor", "Quyền Trượng Thiên Thần")
                ),
                BoardUnit(
                    champ("jinx"), row = 3, col = 6, isCarry = true,
                    items = listOf("Vô Cực Kiếm", "Cung Xanh", "Diệt Khổng Lồ"),
                    flexItems = listOf("Ngọn Giáo Shojin", "Bùa Đỏ")
                )
            )
        ),
        TeamComp(
            id = "academy_sentinels",
            name = "Học Viện Vệ Binh - Heimerdinger",
            tier = CompTier.S,
            playstyle = "Fast 8 (Roll mạnh ở 4-2)",
            top4Rate = 56.1,
            winRate = 14.8,
            avgPlace = 3.95,
            coreTraits = listOf("5 Học Viện", "4 Vệ Binh", "2 Tiên Tri", "2 Pháo Binh"),
            augments = listOf("Vương Miện Học Viện", "Tập Luyện Chăm Chỉ", "Túi Đồ Siêu Hùng"),
            carouselPriority = listOf("Nước Mắt", "Đai Khổng Lồ", "Gậy Quá Khổ"),
            earlyGameNote = "Ưu tiên ghép Bùa Xanh sớm cho Ezreal hoặc Lux giữ chuỗi thắng đầu trận.",
            board = listOf(
                BoardUnit(
                    champ("illaoi"), row = 0, col = 3, isCarry = true,
                    items = listOf("Thú Tượng Thạch Giáp", "Giáp Máu Warmog", "Áo Choàng Lửa"),
                    flexItems = listOf("Vuốt Rồng", "Giáp Gai")
                ),
                BoardUnit(champ("irelia"), row = 0, col = 2),
                BoardUnit(
                    champ("garen"), row = 0, col = 4,
                    items = listOf("Vuốt Rồng", "Giáp Gai"),
                    flexItems = listOf("Giáp Máu Warmog")
                ),
                BoardUnit(champ("ezreal"), row = 3, col = 1),
                BoardUnit(
                    champ("corki"), row = 3, col = 5, isCarry = true,
                    items = listOf("Vô Cực Kiếm", "Cung Xanh"),
                    flexItems = listOf("Diệt Khổng Lồ", "Bùa Đỏ")
                ),
                BoardUnit(
                    champ("heimer"), row = 3, col = 6, isCarry = true,
                    items = listOf("Bùa Xanh", "Nanh Nashor", "Quyền Trượng Thiên Thần"),
                    flexItems = listOf("Ngọn Giáo Shojin", "Găng Bảo Thạch")
                )
            )
        ),
        TeamComp(
            id = "emissary_corki",
            name = "4 Sứ Giả - Ambessa & Corki",
            tier = CompTier.A,
            playstyle = "Fast 8 Flex",
            top4Rate = 53.7,
            winRate = 13.1,
            avgPlace = 4.12,
            coreTraits = listOf("4 Sứ Giả", "2 Chinh Phạt", "2 Tái Chế", "2 Pháo Binh"),
            augments = listOf("Khuyến Mãi Kinh Nghiệm", "Linh Hồn Sứ Giả", "Kiếm Của Uy Quyền"),
            carouselPriority = listOf("Kiếm B.F.", "Cung Gỗ", "Áo Choàng"),
            earlyGameNote = "Đánh chuỗi thắng với Tristana / Nami, xoay sang Ambessa và Corki ở vòng 4.",
            board = listOf(
                BoardUnit(
                    champ("garen"), row = 0, col = 3, isCarry = true,
                    items = listOf("Giáp Máu Warmog", "Thú Tượng Thạch Giáp", "Vuốt Rồng"),
                    flexItems = listOf("Giáp Gai", "Áo Choàng Lửa")
                ),
                BoardUnit(
                    champ("ambessa"), row = 0, col = 4, isCarry = true,
                    items = listOf("Huyết Kiếm", "Áo Choàng Bóng Tối", "Vô Cực Kiếm"),
                    flexItems = listOf("Quyền Năng Khổng Lồ", "Bàn Tay Công Lý")
                ),
                BoardUnit(champ("vi"), row = 0, col = 2),
                BoardUnit(champ("ekko"), row = 1, col = 3),
                BoardUnit(
                    champ("corki"), row = 3, col = 6, isCarry = true,
                    items = listOf("Vô Cực Kiếm", "Diệt Khổng Lồ", "Cung Xanh"),
                    flexItems = listOf("Bùa Đỏ", "Ngọn Giáo Shojin")
                )
            )
        ),
        TeamComp(
            id = "dominator_silco",
            name = "Thống Trị Thí Nghiệm - Silco",
            tier = CompTier.A,
            playstyle = "Fast 8 (Đồ phép chuẩn)",
            top4Rate = 52.4,
            winRate = 12.5,
            avgPlace = 4.20,
            coreTraits = listOf("4 Thống Trị", "3 Thí Nghiệm", "3 Hóa Chủ", "2 Đấu Sĩ"),
            augments = listOf("Huy Hiệu Thống Trị", "Năng Lượng Xanh", "Bùa Đỏ"),
            carouselPriority = listOf("Nước Mắt", "Gậy Quá Khổ", "Đai Khổng Lồ"),
            earlyGameNote = "Tích chuỗi thua nhẹ ở vòng 2 nếu ra đồ phép đẹp, xả tiền ở 8 tìm Silco + Mundo 2 sao.",
            board = listOf(
                BoardUnit(
                    champ("mundo"), row = 0, col = 3, isCarry = true,
                    items = listOf("Giáp Máu Warmog", "Vuốt Rồng", "Giáp Gai"),
                    flexItems = listOf("Thú Tượng Thạch Giáp", "Áo Choàng Lửa")
                ),
                BoardUnit(
                    champ("sevika"), row = 0, col = 4,
                    items = listOf("Huyết Kiếm"),
                    flexItems = listOf("Áo Choàng Bóng Tối")
                ),
                BoardUnit(champ("scar"), row = 0, col = 2),
                BoardUnit(
                    champ("silco"), row = 3, col = 6, isCarry = true,
                    items = listOf("Ngọn Giáo Shojin", "Nanh Nashor", "Găng Bảo Thạch"),
                    flexItems = listOf("Quyền Trượng Thiên Thần", "Mũ Phù Thủy")
                )
            )
        ),
        TeamComp(
            id = "watcher_kogmaw",
            name = "Giám Sát Bắn Tỉa - Kog'Maw Reroll",
            tier = CompTier.B,
            playstyle = "Slow Roll Cấp 7 (3 sao)",
            top4Rate = 50.8,
            winRate = 11.4,
            avgPlace = 4.31,
            coreTraits = listOf("4 Giám Sát", "2 Bắn Tỉa", "2 Ánh Lửa", "2 Cỗ Máy Tự Động"),
            augments = listOf("Vé Kim Cương", "Khu Giao Dịch", "Tầm Bắn Vô Hạn"),
            carouselPriority = listOf("Cung Gỗ", "Gậy Quá Khổ", "Giáp Lưới"),
            earlyGameNote = "Giữ trên 50 vàng ở cấp 7 để roll Kog'Maw và Scar lên 3 sao.",
            board = listOf(
                BoardUnit(
                    champ("scar"), row = 0, col = 3, isThreeStar = true, isCarry = true,
                    items = listOf("Thú Tượng Thạch Giáp", "Giáp Máu Warmog", "Nỏ Sét"),
                    flexItems = listOf("Vuốt Rồng", "Giáp Gai")
                ),
                BoardUnit(
                    champ("garen"), row = 0, col = 4,
                    items = listOf("Áo Choàng Lửa"),
                    flexItems = listOf("Giáp Máu Warmog")
                ),
                BoardUnit(champ("vander"), row = 0, col = 2, isThreeStar = true),
                BoardUnit(
                    champ("kogmaw"), row = 3, col = 6, isThreeStar = true, isCarry = true,
                    items = listOf("Cuồng Đao Guinsoo", "Quyền Trượng Thiên Thần", "Diệt Khổng Lồ"),
                    flexItems = listOf("Găng Bảo Thạch", "Bùa Đỏ")
                ),
                BoardUnit(champ("caitlyn"), row = 3, col = 5)
            )
        )
    )

    init {
        pinnedComp.value = teamComps.first()
    }

    fun cyclePinnedComp(delta: Int): TeamComp {
        if (teamComps.isEmpty()) return pinnedComp.value!!
        val currentIdx = teamComps.indexOfFirst { it.id == pinnedComp.value?.id }.coerceAtLeast(0)
        val nextIdx = (currentIdx + delta + teamComps.size) % teamComps.size
        val next = teamComps[nextIdx]
        pinnedComp.value = next
        return next
    }

    fun recommendComps(selectedChampIds: Set<String>, selectedItems: Set<String>): List<CompMatchResult> {
        if (selectedChampIds.isEmpty() && selectedItems.isEmpty()) {
            return teamComps.map { CompMatchResult(it, emptyList(), emptyList(), 0) }
        }
        return teamComps.map { comp ->
            val matchedChamps = comp.board.map { it.champion }.filter { it.id in selectedChampIds }
            val allCompItems = comp.board.flatMap { it.items + it.flexItems }.toSet()
            val matchedItemList = selectedItems.filter { it in allCompItems }

            val champScore = if (selectedChampIds.isEmpty()) 0.0
            else (matchedChamps.size.toDouble() / comp.board.size.toDouble()) * 65.0

            val itemScore = if (selectedItems.isEmpty()) 0.0
            else (matchedItemList.size.toDouble() / selectedItems.size.toDouble()) * 35.0

            val normalizedPercent = when {
                selectedChampIds.isNotEmpty() && selectedItems.isNotEmpty() -> (champScore + itemScore).toInt()
                selectedChampIds.isNotEmpty() -> ((matchedChamps.size.toDouble() / comp.board.size.toDouble()) * 100).toInt()
                else -> ((matchedItemList.size.toDouble() / selectedItems.size.toDouble()) * 100).toInt()
            }.coerceIn(0, 100)

            CompMatchResult(comp, matchedChamps, matchedItemList, normalizedPercent)
        }.sortedWith(compareByDescending<CompMatchResult> { it.matchPercent }.thenBy { it.comp.avgPlace })
    }
}
