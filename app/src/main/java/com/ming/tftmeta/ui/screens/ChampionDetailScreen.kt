package com.ming.tftmeta.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ming.tftmeta.data.MetaRepository
import com.ming.tftmeta.model.AppLocale
import com.ming.tftmeta.model.ItemInfo
import com.ming.tftmeta.ui.AppViewModel
import com.ming.tftmeta.ui.components.*
import com.ming.tftmeta.ui.theme.*

@Composable
fun ChampionDetailScreen(vm: AppViewModel, championId: String, onBack: () -> Unit) {
    val catalog by vm.catalog.collectAsState()
    val locale by vm.locale.collectAsState()
    val champion = remember(championId, catalog.champions) { MetaRepository.champion(championId) }
    if (champion == null) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text("Không tìm thấy tướng.", color = TextPrimary)
            Button(onClick = onBack) { Text("Quay lại") }
        }
        return
    }
    val profile = MetaRepository.profileFor(championId)
    val comps = remember(championId, catalog.patch) { MetaRepository.compsForChampion(championId) }
    val topItems = remember(profile) {
        (profile?.bisItems.orEmpty() + profile?.flexItems.orEmpty()).distinct().take(5)
    }
    val bestCombos = remember(profile) {
        profile?.itemCombos.orEmpty()
            .filter { it.items.isNotEmpty() }
            .sortedByDescending { it.winRate }
            .take(3)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại", tint = GoldAccent)
                }
                Text("Hồ sơ Meta", color = GoldAccent, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceCard), shape = RoundedCornerShape(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ChampionAvatar(champion, catalog.patch, showName = false, locale = locale, modifier = Modifier.width(70.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(champion.name(locale), color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            text = "${champion.cost}$ • " + champion.traits.joinToString(" • ") {
                                MetaRepository.displayTrait(it, locale)
                            } + " • ${champion.role.label}",
                            color = CyanAccent,
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatChip("Top 4", "${fmt(profile?.top4Rate ?: champion.top4Rate)}%", GreenPositive)
                            StatChip("Win", "${fmt(profile?.winRate ?: champion.winRate)}%", GoldAccent)
                            if ((profile?.pickRate ?: champion.pickRate) > 0) {
                                StatChip("Pick", "${fmt(profile?.pickRate ?: champion.pickRate)}%", TextSecondary)
                            }
                        }
                    }
                }
            }
        }

        item { SectionTitle("Trang bị dùng nhiều nhất (Top ${topItems.size})") }
        items(topItems, key = { it }) { name ->
            val info = MetaRepository.item(name)
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceCard), shape = RoundedCornerShape(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ItemIcon(info, MetaRepository.displayItem(name, locale), catalog.patch, locale = locale)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(MetaRepository.displayItem(name, locale), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Công thức: ${componentText(info, locale)}",
                            color = TextSecondary,
                            fontSize = 10.5.sp
                        )
                        Text(
                            text = "Top 4 ${fmt(profile?.top4Rate ?: 0.0)}% • Pick ${fmt(profile?.pickRate ?: 0.0)}%",
                            color = GreenPositive,
                            fontSize = 10.5.sp
                        )
                    }
                }
            }
        }

        item { SectionTitle("Bộ 3 trang bị tỉ lệ thắng cao nhất", CyanAccent) }
        if (bestCombos.isEmpty()) {
            item {
                Text(
                    text = "Chưa có mẫu trận đủ lớn cho bộ ghép cụ thể. Bộ BiS ở trên là lựa chọn thay thế.",
                    color = TextSecondary, fontSize = 11.sp
                )
            }
        }
        items(bestCombos, key = { it.items.joinToString("+") }) { combo ->
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceCard), shape = RoundedCornerShape(10.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        combo.items.forEach { name ->
                            ItemIcon(
                                MetaRepository.item(name), MetaRepository.displayItem(name, locale),
                                catalog.patch, size = 36, locale = locale
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Win ${fmt(combo.winRate)}% • Pick ${fmt(combo.pickRate)}% • ${combo.games} trận",
                        color = GoldAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        item { SectionTitle("Đội hình meta dùng tướng này", GreenPositive) }
        items(comps, key = { it.id }) { comp ->
            var expanded by remember { mutableStateOf(false) }
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceCard), shape = RoundedCornerShape(10.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(26.dp).clip(RoundedCornerShape(5.dp))
                                .background(tierColor(comp.tier.label)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(comp.tier.label, color = androidx.compose.ui.graphics.Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(comp.name, color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Top 4 ${fmt(comp.top4Rate)}% • Win ${fmt(comp.winRate)}% • AVP ${fmt(comp.avgPlace)}",
                                color = TextSecondary, fontSize = 10.5.sp
                            )
                        }
                        Icon(
                            Icons.Default.PushPin, "Ghim",
                            tint = GoldAccent,
                            modifier = Modifier.clickable {
                                vm.pin(comp)
                            }.size(20.dp)
                        )
                    }
                    Text(
                        text = "9 tướng: ${comp.board.joinToString(", ") { it.champion.name(locale) }}",
                        color = TextSecondary,
                        fontSize = 10.5.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Text(
                        text = "Tộc/hệ: ${comp.coreTraits.joinToString(" • ")}",
                        color = CyanAccent,
                        fontSize = 10.5.sp
                    )
                    Text(
                        text = if (expanded) "Ẩn bàn cờ" else "Xem vị trí đứng trên bàn cờ",
                        color = GoldAccent,
                        fontSize = 10.5.sp,
                        modifier = Modifier.padding(top = 4.dp).clickable { expanded = !expanded }
                    )
                    if (expanded) {
                        TftHexBoard(
                            comp.board,
                            modifier = Modifier.height(180.dp).fillMaxWidth(),
                            highlightChampionId = championId,
                            locale = locale
                        )
                    }
                }
            }
        }
    }
}

private fun componentText(info: ItemInfo?, locale: AppLocale): String {
    if (info == null || info.components.isEmpty()) return "Đồ hoàn chỉnh (không ghép)"
    return info.components.joinToString(" + ") { MetaRepository.displayItem(it, locale) }
}
