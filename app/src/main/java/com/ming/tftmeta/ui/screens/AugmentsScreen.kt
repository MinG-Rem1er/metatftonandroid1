package com.ming.tftmeta.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ming.tftmeta.model.AugmentRank
import com.ming.tftmeta.model.AugmentTier
import com.ming.tftmeta.ui.AppViewModel
import com.ming.tftmeta.ui.components.GameImage
import com.ming.tftmeta.ui.components.StatChip
import com.ming.tftmeta.ui.theme.*
import com.ming.tftmeta.data.AssetMapper
import com.ming.tftmeta.util.VietnameseText
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

@Composable
fun AugmentsScreen(vm: AppViewModel) {
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val locale by vm.locale.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var rankFilter by remember { mutableStateOf<AugmentRank?>(null) }

    val list = remember(catalog.augments, query, rankFilter) {
        catalog.augments
            .filter { rankFilter == null || it.rank == rankFilter }
            .filter { VietnameseText.matches(query, it.nameVi, it.nameEn) }
            .sortedWith(
                compareBy<com.ming.tftmeta.model.AugmentInfo> {
                    when (it.tier) {
                        AugmentTier.S -> 0; AugmentTier.A -> 1; AugmentTier.B -> 2
                        AugmentTier.C -> 3; AugmentTier.D -> 4; AugmentTier.UNKNOWN -> 5
                    }
                }.thenByDescending { it.winRate }.thenByDescending { it.pickRate }
            )
    }

    Column(modifier = Modifier.fillMaxSize().padding(ScreenPadding)) {
        Text(
            text = "${catalog.augments.size} lõi • Patch ${catalog.patch.ifBlank { "?" }}" +
                if (catalog.sampleSize == 0) " • Chưa có mẫu xếp hạng, tier chỉ là gợi ý" else "",
            color = TextSecondary,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Tìm lõi: economy, augment...", color = TextSecondary, fontSize = 12.sp) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = GoldAccent) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GoldAccent,
                unfocusedBorderColor = BorderSubtle,
                focusedContainerColor = SurfaceCard,
                unfocusedContainerColor = SurfaceCard,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            shape = RoundedCornerShape(10.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip("Tất cả", rankFilter == null) { rankFilter = null }
            FilterChip("Bạc", rankFilter == AugmentRank.SILVER) { rankFilter = AugmentRank.SILVER }
            FilterChip("Vàng", rankFilter == AugmentRank.GOLD) { rankFilter = AugmentRank.GOLD }
            FilterChip("Kim cương", rankFilter == AugmentRank.PRISMATIC) { rankFilter = AugmentRank.PRISMATIC }
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(list, key = { it.id }) { augment ->
                val tierColor = Color(android.graphics.Color.parseColor(augment.tier.colorHex))
                Card(colors = CardDefaults.cardColors(containerColor = Color.Transparent), shape = RoundedCornerShape(12.dp), modifier = Modifier.glassPanel(12)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.Top) {
                        Box(
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                                .background(SurfaceElevated, RoundedCornerShape(8.dp))
                                .border(1.dp, tierColor, RoundedCornerShape(8.dp))
                        ) {
                            GameImage(
                                url = AssetMapper.augmentIcon(augment.icon, catalog.patch),
                                contentDescription = augment.name(locale),
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(augment.name(locale), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(
                                text = "Hạng ${augment.rank.label}",
                                color = TextSecondary,
                                fontSize = 10.sp
                            )
                            if (catalog.sampleSize > 0) {
                                Row(
                                    modifier = Modifier.padding(top = 5.dp).horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (augment.avgPlace > 0) StatChip("AVP", fmt(augment.avgPlace), CyanAccent)
                                    if (augment.winRate > 0) StatChip("Win", "${fmt(augment.winRate)}%", GoldAccent)
                                    if (augment.pickRate > 0) StatChip("Pick", "${fmt(augment.pickRate)}%", TextSecondary)
                                    if (augment.sampleSize > 0) StatChip("Trận", "%,d".format(augment.sampleSize), TextSecondary)
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
                                .background(tierColor.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                                .border(1.5.dp, tierColor, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                augment.tier.label,
                                color = tierColor,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(8.dp))
            .background(if (selected) GoldAccent else SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(label, color = if (selected) BgDark else TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
