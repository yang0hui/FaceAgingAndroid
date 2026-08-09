package com.faceaging

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.faceaging.internal.FaceDetectorUtil
import com.faceaging.internal.LandmarkDrawer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 人脸分析引擎
 *
 * 输入一张图片，分析是否包含人脸，判断人脸朝向（左脸/正脸/右脸），
 * 并返回绘制了 3D 人脸网格关键点的图片以及 9 个关键特征点的位置。
 *
 * 使用流程：
 * 1. 创建实例
 * 2. 调用 [analyze] 分析图片（可多次调用）
 *
 * 线程安全：所有公开方法均为线程安全。
 */
class FaceAnalysisEngine {

    companion object {
        private const val TAG = "FaceAnalysisEngine"

        /** 需要返回坐标的 9 个关键特征点（索引 + 名称） */
        private val KEY_POINTS = listOf(
            FaceDetectorUtil.LEFT_EYE_CENTER to "LEFT_EYE",
            FaceDetectorUtil.RIGHT_EYE_CENTER to "RIGHT_EYE",
            FaceDetectorUtil.NOSE_TIP to "NOSE_TIP",
            FaceDetectorUtil.UPPER_LIP to "UPPER_LIP",
            FaceDetectorUtil.LOWER_LIP to "LOWER_LIP",
            FaceDetectorUtil.MOUTH_LEFT to "MOUTH_LEFT",
            FaceDetectorUtil.MOUTH_RIGHT to "MOUTH_RIGHT",
            FaceDetectorUtil.FOREHEAD_CENTER to "FOREHEAD",
            FaceDetectorUtil.CHIN to "CHIN"
        )
    }

    /**
     * 分析图片中的人脸
     *
     * 检测图片中的人脸，判断朝向，绘制 3D 关键点，并返回 9 个关键特征点的坐标。
     *
     * @param bitmap 输入图片（不会被修改）
     * @return [FaceAnalysisResult] 包含朝向、关键点图片和关键点坐标的分析结果
     */
    suspend fun analyze(bitmap: Bitmap): FaceAnalysisResult = withContext(Dispatchers.Default) {
        // 1. 检测人脸网格
        val mesh = FaceDetectorUtil.detectFaceMesh(bitmap)
        if (mesh == null) {
            Log.i(TAG, "未检测到人脸")
            return@withContext FaceAnalysisResult(hasFace = false)
        }

        // 2. 判断朝向
        val orientation = FaceDetectorUtil.detectOrientation(mesh)
        val orientationLabel = when (orientation) {
            FaceOrientation.LEFT -> "左脸"
            FaceOrientation.FRONT -> "正脸"
            FaceOrientation.RIGHT -> "右脸"
        }

        // 3. 绘制 3D 关键点
        val landmarkImage = LandmarkDrawer.drawLandmarks(bitmap, mesh)

        // 4. 提取 9 个关键点坐标
        val points = mesh.allPoints
        val keyPoints = KEY_POINTS.mapNotNull { (index, name) ->
            if (index < points.size) {
                val pos = points[index].position
                KeyPointPosition(name = name, x = pos.x, y = pos.y, z = pos.z)
            } else null
        }

        Log.i(TAG, "检测到人脸: 朝向=$orientationLabel, 关键点=${mesh.allPoints.size}")

        FaceAnalysisResult(
            hasFace = true,
            orientation = orientation,
            orientationLabel = orientationLabel,
            landmarkImage = landmarkImage,
            landmarkCount = mesh.allPoints.size,
            keyPoints = keyPoints
        )
    }
}
