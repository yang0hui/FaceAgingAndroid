package com.faceaging

/**
 * 关键特征点的 2D 位置
 *
 * @property name 关键点名称
 * @property x X 坐标（图片像素坐标）
 * @property y Y 坐标（图片像素坐标）
 * @property z Z 深度值
 */
data class KeyPointPosition(
    val name: String,
    val x: Float,
    val y: Float,
    val z: Float
)
