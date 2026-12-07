package com.hiep.aieraser

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private lateinit var paint: PaintView
    private lateinit var status: TextView
    private lateinit var progress: LinearProgressIndicator
    private lateinit var dropdown: AutoCompleteTextView
    private lateinit var modelLayout: TextInputLayout
    private lateinit var slider: Slider
    private lateinit var modes: MaterialButtonToggleGroup
    private val buttons = mutableListOf<Button>()
    private val engine by lazy { Inpainter(filesDir) }
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val labels = Models.builtIn.map { it.label } + Models.CUSTOM_LABEL
    private var selected = 0

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) load(uri)
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContentView(R.layout.activity_main)
        val root = findViewById<android.view.View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            ins
        }

        paint = findViewById(R.id.paint)
        status = findViewById(R.id.status)
        progress = findViewById(R.id.progress)
        dropdown = findViewById(R.id.modelDropdown)
        modelLayout = findViewById(R.id.modelLayout)
        slider = findViewById(R.id.brushSlider)
        modes = findViewById(R.id.modeGroup)
        val zoomChip = findViewById<Chip>(R.id.zoomChip)

        // --- Model ---
        selected = prefs.getInt("model", 0).coerceIn(0, labels.size - 1)
        dropdown.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, labels))
        showModel()
        dropdown.setOnItemClickListener { _, _, pos, _ ->
            if (pos == labels.size - 1) askCustomUrl(pos) else { selected = pos; prefs.edit().putInt("model", pos).apply(); showModel() }
        }

        // --- Cọ + zoom ---
        paint.brushDp = slider.value
        slider.addOnChangeListener { _, v, _ -> paint.brushDp = v; paint.flashBrush() }
        modes.check(R.id.btnDraw)
        modes.addOnButtonCheckedListener { _, id, checked -> if (checked) paint.panMode = id == R.id.btnMove }
        paint.onZoomChanged = { z -> zoomChip.text = "${(z * 100).toInt()}%" }
        zoomChip.setOnClickListener { paint.fit() }
        findViewById<Button>(R.id.btnFit).setOnClickListener { paint.fit() }

        // --- Nút chính ---
        fun bind(id: Int, f: () -> Unit) = findViewById<Button>(id).also { b ->
            b.setOnClickListener { f() }; buttons.add(b)
        }
        bind(R.id.btnPick) { picker.launch(arrayOf("image/*")) }
        bind(R.id.btnClear) { paint.clearMask() }
        bind(R.id.btnErase) { erase() }
        bind(R.id.btnSave) { save() }
        buttons.add(findViewById(R.id.btnFit))
    }

    private fun spec(): ModelSpec =
        if (selected < Models.builtIn.size) Models.builtIn[selected]
        else Models.custom(prefs.getString("customUrl", "") ?: "")

    private fun showModel() {
        dropdown.setText(labels[selected], false)
        modelLayout.helperText = spec().note
    }

    private fun askCustomUrl(pos: Int) {
        val input = TextInputEditText(this).apply {
            hint = "https://…/model.onnx"
            setText(prefs.getString("customUrl", ""))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Model tuỳ chỉnh")
            .setMessage("Dán URL https tới file .onnx (hoặc .zip chứa .onnx). Model cần 2 input: ảnh và mask (mask 1 = vùng xoá).")
            .setView(input)
            .setPositiveButton("Dùng") { _, _ ->
                val u = input.text?.toString()?.trim().orEmpty()
                if (u.startsWith("https://")) {
                    prefs.edit().putString("customUrl", u).putInt("model", pos).apply()
                    selected = pos
                } else status.text = "URL phải bắt đầu bằng https://"
                showModel()
            }
            .setNegativeButton("Huỷ") { _, _ -> showModel() }
            .setOnCancelListener { showModel() }
            .show()
    }

    private fun erase() {
        val img = paint.image ?: run { status.text = "Hãy chọn ảnh trước"; return }
        val mask = paint.mask ?: return
        val m = spec()
        if (m.url.isBlank()) { status.text = "Chưa nhập URL model tuỳ chỉnh"; return }
        busy(true)
        thread {
            try {
                val out = engine.run(m, img, mask) { t -> runOnUiThread { status.text = t } }
                runOnUiThread { paint.set(out, resetView = false); status.text = "Xong" }
            } catch (e: Throwable) {
                runOnUiThread { status.text = "Lỗi: ${e.message ?: e.javaClass.simpleName}" }
            }
            runOnUiThread { busy(false) }
        }
    }

    private fun busy(b: Boolean) {
        buttons.forEach { it.isEnabled = !b }
        dropdown.isEnabled = !b
        modelLayout.isEnabled = !b
        slider.isEnabled = !b
        for (i in 0 until modes.childCount) modes.getChildAt(i).isEnabled = !b
        paint.isEnabled = !b
        progress.visibility = if (b) android.view.View.VISIBLE else android.view.View.INVISIBLE
    }

    private fun load(uri: Uri) {
        try {
            paint.set(ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                d.isMutableRequired = true
                val scale = minOf(1f, 2048f / maxOf(info.size.width, info.size.height))
                d.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            })
            status.text = "Tô lên vật thể rồi bấm Xoá. Chụm 2 ngón để zoom."
        } catch (e: Exception) {
            status.text = "Không mở được ảnh"
        }
    }

    private fun save() {
        val b = paint.image ?: return
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "eraser_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return
        contentResolver.openOutputStream(uri)?.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        status.text = "Đã lưu vào thư viện"
    }
}
