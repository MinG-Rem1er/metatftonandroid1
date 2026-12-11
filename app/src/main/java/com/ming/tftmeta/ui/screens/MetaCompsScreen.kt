package com.ming.tftmeta.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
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
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.ming.tftmeta.data.MetaRepository
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ming.tftmeta.model.AppLocale
import com.ming.tftmeta.model.CompTier
import com.ming.tftmeta.model.TeamComp
import com.ming.tftmeta.ui.AppViewModel
import com.ming.tftmeta.ui.components.*
import com.ming.tftmeta.ui.theme.*
import com.ming.tftmeta.util.VietnameseText
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction

@Composable
fun MetaCompsScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val comps by vm.comps.collectAsStateWithLifecycle()
    val sync by vm.syncInfo.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val locale by vm.locale.collectAsStateWithLifecycle()
    val metaDiff by vm.metaDiff.collectAsStateWithLifecycle()
    var tierFilter by remember { mutableStateOf<CompTier?>(null) }
    var query by remember { mutableStateOf("") }
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }

    val shown = remember(comps, tierFilter, query) {
        comps.filter { comp ->
            val matchesTier = tierFilter == null || comp.tier == tierFilter
            val matchesQuery = VietnameseText.matches(query, comp.name, comp.playstyle,
                *comp.board.map { it.champion.nameVi }.toTypedArray(),
                *comp.coreTraits.toTypedArray())
            matchesTier && matchesQuery
        }.sortedBy { it.avgPlace }
    }

    Column(modifier = Modifier.fillMaxSize().padding(ScreenPadding)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).glassPanel(14)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = sync.statusText,
                    color = TextPrimary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val updated = catalog.updatedAt.replace("T", " ").substringBefore(".")
                Text(
                    text = "Patch ${catalog.patch.ifBlank { "?" }} • ${catalog.setName} • Cập nhật: $updated" +
                        if (catalog.sampleSize > 0) " • ${"%,d".format(catalog.sampleSize)} trận Platinum+" else " • ước lượng Catalog",
                    color = TextSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (locale == AppLocale.VI) "VI" else "EN",
                color = CyanAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(SurfaceElevated)
                    .clickable {
                        vm.setLocale(if (locale == AppLocale.VI) AppLocale.EN else AppLocale.VI)
                    }
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            )
            Spacer(Modifier.width(6.dp))
            Row(
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(SurfaceElevated)
                    .clickable(enabled = !sync.isSyncing) { vm.refresh(context) }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Refresh, null, tint = GoldAccent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (sync.isSyncing) "..." else "Sync",
                    color = GoldAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(6.dp))
            Row(
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(SurfaceElevated)
                    .clickable { showImport = true }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.ContentPaste, null, tint = CyanAccent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Code", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        metaDiff?.let { diff ->
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceElevated),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Meta cập nhật ${diff.oldPatch.ifBlank { "?" }} → ${diff.newPatch.ifBlank { "?" }}",
                            color = GoldAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "Đóng", color = TextSecondary, fontSize = 11.sp,
                            modifier = Modifier.clickable { vm.clearMetaDiff() }.padding(4.dp)
                        )
                    }
                    diff.changes.take(6).forEach { change ->
                        Text("• $change", color = TextPrimary, fontSize = 11.sp)
                    }
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            singleLine = true,
            placeholder = { Text("Tìm đội hình / tướng / tộc hệ… (không dấu)", color = TextSecondary, fontSize = 12.sp) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GoldAccent,
                unfocusedBorderColor = BorderSubtle,
                focusedContainerColor = SurfaceCard,
                unfocusedContainerColor = SurfaceCard,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            shape = RoundedCornerShape(12.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TierFilterChip("Tất cả", tierFilter == null) { tierFilter = null }
            TierFilterChip("S", tierFilter == CompTier.S) { tierFilter = CompTier.S }
            TierFilterChip("A", tierFilter == CompTier.A) { tierFilter = CompTier.A }
            TierFilterChip("B", tierFilter == CompTier.B) { tierFilter = CompTier.B }
            TierFilterChip("C/D", tierFilter == CompTier.C) { tierFilter = CompTier.C }
            Spacer(Modifier.weight(1f))
            Text("${shown.size} đội hình", color = TextSecondary, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.CenterVertically))
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(shown, key = { it.id }) { comp ->
                TeamCompCard(comp = comp, patch = catalog.patch, locale = locale, onPin = {
                    vm.pin(comp)
                    Toast.makeText(context, "Đã ghim '${comp.name}' lên Overlay", Toast.LENGTH_SHORT).show()
                }, onCopyCode = {
                    copyTeamCode(context, MetaRepository.teamCodeFor(comp))
                }, onShare = {
                    runCatching { com.ming.tftmeta.util.ShareCard.shareCompCard(context, comp, locale) }
                        .onFailure { Toast.makeText(context, "Không tạo được ảnh chia sẻ", Toast.LENGTH_SHORT).show() }
                })
            }
        }
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { showImport = false },
            title = { Text("Nhập team code") },
            text = {
                Column {
                    Text(
                        "Dán code từ TFT → Team Planner để mở đúng đội hình.",
                        color = TextSecondary, fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("02...TFTSet19", color = TextSecondary, fontSize = 12.sp) }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val comp = MetaRepository.compForTeamCode(importText)
                    if (comp != null) {
                        vm.pin(comp)
                        query = comp.name
                        Toast.makeText(context, "Đã mở '${comp.name}'", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Code không khớp đội hình nào", Toast.LENGTH_SHORT).show()
                    }
                    showImport = false
                }) { Text("Mở") }
            },
            dismissButton = {
                TextButton(onClick = { showImport = false }) { Text("Hủy") }
            }
        )
    }
}

