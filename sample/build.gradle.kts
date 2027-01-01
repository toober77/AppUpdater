plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.github.toober77.appupdater.android-app")
}

// 範例 app：示範 build-logic 外掛 + github / play 兩個 flavor + 設定頁 AboutUpdateView（主要）與無設定頁時的工具列更新圖示（替代）（不會發佈）
android {
    namespace = "com.github.toober77.appupdater.sample"

    defaultConfig {
        applicationId = "com.github.toober77.appupdater.sample"
        minSdk = 26
        versionCode = 1
        versionName = "1.0.0"
    }

    productFlavors {
        named("github") {
            manifestPlaceholders["appupdaterRepo"] = "toober77/MobileBarcode"
        }
    }

    buildTypes {
        release {
            // 驗證 R8 之後仍能找到正確的 Updater 實作
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    "githubImplementation"(project(":updater-github"))
    "playImplementation"(project(":updater-play"))
    // 只為了示範 Compose 版元件；View 版 app 不需要
    implementation(project(":updater-compose"))
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
}
