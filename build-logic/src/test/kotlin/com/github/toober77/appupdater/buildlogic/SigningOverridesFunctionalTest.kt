package com.github.toober77.appupdater.buildlogic

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SigningOverridesFunctionalTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val suffixes = listOf("STORE_FILE", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")

    private fun setup(groovy: Boolean, prefix: Boolean, properties: Boolean): File {
        val root = temp.newFolder()
        val sdk = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT") ?: "/home/box/android-sdk"
        File(root, "local.properties").writeText("sdk.dir=" + sdk + "\n")
        val logic = File(System.getProperty("user.dir")).canonicalPath.replace('\\', '/')
        val ext = if (groovy) ".gradle" else ".gradle.kts"

        File(root, "settings" + ext).writeText(
            """
            pluginManagement {
                includeBuild("LOGIC")
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositories {
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "SigningTest"
            include(":app")
            """.trimIndent().replace("LOGIC", logic),
        )

        File(root, "build" + ext).writeText(
            if (groovy) "plugins { id 'com.android.application' version '8.7.3' apply false }"
            else "plugins { id(\"com.android.application\") version \"8.7.3\" apply false }",
        )

        val signing = File(root, "signing").apply { mkdirs() }
        File(signing, "file.jks").writeText("placeholder")
        File(signing, "override.jks").writeText("placeholder")
        val props = File(signing, "signing.properties")
        if (properties) {
            props.writeText(
                "storeFile=file.jks\nstorePassword=fileStore\nkeyAlias=fileAlias\nkeyPassword=fileKey\n",
            )
        }

        val app = File(root, "app").apply { mkdirs() }
        File(app, "src/main").mkdirs()
        File(app, "src/main/AndroidManifest.xml").writeText(
            "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\"><application android:label=\"Test\"/></manifest>",
        )
        File(app, "relative.jks").writeText("placeholder")

        val propsPath = props.absolutePath.replace('\\', '/')
        val config = if (groovy) {
            """
            plugins {
                id 'com.android.application'
                id 'com.github.toober77.appupdater.android-app'
            }
            appUpdaterApp {
                signingPropertiesPath = 'PROPS'
                PREFIX
            }
            android {
                namespace 'com.example.signing'
                defaultConfig {
                    applicationId 'com.example.signing'
                    minSdk 26
                    versionCode 1
                    versionName '1.0'
                }
            }
            tasks.register('printSigning') {
                doLast {
                    def c = android.buildTypes.release.signingConfig
                    if (c == null) {
                        println 'SIGNING=UNSIGNED'
                    } else {
                        println 'SIGNING=' + c.storeFile.name + '|' + c.storePassword + '|' + c.keyAlias + '|' + c.keyPassword
                    }
                }
            }
            """.trimIndent().replace("PREFIX", if (prefix) "signingEnvPrefix = 'MOBILEBARCODE'" else "")
        } else {
            """
            plugins {
                id("com.android.application")
                id("com.github.toober77.appupdater.android-app")
            }
            appUpdaterApp {
                signingPropertiesPath.set("PROPS")
                PREFIX
            }
            android {
                namespace = "com.example.signing"
                defaultConfig {
                    applicationId = "com.example.signing"
                    minSdk = 26
                    versionCode = 1
                    versionName = "1.0"
                }
            }
            tasks.register("printSigning") {
                doLast {
                    val c = android.buildTypes.getByName("release").signingConfig
                    if (c == null) {
                        println("SIGNING=UNSIGNED")
                    } else {
                        println("SIGNING=" + c.storeFile?.name + "|" + c.storePassword + "|" + c.keyAlias + "|" + c.keyPassword)
                    }
                }
            }
            """.trimIndent().replace("PREFIX", if (prefix) "signingEnvPrefix.set(\"MOBILEBARCODE\")" else "")
        }
        File(app, "build" + ext).writeText(config.replace("PROPS", propsPath))
        return root
    }

    private fun run(
        root: File,
        env: Map<String, String> = emptyMap(),
        args: List<String> = emptyList(),
    ): BuildResult {
        val clean = System.getenv().toMutableMap()
        clean.remove("APPUPDATER_SIGNING_PROPERTIES")
        for (prefix in listOf("APPUPDATER", "MOBILEBARCODE")) {
            suffixes.forEach { clean.remove(prefix + "_" + it) }
        }
        clean.putAll(env)
        return GradleRunner.create()
            .withProjectDir(root)
            .withEnvironment(clean)
            .withArguments(listOf(":app:printSigning", "--stacktrace") + args)
            .build()
    }

    private fun env(prefix: String, root: File, tag: String): Map<String, String> = mapOf(
        prefix + "_STORE_FILE" to File(root, "signing/override.jks").absolutePath,
        prefix + "_STORE_PASSWORD" to tag + "Store",
        prefix + "_KEY_ALIAS" to tag + "Alias",
        prefix + "_KEY_PASSWORD" to tag + "Key",
    )

    private fun assertSigning(expected: String, result: BuildResult) {
        assertTrue(
            "Expected SIGNING=" + expected + "\n" + result.output,
            result.output.lineSequence().any { it.trim() == "SIGNING=" + expected },
        )
    }

    @Test
    fun kotlinDsl_envAndGradlePropertiesOverrideFilePerField() {
        val root = setup(groovy = false, prefix = true, properties = true)

        assertSigning("file.jks|fileStore|fileAlias|fileKey", run(root))

        val generic = env("APPUPDATER", root, "generic")
        assertSigning("override.jks|genericStore|genericAlias|genericKey", run(root, generic))

        val mixed = generic + mapOf("MOBILEBARCODE_KEY_ALIAS" to "mobileAlias")
        assertSigning("override.jks|genericStore|mobileAlias|genericKey", run(root, mixed))

        assertSigning(
            "relative.jks|gradleStore|mobileAlias|genericKey",
            run(
                root,
                mixed,
                listOf("-Pappupdater.storeFile=relative.jks", "-Pappupdater.storePassword=gradleStore"),
            ),
        )

        assertSigning(
            "file.jks|fileStore|gradleAlias|gradleKey",
            run(root, args = listOf("-Pappupdater.keyAlias=gradleAlias", "-Pappupdater.keyPassword=gradleKey")),
        )
    }

    @Test
    fun groovyDsl_customPrefixWithoutFileAndMissingValuesStayUnsigned() {
        val root = setup(groovy = true, prefix = true, properties = false)

        assertSigning("UNSIGNED", run(root))

        val custom = env("MOBILEBARCODE", root, "mobile")
        assertSigning("override.jks|mobileStore|mobileAlias|mobileKey", run(root, custom))

        assertSigning("UNSIGNED", run(root, custom - "MOBILEBARCODE_KEY_PASSWORD"))
        assertSigning(
            "UNSIGNED",
            run(root, custom + mapOf("MOBILEBARCODE_STORE_FILE" to File(root, "missing.jks").absolutePath)),
        )

        assertSigning(
            "UNSIGNED",
            run(root, args = listOf("-Pappupdater.storeFile=relative.jks")),
        )

        val allGradle = run(
            root,
            args = listOf(
                "-Pappupdater.storeFile=relative.jks",
                "-Pappupdater.storePassword=gStore",
                "-Pappupdater.keyAlias=gAlias",
                "-Pappupdater.keyPassword=gKey",
                "-Pappupdater.signingProperties=" + File(root, "absent.properties").absolutePath,
            ),
        )
        assertSigning("relative.jks|gStore|gAlias|gKey", allGradle)
        assertFalse(allGradle.output.contains("BUILD FAILED"))
    }
}
