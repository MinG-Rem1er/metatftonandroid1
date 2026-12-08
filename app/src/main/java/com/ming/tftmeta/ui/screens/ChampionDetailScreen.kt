package com.ming.tftmeta.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ming.tftmeta.data.AssetMapper
import com.ming.tftmeta.data.MetaRepository
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ming.tftmeta.model.AppLocale
import com.ming.tftmeta.model.ItemInfo
import com.ming.tftmeta.ui.AppViewModel
import com.ming.tftmeta.ui.components.*
import com.ming.tftmeta.ui.theme.*

@Composable
fun ChampionDetailScreen(vm: AppViewModel, championId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val locale by vm.locale.collectAsStateWithLifecycle()
    val allComps by vm.comps.collectAsStateWithLifecycle()
    val allProfiles by vm.profiles.collectAsStateWithLifecycle()
    val champion = remember(championId, catalog.champions) { MetaRepository.champion(championId) }
    if (champion == null) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text("Không tìm thấy tướng.", color = TextPrimary)
            Button(onClick = onBack) { Text("Quay lại") }
        }
        return
    }
    val profile = remember(championId, allProfiles) { MetaRepository.profileFor(championId) }
    val comps = remember(championId, allComps) { MetaRepository.compsForChampion(championId) }
    val exactComps = remember(championId, comps) {
        comps.filter { MetaRepository.isExactCompForChampion(it, championId) }
    }
    val topItems = remember(profile) {
        (profile?.bisItems.orEmpty() + profile?.flexItems.orEmpty()).distinct().take(5)
    }
    val bestCombos = remember(profile) {
        profile?.itemCombos.orEmpty()
            .filter { it.items.isNotEmpty() }
            .sortedByDescending { it.winRate }
            .take(3)
    }
    val win = profile?.winRate ?: champion.winRate
    val top4 = profile?.top4Rate ?: champion.top4Rate
    val pick = profile?.pickRate ?: champion.pickRate
    val avg = profile?.avgPlace ?: champion.avgPlace
    val hasStats = top4 > 0 || win > 0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.background(SurfaceElevated, RoundedCornerShape(10.dp))
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại", tint = GoldAccent) }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("ĐỘI HÌNH GỢI Ý", color = GoldAccent, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Dữ liệu Platinum+ • Patch ${catalog.patch} • Set ${catalog.setNumber}",
                        color = TextSecondary, fontSize = 10.sp)
                }
            }
        }

        item {
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(Brush.horizontalGradient(listOf(SurfaceCard, Color(0xFF232845))))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    ChampionAvatar(champion, catalog.patch, showName = false, locale = locale,
                        fixedSize = 76)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(champion.name(locale), color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "${champion.cost} vàng • ${champion.role.label}",
                            color = costColor(champion.cost), fontSize = 12.sp, fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            champion.traits.forEach { traitId ->
                                val trait = catalog.traits.firstOrNull { it.id == traitId }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                        .background(SurfaceElevated)
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    if (trait != null && trait.icon.isNotBlank()) {
                                        GameImage(AssetMapper.traitIcon(trait.icon, catalog.patch),
                                            trait.name(locale), Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(MetaRepository.displayTrait(traitId, locale),
                                        color = CyanAccent, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (hasStats) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    BigStat("WIN", "${fmt(win)}%", GoldAccent, Modifier.weight(1f))
                    BigStat("TOP 4", "${fmt(top4)}%", GreenPositive, Modifier.weight(1f))
                    BigStat("HẠNG TB", if (avg > 0) fmt(avg) else "—", CyanAccent, Modifier.weight(1f))
                    if (pick > 0) BigStat("PICK", "${fmt(pick)}%", TextPrimary, Modifier.weight(1f))
                }
            }
        }

        // ---- Recommended comps first: this is the main thing players look for ----
        item {
            SectionTitle(
                if (exactComps.isNotEmpty()) "Đội hình meta có ${champion.name(locale)} (${exactComps.size})"
                else "Đội hình gợi ý cùng hệ với ${champion.name(locale)}",
                GreenPositive
            )
        }
        if (comps.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.Transparent), shape = RoundedCornerShape(16.dp), modifier = Modifier.glassPanel(16)) {
                    Text(
                        "Chưa có đội hình mẫu cho tướng này. Hãy thử tab Xoay bài và tích chọn tướng đang có.",
                        color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
        itemsIndexed(comps, key = { _, c -> c.id }) { index, comp ->
            var expanded by remember(comp.id) { mutableStateOf(index == 0) }
            val exact = MetaRepository.isExactCompForChampion(comp, championId)
            Card(colors = CardDefaults.cardColors(containerColor = Color.Transparent), shape = RoundedCornerShape(16.dp), modifier = Modifier.glassPanel(16, goldEdge = true)) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
                                .background(tierColor(comp.tier.label)),
                            contentAlignment = Alignment.Center
                        ) { Text(comp.tier.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold) }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(comp.name, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${comp.playstyle} • ${if (exact) "Trực tiếp" else "Cùng hệ"}",
                                color = TextSecondary, fontSize = 10.5.sp
                            )
                        }
                        IconButton(onClick = { copyTeamCode(context, MetaRepository.teamCodeFor(comp)) }) {
                            Icon(Icons.Default.ContentCopy, "Copy code đội hình", tint = CyanAccent, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = {
                            vm.pin(comp)
                            Toast.makeText(context, "Đã ghim ${comp.name}", Toast.LENGTH_SHORT).show()
                        }) { Icon(Icons.Default.PushPin, "Ghim lên Overlay", tint = GoldAccent) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatChip("Top 4", "${fmt(comp.top4Rate)}%", GreenPositive)
                        StatChip("Win", "${fmt(comp.winRate)}%", GoldAccent)
                        StatChip("AVP", fmt(comp.avgPlace), CyanAccent)
                        if (comp.sampleSize > 0) StatChip("Trận", "%,d".format(comp.sampleSize), TextSecondary)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        comp.board.forEach { unit ->
                            ChampionAvatar(unit.champion, catalog.patch, showName = false,
                                locale = locale, modifier = Modifier.weight(1f), fixedSize = null)
                        }
                    }
                    if (comp.earlyGameNote.isNotBlank()) {
                        Text(comp.earlyGameNote, color = TextSecondary, fontSize = 10.5.sp,
                            modifier = Modifier.padding(top = 6.dp))
                    }
                    Text(
                        if (expanded) "Ẩn bàn cờ ▲" else "Xem vị trí đứng trên bàn cờ ▼",
                        color = GoldAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp).clickable { expanded = !expanded }
                    )
                    if (expanded) {
                        Spacer(Modifier.height(6.dp))
                        TftHexBoard(comp.board, Modifier.height(190.dp).fillMaxWidth(),
                            highlightChampionId = championId, locale = locale)
                    }
                }
            }
        }

        item { SectionTitle("Trang bị chuẩn (BiS)") }
        if (topItems.isEmpty()) {
            item { Text("Chưa có dữ liệu trang bị cho tướng này.", color = TextSecondary, fontSize = 11.sp) }
        }
        items(topItems, key = { it }) { name ->
            val info = MetaRepository.item(name)
            Card(colors = CardDefaults.cardColors(containerColor = Color.Transparent), shape = RoundedCornerShape(16.dp), modifier = Modifier.glassPanel(16)) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ItemIcon(info, MetaRepository.displayItem(name, locale), catalog.patch, locale = locale)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(MetaRepository.displayItem(name, locale), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("Ghép: ${componentText(info, locale)}", color = TextSecondary, fontSize = 10.5.sp)
                        if (!info?.components.isNullOrEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                info.components.forEach { cid ->
                                    val compInfo = MetaRepository.item(cid)
                                    if (compInfo != null) ItemIcon(compInfo, compInfo.name(locale), catalog.patch, size = 24, locale = locale)
                                }
                            }
                        }
                    }
                }
            }
        }

        item { SectionTitle("Bộ trang bị tỉ lệ thắng cao nhất", CyanAccent) }
        if (bestCombos.isEmpty()) {
            item {
                Text("Chưa đủ mẫu cho bộ ghép riêng; bộ BiS ở trên là lựa chọn thay thế.",
                    color = TextSecondary, fontSize = 11.sp)
            }
        }
        items(bestCombos, key = { it.items.joinToString("+") }) { combo ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.Transparent), shape = RoundedCornerShape(16.dp), modifier = Modifier.glassPanel(16)) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        combo.items.forEach { name ->
                            ItemIcon(MetaRepository.item(name), MetaRepository.displayItem(name, locale),
                                catalog.patch, size = 40, locale = locale)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Win ${fmt(combo.winRate)}% • ${combo.games} trận",
                        color = GoldAccent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun BigStat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(SurfaceCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp)).padding(vertical = 10.dp)
    ) {
        Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

private fun componentText(info: ItemInfo?, locale: AppLocale): String {
    if (info == null || info.components.isEmpty()) return "Đồ hoàn chỉnh / đồ đặc biệt"
    return info.components.joinToString(" + ") { MetaRepository.displayItem(it, locale) }
}
