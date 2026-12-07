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
import com.ming.tftmeta.model.TftRepository
import com.ming.tftmeta.ui.theme.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompAdvisorScreen() {
    var selectedChampIds by remember { mutableStateOf(setOf<String>()) }
    var selectedItems by remember { mutableStateOf(setOf<String>()) }
    val context = LocalContext.current

    val recommendations = remember(selectedChampIds, selectedItems, TftRepository.teamComps.size) {
        TftRepository.recommendComps(selectedChampIds, selectedItems)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "1. Tích chọn tướng đang có (${selectedChampIds.size}):",
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                if (selectedChampIds.isNotEmpty() || selectedItems.isNotEmpty()) {
                    Text(
                        text = "Xóa tất cả",
                        color = TierSColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            selectedChampIds = emptySet()
                            selectedItems = emptySet()
                        }
                    )
                }
            }
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TftRepository.champions.forEach { champ ->
                    val isSelected = champ.id in selectedChampIds
                    val cColor = costColor(champ.cost)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) cColor.copy(alpha = 0.35f) else SurfaceCard)
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) cColor else SurfaceElevated,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                selectedChampIds = if (isSelected) selectedChampIds - champ.id else selectedChampIds + champ.id
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "${champ.name} (${champ.cost}$)",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "2. Tích chọn trang bị đang cầm (${selectedItems.size}):",
                color = GoldAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TftRepository.popularCompletedItems.forEach { itemName ->
                    val isSelected = itemName in selectedItems
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) GoldAccent.copy(alpha = 0.25f) else SurfaceCard)
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) GoldAccent else SurfaceElevated,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                selectedItems = if (isSelected) selectedItems - itemName else selectedItems + itemName
                            }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = itemName,
                            color = if (isSelected) GoldAccent else TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }

        item {
            HorizontalDivider(color = SurfaceElevated)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Đội hình phù hợp nhất để xoay bài:",
                color = CyanAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }

        items(recommendations, key = { it.comp.id }) { result ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "[${result.comp.tier.label}] ${result.comp.name}",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        if (selectedChampIds.isNotEmpty() || selectedItems.isNotEmpty()) {
                            Text(
                                text = "Khớp ${result.matchPercent}%",
                                color = if (result.matchPercent >= 40) GoldAccent else TextSecondary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }
                        IconButton(
                            onClick = {
                                TftRepository.pinnedComp.value = result.comp
                                Toast.makeText(
                                    context,
                                    "Đã ghim '${result.comp.name}' lên Overlay!",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = "Ghim lên Overlay",
                                tint = GoldAccent
                            )
                        }
                    }

                    if (result.matchedChampions.isNotEmpty()) {
                        Text(
                            text = "Tướng đã có: ${result.matchedChampions.joinToString(", ") { it.name }}",
                            color = CyanAccent,
                            fontSize = 12.sp
                        )
                    }

                    if (result.matchedItems.isNotEmpty()) {
                        Text(
                            text = "Đồ chuẩn khớp: ${result.matchedItems.joinToString(", ")}",
                            color = GreenPositive,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }

                    val missing = result.comp.board.map { it.champion }
                        .filter { it.id !in selectedChampIds }
                        .joinToString(", ") { it.name }

                    Text(
                        text = "Cần tìm thêm: $missing",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}
