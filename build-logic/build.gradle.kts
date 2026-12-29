import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `java-gradle-plugin`
    kotlin("jvm") version "2.0.21"
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // 使用 compileOnly 避免強制覆蓋 app 自己的 AGP 版本（8.5.x / 8.7.x 皆相容）
    compileOnly("com.android.tools.build:gradle-api:8.7.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation(gradleTestKit())
}

gradlePlugin {
    plugins {
        register("appUpdaterAndroidApp") {
            id = "com.github.toober77.appupdater.android-app"
            implementationClass = "com.github.toober77.appupdater.buildlogic.AppUpdaterAndroidAppPlugin"
        }
    }
}
