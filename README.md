# FaceAging Android

基于 ONNX 的 Android 人脸衰老预测与 3D 关键点分析库。

## 功能

| 功能 | 说明 |
|------|------|
| 衰老预测 | 传入人脸图片 + 当前年龄 + 目标年龄，返回预测后的图片 |
| 人脸分析 | 传入图片，返回是否有人脸、朝向（左脸/正脸/右脸）、3D 关键点渲染图、9 个关键特征点坐标 |

## 技术栈

- **推理框架**: ONNX Runtime Android（XNNPACK 硬件加速）
- **人脸检测**: ML Kit Face Mesh Detection（468 个 3D 网格点）
- **模型**: FRAN (Face Re-Aging Network) INT8 量化版
- **语言**: Kotlin + Coroutines

## 项目结构

```
FaceAgingAndroid/
├── app/                    # Demo 应用
└── faceaging-lib/          # AAR 库模块
    └── src/main/
        ├── assets/
        │   └── face_reaging_int8.onnx    # 推理模型
        └── java/com/faceaging/
            ├── FaceAgingEngine.kt        # 衰老预测 API
            ├── FaceAnalysisEngine.kt     # 人脸分析 API
            ├── FaceAnalysisResult.kt     # 分析结果
            ├── FaceOrientation.kt        # 朝向枚举
            ├── KeyPointPosition.kt       # 关键点坐标
            └── internal/                 # 内部实现
```

## 构建 AAR

```bash
./gradlew :faceaging-lib:assembleRelease
```

输出位置：`faceaging-lib/build/outputs/aar/faceaging-lib-release.aar`

## 集成使用

### 1. 添加依赖

在根目录 `settings.gradle.kts` 中添加 JitPack 仓库：

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
```

在 `app/build.gradle.kts` 中添加依赖：

```kotlin
dependencies {
    implementation("com.github.yang0hui:FaceAgingAndroid:FaceAging1.0.0")
}
```

### 2. 初始化

```kotlin
val agingEngine = FaceAgingEngine()
val analysisEngine = FaceAnalysisEngine()

// 后台初始化（只需一次，首次约 5-10 秒）
lifecycleScope.launch(Dispatchers.IO) {
    agingEngine.init(context)
}
```

### 3. 衰老预测

```kotlin
lifecycleScope.launch {
    val result = agingEngine.predictAging(
        bitmap = faceBitmap,
        sourceAge = 25,    // 当前年龄
        targetAge = 60     // 目标年龄
    )
    
    result?.let {
        imageView.setImageBitmap(it)
    }
}
```

### 4. 人脸分析

```kotlin
lifecycleScope.launch {
    val result = analysisEngine.analyze(bitmap)
    
    if (result.hasFace) {
        // 朝向
        Log.d("Face", "朝向: ${result.orientationLabel}")  // "左脸"/"正脸"/"右脸"
        
        // 3D 关键点渲染图
        imageView.setImageBitmap(result.landmarkImage)
        
        // 9 个关键特征点坐标
        for (point in result.keyPoints) {
            Log.d("Face", "${point.name}: x=${point.x}, y=${point.y}, z=${point.z}")
        }
    }
}
```

### 5. 释放资源

```kotlin
agingEngine.release()
```

## API 参考

### FaceAgingEngine

| 方法 | 说明 |
|------|------|
| `init(context)` | 初始化模型（必须） |
| `predictAging(bitmap, sourceAge, targetAge, marginScale, featherRatio)` | 衰老预测，返回 `Bitmap?` |
| `reblend(bitmap, featherRatio)` | 调整羽化重新融合（无需重新推理） |
| `release()` | 释放资源 |

### FaceAnalysisEngine

| 方法 | 说明 |
|------|------|
| `analyze(bitmap)` | 分析人脸，返回 `FaceAnalysisResult` |

### FaceAnalysisResult

| 属性 | 类型 | 说明 |
|------|------|------|
| `hasFace` | Boolean | 是否检测到人脸 |
| `orientation` | FaceOrientation? | 朝向枚举 |
| `orientationLabel` | String? | "左脸"/"正脸"/"右脸" |
| `landmarkImage` | Bitmap? | 3D 关键点渲染图 |
| `landmarkCount` | Int | 网格点数量（468） |
| `keyPoints` | List\<KeyPointPosition\> | 9 个关键特征点坐标 |

### 9 个关键特征点

| 名称 | 说明 |
|------|------|
| LEFT_EYE | 左眼中心 |
| RIGHT_EYE | 右眼中心 |
| NOSE_TIP | 鼻尖 |
| UPPER_LIP | 上唇 |
| LOWER_LIP | 下唇 |
| MOUTH_LEFT | 左嘴角 |
| MOUTH_RIGHT | 右嘴角 |
| FOREHEAD | 额头 |
| CHIN | 下巴 |

## 要求

- minSdk: 24 (Android 7.0)
- compileSdk: 34
