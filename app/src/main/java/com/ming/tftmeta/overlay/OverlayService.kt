package com.ming.tftmeta.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.ming.tftmeta.R
import com.ming.tftmeta.model.TftRepository

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var rootContainer: LinearLayout? = null
    private var expandedPanel: LinearLayout? = null
    private var isExpanded = false

    companion object {
        var isRunning = false
        private const val CHANNEL_ID = "tft_overlay_channel"
        private const val NOTIF_ID = 1001
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification())
        setupOverlayView()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TFT Meta Overlay",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("TFT Meta Overlay đang bật")
            .setContentText("Bấm vào bong bóng vàng để xem đội hình & trang bị chuẩn cho tướng.")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .build()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupOverlayView() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 180
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        rootContainer = root

        val bubbleBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#F0B90B"))
            setStroke(4, Color.parseColor("#0B0E14"))
        }

        val bubbleBtn = TextView(this).apply {
            text = "TFT"
            setTextColor(Color.parseColor("#0B0E14"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = bubbleBg
            width = dpToPx(46)
            height = dpToPx(46)
        }

        val panel = createExpandedPanel().apply {
            visibility = View.GONE
        }
        expandedPanel = panel

        root.addView(bubbleBtn)
        root.addView(panel)

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        bubbleBtn.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(root, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (kotlin.math.abs(dx) < 10 && kotlin.math.abs(dy) < 10) {
                        togglePanel()
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(root, params)
    }

    private fun refreshPanelContent() {
        val root = rootContainer ?: return
        expandedPanel?.let { root.removeView(it) }
        val newPanel = createExpandedPanel().apply {
            visibility = if (isExpanded) View.VISIBLE else View.GONE
        }
        expandedPanel = newPanel
        root.addView(newPanel)
    }

    private fun togglePanel() {
        isExpanded = !isExpanded
        refreshPanelContent()
    }

    private fun createExpandedPanel(): LinearLayout {
        val panelBg = GradientDrawable().apply {
            cornerRadius = dpToPx(12).toFloat()
            setColor(Color.parseColor("#EB151B26"))
            setStroke(2, Color.parseColor("#F0B90B"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panelBg
            setPadding(dpToPx(12), dpToPx(10), dpToPx(12), dpToPx(10))
            val lp = LinearLayout.LayoutParams(dpToPx(285), dpToPx(320))
            lp.topMargin = dpToPx(6)
            layoutParams = lp
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "TFT META OVERLAY"
            setTextColor(Color.parseColor("#F0B90B"))
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val prevBtn = TextView(this).apply {
            text = " ◀ "
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                TftRepository.cyclePinnedComp(-1)
                refreshPanelContent()
            }
        }

        val nextBtn = TextView(this).apply {
            text = " ▶ "
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                TftRepository.cyclePinnedComp(1)
                refreshPanelContent()
            }
        }

        val closeBtn = TextView(this).apply {
            text = " [Tắt]"
            setTextColor(Color.parseColor("#FF4D4F"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener { stopSelf() }
        }

        headerRow.addView(title)
        headerRow.addView(prevBtn)
        headerRow.addView(nextBtn)
        headerRow.addView(closeBtn)
        container.addView(headerRow)

        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        val contentCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val pinned = TftRepository.pinnedComp.value
        if (pinned != null) {
            val compTitle = TextView(this).apply {
                text = "\n★ [${pinned.tier.label}] ${pinned.name}"
                setTextColor(Color.parseColor("#00E5FF"))
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
            }
            contentCol.addView(compTitle)

            val compSub = TextView(this).apply {
                text = "Lối chơi: ${pinned.playstyle} • Top 4: ${pinned.top4Rate}%\nĐội hình: ${pinned.board.joinToString(", ") { it.champion.name }}"
                setTextColor(Color.parseColor("#D1D5DB"))
                textSize = 11.5f
            }
            contentCol.addView(compSub)

            val itemSectionTitle = TextView(this).apply {
                text = "\n★ TRANG BỊ GỢI Ý CHO TƯỚNG:"
                setTextColor(Color.parseColor("#F0B90B"))
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
            }
            contentCol.addView(itemSectionTitle)

            pinned.board.filter { it.items.isNotEmpty() }.forEach { unit ->
                val starTag = if (unit.isThreeStar) " (3★)" else ""
                val flexLine = if (unit.flexItems.isNotEmpty()) "\n   ↳ Đồ thay thế: ${unit.flexItems.joinToString(", ")}" else ""
                val unitView = TextView(this).apply {
                    text = "• ${unit.champion.name}$starTag: ${unit.items.joinToString(", ")}$flexLine"
                    setTextColor(Color.WHITE)
                    textSize = 11.5f
                    setPadding(0, dpToPx(4), 0, 0)
                }
                contentCol.addView(unitView)
            }

            val augmentView = TextView(this).apply {
                text = "\n★ LÕI CÔNG NGHỆ GỢI Ý:\n• ${pinned.augments.joinToString("\n• ")}"
                setTextColor(Color.parseColor("#4ADE80"))
                textSize = 11.5f
            }
            contentCol.addView(augmentView)
        }

        scrollView.addView(contentCol)
        container.addView(scrollView)
        return container
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        rootContainer?.let {
            if (it.isAttachedToWindow) {
                windowManager.removeView(it)
            }
        }
    }
}
