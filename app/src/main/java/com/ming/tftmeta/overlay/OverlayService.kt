package com.ming.tftmeta.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.app.ServiceCompat
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.ming.tftmeta.R
import com.ming.tftmeta.data.MetaRepository
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.ocr.GameStateBus
import com.ming.tftmeta.ui.theme.*
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OverlayService : LifecycleService() {

    companion object {
        const val ACTION_STOP = "com.ming.tftmeta.overlay.STOP"
        const val ACTION_QUICK_SCAN = "com.ming.tftmeta.overlay.QUICK_SCAN"
        var isRunning = false
            private set
        val runningFlow = kotlinx.coroutines.flow.MutableStateFlow(false)
        private const val CHANNEL_ID = "tft_overlay_channel"
        private const val NOTIF_ID = 1001
    }

    private lateinit var windowManager: WindowManager
    private var bubble: TextView? = null
    private var panel: LinearLayout? = null
    private var drawer: OverlayDrawView? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private lateinit var panelParams: WindowManager.LayoutParams
    private val tab = MutableStateFlow(QuickTab.PINNED)

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        runningFlow.value = true
        createChannel()
        startForegroundCompat(buildNotification())
        if (Settings.canDrawOverlays(this)) setupViews()
        collectState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSelf()
            ACTION_QUICK_SCAN -> GameStateBus.requestQuickScan()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun collectState() {
        lifecycleScope.launch {
            val core = combine(
                MetaRepository.pinnedComp,
                GameStateBus.snapshot,
                GameStateBus.shopReadEnabled,
                GameStateBus.augmentReadEnabled
            ) { pinned, snapshot, shopOn, augmentOn -> CoreState(pinned, snapshot, shopOn, augmentOn) }

            core.combine(GameStateBus.captureRunning) { state, running -> state.copy(captureOn = running) }
                .combine(tab) { state, currentTab -> buildState(state, currentTab) }
                .collect { state ->
                    withContext(Dispatchers.Main) { applyState(state) }
                }
        }
    }

    private data class CoreState(
        val pinned: com.ming.tftmeta.model.TeamComp?,
        val snapshot: com.ming.tftmeta.ocr.GameSnapshot,
        val shopOn: Boolean,
        val augmentOn: Boolean,
        val captureOn: Boolean = false
    )

    private fun buildState(core: CoreState, currentTab: QuickTab): OverlayUiState {
        val snapshot = core.snapshot
        val pinnedIds = core.pinned?.board?.map { it.champion.id }?.toSet().orEmpty()
        val highlights = if (core.shopOn && snapshot.kind == ScreenKind.BOARD_OR_SHOP) {
            snapshot.shop.filter { it.championId != null && it.championId in pinnedIds }
                .map { slot ->
                    ShopHighlight(
                        bounds = slot.bounds,
                        label = MetaRepository.champion(slot.championId!!)?.nameVi ?: slot.name,
                        color = Color.parseColor("#F0B90B")
                    )
                }
        } else emptyList()

        val badges = if (core.augmentOn && snapshot.kind == ScreenKind.AUGMENT_SELECTION) {
            snapshot.augments.mapNotNull { detected ->
                val info = MetaRepository.augment(detected.augmentId ?: detected.name) ?: return@mapNotNull null
                AugmentBadge(
                    bounds = detected.bounds,
                    tier = info.tier.label,
                    color = Color.parseColor(info.tier.colorHex),
                    stats = buildList {
                        if (info.avgPlace > 0) add("AVP ${fmt(info.avgPlace)}")
                        if (info.winRate > 0) add("Win ${fmt(info.winRate)}%")
                        if (info.top4Rate > 0) add("Top4 ${fmt(info.top4Rate)}%")
                        if (isEmpty()) add("Tier ${info.tier.label}")
                    }.joinToString(" • ")
                )
            }
        } else emptyList()

        val hasResources = snapshot.ownedChampionIds.isNotEmpty() || snapshot.ownedItems.isNotEmpty()
        val pivots = if (hasResources) {
            MetaRepository.recommendComps(snapshot.ownedChampionIds.toSet(), snapshot.ownedItems.toSet()).take(3)
        } else emptyList()

        return OverlayUiState(
            pinned = core.pinned,
            screenKind = snapshot.kind,
            highlights = highlights,
            badges = badges,
            pivots = pivots,
            tab = currentTab,
            shopRead = core.shopOn,
            augmentRead = core.augmentOn,
            captureRunning = core.captureOn,
            lastScan = snapshot.capturedAt,
            status = when (snapshot.kind) {
                ScreenKind.AUGMENT_SELECTION -> "Màn hình chọn lõi"
                ScreenKind.BOARD_OR_SHOP -> "Đang trong trận"
                else -> "Chưa nhận diện màn hình"
            }
        )
    }

    private fun applyState(state: OverlayUiState) {
        drawer?.update(state.highlights, state.badges)
        val content = panel?.findViewById<LinearLayout>(R.id.overlay_panel_content) ?: return
        content.removeAllViews()
        when (state.tab) {
            QuickTab.PINNED -> renderPinned(content, state)
            QuickTab.PIVOT -> renderPivots(content, state)
            QuickTab.SETTINGS -> renderSettings(content, state)
        }
    }

    private fun renderPinned(content: LinearLayout, state: OverlayUiState) {
        val comp = state.pinned
        if (comp == null) {
            content.addView(line("Chưa có đội hình nào. Ghim trong tab Đội hình Meta.", TextSecondary.toArgb()))
            return
        }
        content.addView(line("[${comp.tier.label}] ${comp.name}", Color.parseColor("#00E5FF"), bold = true))
        content.addView(line("Top 4 ${fmt(comp.top4Rate)}% • Win ${fmt(comp.winRate)}% • AVP ${fmt(comp.avgPlace)}", TextSecondary.toArgb()))
        content.addView(line("Tướng: ${comp.board.joinToString(", ") { it.champion.nameVi }}", Color.WHITE))
        content.addView(line("Trang bị chủ lực:", Color.parseColor("#F0B90B"), bold = true))
        comp.board.filter { it.items.isNotEmpty() }.forEach { unit ->
            content.addView(line("• ${unit.champion.nameVi}: ${unit.items.joinToString(", ") { MetaRepository.displayItem(it) }}", Color.WHITE))
        }
        content.addView(line("Lõi: ${comp.augments.joinToString(" • ")}", Color.parseColor("#4ADE80")))
        content.addView(line("Trạng thái: ${state.status}", TextSecondary.toArgb()))
    }

    private fun renderPivots(content: LinearLayout, state: OverlayUiState) {
        if (state.pivots.isEmpty()) {
            content.addView(line("Bật quyền ghi màn hình để tự động đọc tướng/đồ đang có.", TextSecondary.toArgb()))
            content.addView(line("Hoặc tích chọn thủ công trong tab Gợi ý bài của app.", TextSecondary.toArgb()))
            return
        }
        state.pivots.forEachIndexed { index, result ->
            content.addView(line("${index + 1}. [${result.comp.tier.label}] ${result.comp.name}", Color.parseColor("#00E5FF"), bold = true))
            content.addView(line("Khớp ${result.matchPercent}% • AVP ${fmt(result.comp.avgPlace)}", Color.parseColor("#F0B90B")))
            content.addView(line("Cần bắt: ${result.missingChampions.take(5).joinToString(", ") { it.nameVi }}", TextSecondary.toArgb()))
            result.itemHolder?.let { holder ->
                content.addView(line("Cầm đồ hộ: ${holder.nameVi}", Color.parseColor("#4ADE80")))
            }
        }
    }

    private fun renderSettings(content: LinearLayout, state: OverlayUiState) {
        content.addView(actionLine(if (state.shopRead) "✓ Đọc cửa hàng (bật)" else "○ Đọc cửa hàng (tắt)") {
            GameStateBus.setShopRead(!state.shopRead)
        })
        content.addView(actionLine(if (state.augmentRead) "✓ Đọc lõi nâng cấp (bật)" else "○ Đọc lõi nâng cấp (tắt)") {
            GameStateBus.setAugmentRead(!state.augmentRead)
        })
        content.addView(actionLine("⚡ Quét ngay") { GameStateBus.requestQuickScan() })
        content.addView(line("Quét tự động mỗi 1.8s • ${state.status}", TextSecondary.toArgb()))
        content.addView(line("Bong bóng kéo thả, bắn vào mép màn hình.", TextSecondary.toArgb()))
    }

    // ------------------------------------------------------------------ views

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun setupViews() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 16; y = 240
        }
        panelParams = WindowManager.LayoutParams(
            dp(320), WindowManager.LayoutParams.WRAP_CONTENT,
            type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 76; y = 300
        }
        val drawerParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }

        val bubble = TextView(this).apply {
            text = "◆ TFT"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#0B0E1A"))
            gravity = Gravity.CENTER
            width = dp(56); height = dp(56)
            background = ContextCompat.getDrawable(this@OverlayService, com.ming.tftmeta.R.drawable.ic_overlay_bubble_bg)
            elevation = dp(4).toFloat()
        }
        this.bubble = bubble

        var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f
        bubble.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = bubbleParams.x; startY = bubbleParams.y
                    touchX = event.rawX; touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    bubbleParams.x = startX + (event.rawX - touchX).toInt()
                    bubbleParams.y = startY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(bubble, bubbleParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (kotlin.math.abs(event.rawX - touchX) < 12 && kotlin.math.abs(event.rawY - touchY) < 12) {
                        togglePanel()
                    } else {
                        val mid = resources.displayMetrics.widthPixels / 2
                        bubbleParams.x = if (bubbleParams.x + dp(26) < mid) 8
                        else resources.displayMetrics.widthPixels - dp(52) - 8
                        bubbleParams.y = bubbleParams.y.coerceIn(8, resources.displayMetrics.heightPixels - dp(52) - 8)
                        windowManager.updateViewLayout(bubble, bubbleParams)
                    }
                    true
                }
                else -> false
            }
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = ContextCompat.getDrawable(this@OverlayService, com.ming.tftmeta.R.drawable.ic_overlay_panel_bg)
            elevation = dp(2).toFloat()
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        panel.addView(headerRow())
        panel.addView(tabRow())
        panel.addView(ScrollView(this@OverlayService).apply {
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            id = R.id.overlay_panel_content_host
            addView(LinearLayout(this@OverlayService).apply {
                id = R.id.overlay_panel_content
                orientation = LinearLayout.VERTICAL
            })
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(300)
            )
        })
        this.panel = panel

        drawer = OverlayDrawView(this).apply { visibility = View.GONE }

        windowManager.addView(drawer, drawerParams)
        windowManager.addView(bubble, bubbleParams)
        windowManager.addView(panel, panelParams)
    }

    private fun headerRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(this@OverlayService).apply {
            setImageResource(com.ming.tftmeta.R.drawable.ic_overlay_layers)
            contentDescription = null
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(6) }
        })
        addView(TextView(this@OverlayService).apply {
            text = "TFT META OVERLAY"
            setTextColor(Color.parseColor("#F0B90B"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        addView(TextView(this@OverlayService).apply {
            text = "✕"
            setTextColor(Color.parseColor("#FF4D4F"))
            textSize = 15f
            setPadding(dp(8), 0, dp(4), 0)
            setOnClickListener { stopSelf() }
        })
    }

    private fun tabRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(6))
        }
        val labels = listOf(
            Triple(QuickTab.PINNED, "Đội hình", com.ming.tftmeta.R.drawable.ic_overlay_pin),
            Triple(QuickTab.PIVOT, "Xoay bài", com.ming.tftmeta.R.drawable.ic_overlay_pivot),
            Triple(QuickTab.SETTINGS, "Cài đặt", com.ming.tftmeta.R.drawable.ic_overlay_scan)
        )
        labels.forEach { (value, label, iconRes) ->
            row.addView(TextView(this).apply {
                text = label
                setTextColor(if (tab.value == value) Color.parseColor("#00E5FF") else Color.parseColor("#9CA3AF"))
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                background = ContextCompat.getDrawable(this@OverlayService, com.ming.tftmeta.R.drawable.ic_overlay_action_bg)
                setCompoundDrawablesWithIntrinsicBounds(iconRes, 0, 0, 0)
                compoundDrawablePadding = dp(4)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                }
                setOnClickListener { tab.value = value }
            })
        }
        return row
    }

    private fun togglePanel() {
        val view = panel ?: return
        val next = if (view.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        view.visibility = next
        if (next == View.VISIBLE) {
            val bubbleX = bubbleParams.x.coerceAtMost(resources.displayMetrics.widthPixels - dp(320) - 8)
            panelParams.x = bubbleX
            panelParams.y = (bubbleParams.y + dp(54)).coerceAtMost(resources.displayMetrics.heightPixels - dp(380))
            windowManager.updateViewLayout(view, panelParams)
        }
    }

    private fun line(text: String, color: Int, bold: Boolean = false): TextView = TextView(this).apply {
        this.text = text
        setTextColor(color)
        textSize = 11.5f
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(3), 0, 0)
    }

    private fun actionLine(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#00E5FF"))
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(8), dp(7), dp(8), dp(7))
        background = ContextCompat.getDrawable(this@OverlayService, com.ming.tftmeta.R.drawable.ic_overlay_action_bg)
        setOnClickListener { onClick() }
    }

    private fun fmt(value: Double): String = String.format(java.util.Locale.US, "%.1f", value)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "TFT Meta Overlay", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification = NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle("TFT Overlay đang bật")
        .setContentText("Bong bóng vàng: đội hình đã ghim, gợi ý xoay bài và đánh giá lõi.")
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setOngoing(true)
        .setContentIntent(android.app.PendingIntent.getActivity(
            this, 0, Intent(this, com.ming.tftmeta.MainActivity::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        ))
        .build()

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this, NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    override fun onDestroy() {
        isRunning = false
        runningFlow.value = false
        listOf(drawer, bubble, panel).forEach { view ->
            if (view != null && view.isAttachedToWindow) runCatching { windowManager.removeView(view) }
        }
        super.onDestroy()
    }
}
