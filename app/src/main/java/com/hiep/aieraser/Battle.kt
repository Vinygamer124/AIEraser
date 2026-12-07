package com.hiep.aieraser

import android.graphics.*

/** Bảng so sánh kiểu bài báo: mỗi hàng 1 ảnh, cột đầu là ảnh có mask, sau đó từng model. */
object Battle {
    private const val W = 512

    fun run(engine: Inpainter, models: List<ModelSpec>, images: List<Bitmap>, mask: Bitmap, log: (String) -> Unit): Bitmap {
        val heights = images.map { W * it.height / it.width }
        val sheet = Bitmap.createBitmap((models.size + 1) * (W + 4), heights.sum() + images.size * 4 + 64, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet).apply { drawColor(Color.WHITE) }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f; textAlign = Paint.Align.CENTER }
        val red = Paint().apply { color = Color.RED; style = Paint.Style.STROKE; strokeWidth = 3f }
        val times = Array(models.size) { mutableListOf<Long>() }
        val masks = images.map { Bitmap.createScaledBitmap(mask, it.width, it.height, false) }

        fun cell(b: Bitmap, over: Bitmap?, col: Int, y: Int, h: Int, zoom: Rect) {
            val x = col * (W + 4)
            val full = b.copy(Bitmap.Config.ARGB_8888, true)
            over?.let { Canvas(full).drawBitmap(it, 0f, 0f, Paint().apply { alpha = 140 }) }
            c.drawBitmap(full, null, Rect(x, y, x + W, y + h), Paint(Paint.FILTER_BITMAP_FLAG))
            val s = minOf(W, h) * 45 / 100
            val inset = Rect(x + W - s, y + h - s, x + W, y + h)
            c.drawBitmap(full, zoom, inset, Paint(Paint.FILTER_BITMAP_FLAG))
            c.drawRect(inset, red)
        }

        // Chạy theo model để mỗi model chỉ nạp 1 lần
        var y = 0
        val zooms = images.indices.map { r ->
            val img = images[r]; val m = masks[r]
            var l = img.width; var t = img.height; var rr = 0; var bb = 0
            val p = IntArray(img.width * img.height).also { m.getPixels(it, 0, img.width, 0, 0, img.width, img.height) }
            for (i in p.indices) if (p[i] ushr 24 > 0) {
                l = minOf(l, i % img.width); rr = maxOf(rr, i % img.width)
                t = minOf(t, i / img.width); bb = maxOf(bb, i / img.width)
            }
            check(rr >= l) { "Mask trống" }
            val s = (maxOf(rr - l, bb - t) * 5 / 4).coerceIn(32, minOf(img.width, img.height))
            val zx = ((l + rr - s) / 2).coerceIn(0, img.width - s); val zy = ((t + bb - s) / 2).coerceIn(0, img.height - s)
            val z = Rect(zx, zy, zx + s, zy + s)
            cell(img, m, 0, y, heights[r], z); y += heights[r] + 4
            z
        }
        models.forEachIndexed { k, spec ->
            var top = 0
            images.indices.forEach { r ->
                try {
                    var start = 0L
                    val out = engine.run(spec, images[r], masks[r]) { s ->
                        if (s.startsWith("AI đang")) start = System.currentTimeMillis()
                        log("[${k + 1}/${models.size}] ${spec.label} · ảnh ${r + 1}: $s")
                    }
                    times[k].add(System.currentTimeMillis() - start)
                    cell(out, null, k + 1, top, heights[r], zooms[r])
                } catch (e: Throwable) {
                    c.drawText("Lỗi: ${e.message?.take(30)}", (k + 1) * (W + 4) + W / 2f, top + heights[r] / 2f, text)
                }
                top += heights[r] + 4
            }
        }
        c.drawText("Ảnh + mask", W / 2f, y + 40f, text)
        models.forEachIndexed { k, m ->
            val ms = if (times[k].isEmpty()) "lỗi" else "${times[k].average().toLong()} ms"
            c.drawText("${m.label.substringBefore(" ·")} ($ms)", (k + 1) * (W + 4) + W / 2f, y + 40f, text)
        }
        return sheet
    }
}
