plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "local.stegovault"
    compileSdk = 35

    defaultConfig {
        applicationId = "local.stegovault"
        minSdk = 29
        targetSdk = 35
        versionCode = 2
        versionName = "1.0"
        ndk { abiFilters += "arm64-v8a" }
    }

    // 直接打包 Rust 产物：android-app/../rust-core/dist/<abi>/libstegovault_core.so
    // 目录不存在时照常编译，运行时进入 Demo Mode。
    sourceSets {
        getByName("main") {
            jniLibs.srcDirs("../../rust-core/dist")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    testImplementation("junit:junit:4.13.2")
    // 仅单元测试：JVM 上的 android.jar 里 org.json 是空桩，需要真实现；不进 APK。
    testImplementation("org.json:json:20240303")
}
