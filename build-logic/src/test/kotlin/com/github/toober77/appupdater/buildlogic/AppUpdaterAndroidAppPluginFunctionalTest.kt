package com.github.toober77.appupdater.buildlogic

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppUpdaterAndroidAppPluginFunctionalTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun buildLogicDir(): String = File(System.getProperty("user.dir")).canonicalPath.replace("\\", "/")

    private fun sdkDir(): String =
        System.getenv("ANDROID_HOME")
            ?: System.getenv("ANDROID_SDK_ROOT")
            ?: "/home/box/android-sdk"

    private fun writeLocalProperties(projectDir: File) {
        File(projectDir, "local.properties").writeText("sdk.dir=${sdkDir()}\n")
    }

    private fun writeMinimalManifest(appDir: File, relativePath: String = "src/main/AndroidManifest.xml", extraPermission: String? = null) {
        val f = File(appDir, relativePath)
        f.parentFile.mkdirs()
        val permLine = extraPermission?.let { "    <uses-permission android:name=\"$it\" />\n" }.orEmpty()
        f.writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
                "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n" +
                permLine +
                "    <application android:label=\"TestApp\" />\n" +
                "</manifest>\n",
        )
    }

    @Test
    fun kotlinDsl_configuresFlavorsTasksSigningAndPlayManifestCheck() {
        val root = temp.newFolder("kts-app")
        writeLocalProperties(root)
        File(root, "settings.gradle.kts").writeText(
            """
            pluginManagement {
                includeBuild("${buildLogicDir()}")
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "KtsTestApp"
            include(":app")
            """.trimIndent(),
        )
        File(root, "build.gradle.kts").writeText(
            """
            plugins {
                id("com.android.application") version "8.7.3" apply false
            }
            """.trimIndent(),
        )
        val appDir = File(root, "app").apply { mkdirs() }
        writeMinimalManifest(appDir)
        File(appDir, "build.gradle.kts").writeText(
            """
            plugins {
                id("com.android.application")
                id("com.github.toober77.appupdater.android-app")
            }

            appUpdaterApp {
                signingPropertiesPath.set("/nonexistent/should-not-fail.properties")
            }

            android {
                namespace = "com.example.ktstest"
                defaultConfig {
                    applicationId = "com.example.ktstest"
                    minSdk = 26
                    versionCode = 1
                    versionName = "1.0.0"
                }
            }

            tasks.register("printConfig") {
                doLast {
                    println("COMPILE_SDK=" + android.compileSdk)
                    println("TARGET_SDK=" + android.defaultConfig.targetSdk)
                    println("FLAVORS=" + android.productFlavors.names.sorted().joinToString(","))
                    println("SUFFIX_GH=" + (android.productFlavors.getByName("github").applicationIdSuffix ?: "NONE"))
                    println("SUFFIX_PLAY=" + (android.productFlavors.getByName("play").applicationIdSuffix ?: "NONE"))
                    println("RELEASE_SIGNING=" + (android.buildTypes.getByName("release").signingConfig?.name ?: "UNSIGNED"))
                    println("HAS_RELEASE_GH=" + (tasks.findByName("releaseGithub") != null))
                    println("HAS_RELEASE_PLAY=" + (tasks.findByName("releasePlay") != null))
                }
            }
            """.trimIndent(),
        )

        val res = GradleRunner.create()
            .withProjectDir(root)
            .withArguments("printConfig", ":app:assemblePlayDebug", "--stacktrace")
            .build()

        assertTrue(res.output.contains("COMPILE_SDK=35"))
        assertTrue(res.output.contains("TARGET_SDK=35"))
        assertTrue(res.output.contains("FLAVORS=github,play"))
        assertTrue(res.output.contains("SUFFIX_GH=NONE"))
        assertTrue(res.output.contains("SUFFIX_PLAY=NONE"))
        assertTrue(res.output.contains("RELEASE_SIGNING=UNSIGNED"))
        assertTrue(res.output.contains("HAS_RELEASE_GH=true"))
        assertTrue(res.output.contains("HAS_RELEASE_PLAY=true"))
        assertEquals(
            TaskOutcome.SUCCESS,
            res.task(":app:verifyPlayDebugManifestNoInstallPermission")?.outcome,
        )

        // 注入 REQUEST_INSTALL_PACKAGES 到 play manifest -> 建置必須失敗
        writeMinimalManifest(
            appDir,
            relativePath = "src/play/AndroidManifest.xml",
            extraPermission = "android.permission.REQUEST_INSTALL_PACKAGES",
        )
        val failRes = GradleRunner.create()
            .withProjectDir(root)
            .withArguments(":app:assemblePlayDebug")
            .buildAndFail()

        assertTrue(
            "Expected REQUEST_INSTALL_PACKAGES failure message, got:\n${failRes.output}",
            failRes.output.contains("REQUEST_INSTALL_PACKAGES"),
        )
    }

    @Test
    fun groovyDsl_configuresSigningAndFailsWhenPlayHasInstallPermission() {
        val root = temp.newFolder("groovy-app")
        writeLocalProperties(root)

        // 建立假的 keystore 與 signing properties 以驗證 -P 覆寫與載入
        val signDir = File(root, "signing").apply { mkdirs() }
        val dummyJks = File(signDir, "test.jks").apply { writeText("placeholder") }
        val signProps = File(signDir, "test.properties").apply {
            writeText(
                """
                storeFile=${dummyJks.absolutePath}
                storePassword=pass
                keyAlias=alias
                keyPassword=pass
                """.trimIndent(),
            )
        }

        File(root, "settings.gradle").writeText(
            """
            pluginManagement {
                includeBuild("${buildLogicDir()}")
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = 'GroovyTestApp'
            include ':app'
            """.trimIndent(),
        )
        File(root, "build.gradle").writeText(
            """
            plugins {
                id 'com.android.application' version '8.7.3' apply false
            }
            """.trimIndent(),
        )
        val appDir = File(root, "app").apply { mkdirs() }
        writeMinimalManifest(appDir)
        File(appDir, "build.gradle").writeText(
            """
            plugins {
                id 'com.android.application'
                id 'com.github.toober77.appupdater.android-app'
            }

            appUpdaterApp {
                compileSdk = 35
                targetSdk = 34
                signingPropertiesPath = '/nonexistent/fallback.properties'
                signingPropertiesEnvVar = 'GROOVY_TEST_SIGNING'
            }

            android {
                namespace 'com.example.groovytest'
                defaultConfig {
                    applicationId 'com.example.groovytest'
                    minSdk 26
                    versionCode 1
                    versionName '1.0.0'
                }
            }

            tasks.register('printGroovyConfig') {
                doLast {
                    println 'TARGET_SDK=' + android.defaultConfig.targetSdk
                    println 'RELEASE_SIGNING=' + (android.buildTypes.release.signingConfig?.name ?: 'UNSIGNED')
                    println 'FLAVORS=' + android.productFlavors.names.sort().join(',')
                }
            }
            """.trimIndent(),
        )

        val res = GradleRunner.create()
            .withProjectDir(root)
            .withArguments(
                "printGroovyConfig",
                ":app:assemblePlayDebug",
                "-Pappupdater.signingProperties=${signProps.absolutePath}",
                "--stacktrace",
            )
            .build()

        assertTrue(res.output.contains("TARGET_SDK=34"))
        assertTrue(res.output.contains("RELEASE_SIGNING=release"))
        assertTrue(res.output.contains("FLAVORS=github,play"))
        assertEquals(
            TaskOutcome.SUCCESS,
            res.task(":app:verifyPlayDebugManifestNoInstallPermission")?.outcome,
        )

        // 在 Groovy 專案注入權限 -> 建置必須失敗
        writeMinimalManifest(
            appDir,
            relativePath = "src/main/AndroidManifest.xml",
            extraPermission = "android.permission.REQUEST_INSTALL_PACKAGES",
        )
        val failRes = GradleRunner.create()
            .withProjectDir(root)
            .withArguments(":app:assemblePlayDebug")
            .buildAndFail()

        assertTrue(failRes.output.contains("REQUEST_INSTALL_PACKAGES"))
    }
}
