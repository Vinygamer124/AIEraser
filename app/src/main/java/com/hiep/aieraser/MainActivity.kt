package com.hiep.aieraser

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.View
import android.widget.*
import kotlin.concurrent.thread

class PaintView(c: Context) : View(c) {
    var image: Bitmap? = null
    var mask: Bitmap? = null
    private val m = Matrix()
    private var last = PointF()
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.RED; strokeCap = Paint.Cap.ROUND
    }
    private val overlay = Paint().apply { alpha = 120 }

    fun set(b: Bitmap) {
        image = b; clear()
    }
    fun clear() {
        image?.let { mask = Bitmap.createBitmap(it.width, it.height, Bitmap.Config.ARGB_8888) }
        invalidate()
    }
    override fun onDraw(c: Canvas) {
        val b = image ?: return
        m.setRectToRect(RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()),
            RectF(0f, 0f, width.toFloat(), height.toFloat()), Matrix.ScaleToFit.CENTER)
        c.drawBitmap(b, m, null)
        c.drawBitmap(mask!!, m, overlay)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val k = mask ?: return false
        if (!isEnabled) return true
        val inv = Matrix().also { m.invert(it) }
        val p = floatArrayOf(e.x, e.y).also { inv.mapPoints(it) }
        if (e.action == MotionEvent.ACTION_DOWN) last = PointF(p[0], p[1])
        brush.strokeWidth = inv.mapRadius(48f)
        Canvas(k).drawLine(last.x, last.y, p[0], p[1], brush)
        last = PointF(p[0], p[1])
        invalidate()
        return true
    }
}

class MainActivity : Activity() {
    private lateinit var view: PaintView
    private lateinit var status: TextView
    private val engine by lazy { Inpainter(filesDir) }
    private val buttons = mutableListOf<Button>()

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        status = TextView(this).apply { text = "Chọn ảnh, tô lên vật thể, bấm Xoá"; setPadding(24, 24, 24, 24) }
        view = PaintView(this)
        val models = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("MI-GAN (cảnh vật)", "AOT-GAN (khuôn mặt)"))
        }
        val bar = LinearLayout(this)
        fun button(name: String, f: () -> Unit) = Button(this).apply {
            text = name; setOnClickListener { f() }
            buttons.add(this); bar.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
        }
        button("Ảnh") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*"), 1)
        }
        button("Bỏ tô") { view.clear() }
        button("Xoá") {
            val img = view.image ?: return@button
            val mask = view.mask!!
            val model = Model.values()[models.selectedItemPosition]
            busy(true)
            thread {
                try {
                    val out = engine.run(model, img, mask) { t -> runOnUiThread { status.text = t } }
                    runOnUiThread { view.set(out); status.text = "Xong" }
                } catch (e: Throwable) {
                    runOnUiThread { status.text = "Lỗi: ${e.message}" }
                }
                runOnUiThread { busy(false) }
            }
        }
        button("Lưu") { save() }
        root.addView(status)
        root.addView(models)
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bar)
        setContentView(root)
    }

    private fun busy(b: Boolean) {
        buttons.forEach { it.isEnabled = !b }
        view.isEnabled = !b
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        val uri = data?.data ?: return
        try {
            view.set(ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                d.isMutableRequired = true
                val scale = minOf(1f, 2048f / maxOf(info.size.width, info.size.height))
                d.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            })
        } catch (e: Exception) { status.text = "Không mở được ảnh" }
    }

    private fun save() {
        val b = view.image ?: return
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "eraser_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return
        contentResolver.openOutputStream(uri)?.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        status.text = "Đã lưu vào thư viện"
    }
}
