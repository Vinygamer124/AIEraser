package com.hiep.aieraser

import ai.onnxruntime.*
import android.graphics.*
import java.io.File
import java.net.URL
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.security.MessageDigest
import java.util.zip.ZipInputStream

enum class Model(val url: String) {
    MIGAN("https://huggingface.co/andraniksargsyan/migan/resolve/406830d0fa60666da0071c342ad2fbc8f30c5c64/migan_pipeline_v2.onnx"),
    // Trang model: huggingface.co/qualcomm/AOT-GAN (file nằm trên S3 của Qualcomm)
    AOTGAN("https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/aotgan/releases/v0.68.0/aotgan-onnx-float.zip")
}

private const val MIGAN_SHA = "6f1f3530a1a2324b19752018ce756088b07973cda8d7d890034ace5c8a48c40b"
private const val S = 512

class Inpainter(private val root: File) {
    private val env = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null
    private var current: Model? = null

    private fun fetch(m: Model, log: (String) -> Unit): File {
        val dir = File(root, m.name)
        val done = File(dir, ".ok")
        if (!done.exists()) {
            dir.deleteRecursively(); dir.mkdirs()
            log("Đang tải model ${m.name}…")
            val tmp = File(dir, "download")
            URL(m.url).openStream().use { i -> tmp.outputStream().use { i.copyTo(it) } }
            if (m == Model.MIGAN) {
                val sha = MessageDigest.getInstance("SHA-256").digest(tmp.readBytes())
                    .joinToString("") { "%02x".format(it) }
                check(sha == MIGAN_SHA) { "Sai SHA-256" }
                check(tmp.renameTo(File(dir, "model.onnx")))
            } else {
                ZipInputStream(tmp.inputStream()).use { z ->
                    generateSequence { z.nextEntry }.filter { !it.isDirectory }.forEach { e ->
                        // Bỏ đường dẫn con: chống zip-slip, giữ .onnx cạnh file .data
                        File(dir, File(e.name).name).outputStream().use { z.copyTo(it) }
                    }
                }
                tmp.delete()
            }
            done.createNewFile()
        }
        return dir.listFiles()!!.first { it.name.endsWith(".onnx") }
    }

    /** mask: cùng kích thước ảnh, pixel có alpha > 0 là vùng cần xoá */
    fun run(m: Model, src: Bitmap, mask: Bitmap, log: (String) -> Unit): Bitmap {
        if (current != m) {
            session?.close(); session = null; current = null
            session = env.createSession(fetch(m, log).absolutePath, OrtSession.SessionOptions())
            current = m
        }
        log("AI đang xử lý…")
        val w = src.width; val h = src.height
        val all = IntArray(w * h).also { mask.getPixels(it, 0, w, 0, 0, w, h) }
        val box = Rect(w, h, 0, 0)
        for (i in all.indices) if (all[i] ushr 24 > 0) {
            val x = i % w; val y = i / w
            box.left = minOf(box.left, x); box.top = minOf(box.top, y)
            box.right = maxOf(box.right, x + 1); box.bottom = maxOf(box.bottom, y + 1)
        }
        check(!box.isEmpty) { "Hãy tô lên vật thể trước" }

        // Cắt vùng vuông quanh mask để giữ độ nét
        val side = maxOf(box.width(), box.height()) * 2
        val cw = minOf(maxOf(side, S), w); val ch = minOf(maxOf(side, S), h)
        val l = (box.centerX() - cw / 2).coerceIn(0, w - cw)
        val t = (box.centerY() - ch / 2).coerceIn(0, h - ch)
        val img = Bitmap.createScaledBitmap(Bitmap.createBitmap(src, l, t, cw, ch), S, S, true)
        val msk = Bitmap.createScaledBitmap(Bitmap.createBitmap(mask, l, t, cw, ch), S, S, true)
        val px = IntArray(S * S).also { img.getPixels(it, 0, S, 0, 0, S, S) }
        val mp = IntArray(S * S).also { msk.getPixels(it, 0, S, 0, 0, S, S) }
        val out = if (m == Model.MIGAN) migan(px, mp) else aot(px, mp)

        val filled = Bitmap.createScaledBitmap(Bitmap.createBitmap(out, S, S, Bitmap.Config.ARGB_8888), cw, ch, true)
        val fp = IntArray(cw * ch).also { filled.getPixels(it, 0, cw, 0, 0, cw, ch) }
        val res = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
        for (y in 0 until ch) for (x in 0 until cw) {
            val i = (y + t) * w + x + l
            if (all[i] ushr 24 > 0) res[i] = fp[y * cw + x]
        }
        return Bitmap.createBitmap(res, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    // uint8; mask 0 = xoá, 255 = giữ
    private fun migan(px: IntArray, mp: IntArray): IntArray {
        val a = ByteBuffer.allocateDirect(3 * S * S)
        for (c in 0..2) for (p in px) a.put((p shr (16 - 8 * c)).toByte())
        a.rewind()
        val b = ByteBuffer.allocateDirect(S * S)
        for (p in mp) b.put(if (p ushr 24 > 0) 0.toByte() else 255.toByte())
        b.rewind()
        OnnxTensor.createTensor(env, a, longArrayOf(1, 3, 512, 512), OnnxJavaType.UINT8).use { i ->
            OnnxTensor.createTensor(env, b, longArrayOf(1, 1, 512, 512), OnnxJavaType.UINT8).use { k ->
                session!!.run(mapOf("image" to i, "mask" to k)).use { r ->
                    val o = (r[0] as OnnxTensor).byteBuffer
                    return IntArray(S * S) { n ->
                        fun v(c: Int) = o.get(c * S * S + n).toInt() and 255
                        Color.rgb(v(0), v(1), v(2))
                    }
                }
            }
        }
    }

    // float 0..1; mask 1 = xoá
    private fun aot(px: IntArray, mp: IntArray): IntArray {
        val a = FloatArray(3 * S * S) { n -> ((px[n % (S * S)] shr (16 - 8 * (n / (S * S)))) and 255) / 255f }
        val b = FloatArray(S * S) { if (mp[it] ushr 24 > 0) 1f else 0f }
        OnnxTensor.createTensor(env, FloatBuffer.wrap(a), longArrayOf(1, 3, 512, 512)).use { i ->
            OnnxTensor.createTensor(env, FloatBuffer.wrap(b), longArrayOf(1, 1, 512, 512)).use { k ->
                val inputs = session!!.inputNames.associateWith { if (it.contains("mask")) k else i }
                session!!.run(inputs).use { r ->
                    val o = (r[0] as OnnxTensor).floatBuffer
                    return IntArray(S * S) { n ->
                        fun v(c: Int) = (o.get(c * S * S + n) * 255).toInt().coerceIn(0, 255)
                        Color.rgb(v(0), v(1), v(2))
                    }
                }
            }
        }
    }
}
