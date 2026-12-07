package com.hiep.aieraser

import ai.onnxruntime.*
import android.graphics.*
import java.nio.*

/** MobileSAM (bản ONNX của Acly): chạm 1 điểm, trả về mask vật thể. */
class Sam(private val files: Inpainter) {
    private val env = OrtEnvironment.getEnvironment()
    private var enc: OrtSession? = null
    private var dec: OrtSession? = null
    private var cached: Bitmap? = null
    private var emb: OnnxTensor? = null

    private fun open(id: String, file: String, sha: String, log: (String) -> Unit) = env.createSession(
        files.fetch(ModelSpec(id, "MobileSAM", "",
            "https://huggingface.co/comicbox/mobilesam-onnx/resolve/main/$file", sha256 = sha), log).absolutePath)

    private fun floats(shape: LongArray, vararg v: Float) = OnnxTensor.createTensor(env,
        ByteBuffer.allocateDirect(4 * v.size).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(v); rewind() }, shape)

    private fun encode(img: Bitmap, scale: Float): OnnxTensor {
        val e = enc!!
        val w = (img.width * scale + .5f).toInt(); val h = (img.height * scale + .5f).toInt()
        val px = IntArray(w * h)
        Bitmap.createScaledBitmap(img, w, h, true).getPixels(px, 0, w, 0, 0, w, h)
        val name = e.inputNames.first()
        val type = (e.inputInfo[name]!!.info as TensorInfo).type
        val shape = longArrayOf(h.toLong(), w.toLong(), 3)
        fun c(k: Int) = (px[k / 3] shr (16 - 8 * (k % 3))) and 255
        val input = if (type == OnnxJavaType.UINT8) {
            val b = ByteBuffer.allocateDirect(w * h * 3)
            for (k in 0 until w * h * 3) b.put(c(k).toByte())
            b.rewind(); OnnxTensor.createTensor(env, b, shape, type)
        } else floats(shape, *FloatArray(w * h * 3) { c(it).toFloat() })
        return input.use { t -> e.run(mapOf(name to t)).use { r ->
            val o = r[0] as OnnxTensor
            val fb = o.floatBuffer
            floats((o.info as TensorInfo).shape, *FloatArray(fb.remaining()) { fb.get(it) })
        } }
    }

    fun select(img: Bitmap, x: Float, y: Float, log: (String) -> Unit): Bitmap {
        if (enc == null) enc = open("SAM_ENC", "mobile_sam_image_encoder.onnx", "580f5fb648ea1062c0aabc26217aed56921985f03f0cbbd852bba81d760cc749", log)
        if (dec == null) dec = open("SAM_DEC", "sam_mask_decoder_single.onnx", "93915fc7c993ab9d59ab8c9ccd3bce37f7509c81ab4150a74abd4d2abbd8570d", log)
        val scale = 1024f / maxOf(img.width, img.height)
        if (cached !== img) { log("MobileSAM đang phân tích ảnh…"); emb?.close(); emb = null; emb = encode(img, scale); cached = img }
        log("Đang chọn vật thể…")
        val own = listOf(
            floats(longArrayOf(1, 2, 2), x * scale, y * scale, 0f, 0f),
            floats(longArrayOf(1, 2), 1f, -1f),
            floats(longArrayOf(1, 1, 256, 256), *FloatArray(65536)),
            floats(longArrayOf(1), 0f),
            floats(longArrayOf(2), img.height.toFloat(), img.width.toFloat()))
        try {
            val names = listOf("point_coords", "point_labels", "mask_input", "has_mask_input", "orig_im_size")
            dec!!.run(names.zip(own).toMap() + ("image_embeddings" to emb!!)).use { r ->
                val fb = (r.get("masks").get() as OnnxTensor).floatBuffer
                val out = IntArray(img.width * img.height) { if (fb.get(it) > 0f) Color.RED else 0 }
                return Bitmap.createBitmap(out, img.width, img.height, Bitmap.Config.ARGB_8888)
            }
        } finally { own.forEach { it.close() } }
    }
}
