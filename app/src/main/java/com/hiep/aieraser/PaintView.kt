package com.hiep.aieraser

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

/**
 * Vẽ mask lên ảnh. 1 ngón = tô (hoặc kéo ảnh nếu panMode), 2 ngón = zoom + kéo.
 * Cỡ cọ tính theo dp trên màn hình, nên zoom càng sâu thì cọ càng mịn trên ảnh.
 */
class PaintView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    var image: Bitmap? = null
        private set
    var mask: Bitmap? = null
        private set

    /** Đường kính cọ (dp trên màn hình) */
    var brushDp = 40f
    var panMode = false
    var onZoomChanged: ((Float) -> Unit)? = null

    var onTap: ((Float, Float) -> Unit)? = null
    var tapMode = false
    private val history = ArrayDeque<Pair<Bitmap, Bitmap>>()

    private fun snapshot() {
        val i = image ?: return
        val m = mask ?: return
        history.addLast(i to m.copy(Bitmap.Config.ARGB_8888, true))
        if (history.size > 8) history.removeFirst()
    }

    fun undo(): Boolean {
        val (i, m) = history.removeLastOrNull() ?: return false
        image = i; mask = m; maskCanvas = Canvas(m); invalidate()
        return true
    }

    fun addMask(m: Bitmap) { snapshot(); maskCanvas?.drawBitmap(m, 0f, 0f, null); invalidate() }

    private val dens = resources.displayMetrics.density
    private val base = Matrix()
    private val user = Matrix()
    private val total = Matrix()
    private val inv = Matrix()
    private val tmp = RectF()
    private var zoom = 1f
    private val maxZoom = 12f

    private var maskCanvas: Canvas? = null
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.RED; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val overlay = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 120 }
    private val ringW = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2.5f * dens; color = Color.WHITE
    }
    private val ringB = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1f * dens; color = Color.BLACK
    }

    private var painting = false
    private var pendingDot = false // chấm đầu tiên chỉ vẽ khi chắc chắn là 1 ngón (tránh chấm thừa lúc chụm zoom)
    private var panning = false
    private var last = PointF()
    private var hover: PointF? = null
    private var preview = false
    private val hidePreview = Runnable { preview = false; invalidate() }
    private var fx = 0f
    private var fy = 0f

    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean {
            fx = d.focusX; fy = d.focusY
            return true
        }

        override fun onScale(d: ScaleGestureDetector): Boolean {
            val nz = (zoom * d.scaleFactor).coerceIn(1f, maxZoom)
            val f = nz / zoom
            zoom = nz
            user.postTranslate(d.focusX - fx, d.focusY - fy)
            fx = d.focusX; fy = d.focusY
            user.postScale(f, f, d.focusX, d.focusY)
            onZoomChanged?.invoke(zoom)
            invalidate()
            return true
        }
    })

    /** Đặt ảnh mới (xoá mask). resetView = false giữ nguyên zoom/vị trí, dùng cho kết quả sau khi xoá. */
    fun set(b: Bitmap, resetView: Boolean = true) {
        if (resetView) history.clear() else snapshot()
        image = b
        newMask()
        if (resetView) fit()
    }

    fun clearMask() { snapshot(); newMask() }

    private fun newMask() {
        image?.let {
            val m = Bitmap.createBitmap(it.width, it.height, Bitmap.Config.ARGB_8888)
            mask = m; maskCanvas = Canvas(m)
        }
        invalidate()
    }

    fun fit() {
        user.reset(); zoom = 1f
        onZoomChanged?.invoke(zoom)
        invalidate()
    }

    /** Hiện vòng tròn cọ giữa khung trong chốc lát (khi kéo thanh trượt) */
    fun flashBrush() {
        preview = true
        removeCallbacks(hidePreview)
        postDelayed(hidePreview, 900)
        invalidate()
    }

    private fun refresh(): Boolean {
        val b = image ?: return false
        if (width == 0 || height == 0) return false
        base.setRectToRect(
            RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()),
            RectF(0f, 0f, width.toFloat(), height.toFloat()), Matrix.ScaleToFit.CENTER
        )
        // Giữ ảnh không trôi ra khỏi khung
        total.set(base); total.postConcat(user)
        tmp.set(0f, 0f, b.width.toFloat(), b.height.toFloat()); total.mapRect(tmp)
        var dx = 0f; var dy = 0f
        if (tmp.width() <= width) dx = width / 2f - tmp.centerX()
        else if (tmp.left > 0) dx = -tmp.left else if (tmp.right < width) dx = width - tmp.right
        if (tmp.height() <= height) dy = height / 2f - tmp.centerY()
        else if (tmp.top > 0) dy = -tmp.top else if (tmp.bottom < height) dy = height - tmp.bottom
        if (dx != 0f || dy != 0f) { user.postTranslate(dx, dy); total.set(base); total.postConcat(user) }
        total.invert(inv)
        return true
    }

    override fun onDraw(c: Canvas) {
        val b = image
        if (b != null && refresh()) {
            c.drawBitmap(b, total, bmpPaint)
            mask?.let { c.drawBitmap(it, total, overlay) }
        }
        val r = brushDp * dens / 2f
        val h = hover
        val cx = h?.x ?: if (preview) width / 2f else return
        val cy = h?.y ?: height / 2f
        c.drawCircle(cx, cy, r, ringW)
        c.drawCircle(cx, cy, r, ringB)
    }

    private fun stroke(x: Float, y: Float, from: PointF?) {
        val k = maskCanvas ?: return
        val p = floatArrayOf(x, y).also { inv.mapPoints(it) }
        val rad = inv.mapRadius(brushDp * dens / 2f)
        if (from == null) {
            k.drawCircle(p[0], p[1], rad, dot)
        } else {
            line.strokeWidth = rad * 2
            k.drawLine(from.x, from.y, p[0], p[1], line)
        }
        last = PointF(p[0], p[1])
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (image == null || !isEnabled) return true
        scaler.onTouchEvent(e)
        if (e.pointerCount > 1 || scaler.isInProgress) {
            painting = false; pendingDot = false; panning = false; hover = null
            invalidate()
            return true
        }
        refresh()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!panMode && !tapMode) snapshot()
                if (panMode) { panning = true; last = PointF(e.x, e.y) }
                else if (tapMode) { last = PointF(e.x, e.y) }
                else { painting = true; pendingDot = true; hover = PointF(e.x, e.y); last = PointF(e.x, e.y) }
            }
            MotionEvent.ACTION_MOVE -> {
                if (panning) {
                    user.postTranslate(e.x - last.x, e.y - last.y)
                    last = PointF(e.x, e.y)
                } else if (painting) {
                    hover = PointF(e.x, e.y)
                    if (pendingDot) { pendingDot = false; stroke(last.x, last.y, null) }
                    // sau chấm đầu, last là toạ độ ảnh
                    stroke(e.x, e.y, last)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (pendingDot && painting && e.actionMasked == MotionEvent.ACTION_UP) stroke(e.x, e.y, null)
                if (tapMode && !panMode && e.actionMasked == MotionEvent.ACTION_UP &&
                    kotlin.math.hypot(e.x - last.x, e.y - last.y) < 12 * dens) {
                    val p = floatArrayOf(e.x, e.y).also { inv.mapPoints(it) }
                    val i = image!!
                    if (p[0] >= 0 && p[1] >= 0 && p[0] < i.width && p[1] < i.height) onTap?.invoke(p[0], p[1])
                }
                painting = false; pendingDot = false; panning = false; hover = null
            }
        }
        invalidate()
        return true
    }
}
