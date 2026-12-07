package com.hiep.aieraser

import ai.onnxruntime.*
import android.graphics.*
import android.util.Half
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** MIGAN: pipeline uint8, mask 0 = xoá. GENERIC: 2 input (ảnh, mask), tự nhận dạng dtype/layout/khoảng giá trị.
 *  FOURCH: 1 input [1,4,H,W] = RGB 0..1 (vùng xoá để 0) + kênh mask 1 = xoá; float32 hoặc float16. */
enum class Kind { MIGAN, GENERIC, FOURCH, DIFFUSE }

data class ModelSpec(
    val id: String,
    val label: String,
    val note: String,
    val url: String,
    val kind: Kind = Kind.GENERIC,
    val sha256: String? = null,
    val zip: Boolean = false,
    val disableQdq: Boolean = false,
)

object Models {
    val builtIn = listOf(
        ModelSpec(
            id = "LAMA_FP32", label = "LaMa fp32 · 208 MB",
            note = "Chất lượng cao, vật thể lớn / nền phức tạp (Apache-2.0)",
            url = "https://huggingface.co/Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx",
        ),
        ModelSpec(
            id = "LAMA_INT8", label = "LaMa int8 nhẹ · 37 MB",
            note = "Bản LaMa lượng tử hoá, tải nhanh, ít RAM (Apache-2.0)",
            url = "https://huggingface.co/othytenk/lama-int4-int8/resolve/main/lama_int4_int8_r4.onnx",
            sha256 = "4e3b78a253eb4abf21896811c928ffa91214b916e5d6ced24cecdd7999b4aaa1",
            disableQdq = true,
        ),
        ModelSpec(
            id = "LAMA_DILATED", label = "LaMa-Dilated · 174 MB",
            note = "Qualcomm AI Hub, biến thể LaMa tích chập giãn (Apache-2.0)",
            url = "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/lama_dilated/releases/v0.63.0/lama_dilated-onnx-float.zip",
            zip = true,
        ),
        ModelSpec(
            id = "LAMA_OPENCV", label = "LaMa OpenCV · 93 MB",
            note = "Bản LaMa của OpenCV Zoo (Apache-2.0), nhẹ hơn fp32; chưa kiểm thử trên thiết bị, tự nhận dạng input/output",
            url = "https://huggingface.co/opencv/inpainting_lama/resolve/main/inpainting_lama_2025jan.onnx",
            sha256 = "7df918ac3921d3daf0aae1d219776cf0dc4e4935f035af81841b40adcf74fdf2",
        ),
        ModelSpec(
            id = "HAYAI_NANO", label = "Hayai Nano · 9 MB",
            note = "Siêu nhẹ (1,8 triệu tham số), rất nhanh; hợp xoá chữ/watermark/nét nhỏ, kém với vật thể lớn (Apache-2.0)",
            url = "https://huggingface.co/JustANormalTinkerer/hayai-inpaint-nano/resolve/main/hayai_inpaint_nano_512.onnx",
        ),
        ModelSpec(
            id = "LAMA_FP16W", label = "LaMa fp16 nhẹ · 106 MB",
            note = "LaMa lưu trọng số fp16 (nửa dung lượng), tính toán vẫn fp32, sai khác gần như không thấy (Apache-2.0)",
            url = "https://huggingface.co/HiggityPiggity/lama-onnx-fp16/resolve/main/lama_fp16w.onnx",
            sha256 = "e631637d760e3fa708c059ebc304c66a4867f00ad0891cf4fc0849966a42ecab",
        ),
        ModelSpec(
            id = "LAMA_FP16W_AGIT", label = "LaMa fp16 nhẹ 2 · 103 MB",
            note = "LaMa fp16 trọng số, ghép sẵn mask trong đồ thị, kích thước động (Apache-2.0)",
            url = "https://huggingface.co/AUXOUT-TEAM/agit-lama-inpainting/resolve/main/lama_fp16w.onnx",
            sha256 = "3000bc2ada170e1a4dc5b1926c9a7cefc3bf66892069cbf7e2a2736cb3ccf84a",
        ),
        ModelSpec(
            id = "LAMA_FP16_IPSILON", label = "LaMa fp16 nhẹ 3 · 106 MB",
            note = "LaMa fp16 trọng số của ipsilondev; session nạp hơi lâu (Apache-2.0)",
            url = "https://huggingface.co/ipsilondev/lama-onnx/resolve/main/lama_fp16.onnx",
        ),
        ModelSpec(
            id = "LAMA512_FP16", label = "LaMa 512 fp16 · 107 MB",
            note = "Tính toán fp16 thật, input 4 kênh. Thử nghiệm: chưa kiểm thử trên máy (Apache-2.0)",
            url = "https://huggingface.co/g-ronimo/lama/resolve/main/lama_512_fp16.onnx",
            kind = Kind.FOURCH,
        ),
        ModelSpec(
            id = "LAMA512_INT8", label = "LaMa 512 int8 · 62 MB",
            note = "Trọng số int8, nhỏ nhất trong nhóm 512. Thử nghiệm: chất lượng có thể giảm (Apache-2.0)",
            url = "https://huggingface.co/g-ronimo/lama/resolve/main/lama_512_int8.onnx",
            kind = Kind.FOURCH,
        ),
        ModelSpec(
            id = "MIGAN", label = "MI-GAN 512 · cảnh vật",
            note = "Nhỏ, nhanh, hợp ảnh phong cảnh (MIT)",
            url = "https://huggingface.co/andraniksargsyan/migan/resolve/406830d0fa60666da0071c342ad2fbc8f30c5c64/migan_pipeline_v2.onnx",
            kind = Kind.MIGAN,
            sha256 = "6f1f3530a1a2324b19752018ce756088b07973cda8d7d890034ace5c8a48c40b",
        ),
        ModelSpec("DIFFUSE", "Khuếch tán · không AI", "Không cần tải, chỉ hợp nét nhỏ; làm mốc so sánh", "", Kind.DIFFUSE),
        // Trang model: huggingface.co/qualcomm/AOT-GAN (file nằm trên S3 của Qualcomm)
        ModelSpec(
            id = "AOTGAN", label = "AOT-GAN · khuôn mặt",
            note = "Checkpoint CelebA-HQ, hợp ảnh chân dung (dữ liệu phi thương mại)",
            url = "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/aotgan/releases/v0.68.0/aotgan-onnx-float.zip",
            zip = true,
        ),
    )

