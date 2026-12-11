package com.ming.tftmeta

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.ming.tftmeta.data.MetaRepository
import com.ming.tftmeta.ocr.GameStateAnalyzer
import com.ming.tftmeta.ocr.ScreenRegionCalibrator
import com.ming.tftmeta.util.AppVisibility
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.ocr.GameStateBus
import com.ming.tftmeta.ocr.ScreenCaptureService
import com.ming.tftmeta.overlay.OverlayService
import com.ming.tftmeta.ui.AppViewModel
import com.ming.tftmeta.ui.screens.AdvisorScreen
import com.ming.tftmeta.ui.screens.AugmentsScreen
import com.ming.tftmeta.ui.screens.ChampionDetailScreen
import com.ming.tftmeta.ui.screens.MetaCompsScreen
import com.ming.tftmeta.ui.screens.SearchScreen
import com.ming.tftmeta.ui.theme.*

enum class PermissionPrompt { OVERLAY, CAPTURE }

class MainActivity : ComponentActivity() {

    private lateinit var vm: AppViewModel
    private lateinit var overlayLauncher: ActivityResultLauncher<Intent>
    private lateinit var captureLauncher: ActivityResultLauncher<Intent>
    private lateinit var notificationLauncher: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm = ViewModelProvider(this)[AppViewModel::class.java]

        overlayLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (Settings.canDrawOverlays(this)) startOverlay() else
                Toast.makeText(this, "Chưa cấp quyền hiển thị trên ứng dụng khác.", Toast.LENGTH_LONG).show()
        }
        captureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                startCapture(result.resultCode, result.data!!)
            } else {
                Toast.makeText(this, "Đã hủy quyền ghi màn hình.", Toast.LENGTH_SHORT).show()
            }
        }
        notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }

        setContent {
            TFTMetaTheme {
                MainApp(vm = vm,
                    onToggleOverlay = { toggleOverlay() },
                    onToggleCapture = { toggleCapture() },
                    onQuickScan = { GameStateBus.requestQuickScan() },
                    onConfirmPermission = { kind, intent -> launchPermission(kind, intent) }
                )
            }
        }
        vm.initialize(this)
        GameStateBus.initHistory(this)
        if (isDebuggable()) {
            intent?.getStringExtra(EXTRA_DEBUG_IMAGE)?.let { runDebugImage(it) }
        }
    }

    override fun onResume() {
        super.onResume()
        AppVisibility.activityResumed = true
    }

    override fun onPause() {
        AppVisibility.activityResumed = false
        super.onPause()
    }

    private fun isDebuggable(): Boolean =
        applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0

    /** Dev helper: analyze a screenshot file with the same OCR pipeline as the live capture. */
    private fun runDebugImage(path: String) {
        lifecycleScope.launch {
            withTimeoutOrNull(20_000) {
                MetaRepository.catalog.first { it.augments.isNotEmpty() }
            }
            val bitmap = runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
            if (bitmap == null) {
                Log.w("TFT-OCR", "DEBUG không đọc được ảnh: $path")
                return@launch
            }
            val regions = ScreenRegionCalibrator.calibrate(bitmap.width, bitmap.height)
            val snapshot = GameStateAnalyzer.analyze(bitmap, regions)
            GameStateBus.post(snapshot)
            val badges = snapshot.augments.mapNotNull { detected ->
                val info = MetaRepository.augment(detected.augmentId ?: detected.name)
                    ?: MetaRepository.augmentFromOcr(detected.name)
                info?.let { "${it.tier.label} ${it.nameVi}" }
            }
            Log.i(
                "TFT-OCR",
                "DEBUG IMAGE ${bitmap.width}x${bitmap.height} kind=${snapshot.kind} " +
                    "augments=${snapshot.augments.size} badges=$badges"
            )
            bitmap.recycle()
        }
    }

    private fun toggleOverlay() {
        if (OverlayService.isRunning) {
            stopService(Intent(this, OverlayService::class.java).apply { action = OverlayService.ACTION_STOP })
        } else if (!Settings.canDrawOverlays(this)) {
            showPermissionPrompt(PermissionPrompt.OVERLAY)
        } else {
            startOverlay()
        }
    }

    private fun toggleCapture() {
        if (GameStateBus.captureRunning.value) {
            stopService(Intent(this, ScreenCaptureService::class.java).apply { action = ScreenCaptureService.ACTION_STOP })
        } else {
            showPermissionPrompt(PermissionPrompt.CAPTURE)
        }
    }

    private fun launchPermission(kind: PermissionPrompt, intent: Intent) {
        when (kind) {
            PermissionPrompt.OVERLAY -> overlayLauncher.launch(intent)
            PermissionPrompt.CAPTURE -> captureLauncher.launch(intent)
        }
    }

    private fun startOverlay() {
        val intent = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        Toast.makeText(this, "Đã bật bong bóng nổi TFT Overlay", Toast.LENGTH_SHORT).show()
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        val intent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        Toast.makeText(this, "Đang đọc màn hình, quét mỗi 3.5 giây", Toast.LENGTH_SHORT).show()
    }

    private fun showPermissionPrompt(kind: PermissionPrompt) {
        val pending = when (kind) {
            PermissionPrompt.OVERLAY -> {
                if (!Settings.canDrawOverlays(this)) {
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                } else {
                    startOverlay(); null
                }
            }
            PermissionPrompt.CAPTURE -> {
                val manager = getSystemService(android.media.projection.MediaProjectionManager::class.java)
                manager?.createScreenCaptureIntent()
            }
        }
        if (pending != null) PermissionDialogState.value = kind to pending
    }

    companion object {
        const val EXTRA_DEBUG_IMAGE = "debug_image"
        val PermissionDialogState = mutableStateOf<Pair<PermissionPrompt, Intent>?>(null)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainApp(
    vm: AppViewModel,
    onToggleOverlay: () -> Unit,
    onToggleCapture: () -> Unit,
    onQuickScan: () -> Unit,
    onConfirmPermission: (PermissionPrompt, Intent) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var detailChampion by remember { mutableStateOf<String?>(null) }
    val sync by vm.syncInfo.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val overlayRunning by OverlayService.runningFlow.collectAsStateWithLifecycle()
    val captureRunning by GameStateBus.captureRunning.collectAsStateWithLifecycle()
    val snapshot by GameStateBus.snapshot.collectAsStateWithLifecycle()
    val prompt = MainActivity.PermissionDialogState.value

    BackHandler(enabled = detailChampion != null) { detailChampion = null }

    if (prompt != null) {
        val (kind, intent) = prompt
        AlertDialog(
            onDismissRequest = { MainActivity.PermissionDialogState.value = null },
            title = {
                Text(
                    if (kind == PermissionPrompt.OVERLAY) "Cấp quyền hiển thị trên ứng dụng khác"
                    else "Cấp quyền đọc màn hình",
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    if (kind == PermissionPrompt.OVERLAY) {
                        "App cần quyền này để vẽ bong bóng nổi, khung đánh dấu tướng trong cửa hàng và huy badge lõi lên màn hình game. " +
                            "App không chặn thao tác chạm của bạn."
                    } else {
                        "App dùng MediaProjection để chụp màn hình TFT Mobile, nhận diện tướng/trang bị/lõi bằng OCR trên thiết bị. " +
                            "Ảnh không được gửi đi đâu. Bạn có thể tắt bất cứ lúc đây từ thanh thông báo."
                    },
                    color = TextPrimary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    MainActivity.PermissionDialogState.value = null
                    onConfirmPermission(kind, intent)
                }) { Text("Tiếp tục", color = GoldAccent) }
            },
            dismissButton = {
                TextButton(onClick = { MainActivity.PermissionDialogState.value = null }) {
                    Text("Để sau", color = TextSecondary)
                }
            },
            containerColor = SurfaceCard,
            textContentColor = TextPrimary
        )
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceCard.copy(alpha = 0.82f)),
                title = {
                    Column {
                        Text("TFT Meta Companion", color = GoldAccent, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        Text(
                            text = "Patch ${catalog.patch.ifBlank { "?" }} • ${catalog.setName.ifBlank { "TFT" }} • " +
                                if (sync.isSyncing) "Đang đồng bộ..." else if (sync.isFromCache) "Offline" else "Online",
                            color = TextSecondary, fontSize = 10.sp, maxLines = 1
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onQuickScan, enabled = captureRunning) {
                        Icon(Icons.Default.AutoAwesome, "Quét ngay", tint = if (captureRunning) CyanAccent else TextSecondary)
                    }
                    IconButton(onClick = onToggleCapture) {
                        Icon(Icons.Default.Shield, "Đọc màn hình", tint = if (captureRunning) GreenPositive else TextSecondary)
                    }
                    IconButton(onClick = onToggleOverlay) {
                        Icon(Icons.Default.Layers, "Overlay", tint = if (overlayRunning) GoldAccent else TextSecondary)
                    }
                }
            )
        },
        bottomBar = {
            Surface(color = SurfaceCard.copy(alpha = 0.88f), shadowElevation = 10.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    NavTab(0, Icons.Default.GridView, "Đội hình", selectedTab) { selectedTab = it }
                    NavTab(1, Icons.Default.Search, "Search", selectedTab) { selectedTab = it }
                    NavTab(2, Icons.Default.AutoAwesome, "Xoay bài", selectedTab) { selectedTab = it }
                    NavTab(3, Icons.Default.Layers, "Lõi", selectedTab) { selectedTab = it }
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).background(PageGradient)) {
            if (detailChampion != null) {
                ChampionDetailScreen(
                    vm = vm,
                    championId = detailChampion!!,
                    onBack = { detailChampion = null }
                )
            } else {
                when (selectedTab) {
                    0 -> MetaCompsScreen(vm)
                    1 -> SearchScreen(vm) { detailChampion = it }
                    2 -> AdvisorScreen(vm)
                    3 -> AugmentsScreen(vm)
                }
            }
        }
    }

    if (captureRunning && snapshot.kind == ScreenKind.AUGMENT_SELECTION) {
        Box(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                color = GoldAccent,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                shadowElevation = 6.dp
            ) {
                Text(
                    "Đang chọn lõi • huy badge Tier đã hiển thị trên màn hình game",
                    color = BgDark,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun NavTab(
    index: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Int,
    onClick: (Int) -> Unit
) {
    val active = selected == index
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .then(if (active) Modifier.background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(GoldAccent.copy(alpha = 0.28f), CyanAccent.copy(alpha = 0.14f))
                ), androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
            ) else Modifier)
            .clickable { onClick(index) }
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Icon(icon, null, tint = if (active) GoldAccent else TextSecondary)
        Text(label, color = if (active) GoldAccent else TextSecondary, fontSize = 10.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}
