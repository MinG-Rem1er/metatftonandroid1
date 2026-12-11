package com.ming.tftmeta.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ming.tftmeta.data.MetaRepository
import com.ming.tftmeta.ocr.GameStateBus
import com.ming.tftmeta.ui.AppViewModel
import com.ming.tftmeta.ui.components.SectionTitle
import com.ming.tftmeta.ui.components.StatChip
import com.ming.tftmeta.ui.theme.*

@Composable
fun AdvisorScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val locale by vm.locale.collectAsStateWithLifecycle()
    val snapshot by GameStateBus.snapshot.collectAsStateWithLifecycle()
    val history by GameStateBus.matchHistory.collectAsStateWithLifecycle()
    val captureRunning by GameStateBus.captureRunning.collectAsStateWithLifecycle()

    var manualChamps by remember { mutableStateOf(emptySet<String>()) }
    var manualItems by remember { mutableStateOf(emptySet<String>()) }

    // Guard against stale OCR ids that no longer exist in the current catalogue.
    val validChampIds = remember(catalog.champions) { catalog.champions.map { it.id }.toSet() }
    val validItemIds = remember(catalog.items) { catalog.items.map { it.id }.toSet() }
    val selectedChamps = remember(manualChamps, snapshot.ownedChampionIds, validChampIds) {
        (manualChamps + snapshot.ownedChampionIds.toSet()).intersect(validChampIds)
    }
    val selectedItems = remember(manualItems, snapshot.ownedItems, validItemIds) {
        (manualItems + snapshot.ownedItems.toSet()).intersect(validItemIds)
    }
    val recommendations = remember(selectedChamps, selectedItems, catalog) {
        runCatching { MetaRepository.recommendComps(selectedChamps, selectedItems) }
            .getOrDefault(emptyList()).take(8)
    }
    val champRows = remember(catalog.champions) { catalog.champions.distinctBy { it.id }.chunked(4) }
    val itemRows = remember(catalog.items) {
        catalog.items.filter { !it.isAugment }.distinctBy { it.id }.chunked(3)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        item(key = "advisor_status") {
            Box(
                modifier = Modifier.fillMaxWidth().glassPanel(14)
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(9.dp).clip(RoundedCornerShape(99.dp))
                                .background(if (captureRunning) GreenPositive else TextSecondary)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (captureRunning) "Đang đọc màn hình • ${snapshot.kind.name}"
                            else "Chưa bật đọc màn hình",
                            color = if (captureRunning) GreenPositive else TextSecondary,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                        )
                        if (selectedChamps.isNotEmpty() || selectedItems.isNotEmpty()) {
                            Text(
                                "Xóa chọn", color = RedNegative, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    manualChamps = emptySet(); manualItems = emptySet()
                                }.padding(4.dp)
                            )
                        }
                    }
                    val detectedChamps = snapshot.ownedChampionIds
                        .mapNotNull { MetaRepository.champion(it)?.name(locale) }
                    val detectedItems = snapshot.ownedItems.map { MetaRepository.displayItem(it, locale) }
                    if (detectedChamps.isNotEmpty() || detectedItems.isNotEmpty()) {
                        Text(
                            buildString {
                                if (detectedChamps.isNotEmpty()) append("Tướng: ${detectedChamps.joinToString(", ")}")
                                if (detectedItems.isNotEmpty()) {
                                    if (isNotEmpty()) append("\n")
                                    append("Đồ: ${detectedItems.joinToString(", ")}")
                                }
                            },
                            color = TextPrimary, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { GameStateBus.requestQuickScan() },
                            colors = ButtonDefaults.buttonColors(containerColor = GoldAccent),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Icon(Icons.Default.Refresh, null, tint = BgDark, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Quét ngay", color = BgDark, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "${selectedChamps.size} tướng • ${selectedItems.size} đồ",
                            color = TextSecondary, fontSize = 11.sp,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                }
            }
        }

        item(key = "advisor_champs_title") {
            SectionTitle("1. Tướng đang có (chọn thủ công)")
        }
        items(champRows, key = { row -> "champs_" + row.firstOrNull()?.id }) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { champion ->
                    val isSelected = champion.id in manualChamps
                    val accent = costColor(champion.cost)
                    Box(
                        modifier = Modifier.weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) accent.copy(alpha = 0.28f) else GlassFillSoft)
                            .border(1.dp, if (isSelected) accent else GlassEdge, RoundedCornerShape(10.dp))
                            .clickable {
                                manualChamps = if (isSelected) manualChamps - champion.id else manualChamps + champion.id
                            }
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "${champion.name(locale)} · ${champion.cost}",
                            color = if (isSelected) TextPrimary else TextSecondary,
                            fontSize = 10.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        item(key = "advisor_items_title") {
            SectionTitle("2. Trang bị đang cầm", CyanAccent)
        }
        items(itemRows, key = { row -> "items_" + row.firstOrNull()?.id }) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { item ->
                    val isSelected = item.id in manualItems
                    Box(
                        modifier = Modifier.weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) GoldAccent.copy(alpha = 0.22f) else GlassFillSoft)
                            .border(1.dp, if (isSelected) GoldAccent else GlassEdge, RoundedCornerShape(10.dp))
                            .clickable {
                                manualItems = if (isSelected) manualItems - item.id else manualItems + item.id
                            }
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            item.name(locale),
                            color = if (isSelected) GoldAccent else TextSecondary,
                            fontSize = 10.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        item(key = "advisor_result_title") {
            SectionTitle("3. Hướng xoay bài khả thi nhất", GreenPositive)
        }

        items(recommendations, key = { "rec_" + it.comp.id }) { result ->
            Box(modifier = Modifier.fillMaxWidth().glassPanel(14, goldEdge = result.matchPercent >= 40)) {
                Column(Modifier.fillMaxWidth().padding(11.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "[${result.comp.tier.label}] ${result.comp.name}",
                            color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f), maxLines = 2
                        )
                        StatChip("Khớp", "${result.matchPercent}%", GoldAccent)
                        IconButton(onClick = {
                            runCatching {
                                vm.pin(result.comp)
                                Toast.makeText(context, "Đã ghim '${result.comp.name}' lên Overlay", Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Icon(Icons.Default.PushPin, "Ghim", tint = GoldAccent)
                        }
                    }
                    if (result.matchedChampions.isNotEmpty()) {
                        Text(
                            "Đã có: ${result.matchedChampions.joinToString(", ") { it.name(locale) }}",
                            color = CyanAccent, fontSize = 11.sp
                        )
                    }
                    if (result.matchedItems.isNotEmpty()) {
                        Text("Đồ khớp: ${result.matchedItems.joinToString(", ")}", color = GreenPositive, fontSize = 11.sp)
                    }
                    Text(
                        "Cần bắt: ${result.missingChampions.take(6).joinToString(", ") { it.name(locale) }}",
                        color = TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)
                    )
                    result.itemHolder?.let {
                        Text("Cầm đồ hộ: ${it.name(locale)}", color = GoldAccent, fontSize = 11.sp)
                    }
                }
            }
        }

        item(key = "history_title") {
            SectionTitle("4. Lịch sử trận gần đây")
        }
        if (history.isEmpty()) {
            item(key = "history_empty") {
                Text(
                    "Chưa có trận nào được ghi. Kết quả sẽ tự lưu khi màn hình kết thúc trận hiện ra lúc đang bật đọc màn hình.",
                    color = TextSecondary, fontSize = 11.sp
                )
            }
        } else {
            items(history.take(10), key = { "hist_" + it.atMillis }) { rec ->
                val whenText = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US)
                    .format(java.util.Date(rec.atMillis))
                val label = if (rec.placement == 1) "Thắng #1" else "#${rec.placement}" +
                    if (rec.placement <= 4) " (Top 4)" else " (Top 8)"
                Box(
                    modifier = Modifier.fillMaxWidth().glassPanel(14)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            label,
                            color = if (rec.placement <= 4) GreenPositive else TextPrimary,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                        )
                        Text(whenText, color = TextSecondary, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