    const val CUSTOM_LABEL = "Tuỳ chỉnh (nhập URL .onnx / .zip)"

    fun custom(url: String) = ModelSpec(
        id = "custom", label = CUSTOM_LABEL,
        note = "Model LaMa-style: input image (0–1) + mask (1 = xoá). Tự nhận dạng kích thước.",
        url = url, zip = url.substringBefore('?').endsWith(".zip", ignoreCase = true),
    )
}

private const val S = 512

class Inpainter(private val root: File) {
    private val env = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null
    private var current: ModelSpec? = null
    private var io: Io? = null

    private class Io(
        val imgName: String, val maskName: String,
        val nhwc: Boolean, val n: Int, val u8: Boolean,
        val half: Boolean = false,
    )

    private fun download(m: ModelSpec, out: File, log: (String) -> Unit) {
        check(m.url.startsWith("https://")) { "Chỉ hỗ trợ URL https" }
        val c = URL(m.url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 60_000; c.instanceFollowRedirects = true
        check(c.responseCode in 200..299) { "Tải model lỗi HTTP ${c.responseCode}" }
        val total = c.contentLengthLong
        val md = m.sha256?.let { MessageDigest.getInstance("SHA-256") }
        c.inputStream.use { ins ->
            out.outputStream().use { os ->
                val buf = ByteArray(1 shl 16)
                var got = 0L; var lastPct = -2
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    os.write(buf, 0, n); md?.update(buf, 0, n); got += n
                    val pct = if (total > 0) (got * 100 / total).toInt() else -1
                    if (pct != lastPct) {
                        lastPct = pct
                        log("Đang tải ${m.label}… " + if (pct >= 0) "$pct%" else "${got shr 20} MB")
                    }
                }
            }
        }
        if (md != null) {
            val sha = md.digest().joinToString("") { "%02x".format(it) }
            check(sha == m.sha256) { "Sai SHA-256, file tải về bị lỗi" }
        }
    }

