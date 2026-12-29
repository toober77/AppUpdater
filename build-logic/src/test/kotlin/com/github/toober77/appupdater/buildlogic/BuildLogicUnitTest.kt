package com.github.toober77.appupdater.buildlogic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BuildLogicUnitTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun manifestVerifier_cleanManifest_passes() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.app">
                <uses-permission android:name="android.permission.INTERNET" />
                <!-- android.permission.REQUEST_INSTALL_PACKAGES in comment must be ignored -->
                <application android:label="Demo" />
            </manifest>
        """.trimIndent()
        assertTrue(PlayManifestVerifier.findForbiddenPermissions(xml).isEmpty())
    }

    @Test
    fun manifestVerifier_detectsRequestInstallPackages() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.app">
                <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />
                <application android:label="Demo" />
            </manifest>
        """.trimIndent()
        assertEquals(
            listOf(PlayManifestVerifier.FORBIDDEN_PERMISSION),
            PlayManifestVerifier.findForbiddenPermissions(xml),
        )
    }

    @Test
    fun manifestVerifier_detectsSdk23PermissionTag() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.app">
                <uses-permission-sdk-23 android:name="android.permission.REQUEST_INSTALL_PACKAGES" />
                <application android:label="Demo" />
            </manifest>
        """.trimIndent()
        assertEquals(
            listOf(PlayManifestVerifier.FORBIDDEN_PERMISSION),
            PlayManifestVerifier.findForbiddenPermissions(xml),
        )
    }

    @Test
    fun signingResolver_pathPriority() {
        val env = mapOf(
            "MY_APP_SIGN" to "/env/custom.properties",
            SigningConfigResolver.DEFAULT_ENV_VAR to "/env/default.properties",
        )
        assertEquals(
            "/gradle/prop.properties",
            SigningConfigResolver.resolvePath("/gradle/prop.properties", "MY_APP_SIGN", "/ext.properties") { env[it] },
        )
        assertEquals(
            "/env/custom.properties",
            SigningConfigResolver.resolvePath(null, "MY_APP_SIGN", "/ext.properties") { env[it] },
        )
        assertEquals(
            "/env/default.properties",
            SigningConfigResolver.resolvePath(null, "UNSET_VAR", "/ext.properties") { env[it] },
        )
        assertEquals(
            "/ext.properties",
            SigningConfigResolver.resolvePath(null, null, "/ext.properties") { null },
        )
        assertNull(SigningConfigResolver.resolvePath(null, null, null) { null })
    }

    @Test
    fun signingResolver_loadValidAndInvalid() {
        val dir = temp.newFolder("sign")
        val jks = File(dir, "release.jks").apply { writeText("dummy") }
        val props = File(dir, "release.properties").apply {
            writeText(
                """
                storeFile=release.jks
                storePassword=spass
                keyAlias=mykey
                keyPassword=kpass
                """.trimIndent(),
            )
        }
        val creds = SigningConfigResolver.load(props)
        assertNotNull(creds)
        assertEquals(jks.canonicalPath, creds!!.storeFile.canonicalPath)
        assertEquals("spass", creds.storePassword)
        assertEquals("mykey", creds.keyAlias)
        assertEquals("kpass", creds.keyPassword)

        // 找不到 properties 檔
        assertNull(SigningConfigResolver.load(File(dir, "missing.properties")))

        // keystore 不存在
        val brokenProps = File(dir, "broken.properties").apply {
            writeText("storeFile=nope.jks\nstorePassword=a\nkeyAlias=b\nkeyPassword=c\n")
        }
        assertNull(SigningConfigResolver.load(brokenProps))
    }
}
