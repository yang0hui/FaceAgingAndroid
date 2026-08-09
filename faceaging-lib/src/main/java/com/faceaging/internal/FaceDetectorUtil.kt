package com.faceaging.internal

import android.graphics.Bitmap
import android.graphics.PointF
import android.util.Log
import com.faceaging.FaceOrientation
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.facemesh.FaceMesh
import com.google.mlkit.vision.facemesh.FaceMeshDetection
import com.google.mlkit.vision.facemesh.FaceMeshDetectorOptions
import com.google.mlkit.vision.facemesh.FaceMeshPoint
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * ML Kit Face Mesh 检测工具类
 * 提供 468 个 3D 人脸网格点检测及朝向判断
 */
object FaceDetectorUtil {

    private const val TAG = "FaceDetectorUtil"

    /**
     * 检测人脸网格并返回结果。
     *
     * 每次新建检测器（而非全局单例），避免 ML Kit 内部状态导致切换图片后
     * 关键点被上一次结果拉偏。ML Kit 内部会缓存模型，新建检测器开销很小。
     */
    suspend fun detectFaceMesh(bitmap: Bitmap): FaceMesh? = suspendCoroutine { continuation ->
        val detector = FaceMeshDetection.getClient(
            FaceMeshDetectorOptions.Builder()
                .setUseCase(FaceMeshDetectorOptions.FACE_MESH)
                .build()
        )
        val image = InputImage.fromBitmap(bitmap, 0)
        detector.process(image)
            .addOnSuccessListener { meshes ->
                detector.close()
                Log.d(TAG, "检测到 ${meshes.size} 张人脸")
                if (meshes.isNotEmpty()) {
                    continuation.resume(meshes[0])
                } else {
                    continuation.resume(null)
                }
            }
            .addOnFailureListener { e ->
                detector.close()
                Log.e(TAG, "人脸检测失败: ${e.message}")
                continuation.resumeWithException(e)
            }
    }

    // ===== 关键网格点索引（MediaPipe Face Mesh 标准拓扑）=====

    const val LEFT_EYE_CENTER = 468
    const val RIGHT_EYE_CENTER = 473
    const val LEFT_EYE_OUTER = 33
    const val LEFT_EYE_INNER = 133
    const val RIGHT_EYE_OUTER = 362
    const val RIGHT_EYE_INNER = 263
    const val NOSE_TIP = 1
    const val NOSE_BOTTOM = 2
    const val UPPER_LIP = 13
    const val LOWER_LIP = 14
    const val MOUTH_LEFT = 61
    const val MOUTH_RIGHT = 291
    const val FOREHEAD_CENTER = 10
    const val CHIN = 152

    /**
     * 获取指定索引的网格点 2D 位置
     */
    fun getPoint(mesh: FaceMesh, index: Int): PointF? {
        val points = mesh.allPoints
        if (index < points.size) {
            val pos = points[index].position
            return PointF(pos.x, pos.y)
        }
        return null
    }

    /**
     * 获取所有 468 个点的 2D 坐标
     */
    fun getAllPoints2D(mesh: FaceMesh): List<PointF> {
        return mesh.allPoints.map { point ->
            val pos = point.position
            PointF(pos.x, pos.y)
        }
    }

    /**
     * 通过对比左右两侧脸颊的深度判断人脸朝向（以人物自身左右为准）。
     *
     * 原理：按画面 X 坐标把脸颊点分成左/右两组比较深度。
     * 画面右侧更近 = 人物左脸颊朝镜头 = 左脸。
     */
    fun detectOrientation(mesh: FaceMesh): FaceOrientation {
        val points = mesh.allPoints

        // 计算深度范围
        var zMin = Float.MAX_VALUE
        var zMax = -Float.MAX_VALUE
        for (p in points) {
            val z = p.position.z
            if (z < zMin) zMin = z
            if (z > zMax) zMax = z
        }
        val noseZ = points[NOSE_TIP].position.z
        val closeIsHighZ = (noseZ - zMin) >= (zMax - noseZ)

        // 脸颊候选点
        val cheekIdx = intArrayOf(234, 454, 93, 323, 132, 361, 58, 288, 172, 397, 136, 365)
        val midlineX = (points[33].position.x + points[362].position.x) / 2f

        fun closeness(idx: Int): Float {
            val z = points[idx].position.z
            return if (closeIsHighZ) z else -z
        }

        val leftGroup = cheekIdx.filter { points[it].position.x < midlineX }
        val rightGroup = cheekIdx.filter { points[it].position.x >= midlineX }
        if (leftGroup.isEmpty() || rightGroup.isEmpty()) return FaceOrientation.FRONT

        val leftClose = leftGroup.map { closeness(it) }.average().toFloat()
        val rightClose = rightGroup.map { closeness(it) }.average().toFloat()

        val diff = leftClose - rightClose
        val threshold = (zMax - zMin) * 0.25f

        return when {
            diff > threshold -> FaceOrientation.RIGHT
            diff < -threshold -> FaceOrientation.LEFT
            else -> FaceOrientation.FRONT
        }
    }
}
