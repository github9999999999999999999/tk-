package com.bob.chengzi.ui.lianshi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

/**
 * 医书 PDF 单页缩放视图：铺满宽度显示，双指捏合 1x~4x 缩放，双击放大/还原，
 * 放大或页面高于可视区时可拖动查看。只负责位图显示与手势，不持有 PdfRenderer。
 */
class ZoomablePdfView(context: Context) : View(context) {

    private var bitmap: Bitmap? = null
    private var baseScale = 1f
    private var zoom = 1f
    private var tx = 0f
    private var ty = 0f
    private val drawMatrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val old = zoom
                val next = (old * detector.scaleFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
                if (next == old) return true
                zoomAround(detector.focusX, detector.focusY, old, next)
                return true
            }
        })

    private val gestureDetector = GestureDetector(context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (scaleDetector.isInProgress) return false
                tx -= distanceX
                ty -= distanceY
                clamp()
                invalidate()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val target = if (zoom > 1.05f) 1f else 2f
                zoomAround(e.x, e.y, zoom, target)
                return true
            }
        })

    init {
        isClickable = true
        isFocusable = true
    }

    /** 换页/首次显示：重置到适合宽度，释放上一页位图。 */
    fun setPageBitmap(bmp: Bitmap) {
        val old = bitmap
        bitmap = bmp
        baseScale = if (width > 0) width.toFloat() / bmp.width else 1f
        zoom = 1f
        tx = 0f
        ty = 0f
        clamp()
        invalidate()
        if (old != null && old !== bmp && !old.isRecycled) old.recycle()
    }

    fun release() {
        bitmap?.let { if (!it.isRecycled) it.recycle() }
        bitmap = null
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val b = bitmap ?: return
        baseScale = if (w > 0) w.toFloat() / b.width else 1f
        zoom = 1f
        tx = 0f
        ty = 0f
        clamp()
        invalidate()
    }

    private fun zoomAround(focusX: Float, focusY: Float, oldZoom: Float, newZoom: Float) {
        if (oldZoom <= 0f) return
        val factor = newZoom / oldZoom
        tx = focusX - (focusX - tx) * factor
        ty = focusY - (focusY - ty) * factor
        zoom = newZoom
        clamp()
        invalidate()
    }

    private fun clamp() {
        val b = bitmap ?: return
        val contentW = b.width * baseScale * zoom
        val contentH = b.height * baseScale * zoom
        val vw = width.toFloat()
        val vh = height.toFloat()
        tx = if (contentW <= vw) (vw - contentW) / 2f else tx.coerceIn(vw - contentW, 0f)
        ty = if (contentH <= vh) 0f else ty.coerceIn(vh - contentH, 0f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val b = bitmap ?: return
        drawMatrix.setScale(baseScale * zoom, baseScale * zoom)
        drawMatrix.postTranslate(tx, ty)
        canvas.drawBitmap(b, drawMatrix, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (bitmap == null) return false
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        return true
    }

    private companion object {
        const val MIN_ZOOM = 1f
        const val MAX_ZOOM = 4f
    }
}