    internal fun fetch(m: ModelSpec, log: (String) -> Unit): File {
        val dir = File(root, m.id)
        val done = File(dir, ".ok")
        val urlFile = File(dir, ".url")
        // Model tuỳ chỉnh: đổi URL thì tải lại
        val valid = done.exists() && (m.id != "custom" || (urlFile.exists() && urlFile.readText() == m.url))
        if (!valid) {
            dir.deleteRecursively(); dir.mkdirs()
            val tmp = File(dir, "download.part")
            download(m, tmp, log)
            if (m.zip) {
                ZipInputStream(tmp.inputStream()).use { z ->
                    generateSequence { z.nextEntry }.filter { !it.isDirectory }.forEach { e ->
                        // Bỏ đường dẫn con: chống zip-slip, giữ .onnx cạnh file .data
                        File(dir, File(e.name).name).outputStream().use { z.copyTo(it) }
                    }
                }
                tmp.delete()
            } else {
                check(tmp.renameTo(File(dir, "model.onnx")))
            }
            if (m.id == "custom") urlFile.writeText(m.url)
            done.createNewFile()
        }
        return dir.listFiles()!!.firstOrNull { it.name.endsWith(".onnx") }
            ?: error("Không thấy file .onnx trong model")
    }

    private fun probeFour(s: OrtSession): Io {
        val name = s.inputNames.first()
        val ti = s.inputInfo[name]!!.info as TensorInfo
        check(ti.type == OnnxJavaType.FLOAT || ti.type == OnnxJavaType.FLOAT16) { "Kiểu dữ liệu input không hỗ trợ: ${ti.type}" }
        check(ti.shape.size == 4 && ti.shape[1] == 4L) { "Input không phải [1,4,H,W]: ${ti.shape.toList()}" }
        val d = ti.shape[2]
        return Io(name, name, false, if (d > 0) d.toInt() else S, false, ti.type == OnnxJavaType.FLOAT16)
    }

    private fun probe(s: OrtSession): Io {
        val names = s.inputNames.toList()
        check(names.size >= 2) { "Model cần 2 input (ảnh, mask)" }
        val maskName = names.firstOrNull { it.contains("mask", true) } ?: names.last()
        val imgName = names.first { it != maskName }
        val ti = s.inputInfo[imgName]!!.info as TensorInfo
        val sh = ti.shape
        val nhwc = sh.size == 4 && sh[3] == 3L && sh[1] != 3L
        val d = if (sh.size == 4) (if (nhwc) sh[1] else sh[2]) else 0L
        check(ti.type == OnnxJavaType.FLOAT || ti.type == OnnxJavaType.UINT8) { "Kiểu dữ liệu input không hỗ trợ: ${ti.type}" }
        return Io(imgName, maskName, nhwc, if (d > 0) d.toInt() else S, ti.type == OnnxJavaType.UINT8)
    }

