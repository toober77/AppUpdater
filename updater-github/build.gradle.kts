plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.github.toober77.appupdater.github"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    publishing {
        singleVariant("release") {
            withSourcesJar()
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
    api(project(":updater-core"))
    implementation("androidx.core:core:1.15.0")
    testImplementation("junit:junit:4.13.2")
    // JVM 單元測試需要真正的 org.json 實作（android.jar 內的是 stub）
    testImplementation("org.json:json:20240303")
}

apply(from = rootProject.file("publish.gradle.kts"))
