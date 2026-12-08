package com.ming.tftmeta.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/** Transparent, non-touchable view that paints shop frames and augment tier badges. */
class OverlayDrawView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var highlights: List<ShopHighlight> = emptyList()
    private var badges: List<AugmentBadge> = emptyList()

    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 30f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#E6161B29")
    }
    private val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 26f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val tierText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 44f
        isFakeBoldText = true
    }

    init {
        setWillNotDraw(false)
    }

    fun update(items: List<ShopHighlight>, augmentBadges: List<AugmentBadge>) {
        highlights = items
        badges = augmentBadges
        visibility = if (items.isEmpty() && augmentBadges.isEmpty()) GONE else VISIBLE
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val corner = 14f * density
        for (h in highlights) {
            framePaint.color = h.color
            framePaint.setShadowLayer(16f * density, 0f, 0f, h.color)
            val rect = RectF(h.bounds).apply {
                left += 3f; top += 3f; right -= 3f; bottom -= 3f
            }
            canvas.drawRoundRect(rect, corner, corner, framePaint)
            framePaint.setShadowLayer(0f, 0f, 0f, 0)

            val labelW = labelPaint.measureText(h.label) + 24f * density
            val labelBox = RectF(
                rect.left,
                (rect.top - 40f * density).coerceAtLeast(4f),
                rect.left + labelW,
                rect.top
            )
            canvas.drawRoundRect(labelBox, 8f * density, 8f * density, Paint(badgeBg).apply { color = h.color })
            val fm = labelPaint.fontMetrics
            canvas.drawText(
                h.label,
                labelBox.centerX(),
                labelBox.centerY() - (fm.ascent + fm.descent) / 2f,
                labelPaint
            )
        }

        for (b in badges) {
            val left = b.bounds.left.toFloat()
            val top = b.bounds.top.toFloat()
            val width = b.bounds.width().toFloat().coerceAtMost(280f * density)
            val height = 92f * density
            val box = RectF(left, top - height - 6f, left + width, top - 6f)
            canvas.drawRoundRect(box, 12f * density, 12f * density, badgeBg)
            framePaint.setShadowLayer(0f, 0f, 0f, 0)
            framePaint.color = b.color
            framePaint.strokeWidth = 4f
            canvas.drawRoundRect(box, 12f * density, 12f * density, framePaint)

            tierText.color = b.color
            canvas.drawText(b.tier, box.left + 34f * density, box.centerY() + 12f * density, tierText)
            badgeText.textAlign = Paint.Align.LEFT
            badgeText.textSize = 21f * density
            canvas.drawText(b.stats, box.left + 74f * density, box.centerY() + 6f * density, badgeText)
        }
    }
}
