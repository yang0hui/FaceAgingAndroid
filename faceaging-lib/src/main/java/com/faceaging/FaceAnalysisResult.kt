package com.faceaging

import android.graphics.Bitmap

/**
 * 人脸分析结果
 *
 * @property hasFace 是否检测到人脸
 * @property orientation 人脸朝向（无脸时为 null）
 * @property orientationLabel 朝向描述标签："左脸" / "正脸" / "右脸"（无脸时为 null）
 * @property landmarkImage 绘制了 3D 关键点的图片（无脸时为 null）
 * @property landmarkCount 关键点数量（无脸时为 0）
 * @property keyPoints 9 个关键特征点的位置列表（无脸时为空列表）
 */
data class FaceAnalysisResult(
    val hasFace: Boolean,
    val orientation: FaceOrientation? = null,
    val orientationLabel: String? = null,
    val landmarkImage: Bitmap? = null,
    val landmarkCount: Int = 0,
    val keyPoints: List<KeyPointPosition> = emptyList()
)
