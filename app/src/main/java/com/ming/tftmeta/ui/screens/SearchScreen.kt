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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ming.tftmeta.data.MetaRepository
import com.ming.tftmeta.model.AppLocale
import com.ming.tftmeta.model.Champion
import com.ming.tftmeta.ui.AppViewModel
import com.ming.tftmeta.ui.components.ChampionAvatar
import com.ming.tftmeta.ui.components.StatChip
import com.ming.tftmeta.ui.theme.*
import com.ming.tftmeta.util.VietnameseText
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(vm: AppViewModel, onSelectChampion: (String) -> Unit) {
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val locale by vm.locale.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf<Int?>(null) }
    var trait by remember { mutableStateOf<String?>(null) }

    val champions = remember(catalog.champions, profiles) {
        catalog.champions.ifEmpty {
            profiles.map {
                Champion(it.championId, it.championName, it.championName, it.cost, it.traits)
            }
        }
    }
    val profileByName = remember(profiles) { profiles.associateBy { it.championId } }

    val filtered = remember(champions, query, cost, trait, locale) {
        champions.filter { champion ->
            val matchesText = VietnameseText.matches(
                query, champion.nameVi, champion.nameEn,
                *champion.traits.map { MetaRepository.displayTrait(it, locale) }.toTypedArray()
            )
            val matchesCost = cost == null || champion.cost == cost
            val matchesTrait = trait == null || champion.traits.any { it == trait }
            matchesText && matchesCost && matchesTrait
        }.sortedByDescending { it.cost }
    }

    Column(modifier = Modifier.fillMaxSize().padding(ScreenPadding)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            singleLine = true,
            placeholder = { Text("Tìm tướng: jinx, zoe, luxury... (không dấu)", color = TextSecondary, fontSize = 13.sp) },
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
            FilterChip("Tất cả", cost == null) { cost = null }
            listOf(1, 2, 3, 4, 5, 7).forEach { value ->
                FilterChip("$value$", cost == value) { cost = if (cost == value) null else value }
            }
        }

        val traitOptions = remember(catalog.traits) {
            catalog.traits.filter { tr -> champions.any { tr.id in it.traits } }.take(12)
        }
        if (traitOptions.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip("Mọi tộc/hệ", trait == null) { trait = null }
                traitOptions.forEach { tr ->
                    FilterChip(tr.name(locale), trait == tr.id) {
                        trait = if (trait == tr.id) null else tr.id
                    }
                }
            }
        }

        Text(
            text = "${filtered.size} tướng • Patch ${catalog.patch.ifBlank { "?" }}",
            color = TextSecondary,
            fontSize = 11.sp,
            modifier = Modifier.padding(bottom = 6.dp)
        )

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(filtered, key = { it.id }) { champion ->
                val profile = profileByName[champion.id]
                Card(
                    modifier = Modifier.fillMaxWidth().glassPanel(14).clickable { onSelectChampion(champion.id) },
                    colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        ChampionAvatar(champion, catalog.patch, showName = false, locale = locale, fixedSize = 48)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(champion.name(locale), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                            Text(
                                text = champion.traits.joinToString(" • ") { MetaRepository.displayTrait(it, locale) },
                                color = CyanAccent,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                            if (profile != null && profile.top4Rate > 0) {
                                Row(
                                    modifier = Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StatChip("Top 4", "${fmt(profile.top4Rate)}%", GreenPositive)
                                    StatChip("Win", "${fmt(profile.winRate)}%", GoldAccent)
                                    if (profile.avgPlace > 0) StatChip("AVP", fmt(profile.avgPlace), CyanAccent)
                                    if (profile.pickRate > 0) StatChip("Pick", "${fmt(profile.pickRate)}%", TextSecondary)
                                }
                            }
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
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) GoldAccent else SurfaceElevated)
            .border(1.dp, if (selected) GoldAccent else BorderSubtle, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(label, color = if (selected) BgDark else TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
