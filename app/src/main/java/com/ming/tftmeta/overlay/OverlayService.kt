package com.ming.tftmeta.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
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
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.app.ServiceCompat
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.ming.tftmeta.R
import com.ming.tftmeta.data.MetaRepository
import com.ming.tftmeta.model.CompTier
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.model.TeamComp
import com.ming.tftmeta.ocr.GameStateBus
import com.ming.tftmeta.util.OcrTextParsers
import com.ming.tftmeta.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Floating in-game panel styled like the in-app "Đội hình" tab:
 * tier chip + comp name + playstyle, stat chips (Top4/Win/AVP/Pick/Trận),
 * champion row tinted by cost, core traits, best items, augments and a copy-code button.
 *
 * No shop highlights are drawn anymore. The only full-screen drawing is the
 * augment tier badge (S/A/B/C/D) above each card on the augment-choice screen.
 */
class OverlayService : LifecycleService() {

    companion object {
        const val ACTION_STOP = "com.ming.tftmeta.overlay.STOP"
        const val ACTION_QUICK_SCAN = "com.ming.tftmeta.overlay.QUICK_SCAN"
        var isRunning = false
            private set
        val runningFlow = MutableStateFlow(false)
        private const val CHANNEL_ID = "tft_overlay_channel"
        private const val NOTIF_ID = 1001

        private val GOLD_BTN = Color.parseColor("#F0B90B")
        private val CYAN = Color.parseColor("#00E5FF")
        private val GREEN = Color.parseColor("#4ADE80")
        private val RED = Color.parseColor("#FFFF6B6B")
        private val MUTED = Color.parseColor("#9CA3AF")
        private val WHITE = Color.WHITE
        private val CARD_EDGE = Color.parseColor("#2E375C")
        private val PANEL_BG = Color.parseColor("#F2111628")
    }

    private lateinit var windowManager: WindowManager
    private var bubble: TextView? = null
    private var panel: LinearLayout? = null
    private var drawer: OverlayDrawView? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private lateinit var panelParams: WindowManager.LayoutParams
    private val tab = MutableStateFlow(QuickTab.PINNED)
    private var lastRenderKey: String? = null
    private var lastSTiers: Set<String> = emptySet()

