plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.github.toober77.appupdater.android-app")
}

// 範例 app：示範 build-logic 外掛 + github / play 兩個 flavor + AboutUpdateView 與 UpdateBadge（不會發佈）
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
}

dependencies {
    "githubImplementation"(project(":updater-github"))
    "playImplementation"(project(":updater-play"))
}
