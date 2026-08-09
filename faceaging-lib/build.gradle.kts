plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.faceaging"
    compileSdk = 34

    defaultConfig {
        minSdk = 24
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            consumerProguardFiles("consumer-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    // ONNX 模型文件不压缩
    androidResources {
        noCompress += listOf("onnx")
    }
}

dependencies {
    // ML Kit Face Mesh Detection (468个3D网格点)
    api("com.google.mlkit:face-mesh-detection:16.0.0-beta1")

    // ONNX Runtime（FRAN 人脸重龄模型推理）
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.27.0")

    // 协程
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
}