@Composable
private fun TierFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onClick() },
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

@Composable
fun TeamCompCard(
    comp: TeamComp,
    patch: String,
    locale: AppLocale,
    onPin: () -> Unit,
    onCopyCode: () -> Unit = {},
    onShare: () -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }
    val pinned by MetaRepository.pinnedComp.collectAsStateWithLifecycle()
    val pinnedId = pinned?.id
    val tier = tierColor(comp.tier.label)

    Card(
        modifier = Modifier.fillMaxWidth().glassPanel(16, goldEdge = true),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).background(tier),
                    contentAlignment = Alignment.Center
                ) {
                    Text(comp.tier.label, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(comp.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2)
                    Text(comp.playstyle, color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                }
                IconButton(onClick = onCopyCode) {
                    Icon(
                        Icons.Default.ContentCopy, "Copy code đội hình",
                        tint = CyanAccent, modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(
                        Icons.Default.Send, "Chia sẻ ảnh đội hình",
                        tint = TextSecondary, modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onPin) {
                    Icon(
                        Icons.Default.PushPin, "Ghim lên Overlay",
                        tint = if (pinnedId == comp.id) GoldAccent else TextSecondary
                    )
                }
                Icon(
                    if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    null, tint = TextSecondary,
                    modifier = Modifier.clickable { expanded = !expanded }
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatChip("Top 4", if (comp.top4Rate > 0) "${fmt(comp.top4Rate)}%" else "—", GreenPositive)
                StatChip("Win", if (comp.winRate > 0) "${fmt(comp.winRate)}%" else "—", GoldAccent)
                StatChip("AVP", if (comp.avgPlace > 0) fmt(comp.avgPlace) else "—", CyanAccent)
                if (comp.pickRate > 0) StatChip("Pick", "${fmt(comp.pickRate)}%", TextPrimary)
                if (comp.sampleSize > 0) StatChip("Trận", "%,d".format(comp.sampleSize), TextSecondary)
            }

            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                comp.board.forEach { unit ->
                    ChampionAvatar(unit.champion, patch, showName = false, locale = locale,
                        modifier = Modifier.weight(1f), fixedSize = null)
                }
            }
            if (comp.coreTraits.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(comp.coreTraits.joinToString(" • "), color = CyanAccent, fontSize = 10.5.sp)
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    HorizontalDivider(color = BorderSubtle)
                    Spacer(Modifier.height(8.dp))
                    SectionTitle("Bàn cờ 4 hàng x 7 cột (ô vàng = chủ lực)", CyanAccent)
                    TftHexBoard(comp.board, modifier = Modifier.height(200.dp), locale = locale)
                    Spacer(Modifier.height(8.dp))
                    SectionTitle("Trang bị chuẩn")
                    comp.board.filter { it.items.isNotEmpty() }.forEach { unit ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            Text(
                                text = "${unit.champion.name(locale)}: ",
                                color = TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(92.dp)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                unit.items.forEach { name ->
                                    ItemIcon(MetaRepository.item(name), MetaRepository.displayItem(name, locale), patch, size = 34, locale = locale)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Lõi: ${comp.augments.joinToString(" • ")}", color = GreenPositive, fontSize = 11.sp)
                    Text("Vòng đi chợ: ${comp.carouselPriority.joinToString(" > ")}", color = TextSecondary, fontSize = 11.sp)
                    Text("Mẹo đầu trận: ${comp.earlyGameNote}", color = TextPrimary, fontSize = 11.sp)
                }
            }
        }
    }
}

/** Copies a Team Planner code and tells the player exactly where to paste it. */
internal fun copyTeamCode(context: Context, code: String) {
    if (code.isBlank()) {
        Toast.makeText(context, "Chưa có code cho đội hình này (Riot chưa công bố mapping)", Toast.LENGTH_LONG).show()
        return
    }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("TFT Team Code", code))
    Toast.makeText(
        context,
        "Đã copy code! Mở TFT → Team Planner → Dán đội hình (Paste Team)",
        Toast.LENGTH_LONG
    ).show()
}

internal fun fmt(value: Double): String = String.format(java.util.Locale.US, "%.1f", value)

/** Zero means "no ranked sample" in a heuristic payload, so don't show a misleading 0.0%. */
internal fun fmtRate(value: Double): String =
    if (value <= 0.0 && MetaRepository.catalog.value.sampleSize == 0) "—" else fmt(value)
