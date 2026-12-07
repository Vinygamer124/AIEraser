package com.hiep.aieraser

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Color
import android.widget.ImageView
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

    private val sam by lazy { Sam(engine) }
    private var contestants = listOf<ModelSpec>()

    private val maskPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val img = paint.image
        if (uri != null && img != null) work {
            val src = decode(uri)
            val w = img.width; val h = img.height
            val px = IntArray(w * h)
            Bitmap.createScaledBitmap(src, w, h, false).getPixels(px, 0, w, 0, 0, w, h)
            for (i in px.indices) px[i] = if (Color.alpha(px[i]) > 127 && Color.green(px[i]) > 127) Color.RED else 0
            val m = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            runOnUiThread { paint.addMask(m); status.text = "Đã nạp mask (trắng = xoá)" }
        }
    }

    private val battlePicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        battle(uris.take(3))
    }

    private fun work(f: () -> Unit) {
        busy(true)
        thread {
            try { f() } catch (e: Throwable) {
                runOnUiThread { status.text = "Lỗi: ${e.message ?: e.javaClass.simpleName}" }
            }
            runOnUiThread { busy(false) }
        }
    }

    private fun chooseBattle() {
        if (paint.image == null) { status.text = "Hãy chọn ảnh và tạo mask trước"; return }
        val all = Models.builtIn
        val on = BooleanArray(all.size) { all[it] in contestants }
        MaterialAlertDialogBuilder(this)
            .setTitle("Chọn model (tải nếu chưa có)")
            .setMultiChoiceItems(all.map { it.label }.toTypedArray(), on) { _, i, c -> on[i] = c }
            .setPositiveButton("Chỉ ảnh này") { _, _ -> contestants = all.filterIndexed { i, _ -> on[i] }; battle(emptyList()) }
            .setNeutralButton("Thêm ảnh (≤3)") { _, _ -> contestants = all.filterIndexed { i, _ -> on[i] }; battlePicker.launch(arrayOf("image/*")) }
            .setNegativeButton("Huỷ", null)
            .show()
    }

    private fun battle(extra: List<Uri>) {
        val img = paint.image ?: return
        val mask = paint.mask ?: return
        if (contestants.size < 2) { status.text = "Chọn ít nhất 2 model"; return }
        work {
            val sheet = Battle.run(engine, contestants, listOf(img) + extra.map { decode(it) }, mask) { t -> runOnUiThread { status.text = t } }
            runOnUiThread {
                val view = ImageView(this).apply { setImageBitmap(sheet); adjustViewBounds = true }
                MaterialAlertDialogBuilder(this).setTitle("Kết quả Battle").setView(view)
                    .setPositiveButton("Lưu PNG") { _, _ -> save(sheet) }.setNegativeButton("Đóng", null).show()
                status.text = "Xong"
            }
        }
    }

    private fun decode(uri: Uri): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        d.isMutableRequired = true
        val scale = minOf(1f, 2048f / maxOf(info.size.width, info.size.height))
        d.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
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
        modes.addOnButtonCheckedListener { _, id, checked -> if (checked) { paint.panMode = id == R.id.btnMove; paint.tapMode = id == R.id.btnSam } }
        paint.onTap = { x, y ->
            paint.image?.let { img -> work {
                val m = sam.select(img, x, y) { t -> runOnUiThread { status.text = t } }
                runOnUiThread { paint.addMask(m); status.text = "Đã chọn. Chạm thêm hoặc bấm Xoá" }
            } }
        }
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
        bind(R.id.btnSave) { paint.image?.let { save(it) } }
        bind(R.id.btnUndo) { if (!paint.undo()) status.text = "Không còn gì để hoàn tác" }
        bind(R.id.btnMask) { if (paint.image != null) maskPicker.launch(arrayOf("image/*")) else status.text = "Hãy chọn ảnh trước" }
        bind(R.id.btnBattle) { chooseBattle() }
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
        if (m.url.isBlank() && m.kind != Kind.DIFFUSE) { status.text = "Chưa nhập URL model tuỳ chỉnh"; return }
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
            paint.set(decode(uri))
            status.text = "Tô lên vật thể rồi bấm Xoá. Chụm 2 ngón để zoom."
        } catch (e: Exception) {
            status.text = "Không mở được ảnh"
        }
    }

    private fun save(b: Bitmap) {
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "eraser_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return
        contentResolver.openOutputStream(uri)?.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        status.text = "Đã lưu vào thư viện"
    }
}
