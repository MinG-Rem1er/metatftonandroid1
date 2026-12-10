package com.ming.tftmeta.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/** Transparent, non-touchable layer that paints ONLY augment tier badges (no shop frames). */
class OverlayDrawView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var badges: List<AugmentBadge> = emptyList()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#E612182E")
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val tierPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val statsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textAlign = Paint.Align.LEFT
        isFakeBoldText = true
    }
    private val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#C9D4F2")
        textAlign = Paint.Align.LEFT
    }

    init {
        setWillNotDraw(false)
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
    }

    fun update(augmentBadges: List<AugmentBadge>) {
        badges = augmentBadges
        visibility = if (augmentBadges.isEmpty()) GONE else VISIBLE
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        for (b in badges) {
            val card = b.bounds
            val badgeW = (card.width() * 0.92f).coerceAtMost(320f * d)
            val badgeH = 64f * d
            val left = card.left + (card.width() - badgeW) / 2f
            // Đặt ngay phía trên đỉnh thẻ, kẹp trong màn hình.
            val top = (card.top - badgeH - 10f * d).coerceAtLeast(6f)
            val box = RectF(left, top, left + badgeW, top + badgeH)
            val radius = 14f * d

            strokePaint.color = b.color
            strokePaint.strokeWidth = 3.5f * d
            canvas.drawRoundRect(box, radius, radius, bgPaint)
            canvas.drawRoundRect(box, radius, radius, strokePaint)

            val cx = box.left + 34f * d
            tierPaint.color = b.color
            tierPaint.textSize = 34f * d
            val fm = tierPaint.fontMetrics
            canvas.drawText(b.tier, cx, box.centerY() - (fm.ascent + fm.descent) / 2f, tierPaint)

            namePaint.textSize = 13f * d
            statsPaint.textSize = 17f * d
            val tx = box.left + 62f * d
            if (b.name.isNotBlank()) {
                val nfm = namePaint.fontMetrics
                canvas.drawText(b.name, tx, box.top + badgeH * 0.36f - (nfm.ascent + nfm.descent) / 2f, namePaint)
                val sfm = statsPaint.fontMetrics
                canvas.drawText(b.stats, tx, box.top + badgeH * 0.72f - (sfm.ascent + sfm.descent) / 2f, statsPaint)
            } else {
                val sfm = statsPaint.fontMetrics
                canvas.drawText(b.stats, tx, box.centerY() - (sfm.ascent + sfm.descent) / 2f, statsPaint)
            }
        }
    }
}
