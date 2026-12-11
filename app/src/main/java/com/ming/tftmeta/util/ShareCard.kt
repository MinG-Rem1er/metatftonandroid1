package com.ming.tftmeta.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.content.FileProvider
import com.ming.tftmeta.model.AppLocale
import com.ming.tftmeta.model.TeamComp
import java.io.File
import java.io.FileOutputStream

/** Renders a comp card to a PNG and shares it. Pure Android Canvas, no new deps. */
object ShareCard {

    private val TIER_COLORS = mapOf(
        "S" to "#FFC83D", "A" to "#A855F7", "B" to "#22C55E", "C" to "#9CA3AF", "D" to "#8B5E3C"
    )
    private val COST_COLORS = mapOf(
        1 to "#9CA3AF", 2 to "#22C55E", 3 to "#38BDF8", 4 to "#A855F7", 5 to "#FFC83D", 7 to "#F0B90B"
    )

    fun shareCompCard(context: Context, comp: TeamComp, locale: AppLocale = AppLocale.VI) {
        val bitmap = render(comp, locale)
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "comp_${comp.id}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "${comp.name} • Tier ${comp.tier.label}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Chia sẻ đội hình"))
    }

    fun render(comp: TeamComp, locale: AppLocale = AppLocale.VI): Bitmap {
        val w = 1080
        val h = 1440
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#121628") }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)

        val tierPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(TIER_COLORS[comp.tier.label] ?: "#9CA3AF")
            textSize = 120f; isFakeBoldText = true; textAlign = Paint.Align.CENTER
        }
        val chip = RectF(64f, 72f, 224f, 232f)
        val chipBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E2547") }
        canvas.drawRoundRect(chip, 36f, 36f, chipBg)
        val fm = tierPaint.fontMetrics
        canvas.drawText(comp.tier.label, chip.centerX(), chip.centerY() - (fm.ascent + fm.descent) / 2f, tierPaint)

        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 56f; isFakeBoldText = true
        }
        var y = 120f
        wrap(canvas, comp.name, 280f, w - 64f, y, title, 68f).let { y += it }
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9CA3AF"); textSize = 36f }
        canvas.drawText(comp.playstyle, 280f, y + 8f, sub)
        y += 90f

        val stats = listOfNotNull(
            if (comp.top4Rate > 0) "Top4 ${fmt(comp.top4Rate)}%" else null,
            if (comp.winRate > 0) "Win ${fmt(comp.winRate)}%" else null,
            if (comp.avgPlace > 0) "AVP ${fmt(comp.avgPlace)}" else null,
            if (comp.pickRate > 0) "Pick ${fmt(comp.pickRate)}%" else null,
            if (comp.sampleSize > 0) "Trận ${"%,d".format(comp.sampleSize)}" else null
        ).joinToString("   •   ")
        if (stats.isNotBlank()) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#00E5FF"); textSize = 40f; isFakeBoldText = true
            }
            canvas.drawText(stats, 64f, y, sp)
            y += 110f
        }

        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 42f }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F0B90B"); textSize = 38f; isFakeBoldText = true
        }
        y = section(canvas, "Đội hình", y, label)
        comp.board.sortedByDescending { it.champion.cost }.forEach { unit ->
            val c = unit.champion
            val p = Paint(body).apply {
                color = Color.parseColor(COST_COLORS[c.cost] ?: "#FFFFFF"); isFakeBoldText = unit.isCarry
            }
            val items = unit.items.size
            val suffix = if (items > 0) "  •  ${items} đồ" else ""
            canvas.drawText("${c.name(locale)}  (${c.cost} vàng)$suffix", 64f, y, p)
            y += 62f
            if (y > h - 320f) return@forEach
        }
        y += 24f
        if (comp.coreTraits.isNotEmpty()) {
            y = section(canvas, "Tộc/Hệ", y, label)
            y += wrap(canvas, comp.coreTraits.joinToString("  •  "), 64f, w - 128f, y, body, 58f)
            y += 24f
        }
        if (comp.augments.isNotEmpty()) {
            y = section(canvas, "Lõi gợi ý", y, label)
            y += wrap(canvas, comp.augments.joinToString("  •  "), 64f, w - 128f, y, body, 58f)
            y += 24f
        }
        if (comp.carouselPriority.isNotEmpty()) {
            y = section(canvas, "Vòng đi chợ", y, label)
            y += wrap(canvas, comp.carouselPriority.joinToString("  >  "), 64f, w - 128f, y, body, 58f)
        }
        val foot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#6B7280"); textSize = 30f }
        canvas.drawText("TFT Meta Companion", 64f, h - 48f, foot)
        return bmp
    }

    private fun fmt(v: Double): String = "%.1f".format(v)

    private fun section(canvas: Canvas, text: String, y: Float, paint: Paint): Float {
        canvas.drawText(text, 64f, y, paint)
        return y + 64f
    }

    private fun wrap(canvas: Canvas, text: String, x: Float, maxX: Float, y: Float, paint: Paint, lineHeight: Float): Float {
        var cy = y
        var lineStart = 0
        val words = text.split(" ")
        var built = StringBuilder()
        fun flush() {
            if (built.isNotEmpty()) canvas.drawText(built.toString().trim(), x, cy, paint)
            cy += lineHeight
            built = StringBuilder()
        }
        for (word in words) {
            val candidate = if (built.isEmpty()) word else "$built $word"
            if (x + paint.measureText(candidate) > maxX && built.isNotEmpty()) flush()
            if (built.isNotEmpty()) built.append(' ')
            built.append(word)
            lineStart++
        }
        flush()
        return cy - y
    }
}
