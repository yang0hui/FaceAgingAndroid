package com.example.faceaging

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.faceaging.FaceAgingEngine
import com.faceaging.FaceAnalysisEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Demo 应用：展示 FaceAging 库的两个核心功能
 * 1. 衰老预测：传入图片 + 当前年龄 + 目标年龄 → 返回预测图片
 * 2. 人脸分析：传入图片 → 返回朝向 + 3D 关键点图片
 */
class MainActivity : AppCompatActivity() {

    // 引擎实例
    private val agingEngine = FaceAgingEngine()
    private val analysisEngine = FaceAnalysisEngine()

    // UI
    private lateinit var ivOriginal: ImageView
    private lateinit var ivResult: ImageView
    private lateinit var btnSelect: Button
    private lateinit var btnAging: Button
    private lateinit var btnAnalyze: Button
    private lateinit var tvSourceAge: TextView
    private lateinit var tvTargetAge: TextView
    private lateinit var seekSourceAge: SeekBar
    private lateinit var seekTargetAge: SeekBar
    private lateinit var progressBar: ProgressBar
    private lateinit var tvStatus: TextView

    private var currentBitmap: Bitmap? = null
    private var sourceAge = 25
    private var targetAge = 70
    private var modelReady = false
    private var isProcessing = false

    // 内置样图
    private val sampleImages = intArrayOf(
        R.drawable.default_face,
        R.drawable.default_face3,
        R.drawable.default_face4,
    )
    private var sampleIndex = 0

    private val pickImage = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? -> uri?.let { handleImageUri(it) } }

    private val requestPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) pickImage.launch("image/*")
        else Toast.makeText(this, "需要存储权限来读取图片", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initViews()
        setupListeners()
        loadDefaultImage()
        initModel()
    }

    private fun initViews() {
        ivOriginal = findViewById(R.id.iv_original)
        ivResult = findViewById(R.id.iv_result)
        btnSelect = findViewById(R.id.btn_select)
        btnAging = findViewById(R.id.btn_aging)
        btnAnalyze = findViewById(R.id.btn_analyze)
        tvSourceAge = findViewById(R.id.tv_source_age)
        tvTargetAge = findViewById(R.id.tv_target_age)
        seekSourceAge = findViewById(R.id.seek_source_age)
        seekTargetAge = findViewById(R.id.seek_target_age)
        progressBar = findViewById(R.id.progress_bar)
        tvStatus = findViewById(R.id.tv_status)

        seekSourceAge.progress = sourceAge - 10
        seekTargetAge.progress = targetAge - 10
        tvSourceAge.text = "${sourceAge}岁"
        tvTargetAge.text = "${targetAge}岁"
    }

    private fun setupListeners() {
        btnSelect.setOnClickListener { checkPermissionAndPickImage() }
        btnAging.setOnClickListener { runAging() }
        btnAnalyze.setOnClickListener { runAnalysis() }

        seekSourceAge.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                sourceAge = progress + 10
                tvSourceAge.text = "${sourceAge}岁"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        seekTargetAge.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                targetAge = progress + 10
                tvTargetAge.text = "${targetAge}岁"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    private fun loadDefaultImage() {
        val bitmap = BitmapFactory.decodeResource(resources, sampleImages[sampleIndex])
        if (bitmap != null) {
            currentBitmap = scaleBitmap(bitmap, 1080)
            ivOriginal.setImageBitmap(currentBitmap)
            ivResult.setImageBitmap(null)
        }
    }

    private fun initModel() {
        tvStatus.text = "正在加载AI模型..."
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    agingEngine.init(applicationContext)
                }
                modelReady = true
                btnAging.isEnabled = true
                btnAnalyze.isEnabled = true
                tvStatus.text = "模型就绪，选择功能开始使用"
            } catch (e: Exception) {
                tvStatus.text = "模型加载失败: ${e.message}"
                e.printStackTrace()
            }
        }
    }

    /** 功能1：衰老预测 */
    private fun runAging() {
        val bitmap = currentBitmap ?: return
        if (!modelReady || isProcessing) return
        isProcessing = true
        showLoading(true)
        tvStatus.text = "正在检测人脸并执行衰老预测..."

        lifecycleScope.launch {
            try {
                val result = agingEngine.predictAging(bitmap, sourceAge, targetAge)
                if (result != null) {
                    ivResult.setImageBitmap(result)
                    tvStatus.text = "完成！${sourceAge}岁 → ${targetAge}岁（推理 ${agingEngine.lastInferenceTimeMs}ms）"
                } else {
                    tvStatus.text = "未检测到人脸，请换一张正脸照片"
                }
            } catch (e: Exception) {
                tvStatus.text = "处理失败: ${e.message}"
                e.printStackTrace()
            } finally {
                isProcessing = false
                showLoading(false)
            }
        }
    }

    /** 功能2：人脸分析 */
    private fun runAnalysis() {
        val bitmap = currentBitmap ?: return
        if (isProcessing) return
        isProcessing = true
        showLoading(true)
        tvStatus.text = "正在分析人脸..."

        lifecycleScope.launch {
            try {
                val result = analysisEngine.analyze(bitmap)
                if (result.hasFace) {
                    ivResult.setImageBitmap(result.landmarkImage)
                    tvStatus.text = "检测到人脸！朝向: ${result.orientationLabel}，关键点: ${result.landmarkCount} 个"
                } else {
                    ivResult.setImageBitmap(null)
                    tvStatus.text = "未检测到人脸"
                }
            } catch (e: Exception) {
                tvStatus.text = "分析失败: ${e.message}"
                e.printStackTrace()
            } finally {
                isProcessing = false
                showLoading(false)
            }
        }
    }

    private fun checkPermissionAndPickImage() {
        when {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES)
                    == PackageManager.PERMISSION_GRANTED -> pickImage.launch("image/*")
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED -> pickImage.launch("image/*")
            else -> {
                if (android.os.Build.VERSION.SDK_INT >= 33)
                    requestPermission.launch(Manifest.permission.READ_MEDIA_IMAGES)
                else
                    requestPermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
    }

    private fun handleImageUri(uri: Uri) {
        try {
            val inputStream = contentResolver.openInputStream(uri)
            val bitmap = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()
            if (bitmap != null) {
                currentBitmap = scaleBitmap(bitmap, 1080)
                ivOriginal.setImageBitmap(currentBitmap)
                ivResult.setImageBitmap(null)
                agingEngine.clearCache()
                tvStatus.text = "已加载图片，选择功能开始使用"
            }
        } catch (e: Exception) {
            Toast.makeText(this, "图片加载失败: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showLoading(show: Boolean) {
        progressBar.visibility = if (show) View.VISIBLE else View.GONE
        btnAging.isEnabled = !show && modelReady && currentBitmap != null
        btnAnalyze.isEnabled = !show && currentBitmap != null
        btnSelect.isEnabled = !show
    }

    private fun scaleBitmap(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDimension && height <= maxDimension) return bitmap
        val scale = maxDimension.toFloat() / maxOf(width, height)
        val newWidth = (width * scale).toInt()
        val newHeight = (height * scale).toInt()
        val scaled = Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
        if (scaled != bitmap) bitmap.recycle()
        return scaled
    }

    override fun onDestroy() {
        super.onDestroy()
        agingEngine.release()
        currentBitmap?.recycle()
    }
}
