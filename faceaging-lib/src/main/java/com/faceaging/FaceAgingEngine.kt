package com.faceaging

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.faceaging.internal.FaceDetectorUtil
import com.faceaging.internal.FaceReagingProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 人脸衰老预测引擎
 *
 * 基于 FRAN（Face Re-Aging Network）ONNX 模型，输入一张人脸图片、当前年龄和目标年龄，
 * 输出衰老预测后的图片。
 *
 * 使用流程：
 * 1. 调用 [init] 初始化模型（首次加载约需数秒）
 * 2. 调用 [predictAging] 执行衰老预测（可多次调用）
 * 3. 不再使用时调用 [release] 释放资源
 *
 * 线程安全：所有公开方法均为线程安全，可在协程中直接调用。
 */
class FaceAgingEngine {

    companion object {
        private const val TAG = "FaceAgingEngine"
    }

    @Volatile
    private var initialized = false

    /** 上次推理耗时（毫秒） */
    val lastInferenceTimeMs: Long
        get() = FaceReagingProcessor.lastInferenceTimeMs

    /**
     * 初始化衰老预测引擎，加载 AI 模型。
     *
     * 必须在调用 [predictAging] 之前调用。首次加载较慢（约 5-10 秒），
     * 建议在后台线程（如 Dispatchers.IO）中调用。
     *
     * @param context Android Context（用于访问 assets 中的模型文件）
     * @throws Exception 模型加载失败时抛出异常
     */
    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        Log.i(TAG, "初始化衰老预测引擎...")
        FaceReagingProcessor.init(context.applicationContext)
        initialized = true
        Log.i(TAG, "初始化完成")
    }

    /**
     * 是否已初始化
     */
    fun isReady(): Boolean = initialized

    /**
     * 执行衰老预测
     *
     * 检测图片中的人脸，根据当前年龄和目标年龄生成衰老/年轻化后的图片。
     * 内部自动完成人脸检测、裁剪、推理、融合全流程。
     *
     * @param bitmap 输入的人脸图片（不会被修改）
     * @param sourceAge 当前年龄（建议 10~90）
     * @param targetAge 目标年龄（建议 10~90）
     * @param marginScale 人脸裁剪边距缩放系数，默认 0.85（越大裁剪范围越大）
     * @param featherRatio 羽化融合边缘比例，默认 0.10（越大边界过渡越宽）
     * @return 衰老预测后的图片；未检测到人脸时返回 null
     * @throws IllegalStateException 未调用 [init] 时抛出
     */
    suspend fun predictAging(
        bitmap: Bitmap,
        sourceAge: Int,
        targetAge: Int,
        marginScale: Float = 0.85f,
        featherRatio: Float = 0.10f
    ): Bitmap? = withContext(Dispatchers.Default) {
        check(initialized) { "请先调用 init() 初始化引擎" }

        // 1. 检测人脸网格
        val mesh = FaceDetectorUtil.detectFaceMesh(bitmap)
        if (mesh == null) {
            Log.w(TAG, "未检测到人脸")
            return@withContext null
        }

        // 2. 执行重龄推理 + 羽化融合
        FaceReagingProcessor.process(bitmap, mesh, sourceAge, targetAge, marginScale, featherRatio)
    }

    /**
     * 仅调整羽化参数重新融合（复用上次推理结果，无需重新推理，速度快）
     *
     * @param original 原始图片（需与上次 [predictAging] 传入的相同）
     * @param featherRatio 新的羽化融合比例
     * @return 融合后的新图；若无缓存结果返回 null
     */
    suspend fun reblend(original: Bitmap, featherRatio: Float): Bitmap? = withContext(Dispatchers.Default) {
        FaceReagingProcessor.reblend(original, featherRatio)
    }

    /**
     * 是否有缓存的推理结果
     */
    fun hasCachedResult(): Boolean = FaceReagingProcessor.hasCachedResult()

    /**
     * 清除推理缓存
     */
    fun clearCache() {
        FaceReagingProcessor.clearCache()
    }

    /**
     * 释放模型资源，调用后需重新 [init] 才能继续使用
     */
    @Synchronized
    fun release() {
        FaceReagingProcessor.release()
        initialized = false
        Log.i(TAG, "引擎已释放")
    }
}
