package com.faceaging.internal

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mlkit.vision.facemesh.FaceMesh
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * 基于 FRAN（Face Re-Aging Network）ONNX 模型的人脸重龄处理器。
 *
 * 模型输入: [1, 5, 512, 512] = RGB(3) + 源年龄(1) + 目标年龄(1)
 * 模型输出: [1, 3, 512, 512] = 老化残差（加到原图上得到老化结果）
 */
object FaceReagingProcessor {

    private const val INPUT_SIZE = 512
    private const val MODEL_FILE = "face_reaging_int8.onnx"
    private const val INPUT_NAME = "input"
    private const val OUTPUT_NAME = "output"
    private const val TAG = "FaceReaging"

    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null

    // 预分配缓冲区，避免每次推理重新分配
    private val plane = INPUT_SIZE * INPUT_SIZE
    private var pixelsBuf: IntArray? = null
    private var inputBuf: FloatArray? = null
    private var inputDirectBuf: FloatBuffer? = null
    private var agedPixelsBuf: IntArray? = null
    private var outputBuf: FloatArray? = null

    // 上次推理结果缓存
    private var cachedAgedCrop: Bitmap? = null
    private var cachedLx = 0
    private var cachedLy = 0
    private var cachedCropW = 0
    private var cachedCropH = 0

    /** 上次推理耗时（毫秒） */
    var lastInferenceTimeMs: Long = 0
        private set

    /**
     * 初始化：加载 ONNX 模型
     */
    @Synchronized
    fun init(context: Context) {
        if (session != null) return
        try {
            Log.i(TAG, "创建 ORT 环境")
            val ortEnv = OrtEnvironment.getEnvironment()
            env = ortEnv

            Log.i(TAG, "读取模型文件 $MODEL_FILE")
            val modelBytes = context.assets.open(MODEL_FILE).use { it.readBytes() }
            Log.i(TAG, "模型大小 ${modelBytes.size / 1024 / 1024}MB")

            val opts = OrtSession.SessionOptions().apply {
                addXnnpack(mapOf("intra_op_num_threads" to "6"))
            }
            Log.i(TAG, "创建会话...")
            session = ortEnv.createSession(modelBytes, opts)
            Log.i(TAG, "会话创建成功")
        } catch (e: Exception) {
            Log.e(TAG, "init 失败: ${e.javaClass.simpleName}: ${e.message}", e)
            throw e
        }
    }

    fun isReady(): Boolean = session != null