    /** mask: cùng kích thước ảnh, pixel có alpha > 0 là vùng cần xoá */
    fun run(m: ModelSpec, src: Bitmap, mask: Bitmap, log: (String) -> Unit): Bitmap {
        if (current != m && m.kind != Kind.DIFFUSE) {
            session?.close(); session = null; current = null; io = null
            val file = fetch(m, log)
            log("Đang nạp model…")
            val s = OrtSession.SessionOptions().use { o ->
                o.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 6))
                if (m.disableQdq) o.addConfigEntry("session.disable_quant_qdq", "1")
                env.createSession(file.absolutePath, o)
            }
            session = s
            io = when (m.kind) { Kind.GENERIC -> probe(s); Kind.FOURCH -> probeFour(s); else -> null }
            current = m
        }
        log("AI đang xử lý…")
        val n = io?.n ?: S
        val w = src.width; val h = src.height
        val all = IntArray(w * h).also { mask.getPixels(it, 0, w, 0, 0, w, h) }
        val box = Rect(w, h, 0, 0)
        for (i in all.indices) if (all[i] ushr 24 > 0) {
            val x = i % w; val y = i / w
            box.left = minOf(box.left, x); box.top = minOf(box.top, y)
            box.right = maxOf(box.right, x + 1); box.bottom = maxOf(box.bottom, y + 1)
        }
        check(!box.isEmpty) { "Hãy tô lên vật thể trước" }

        // Cắt vùng quanh mask để giữ độ nét
        val side = maxOf(box.width(), box.height()) * 2
        val cw = minOf(maxOf(side, n), w); val ch = minOf(maxOf(side, n), h)
        val l = (box.centerX() - cw / 2).coerceIn(0, w - cw)
        val t = (box.centerY() - ch / 2).coerceIn(0, h - ch)
        val img = Bitmap.createScaledBitmap(Bitmap.createBitmap(src, l, t, cw, ch), n, n, true)
        val msk = Bitmap.createScaledBitmap(Bitmap.createBitmap(mask, l, t, cw, ch), n, n, true)
        val px = IntArray(n * n).also { img.getPixels(it, 0, n, 0, 0, n, n) }
        val mp = IntArray(n * n).also { msk.getPixels(it, 0, n, 0, 0, n, n) }
        val out = when (m.kind) { Kind.DIFFUSE -> diffuse(px, mp, n); Kind.MIGAN -> migan(px, mp); Kind.FOURCH -> fourch(io!!, px, mp); else -> generic(io!!, px, mp) }

        val filled = Bitmap.createScaledBitmap(Bitmap.createBitmap(out, n, n, Bitmap.Config.ARGB_8888), cw, ch, true)
        val fp = IntArray(cw * ch).also { filled.getPixels(it, 0, cw, 0, 0, cw, ch) }
        val res = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
        for (y in 0 until ch) for (x in 0 until cw) {
            val i = (y + t) * w + x + l
            if (all[i] ushr 24 > 0) res[i] = fp[y * cw + x]
        }
        return Bitmap.createBitmap(res, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    /** Lan màu từ viền vào lỗ (Gauss-Seidel) */
    private fun diffuse(px: IntArray, mp: IntArray, n: Int): IntArray {
        val hole = IntArray(n * n).indices.filter { mp[it] ushr 24 > 0 }.toIntArray()
        val v = Array(3) { c -> FloatArray(n * n) { if (mp[it] ushr 24 > 0) 128f else chan(px[it], c).toFloat() } }
        for (k in 0 until 600) for (j in hole.indices) {
            val i = hole[if (k % 2 == 0) j else hole.size - 1 - j]
            val x = i % n; val y = i / n
            for (a in v) a[i] = (a[if (x > 0) i - 1 else i] + a[if (x < n - 1) i + 1 else i] +
                a[if (y > 0) i - n else i] + a[if (y < n - 1) i + n else i]) / 4f
        }
        return IntArray(n * n) { Color.rgb(v[0][it].toInt(), v[1][it].toInt(), v[2][it].toInt()) }
    }

    private fun chan(p: Int, c: Int) = (p shr (16 - 8 * c)) and 255

    private fun floatBuf(n: Int) = ByteBuffer.allocateDirect(4 * n).order(ByteOrder.nativeOrder()).asFloatBuffer()

    // uint8; mask 0 = xoá, 255 = giữ
    private fun migan(px: IntArray, mp: IntArray): IntArray {
        val a = ByteBuffer.allocateDirect(3 * S * S)
        for (c in 0..2) for (p in px) a.put(chan(p, c).toByte())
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

    private fun readTensor(t: OnnxTensor, ti: TensorInfo, v: FloatArray) {
        when (ti.type) {
            OnnxJavaType.FLOAT -> { val fb = t.floatBuffer; for (q in v.indices) v[q] = fb.get(q) }
            OnnxJavaType.FLOAT16 -> {
                val sb = t.byteBuffer.order(ByteOrder.nativeOrder()).asShortBuffer()
                for (q in v.indices) v[q] = Half.toFloat(sb.get(q))
            }
            OnnxJavaType.UINT8 -> { val bb = t.byteBuffer; for (q in v.indices) v[q] = (bb.get(q).toInt() and 255).toFloat() }
            else -> error("Kiểu output không hỗ trợ: ${ti.type}")
        }
    }

    // Input 4 kênh [1,4,H,W]: RGB 0..1 (vùng xoá = 0) + mask (1 = xoá). Output RGB 0..1.
    private fun fourch(io: Io, px: IntArray, mp: IntArray): IntArray {
        val n = io.n; val nn = n * n; val ln = n.toLong()
        val v = FloatArray(4 * nn)
        for (i in 0 until nn) {
            val hole = mp[i] ushr 24 > 0
            for (c in 0..2) v[c * nn + i] = if (hole) 0f else chan(px[i], c) / 255f
            v[3 * nn + i] = if (hole) 1f else 0f
        }
        val shape = longArrayOf(1, 4, ln, ln)
        val tensor = if (io.half) {
            val bb = ByteBuffer.allocateDirect(2 * v.size).order(ByteOrder.nativeOrder())
            for (f in v) bb.putShort(Half.toHalf(f))
            bb.rewind()
            OnnxTensor.createTensor(env, bb, shape, OnnxJavaType.FLOAT16)
        } else {
            val fb = floatBuf(v.size)
            fb.put(v); fb.rewind()
            OnnxTensor.createTensor(env, fb, shape)
        }
        tensor.use { i ->
            session!!.run(mapOf(io.imgName to i)).use { r ->
                val t = r[0] as OnnxTensor
                val ti = t.info as TensorInfo
                check(ti.numElements == 3L * nn) { "Output model có kích thước lạ: ${ti.shape.toList()}" }
                val o = FloatArray(3 * nn)
                readTensor(t, ti, o)
                val scale = if (o.max() <= 2f) 255f else 1f
                return IntArray(nn) { p ->
                    fun c(ch: Int) = (o[ch * nn + p] * scale + 0.5f).toInt().coerceIn(0, 255)
                    Color.rgb(c(0), c(1), c(2))
                }
            }
        }
    }

    // LaMa / LaMa-Dilated / AOT-GAN / model tuỳ chỉnh: mask 1 (hoặc 255) = xoá.
    // Ảnh float 0..1 (hoặc uint8); output tự nhận dạng 0..1 hay 0..255, NCHW hay NHWC.
    private fun generic(io: Io, px: IntArray, mp: IntArray): IntArray {
        val n = io.n; val nn = n * n; val ln = n.toLong()
        val imgShape = if (io.nhwc) longArrayOf(1, ln, ln, 3) else longArrayOf(1, 3, ln, ln)
        val mskShape = if (io.nhwc) longArrayOf(1, ln, ln, 1) else longArrayOf(1, 1, ln, ln)
        fun pix(k: Int) = if (io.nhwc) chan(px[k / 3], k % 3) else chan(px[k % nn], k / nn)
        fun hole(i: Int) = mp[i] ushr 24 > 0

        val a: OnnxTensor; val b: OnnxTensor
        if (io.u8) {
            val ab = ByteBuffer.allocateDirect(3 * nn)
            for (k in 0 until 3 * nn) ab.put(pix(k).toByte())
            ab.rewind()
            val bb = ByteBuffer.allocateDirect(nn)
            for (i in 0 until nn) bb.put(if (hole(i)) 255.toByte() else 0.toByte())
            bb.rewind()
            a = OnnxTensor.createTensor(env, ab, imgShape, OnnxJavaType.UINT8)
            b = OnnxTensor.createTensor(env, bb, mskShape, OnnxJavaType.UINT8)
        } else {
            val af = floatBuf(3 * nn)
            for (k in 0 until 3 * nn) af.put(pix(k) / 255f)
            af.rewind()
            val bf = floatBuf(nn)
            for (i in 0 until nn) bf.put(if (hole(i)) 1f else 0f)
            bf.rewind()
            a = OnnxTensor.createTensor(env, af, imgShape)
            b = OnnxTensor.createTensor(env, bf, mskShape)
        }
        a.use { i ->
            b.use { k ->
                session!!.run(mapOf(io.imgName to i, io.maskName to k)).use { r ->
                    val t = r[0] as OnnxTensor
                    val ti = t.info as TensorInfo
                    check(ti.numElements == 3L * nn) { "Output model có kích thước lạ: ${ti.shape.toList()}" }
                    val sh = ti.shape
                    val onhwc = sh.size == 4 && sh[3] == 3L && sh[1] != 3L
                    val v = FloatArray(3 * nn)
                    readTensor(t, ti, v)
                    val scale = if (ti.type != OnnxJavaType.UINT8 && v.max() <= 2f) 255f else 1f
                    return IntArray(nn) { p ->
                        fun c(ch: Int) = (v[if (onhwc) p * 3 + ch else ch * nn + p] * scale + 0.5f).toInt().coerceIn(0, 255)
                        Color.rgb(c(0), c(1), c(2))
                    }
                }
            }
        }
    }
}
