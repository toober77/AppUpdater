plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 範例 app：示範 github / play 兩個 flavor 如何引用 lib（不會發佈）
android {
    namespace = "com.github.toober77.appupdater.sample"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.github.toober77.appupdater.sample"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("github") {
            dimension = "distribution"
            manifestPlaceholders["appupdaterRepo"] = "toober77/MobileBarcode"
        }
        create("play") { dimension = "distribution" }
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

// 建議的便利指令：APK 給 GitHub、bundle 給 Play
tasks.register("releaseGithub") {
    group = "build"
    description = "建置 GitHub 版 APK"
    dependsOn("assembleGithubRelease")
}
tasks.register("releasePlay") {
    group = "build"
    description = "建置 Play 版 AAB"
    dependsOn("bundlePlayRelease")
}