    /**
     * 执行重龄处理
     *
     * @param bitmap 原始图片
     * @param mesh 人脸网格检测结果
     * @param sourceAge 当前年龄（10~90）
     * @param targetAge 目标年龄（10~90）
     * @param marginScale 人脸裁剪边距缩放系数（默认 0.85）
     * @param featherRatio 羽化融合边缘比例（默认 0.10）
     */
    fun process(
        bitmap: Bitmap, mesh: FaceMesh, sourceAge: Int, targetAge: Int,
        marginScale: Float = 0.85f, featherRatio: Float = 0.10f
    ): Bitmap {
        if (session == null) throw IllegalStateException("请先调用 init()")
        Log.i(TAG, "开始推理 ${sourceAge}→${targetAge}岁")

        val w = bitmap.width
        val h = bitmap.height

        // 1. 从网格点计算人脸包围盒
        val allPoints = mesh.allPoints
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (p in allPoints) {
            val px = p.position.x; val py = p.position.y
            if (px < minX) minX = px
            if (py < minY) minY = py
            if (px > maxX) maxX = px
            if (py > maxY) maxY = py
        }

        // 2. 计算正方形裁剪区
        val faceW = maxX - minX
        val faceH = maxY - minY
        var marginYT = faceH * 0.63f * marginScale
        val marginYB = faceH * 0.37f * marginScale
        val marginX = faceW * marginScale / 2f
        marginYT += 2f * marginX - marginYT - marginYB
        val ly = maxOf((minY - marginYT).toInt(), 0)
        val ry = minOf((maxY + marginYB).toInt(), h)
        val lx = maxOf((minX - marginX).toInt(), 0)
        val rx = minOf((maxX + marginX).toInt(), w)
        val cropW = rx - lx
        val cropH = ry - ly
        if (cropW <= 0 || cropH <= 0) return bitmap.copy(Bitmap.Config.ARGB_8888, true)

        // 3. 裁剪并缩放到 512x512
        val crop = Bitmap.createBitmap(bitmap, lx, ly, cropW, cropH)
        val crop512 = Bitmap.createScaledBitmap(crop, INPUT_SIZE, INPUT_SIZE, true)
        if (crop != crop512) crop.recycle()

        // 4. 构建输入数据 [1,5,512,512]
        val pixels = pixelsBuf ?: IntArray(plane).also { pixelsBuf = it }
        crop512.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

        val inputArr = inputBuf ?: FloatArray(5 * plane).also { inputBuf = it }
        val srcAge = sourceAge / 100f
        val tgtAge = targetAge / 100f
        val p1 = plane; val p2 = 2 * plane; val p3 = 3 * plane; val p4 = 4 * plane
        for (i in 0 until plane) {
            val px = pixels[i]
            inputArr[i] = ((px shr 16) and 0xFF) / 255f
            inputArr[p1 + i] = ((px shr 8) and 0xFF) / 255f
            inputArr[p2 + i] = (px and 0xFF) / 255f
            inputArr[p3 + i] = srcAge
            inputArr[p4 + i] = tgtAge
        }

        // 5. 本地 ONNX 推理
        val directBuf = inputDirectBuf ?: ByteBuffer.allocateDirect(5 * plane * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
            .also { inputDirectBuf = it }
        directBuf.rewind()
        directBuf.put(inputArr)
        directBuf.rewind()

        val inputTensor = OnnxTensor.createTensor(env!!, directBuf,
            longArrayOf(1, 5, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))
        val t0 = System.currentTimeMillis()
        val results = session!!.run(mapOf(INPUT_NAME to inputTensor))
        val t1 = System.currentTimeMillis()
        lastInferenceTimeMs = t1 - t0
        Log.i(TAG, "推理完成，耗时 ${lastInferenceTimeMs}ms")

        val outTensor = results.get(OUTPUT_NAME).get() as OnnxTensor
        val outBuffer = outTensor.floatBuffer
        val tmpOut = outputBuf ?: FloatArray(3 * plane).also { outputBuf = it }
        outBuffer.get(tmpOut)
        inputTensor.close()
        results.close()
        crop512.recycle()
        val outArr = tmpOut

        // 6. 原图 + 残差 = 老化图
        val agedPixels = agedPixelsBuf ?: IntArray(plane).also { agedPixelsBuf = it }
        val op = plane; val op2 = 2 * plane
        var i = 0
        for (y in 0 until INPUT_SIZE) {
            val rOff = y * INPUT_SIZE
            for (x in 0 until INPUT_SIZE) {
                val idx = rOff + x
                val ar = (inputArr[i] + outArr[idx]).coerceIn(0f, 1f)
                val ag = (inputArr[op + i] + outArr[op + idx]).coerceIn(0f, 1f)
                val ab = (inputArr[op2 + i] + outArr[op2 + idx]).coerceIn(0f, 1f)
                agedPixels[i] = (0xFF shl 24) or
                        ((ar * 255).toInt() shl 16) or
                        ((ag * 255).toInt() shl 8) or
                        (ab * 255).toInt()
                i++
            }
        }
        val aged512 = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
        aged512.setPixels(agedPixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

        // 7. 缩放回裁剪区尺寸
        val agedCrop = Bitmap.createScaledBitmap(aged512, cropW, cropH, true)
        aged512.recycle()

        // 缓存
        cachedAgedCrop?.recycle()
        cachedAgedCrop = agedCrop
        cachedLx = lx; cachedLy = ly; cachedCropW = cropW; cachedCropH = cropH

        // 8. 羽化融合贴回原图
        return blendBack(bitmap, agedCrop, lx, ly, cropW, cropH, featherRatio)
    }

    fun hasCachedResult(): Boolean = cachedAgedCrop != null && cachedCropW > 0 && cachedCropH > 0

    /**
     * 仅调整羽化参数重融合，复用上次推理结果
     */
    fun reblend(original: Bitmap, featherRatio: Float): Bitmap? {
        val aged = cachedAgedCrop ?: return null
        if (cachedCropW <= 0 || cachedCropH <= 0) return null
        return blendBack(original, aged, cachedLx, cachedLy, cachedCropW, cachedCropH, featherRatio)
    }

    fun clearCache() {
        cachedAgedCrop?.recycle()
        cachedAgedCrop = null
        cachedCropW = 0; cachedCropH = 0
    }

    /**
     * 将老化后的裁剪区羽化融合回原图
     */
    private fun blendBack(
        original: Bitmap, agedCrop: Bitmap,
        lx: Int, ly: Int, cropW: Int, cropH: Int, featherRatio: Float
    ): Bitmap {
        val result = original.copy(Bitmap.Config.ARGB_8888, true)
        val feather = (minOf(cropW, cropH) * featherRatio).toInt().coerceAtLeast(1)

        val origPx = IntArray(cropW * cropH)
        val agedPx = IntArray(cropW * cropH)
        result.getPixels(origPx, 0, cropW, lx, ly, cropW, cropH)
        agedCrop.getPixels(agedPx, 0, cropW, 0, 0, cropW, cropH)

        for (yy in 0 until cropH) {
            for (xx in 0 until cropW) {
                val idx = yy * cropW + xx
                val dEdge = minOf(
                    minOf(xx, cropW - 1 - xx),
                    minOf(yy, cropH - 1 - yy)
                )
                val alpha = (dEdge.toFloat() / feather).coerceIn(0f, 1f)
                if (alpha >= 1f) {
                    origPx[idx] = agedPx[idx]
                    continue
                }
                val op = origPx[idx]; val ap = agedPx[idx]
                val nr = (((op shr 16) and 0xFF) * (1 - alpha) + ((ap shr 16) and 0xFF) * alpha).toInt()
                val ng = (((op shr 8) and 0xFF) * (1 - alpha) + ((ap shr 8) and 0xFF) * alpha).toInt()
                val nb = ((op and 0xFF) * (1 - alpha) + (ap and 0xFF) * alpha).toInt()
                origPx[idx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        result.setPixels(origPx, 0, cropW, lx, ly, cropW, cropH)
        return result
    }

    @Synchronized
    fun release() {
        session?.close()
        session = null
        env?.close()
        env = null
        clearCache()
    }
}
