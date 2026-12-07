package com.ming.tftmeta.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import com.ming.tftmeta.data.MetaSyncManager
import com.ming.tftmeta.model.*
import com.ming.tftmeta.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun MetaCompsScreen() {
    var selectedTier by remember { mutableStateOf<CompTier?>(null) }
    var isSyncing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val filteredComps = remember(selectedTier, TftRepository.teamComps.size, TftRepository.syncStatusText.value) {
        if (selectedTier == null) TftRepository.teamComps.toList()
        else TftRepository.teamComps.filter { it.tier == selectedTier }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .background(SurfaceCard, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = TftRepository.syncStatusText.value,
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(SurfaceElevated)
                    .clickable(enabled = !isSyncing) {
                        isSyncing = true
                        scope.launch {
                            val res = MetaSyncManager.syncFromRemote(context)
                            isSyncing = false
                            res.onSuccess { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }.onFailure {
                                Toast.makeText(context, "Đang dùng dữ liệu Meta offline mới nhất.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Cập nhật Meta",
                    tint = GoldAccent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isSyncing) "Đang tải..." else "Cập nhật",
                    color = GoldAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TierFilterChip("Tất cả", selectedTier == null) { selectedTier = null }
            TierFilterChip("Tier S", selectedTier == CompTier.S) { selectedTier = CompTier.S }
            TierFilterChip("Tier A", selectedTier == CompTier.A) { selectedTier = CompTier.A }
            TierFilterChip("Tier B", selectedTier == CompTier.B) { selectedTier = CompTier.B }
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(filteredComps, key = { it.id }) { comp ->
                TeamCompCard(comp = comp)
            }
        }
    }
}

@Composable
private fun TierFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() },
        color = if (selected) GoldAccent else SurfaceElevated,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            color = if (selected) BgDark else TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
    }
}

@Composable
fun TeamCompCard(comp: TeamComp) {
    var expanded by remember { mutableStateOf(comp == TftRepository.teamComps.firstOrNull()) }
    val context = LocalContext.current
    val isPinned = TftRepository.pinnedComp.value?.id == comp.id

    val tierColor = when (comp.tier) {
        CompTier.S -> TierSColor
        CompTier.A -> TierAColor
        CompTier.B -> TierBColor
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(tierColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = comp.tier.label,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = comp.name,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = comp.playstyle,
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }

                IconButton(
                    onClick = {
                        TftRepository.pinnedComp.value = comp
                        Toast.makeText(context, "Đã ghim '${comp.name}' lên Overlay!", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = "Ghim lên Overlay",
                        tint = if (isPinned) GoldAccent else TextSecondary
                    )
                }

                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceElevated, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatBadge("Top 4", "${comp.top4Rate}%", GreenPositive)
                StatBadge("Top 1", "${comp.winRate}%", GoldAccent)
                StatBadge("Hạng TB", "#${comp.avgPlace}", CyanAccent)
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                comp.board.take(6).forEach { unit ->
                    ChampionMiniPill(unit)
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    HorizontalDivider(color = SurfaceElevated)
                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Bàn cờ xếp vị trí (4 hàng x 7 cột)",
                        color = GoldAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    TftHexBoardView(board = comp.board)

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Trang bị gợi ý cho chủ lực & chống chịu:",
                        color = CyanAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    comp.board.filter { it.items.isNotEmpty() }.forEach { unit ->
                        Column(modifier = Modifier.padding(top = 4.dp)) {
                            Text(
                                text = "• ${unit.champion.name}${if (unit.isThreeStar) " (3★)" else ""}: ${unit.items.joinToString(", ")}",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                            if (unit.flexItems.isNotEmpty()) {
                                Text(
                                    text = "   Đồ thay thế: ${unit.flexItems.joinToString(", ")}",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Lõi gợi ý: ${comp.augments.joinToString(" • ")}",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Vòng đi chợ: ${comp.carouselPriority.joinToString(" > ")}",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Text(
                        text = "Mẹo đầu trận: ${comp.earlyGameNote}",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatBadge(label: String, value: String, valueColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = "$label: ", color = TextSecondary, fontSize = 12.sp)
        Text(text = value, color = valueColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
private fun ChampionMiniPill(unit: BoardUnit) {
    val borderColor = costColor(unit.champion.cost)
    Box(
        modifier = Modifier
            .border(1.5.dp, borderColor, RoundedCornerShape(6.dp))
            .background(SurfaceElevated, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Text(
            text = unit.champion.name,
            color = TextPrimary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun TftHexBoardView(board: List<BoardUnit>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0E131D), RoundedCornerShape(8.dp))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (row in 0..3) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (row % 2 == 1) 12.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (col in 0..6) {
                    val unit = board.find { it.row == row && it.col == col }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (unit != null) costColor(unit.champion.cost).copy(alpha = 0.28f)
                                else SurfaceElevated.copy(alpha = 0.45f)
                            )
                            .border(
                                width = if (unit?.isCarry == true) 1.5.dp else 0.5.dp,
                                color = if (unit?.isCarry == true) GoldAccent else Color(0xFF2B3548),
                                shape = RoundedCornerShape(6.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (unit != null) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                if (unit.isThreeStar) {
                                    Text(
                                        text = "★★★",
                                        color = GoldAccent,
                                        fontSize = 7.sp,
                                        lineHeight = 7.sp
                                    )
                                }
                                Text(
                                    text = unit.champion.name.take(5),
                                    color = TextPrimary,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

fun costColor(cost: Int): Color = when (cost) {
    1 -> Color(0xFF9CA3AF)
    2 -> Color(0xFF22C55E)
    3 -> Color(0xFF3B82F6)
    4 -> Color(0xFFA855F7)
    5 -> Color(0xFFF59E0B)
    else -> Color.Gray
}
