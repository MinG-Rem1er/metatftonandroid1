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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ming.tftmeta.model.ChampionItemBuild
import com.ming.tftmeta.model.TftRepository
import com.ming.tftmeta.ui.theme.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChampionItemsScreen() {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCost by remember { mutableStateOf<Int?>(null) }

    val filteredBuilds = remember(searchQuery, selectedCost, TftRepository.championItemBuilds.size, TftRepository.syncStatusText.value) {
        TftRepository.championItemBuilds.filter { build ->
            val matchesCost = selectedCost == null || build.champion.cost == selectedCost
            val matchesQuery = searchQuery.isBlank() ||
                build.champion.name.contains(searchQuery, ignoreCase = true) ||
                build.champion.traits.any { it.contains(searchQuery, ignoreCase = true) } ||
                build.bisItems.any { it.contains(searchQuery, ignoreCase = true) }
            matchesCost && matchesQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = {
                Text(
                    text = "Tìm tướng (Jinx, Zoe...) hoặc trang bị (Shojin...)",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null, tint = GoldAccent)
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GoldAccent,
                unfocusedBorderColor = SurfaceElevated,
                focusedContainerColor = SurfaceCard,
                unfocusedContainerColor = SurfaceCard,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            shape = RoundedCornerShape(10.dp)
        )

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { CostFilterChip("Tất cả", selectedCost == null) { selectedCost = null } }
            item { CostFilterChip("Tướng 5$", selectedCost == 5) { selectedCost = 5 } }
            item { CostFilterChip("Tướng 4$", selectedCost == 4) { selectedCost = 4 } }
            item { CostFilterChip("Tướng 3$", selectedCost == 3) { selectedCost = 3 } }
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(filteredBuilds, key = { it.champion.id }) { build ->
                ChampionItemCard(build = build)
            }
        }
    }
}

@Composable
private fun CostFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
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
            fontSize = 12.sp
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChampionItemCard(build: ChampionItemBuild) {
    val context = LocalContext.current
    val cColor = costColor(build.champion.cost)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .border(1.5.dp, cColor, RoundedCornerShape(6.dp))
                            .background(cColor.copy(alpha = 0.22f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${build.champion.cost}$",
                            color = cColor,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = build.champion.name,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "${build.champion.traits.joinToString(" • ")} • ${build.champion.role.label}",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Top 4: ${build.top4Rate}%",
                        color = GreenPositive,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Delta: ${build.avgPlaceDelta}",
                        color = CyanAccent,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Bộ 3 trang bị chuẩn nhất (Core BIS):",
                color = GoldAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                build.bisItems.forEach { itemName ->
                    Box(
                        modifier = Modifier
                            .border(1.dp, GoldAccent, RoundedCornerShape(6.dp))
                            .background(GoldAccent.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = itemName,
                            color = GoldAccent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            if (build.flexItems.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Đồ thay thế linh hoạt (Flex): ${build.flexItems.joinToString(" • ")}",
                    color = TextPrimary,
                    fontSize = 12.sp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = build.itemNote,
                color = TextSecondary,
                fontSize = 11.5.sp
            )

            if (build.bestComps.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = SurfaceElevated)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Đội hình: ${build.bestComps.first()}",
                        color = CyanAccent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    val matchingComp = TftRepository.teamComps.find {
                        it.name.equals(build.bestComps.first(), ignoreCase = true)
                    } ?: TftRepository.teamComps.firstOrNull()
                    if (matchingComp != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(SurfaceElevated)
                                .clickable {
                                    TftRepository.pinnedComp.value = matchingComp
                                    Toast.makeText(
                                        context,
                                        "Đã ghim '${matchingComp.name}' lên Overlay!",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Ghim bài",
                                color = GoldAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
