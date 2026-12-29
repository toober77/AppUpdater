package com.github.toober77.appupdater.buildlogic

import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.TaskProvider
import java.util.Locale

/**
 * HY 各 Android app 共用的建置設定外掛（id: com.github.toober77.appupdater.android-app）：
 * - 預設 compileSdk / targetSdk = 35（可由 app 覆寫）
 * - flavorDimension "distribution" + github / play 兩個 flavor（不加 applicationIdSuffix）
 * - 從外部 properties 檔讀取 release 簽章（找不到時不簽章，不中斷建置）
 * - 便利指令 releaseGithub（assembleGithubRelease）與 releasePlay（bundlePlayRelease）
 * - 自動檢查所有 play variant 合併後的 Manifest 不含 REQUEST_INSTALL_PACKAGES
 */
class AppUpdaterAndroidAppPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("appUpdaterApp", AppUpdaterAppExtension::class.java)

        var androidPluginApplied = false
        project.pluginManager.withPlugin("com.android.application") {
            androidPluginApplied = true
            configureAndroidApp(project, extension)
        }

        project.afterEvaluate {
            if (!androidPluginApplied) {
                throw GradleException(
                    "外掛 'com.github.toober77.appupdater.android-app' 必須搭配 'com.android.application' 使用。",
                )
            }
        }
    }

    private fun configureAndroidApp(project: Project, extension: AppUpdaterAppExtension) {
        val android = project.extensions.getByType(ApplicationExtension::class.java)
        val components = project.extensions.getByType(ApplicationAndroidComponentsExtension::class.java)

        // 1. 預設 compileSdk / targetSdk = 35（app 在 android { ... } 內可直接覆寫）
        if (android.compileSdk == null) {
            android.compileSdk = DEFAULT_SDK
        }
        if (android.defaultConfig.targetSdk == null) {
            android.defaultConfig.targetSdk = DEFAULT_SDK
        }

        // 2. 發行管道 flavor：github / play，不加 applicationIdSuffix
        if (!android.flavorDimensions.contains(FLAVOR_DIMENSION)) {
            android.flavorDimensions += FLAVOR_DIMENSION
        }
        android.productFlavors.maybeCreate("github").apply {
            dimension = FLAVOR_DIMENSION
        }
        android.productFlavors.maybeCreate("play").apply {
            dimension = FLAVOR_DIMENSION
        }

        // 3. 在 app 的 android { ... } 與 appUpdaterApp { ... } 評估完後，套用覆寫與外部簽章
        components.finalizeDsl { dsl ->
            if (extension.compileSdk.isPresent) {
                dsl.compileSdk = extension.compileSdk.get()
            }
            if (extension.targetSdk.isPresent) {
                dsl.defaultConfig.targetSdk = extension.targetSdk.get()
            }

            val gradlePropPath = project.providers.gradleProperty(SigningConfigResolver.GRADLE_PROPERTY).orNull
            val propsPath = SigningConfigResolver.resolvePath(
                gradlePropertyPath = gradlePropPath,
                customEnvVarName = extension.signingPropertiesEnvVar.orNull,
                extensionPath = extension.signingPropertiesPath.orNull,
            )
            val propsFile = try {
                propsPath?.let { project.file(it) }
            } catch (_: Exception) {
                null
            }
            val creds = SigningConfigResolver.resolve(
                propertiesFile = propsFile,
                projectDir = project.projectDir,
                envPrefix = extension.signingEnvPrefix.orNull,
                gradleLookup = { name -> project.providers.gradleProperty(name).orNull },
                envLookup = { name -> project.providers.environmentVariable(name).orNull },
            )
            if (creds != null) {
                val releaseSigning = dsl.signingConfigs.maybeCreate("release").apply {
                    storeFile = creds.storeFile
                    storePassword = creds.storePassword
                    keyAlias = creds.keyAlias
                    keyPassword = creds.keyPassword
                }
                val releaseBuildType = dsl.buildTypes.getByName("release")
                if (releaseBuildType.signingConfig == null) {
                    releaseBuildType.signingConfig = releaseSigning
                }
            } else {
                project.logger.info("[AppUpdater] 找不到完整有效的簽章設定，release 將不簽章。")
            }
        }

        // 4. 自動驗證每個 play variant 合併後的 Manifest 不含 REQUEST_INSTALL_PACKAGES
        val playVerifyTasks = mutableListOf<Pair<String, TaskProvider<VerifyPlayManifestTask>>>()
        components.onVariants(
            components.selector().withFlavor(FLAVOR_DIMENSION to "play"),
        ) { variant ->
            val capName = variant.name.replaceFirstChar { it.titlecase(Locale.ROOT) }
            val verifyTask = project.tasks.register(
                "verify${capName}ManifestNoInstallPermission",
                VerifyPlayManifestTask::class.java,
            ) { task ->
                task.group = "verification"
                task.description = "確認 ${variant.name} 合併後的 AndroidManifest.xml 不含 REQUEST_INSTALL_PACKAGES"
                task.variantName.set(variant.name)
                task.mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
                task.reportFile.set(
                    project.layout.buildDirectory.file("reports/appupdater/play-manifest-${variant.name}.txt"),
                )
            }
            playVerifyTasks += capName to verifyTask
        }

        // 5. 掛載 play manifest 檢查到建置與 check，並註冊 releaseGithub / releasePlay 便利指令
        project.afterEvaluate {
            for ((capName, verifyTask) in playVerifyTasks) {
                listOf("assemble$capName", "bundle$capName", "check").forEach { taskName ->
                    project.tasks.findByName(taskName)?.dependsOn(verifyTask)
                }
            }

            if (project.tasks.findByName("releaseGithub") == null) {
                project.tasks.register("releaseGithub") { task ->
                    task.group = "build"
                    task.description = "建置 GitHub 版 APK"
                    task.dependsOn("assembleGithubRelease")
                }
            }
            if (project.tasks.findByName("releasePlay") == null) {
                project.tasks.register("releasePlay") { task ->
                    task.group = "build"
                    task.description = "建置 Play 版 AAB"
                    task.dependsOn("bundlePlayRelease")
                }
            }
        }
    }

    companion object {
        const val DEFAULT_SDK = 35
        const val FLAVOR_DIMENSION = "distribution"
    }
}