    /** One short vibration when an S-tier augment appears on the choice screen. */
    private fun maybeVibrateForS(badges: List<AugmentBadge>) {
        val sNames = badges.filter { it.tier == "S" }.map { it.name }.toSet()
        val fresh = sNames - lastSTiers
        lastSTiers = sNames
        if (fresh.isEmpty()) return
        val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator ?: return
        vibrator.vibrate(android.os.VibrationEffect.createOneShot(220, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
    }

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
                GameStateBus.augmentReadEnabled
            ) { pinned, snapshot, augmentOn -> CoreState(pinned, snapshot, augmentOn) }

            core.combine(GameStateBus.captureRunning) { state, running -> state.copy(captureOn = running) }
                .combine(tab) { state, currentTab -> buildState(state, currentTab) }
                .collect { state ->
                    withContext(Dispatchers.Main) { applyState(state) }
                }
        }
    }

    private data class CoreState(
        val pinned: TeamComp?,
        val snapshot: com.ming.tftmeta.ocr.GameSnapshot,
        val augmentOn: Boolean,
        val captureOn: Boolean = false
    )

    private fun buildState(core: CoreState, currentTab: QuickTab): OverlayUiState {
        val snapshot = core.snapshot

        // Tier badges: only on the augment-choice screen. Match by id first, then by name.
        val badges = if (core.augmentOn && snapshot.kind == ScreenKind.AUGMENT_SELECTION) {
            snapshot.augments.mapNotNull { detected ->
                val info = MetaRepository.augment(detected.augmentId ?: detected.name)
                    ?: MetaRepository.augmentFromOcr(detected.name)
                    ?: return@mapNotNull null
                AugmentBadge(
                    bounds = detected.bounds,
                    tier = info.tier.label,
                    color = Color.parseColor(info.tier.colorHex),
                    stats = buildList {
                        if (info.avgPlace > 0) add("AVP ${fmt(info.avgPlace)}")
                        if (info.winRate > 0) add("Win ${fmt(info.winRate)}%")
                        if (info.top4Rate > 0) add("Top4 ${fmt(info.top4Rate)}%")
                        if (isEmpty()) add("Tier ${info.tier.label}")
                    }.joinToString(" • "),
                    name = info.nameVi
                )
            }
        } else emptyList()
        Log.d("TFT-OCR", "overlay kind=${snapshot.kind} badges=${badges.map { "${it.tier} ${it.name}" }}")

        val hasResources = snapshot.ownedChampionIds.isNotEmpty() || snapshot.ownedItems.isNotEmpty()
        val pivots = if (hasResources) {
            runCatching {
                MetaRepository.recommendComps(snapshot.ownedChampionIds.toSet(), snapshot.ownedItems.toSet()).take(3)
            }.getOrDefault(emptyList())
        } else emptyList()

        // Shop pair suggestions (text only, nothing drawn over the shop) + economy line.
        val shopHints = snapshot.shopPairHints.map { hint ->
            val name = MetaRepository.champion(hint.championId)?.nameVi ?: hint.championId
            val tail = if (hint.remainingToTwoStar == 0) "đủ lên 2★" else "còn ${hint.remainingToTwoStar} lên 2★"
            "Mua $name (shop ×${hint.shopCount}, đang có ×${hint.ownedCount}) — $tail"
        }
        val economy = OcrTextParsers.economyHint(
            snapshot.gold, snapshot.level, snapshot.stage,
            core.pinned?.carouselPriority ?: emptyList()
        )

        return OverlayUiState(
            pinned = core.pinned,
            screenKind = snapshot.kind,
            badges = badges,
            pivots = pivots,
            tab = currentTab,
            augmentRead = core.augmentOn,
            captureRunning = core.captureOn,
            lastScan = snapshot.capturedAt,
            shopHints = shopHints,
            economy = economy,
            status = when (snapshot.kind) {
                ScreenKind.AUGMENT_SELECTION -> "Màn hình chọn lõi"
                ScreenKind.BOARD_OR_SHOP -> "Đang trong trận"
                else -> "Chưa nhận diện màn hình"
            }
        )
    }

    private fun applyState(state: OverlayUiState) {
        drawer?.update(state.badges)
        maybeVibrateForS(state.badges)
        // Rebuilding the whole panel every scan is expensive; only re-render when the
        // visible content actually changed (the settings tab shows the scan time).
        val key = buildString {
            append(state.tab).append('|').append(state.pinned?.id).append('|')
            append(state.badges).append('|').append(state.pivots.map { it.comp.id }).append('|')
            append(state.screenKind).append('|')
            append(state.shopHints).append('|').append(state.economy).append('|')
            append(state.augmentRead).append('|').append(state.captureRunning).append('|')
            append(state.status)
            if (state.tab == QuickTab.SETTINGS) append('|').append(state.lastScan)
        }
        if (key == lastRenderKey) return
        lastRenderKey = key
        val content = panel?.findViewById<LinearLayout>(R.id.overlay_panel_content) ?: return
        content.removeAllViews()
        when (state.tab) {
            QuickTab.PINNED -> renderPinned(content, state)
            QuickTab.PIVOT -> renderPivots(content, state)
            QuickTab.SETTINGS -> renderSettings(content, state)
        }
        refreshTabColors()
    }

    // ------------------------------------------------------------ pinned comp (like in-app card)

    private fun renderPinned(content: LinearLayout, state: OverlayUiState) {
        val comp = state.pinned
        if (comp == null) {
            content.addView(hint("Chưa có đội hình nào. Ghim một đội hình trong tab Đội hình của app."))
            return
        }

        // Header: tier chip + name/playstyle + ‹ › to cycle pinned comps
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(tierChip(comp.tier))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this@OverlayService).apply {
            text = comp.name
            setTextColor(WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 2
        })
        titles.addView(TextView(this@OverlayService).apply {
            text = listOfNotNull(comp.playstyle.takeIf { it.isNotBlank() }, state.status.takeIf { it.isNotBlank() })
                .joinToString(" • ")
            setTextColor(MUTED)
            textSize = 10f
            maxLines = 1
        })
        titles.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        header.addView(titles)
        header.addView(navButton("‹") { MetaRepository.cyclePinnedComp(-1) })
        header.addView(navButton("›") { MetaRepository.cyclePinnedComp(1) })
        content.addView(header)

        SpacerVer(content, 8)

        // Stats row (chips, scrollable if needed)
        val stats = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        if (comp.top4Rate > 0) stats.addView(statChip("Top 4", "${fmt(comp.top4Rate)}%", GREEN))
        if (comp.winRate > 0) stats.addView(statChip("Win", "${fmt(comp.winRate)}%", GOLD_BTN))
        if (comp.avgPlace > 0) stats.addView(statChip("AVP", fmt(comp.avgPlace), CYAN))
        if (comp.pickRate > 0) stats.addView(statChip("Pick", "${fmt(comp.pickRate)}%", WHITE))
        if (comp.sampleSize > 0) stats.addView(statChip("Trận", "%,d".format(comp.sampleSize), MUTED))
        content.addView(stats)

        SpacerVer(content, 10)

        // Champion row — avatar boxes tinted by cost (1-5 gold, 7 gold accent)
        val champRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        comp.board.forEach { unit ->
            val champ = unit.champion
            val box = TextView(this@OverlayService).apply {
                text = "${champ.cost}"
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(WHITE)
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(10), dp(2), dp(10))
                background = rounded(costColorInt(champ.cost).let { c ->
                    android.graphics.drawable.GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(8).toFloat()
                        setColor(Color.argb(70, Color.red(c), Color.green(c), Color.blue(c)))
                        setStroke(dp(2), c)
                    }
                }, dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(4)
                }
            }
            champRow.addView(box)
        }
        content.addView(champRow)

        // Champion names (wrapped)
        content.addView(line(
            comp.board.joinToString(", ") { it.champion.nameVi },
            WHITE, size = 11f
        ))

        if (comp.coreTraits.isNotEmpty()) {
            content.addView(line(comp.coreTraits.joinToString(" • "), CYAN, size = 10.5f))
        }

        SpacerVer(content, 6)

        // Best items per carry / frontline — mirrors the in-app card
        val itemUnits = comp.board.filter { it.items.isNotEmpty() }
        if (itemUnits.isNotEmpty()) {
            content.addView(sectionLabel("Trang bị chủ lực"))
            itemUnits.forEach { unit ->
                content.addView(line(
                    "• ${unit.champion.nameVi}: ${unit.items.joinToString(", ") { MetaRepository.displayItem(it) }}",
                    WHITE, size = 11f
                ))
            }
        }

        // Live shop pair hints + economy/carousel advice (from the latest OCR scan).
        if (state.shopHints.isNotEmpty()) {
            SpacerVer(content, 6)
            content.addView(sectionLabel("Ghép cặp trong shop"))
            state.shopHints.forEach { hint ->
                content.addView(line("• $hint", CYAN, size = 11f, bold = true))
            }
        }
        if (state.economy.isNotBlank()) {
            content.addView(line(state.economy, GOLD_BTN, size = 10.5f, bold = true))
        }

        if (comp.augments.isNotEmpty()) {
            SpacerVer(content, 4)
            content.addView(line("Lõi: ${comp.augments.joinToString(" • ")}", GREEN, size = 11f))
        }
        if (comp.carouselPriority.isNotEmpty()) {
            content.addView(line("Vòng đi chợ: ${comp.carouselPriority.joinToString(" > ")}", MUTED, size = 10.5f))
        }
        if (comp.earlyGameNote.isNotBlank()) {
            content.addView(line(comp.earlyGameNote, MUTED, size = 10.5f))
        }

        SpacerVer(content, 8)

        // Copy team code + quick scan
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton("⧉ Copy code", GOLD_BTN, dark = true) {
            copyTeamCode(MetaRepository.teamCodeFor(comp))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        })
        actions.addView(actionButton("Quét ngay", CYAN, dark = false) {
            GameStateBus.requestQuickScan()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        content.addView(actions)

        val feat = state.lastScan.takeIf { it > 0 }?.let { "Quét lúc ${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(it))}" }
        content.addView(line(
            listOfNotNull(state.status, feat).joinToString(" • "),
            MUTED, size = 10f
        ))
    }

    private fun renderPivots(content: LinearLayout, state: OverlayUiState) {
        if (state.pivots.isEmpty()) {
            content.addView(hint("Bật quyền ghi màn hình để tự động đọc tướng/đồ đang có."))
            content.addView(hint("Hoặc tích chọn thủ công trong tab Xoay bài của app."))
            return
        }
        state.pivots.forEachIndexed { index, result ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedSolid(Color.parseColor("#1A213F"), dp(1), CARD_EDGE)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = if (index == 0) 0 else dp(8) }
            }
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(tierChip(result.comp.tier))
            head.addView(TextView(this@OverlayService).apply {
                text = result.comp.name
                setTextColor(WHITE); textSize = 12f; typeface = Typeface.DEFAULT_BOLD; maxLines = 2
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8) }
            })
            card.addView(head)
            card.addView(line("Khớp ${result.matchPercent}% • AVP ${fmt(result.comp.avgPlace)} • Top4 ${fmt(result.comp.top4Rate)}%", GOLD_BTN, size = 11f, bold = true))
            if (result.matchedChampions.isNotEmpty()) {
                card.addView(line("Đã có: ${result.matchedChampions.joinToString(", ") { it.nameVi }}", CYAN, size = 11f))
            }
            if (result.matchedItems.isNotEmpty()) {
                card.addView(line("Đồ khớp: ${result.matchedItems.joinToString(", ")}", GREEN, size = 11f))
            }
            card.addView(line("Cần bắt: ${result.missingChampions.take(6).joinToString(", ") { it.nameVi }}", MUTED, size = 11f))
            result.itemHolder?.let { holder ->
                card.addView(line("Cầm đồ hộ: ${holder.nameVi}", GREEN, size = 11f))
            }
            content.addView(card)
        }
    }

    private fun renderSettings(content: LinearLayout, state: OverlayUiState) {
        content.addView(actionLine(
            if (state.augmentRead) "✓ Tier lõi nâng cấp (bật)" else "○ Tier lõi nâng cấp (tắt)",
            iconRes = R.drawable.ic_overlay_scan
        ) { GameStateBus.setAugmentRead(!state.augmentRead) })
        content.addView(actionLine("⚡ Quét ngay", iconRes = R.drawable.ic_overlay_scan) {
            GameStateBus.requestQuickScan()
        })
        content.addView(line("Quét tự động mỗi 3.5s • ${state.status}", MUTED, size = 10.5f))
        content.addView(line("Đã bỏ đánh dấu cửa hàng theo yêu cầu.", MUTED, size = 10.5f))
        content.addView(line("Bong bóng kéo thả, bắn vào mép màn hình.", MUTED, size = 10.5f))
    }

    // ------------------------------------------------------------------ views

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun setupViews() {
        lastRenderKey = null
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
            dp(352), WindowManager.LayoutParams.WRAP_CONTENT,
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
            background = ContextCompat.getDrawable(this@OverlayService, R.drawable.ic_overlay_bubble_bg)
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
                        else resources.displayMetrics.widthPixels - dp(56) - 8
                        bubbleParams.y = bubbleParams.y.coerceIn(8, resources.displayMetrics.heightPixels - dp(56) - 8)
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
            background = ContextCompat.getDrawable(this@OverlayService, R.drawable.ic_overlay_panel_bg)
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
                LinearLayout.LayoutParams.MATCH_PARENT, dp(360)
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
            setImageResource(R.drawable.ic_overlay_layers)
            contentDescription = null
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(6) }
        })
        addView(TextView(this@OverlayService).apply {
            text = "TFT META OVERLAY"
            setTextColor(GOLD_BTN)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        addView(TextView(this@OverlayService).apply {
            text = "✕"
            setTextColor(RED)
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
            Triple(QuickTab.PINNED, "Đội hình", R.drawable.ic_overlay_pin),
            Triple(QuickTab.PIVOT, "Xoay bài", R.drawable.ic_overlay_pivot),
            Triple(QuickTab.SETTINGS, "Cài đặt", R.drawable.ic_overlay_scan)
        )
        labels.forEach { (value, label, iconRes) ->
            row.addView(TextView(this).apply {
                tag = value.name
                text = label
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = ContextCompat.getDrawable(this@OverlayService, R.drawable.ic_overlay_action_bg)
                setCompoundDrawablesWithIntrinsicBounds(iconRes, 0, 0, 0)
                compoundDrawablePadding = dp(4)
                setPadding(dp(8), dp(7), dp(8), dp(7))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                }
                setOnClickListener { tab.value = value }
            })
        }
        refreshTabColors(row)
        return row
    }

    private fun refreshTabColors() {
        val p = panel ?: return
        refreshTabColors(p)
    }

    private fun refreshTabColors(root: View) {
        val row = findTabRow(root) ?: return
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i) as? TextView ?: continue
            val selected = child.tag == tab.value.name
            child.setTextColor(if (selected) CYAN else MUTED)
        }
    }

    private fun findTabRow(v: View): LinearLayout? {
        if (v is LinearLayout && v.childCount >= 3 && v.getChildAt(0) is TextView &&
            (v.getChildAt(0) as TextView).tag in QuickTab.entries.map { it.name }
        ) return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) findTabRow(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun togglePanel() {
        val view = panel ?: return
        val next = if (view.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        view.visibility = next
        if (next == View.VISIBLE) {
            val bubbleX = bubbleParams.x.coerceAtMost(resources.displayMetrics.widthPixels - dp(352) - 8)
            panelParams.x = bubbleX.coerceAtLeast(8)
            panelParams.y = (bubbleParams.y + dp(60)).coerceAtMost(
                (resources.displayMetrics.heightPixels - dp(460)).coerceAtLeast(dp(60))
            )
            windowManager.updateViewLayout(view, panelParams)
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun tierChip(tier: CompTier): TextView {
        val color = tierColorInt(tier.label)
        return TextView(this).apply {
            text = tier.label
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = roundedSolid(color, radiusDp = 8)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(10) }
        }
    }

    private fun tierColorInt(label: String): Int = when (label.uppercase()) {
        "S" -> Color.parseColor("#FFC83D")
        "A" -> Color.parseColor("#A855F7")
        "B" -> Color.parseColor("#22C55E")
        "C" -> Color.parseColor("#9CA3AF")
        else -> Color.parseColor("#8B5E3C")
    }

    private fun costColorInt(cost: Int): Int = when (cost) {
        1 -> Color.parseColor("#9CA3AF")
        2 -> Color.parseColor("#22C55E")
        3 -> Color.parseColor("#3B82F6")
        4 -> Color.parseColor("#A855F7")
        5 -> Color.parseColor("#F59E0B")
        7 -> Color.parseColor("#FFD700")
        else -> Color.GRAY
    }

    private fun statChip(label: String, value: String, color: Int): TextView =
        TextView(this).apply {
            text = "$label $value"
            setTextColor(color)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            background = ContextCompat.getDrawable(this@OverlayService, R.drawable.ic_overlay_chip_bg)
            setPadding(dp(9), dp(4), dp(9), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
        }

    private fun navButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 18f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(CYAN)
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = ContextCompat.getDrawable(this@OverlayService, R.drawable.ic_overlay_action_bg)
        layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(4) }
        setOnClickListener { onClick() }
    }

    private fun sectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text.uppercase()
        setTextColor(GOLD_BTN)
        textSize = 10.5f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.08f
        setPadding(0, dp(6), 0, dp(2))
    }

    private fun line(text: String, color: Int, size: Float = 11f, bold: Boolean = false): TextView = TextView(this).apply {
        this.text = text
        setTextColor(color)
        textSize = size
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(2), 0, 0)
    }

    private fun hint(text: String): TextView = line(text, MUTED, size = 11f)

    private fun actionButton(label: String, accent: Int, dark: Boolean, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(if (dark) Color.parseColor("#0B0E1A") else accent)
            background = if (dark) roundedSolid(accent, radiusDp = 12)
            else ContextCompat.getDrawable(this@OverlayService, R.drawable.ic_overlay_action_bg)
            setPadding(dp(10), dp(9), dp(10), dp(9))
            setOnClickListener { onClick() }
        }

    private fun actionLine(label: String, iconRes: Int, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(CYAN)
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        setCompoundDrawablesWithIntrinsicBounds(iconRes, 0, 0, 0)
        compoundDrawablePadding = dp(8)
        setPadding(dp(10), dp(9), dp(10), dp(9))
        background = ContextCompat.getDrawable(this@OverlayService, R.drawable.ic_overlay_action_bg)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) }
        setOnClickListener { onClick() }
    }

    private fun roundedSolid(color: Int, strokeDp: Int = 0, strokeColor: Int = 0, radiusDp: Int = 12): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
        }

    private fun rounded(drawable: GradientDrawable, radiusDp: Int): GradientDrawable {
        drawable.cornerRadius = dp(radiusDp).toFloat()
        return drawable
    }

    private fun copyTeamCode(code: String) {
        if (code.isBlank()) {
            Toast.makeText(this, "Chưa có code cho đội hình này (Riot chưa công bố mapping)", Toast.LENGTH_LONG).show()
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("TFT Team Code", code))
        Toast.makeText(this, "Đã copy code! Mở TFT → Team Planner → Dán đội hình", Toast.LENGTH_LONG).show()
    }

    private fun SpacerVer(parent: LinearLayout, hDp: Int) {
        parent.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(hDp))
        })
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
