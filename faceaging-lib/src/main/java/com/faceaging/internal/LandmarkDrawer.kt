package com.faceaging.internal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.google.mlkit.vision.common.PointF3D
import com.google.mlkit.vision.facemesh.FaceMesh
import kotlin.math.max
import kotlin.math.min

/**
 * 3D 人脸关键点绘制器
 *
 * 在图片上渲染全部 468 个 Face Mesh 3D 网格点（按深度着色）及三角形连线，
 * 无文字、无包围盒。
 */
object LandmarkDrawer {

    /** 关键点绘制半径 */
    private const val POINT_RADIUS = 2f

    /** 连线宽度 */
    private const val LINE_WIDTH = 1.5f

    /**
     * 绘制所有 468 个 3D 网格点 + 三角形连线（按深度着色：红=近镜头，蓝=远镜头）
     */
    fun drawLandmarks(base: Bitmap, mesh: FaceMesh): Bitmap {
        val result = base.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)

        val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = LINE_WIDTH
            style = Paint.Style.STROKE
        }

        val points = mesh.allPoints
        val triangles = mesh.allTriangles

        // 计算 Z 深度范围
        var zMin = Float.MAX_VALUE
        var zMax = -Float.MAX_VALUE
        for (p in points) {
            val z = p.position.z
            if (z < zMin) zMin = z
            if (z > zMax) zMax = z
        }

        val zLowerBound = min(-0.001f, zMin)
        val zUpperBound = max(0.001f, zMax)

        // 绘制三角形连线
        for (triangle in triangles) {
            val p1 = triangle.allPoints[0].position
            val p2 = triangle.allPoints[1].position
            val p3 = triangle.allPoints[2].position
            drawLine(canvas, linePaint, p1, p2, zLowerBound, zUpperBound)
            drawLine(canvas, linePaint, p1, p3, zLowerBound, zUpperBound)
            drawLine(canvas, linePaint, p2, p3, zLowerBound, zUpperBound)
        }

        // 绘制关键点
        for (p in points) {
            pointPaint.color = depthColor(p.position.z, zLowerBound, zUpperBound)
            canvas.drawCircle(p.position.x, p.position.y, POINT_RADIUS, pointPaint)
        }

        return result
    }

    private fun drawLine(
        canvas: Canvas, paint: Paint,
        p1: PointF3D, p2: PointF3D,
        zLowerBound: Float, zUpperBound: Float
    ) {
        paint.color = depthColor((p1.z + p2.z) / 2f, zLowerBound, zUpperBound)
        canvas.drawLine(p1.x, p1.y, p2.x, p2.y, paint)
    }

    /** 根据 Z 深度返回颜色：红=近镜头，蓝=远镜头 */
    private fun depthColor(z: Float, zLowerBound: Float, zUpperBound: Float): Int {
        return if (z < 0) {
            val v = (z / zLowerBound * 255).toInt().coerceIn(0, 255)
            Color.rgb(255, 255 - v, 255 - v)
        } else {
            val v = (z / zUpperBound * 255).toInt().coerceIn(0, 255)
            Color.rgb(255 - v, 255 - v, 255)
        }
    }
}
