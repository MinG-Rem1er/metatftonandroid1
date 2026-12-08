package com.ming.tftmeta.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ming.tftmeta.data.MetaRepository
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.ocr.GameStateBus
import com.ming.tftmeta.ui.AppViewModel
import com.ming.tftmeta.ui.components.*
import com.ming.tftmeta.ui.theme.*
import androidx.compose.ui.graphics.Color

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvisorScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val catalog by vm.catalog.collectAsState()
    val locale by vm.locale.collectAsState()
    val snapshot by GameStateBus.snapshot.collectAsState()
    val captureRunning by GameStateBus.captureRunning.collectAsState()

    var manualChamps by remember { mutableStateOf(emptySet<String>()) }
    var manualItems by remember { mutableStateOf(emptySet<String>()) }

    val selectedChamps = remember(manualChamps, snapshot.ownedChampionIds) {
        manualChamps + snapshot.ownedChampionIds.toSet()
    }
    val selectedItems = remember(manualItems, snapshot.ownedItems) {
        manualItems + snapshot.ownedItems.toSet()
    }
    val recommendations = remember(selectedChamps, selectedItems, catalog.patch) {
        MetaRepository.recommendComps(selectedChamps, selectedItems).take(8)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.Transparent), shape = RoundedCornerShape(16.dp), modifier = Modifier.glassPanel(16)) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        if (captureRunning) "🔴 Đọc màn hình trực tiếp • ${snapshot.kind.name}"
                        else "Chưa bật đọc màn hình",
                        color = if (captureRunning) GreenPositive else TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tướng nhận diện: ${snapshot.ownedChampionIds.mapNotNull { MetaRepository.champion(it)?.name(locale) }.joinToString(", ")}",
                        color = TextPrimary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Text(
                        text = "Trang bị nhận diện: ${snapshot.ownedItems.map { MetaRepository.displayItem(it, locale) }.joinToString(", ")}",
                        color = TextPrimary,
                        fontSize = 11.sp
                    )
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { GameStateBus.requestQuickScan() },
                            colors = ButtonDefaults.buttonColors(containerColor = GoldAccent),
                            modifier = Modifier.height(34.dp)
                        ) { Text("Quét ngay", color = BgDark, fontSize = 11.sp) }
                        if ((selectedChamps.isNotEmpty() || selectedItems.isNotEmpty())) {
                            Text(
                                "Xóa chọn", color = RedNegative, fontSize = 11.sp,
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clickable { manualChamps = emptySet(); manualItems = emptySet() }
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionTitle("1. Tướng đang có (chọn thủ công)")
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                catalog.champions.forEach { champion ->
                    val isSelected = champion.id in manualChamps
                    val color = costColor(champion.cost)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) color.copy(alpha = 0.3f) else SurfaceCard)
                            .border(1.dp, if (isSelected) color else BorderSubtle, RoundedCornerShape(8.dp))
                            .clickable {
                                manualChamps = if (isSelected) manualChamps - champion.id else manualChamps + champion.id
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Text(
                            "${champion.name(locale)} (${champion.cost}$)",
                            color = if (isSelected) TextPrimary else TextSecondary,
                            fontSize = 10.5.sp
                        )
                    }
                }
            }
        }

        item {
            SectionTitle("2. Trang bị đang cầm", CyanAccent)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                catalog.items.filter { !it.isAugment }.take(30).forEach { item ->
                    val isSelected = item.id in manualItems
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) GoldAccent.copy(alpha = 0.25f) else SurfaceCard)
                            .border(1.dp, if (isSelected) GoldAccent else BorderSubtle, RoundedCornerShape(8.dp))
                            .clickable {
                                manualItems = if (isSelected) manualItems - item.id else manualItems + item.id
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Text(item.name(locale), color = if (isSelected) GoldAccent else TextSecondary, fontSize = 10.5.sp)
                    }
                }
            }
        }

        item {
            SectionTitle("3. Hướng xoay bài khả thi nhất", GreenPositive)
        }

        items(recommendations, key = { it.comp.id }) { result ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.Transparent), shape = RoundedCornerShape(14.dp), modifier = Modifier.glassPanel(14)) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "[${result.comp.tier.label}] ${result.comp.name}",
                            color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        StatChip("Khớp", "${result.matchPercent}%", GoldAccent)
                        IconButton(onClick = {
                            vm.pin(result.comp)
                            Toast.makeText(context, "Đã ghim '${result.comp.name}' lên Overlay", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Default.PushPin, "Ghim", tint = GoldAccent)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    if (result.matchedChampions.isNotEmpty()) {
                        Text(
                            "Tướng đã có: ${result.matchedChampions.joinToString(", ") { it.name(locale) }}",
                            color = CyanAccent, fontSize = 11.sp
                        )
                    }
                    if (result.matchedItems.isNotEmpty()) {
                        Text("Đồ khớp: ${result.matchedItems.joinToString(", ")}", color = GreenPositive, fontSize = 11.sp)
                    }
                    Text(
                        "Cần bắt thêm: ${result.missingChampions.take(6).joinToString(", ") { it.name(locale) }}",
                        color = TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)
                    )
                    result.itemHolder?.let {
                        Text("Cầm đồ hộ: ${it.name(locale)}", color = GoldAccent, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
