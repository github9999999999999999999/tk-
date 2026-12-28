package com.bob.chengzi.ui.lianshi

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils

/**
 * 把若干格（图 + 台词）拼成一页漫画：分格 + 粗边框 + 气泡/旁白框。纯 Canvas 绘制。
 * v2：气泡放在每一格顶部单独的文字带里，图片只画在文字带下面——对话框永远不压人物头脸。
 */
object LianshiComicRenderer {

    private const val PAGE_W = 1080
    private const val PAGE_H = 1560
    private const val MARGIN = 30
    private const val GUTTER = 18
    private const val BUBBLE_PAD_X = 24f
    private const val BUBBLE_PAD_Y = 14f
    private const val BAND_TOP = 8f
    private const val BAND_BOTTOM = 8f
    private const val MAX_BAND_RATIO = 0.42f

    fun renderPage(bitmaps: List<Bitmap?>, lines: List<String>): Bitmap {
        val page = Bitmap.createBitmap(PAGE_W, PAGE_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page)
        canvas.drawColor(Color.WHITE)
        val count = bitmaps.size
        if (count <= 0) return page
        val rows = LianshiVisualLogic.rowsForPage(count)
        val contentW = PAGE_W - MARGIN * 2
        val contentH = PAGE_H - MARGIN * 2
        val rowH = (contentH - (rows.size - 1) * GUTTER) / rows.size
        var y = MARGIN
        var idx = 0
        for (cols in rows) {
            val cellW = (contentW - (cols - 1) * GUTTER) / cols
            var x = MARGIN
            for (c in 0 until cols) {
                if (idx >= count) break
                val cell = RectF(x.toFloat(), y.toFloat(), (x + cellW).toFloat(), (y + rowH).toFloat())
                drawPanel(canvas, cell, bitmaps[idx], lines.getOrNull(idx).orEmpty())
                x += cellW + GUTTER
                idx++
            }
            y += rowH + GUTTER
        }
        return page
    }

    private data class Bubble(val layout: StaticLayout, val bw: Float, val bh: Float, val narration: Boolean)

    private fun textPaint(size: Float, color: Int): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }

    private fun buildLayout(text: String, size: Float, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, textPaint(size, Color.rgb(24, 20, 16)), width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.08f)
            .setMaxLines(4)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

    private fun buildBubble(raw: String, cell: RectF): Bubble? {
        val line = raw.trim()
        if (line.isEmpty()) return null
        val narration = line.startsWith("旁白") || line.startsWith("（") || line.startsWith("(") || line.startsWith("【")
        val maxW = cell.width() - 40f
        val maxH = cell.height() * 0.30f
        var size = 32f
        val maxTextW = (maxW - BUBBLE_PAD_X * 2).toInt().coerceAtLeast(20)
        var layout = buildLayout(line, size, maxTextW)
        while (layout.height + BUBBLE_PAD_Y * 2 > maxH && size > 18f) {
            size -= 3f
            layout = buildLayout(line, size, maxTextW)
        }
        var widest = 0f
        for (i in 0 until layout.lineCount) widest = maxOf(widest, layout.getLineWidth(i))
        val bw = minOf(maxW, widest + BUBBLE_PAD_X * 2)
        val bh = layout.height + BUBBLE_PAD_Y * 2
        return Bubble(layout, bw, bh, narration)
    }

    private fun drawPanel(canvas: Canvas, cell: RectF, bmp: Bitmap?, line: String) {
        val bubble = buildBubble(line, cell)
        // 顶部文字带：放得下气泡就留一条带；图片只画在带下面，绝不被压住
        val bandH = if (bubble == null) 0f
        else (BAND_TOP + bubble.bh + BAND_BOTTOM).coerceAtMost(cell.height() * MAX_BAND_RATIO)
        val imgCell = RectF(cell.left, cell.top + bandH, cell.right, cell.bottom)

        val save = canvas.save()
        canvas.clipRect(imgCell)
        if (bmp != null && bmp.width > 0 && bmp.height > 0) {
            val cellRatio = imgCell.width() / imgCell.height()
            val bmpRatio = bmp.width.toFloat() / bmp.height
            val src: Rect
            if (bmpRatio > cellRatio) {
                val w = (bmp.height * cellRatio).toInt().coerceAtLeast(1)
                val left = (bmp.width - w) / 2
                src = Rect(left, 0, left + w, bmp.height)
            } else {
                val h = (bmp.width / cellRatio).toInt().coerceAtLeast(1)
                val top = (bmp.height - h) / 2
                src = Rect(0, top, bmp.width, top + h)
            }
            canvas.drawBitmap(bmp, src, imgCell, Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawRect(imgCell, Paint().apply { color = Color.rgb(238, 234, 226) })
            val tp = textPaint(28f, Color.rgb(150, 140, 125))
            val txt = "（这一格还没出图）"
            val w = tp.measureText(txt)
            canvas.drawText(txt, imgCell.centerX() - w / 2f, imgCell.centerY() + 10f, tp)
        }
        canvas.restoreToCount(save)

        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = Color.rgb(28, 24, 20)
        }
        canvas.drawRect(cell, border)
        if (bubble != null) drawBubbleInBand(canvas, cell, bubble, bandH)
    }

    /** 气泡画在格子顶部文字带里（带内居中偏左），不进入下面的图片区域。 */
    private fun drawBubbleInBand(canvas: Canvas, cell: RectF, b: Bubble, bandH: Float) {
        val bw = minOf(b.bw, cell.width() - 40f)
        val bh = minOf(b.bh, (bandH - BAND_TOP - 2f).coerceAtLeast(1f))
        val left = cell.left + 20f
        val top = cell.top + BAND_TOP
        val rect = RectF(left, top, left + bw, top + bh)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(242, 255, 253, 247)
            style = Paint.Style.FILL
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(28, 24, 20)
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        if (b.narration) {
            canvas.drawRect(rect, fill)
            canvas.drawRect(rect, stroke)
        } else {
            canvas.drawRoundRect(rect, 22f, 22f, fill)
            canvas.drawRoundRect(rect, 22f, 22f, stroke)
        }
        canvas.save()
        canvas.clipRect(rect)
        canvas.translate(left + BUBBLE_PAD_X, top + BUBBLE_PAD_Y)
        b.layout.draw(canvas)
        canvas.restore()
    }
}
