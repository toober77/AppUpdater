package com.github.toober77.appupdater.github

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GithubReleaseLogicTest {

    @Test
    fun compare_basic() {
        assertTrue(GithubReleaseLogic.isNewer("v1.2.0", "1.1.9"))
        assertTrue(GithubReleaseLogic.isNewer("1.10.0", "1.9.3"))
        assertTrue(GithubReleaseLogic.isNewer("v2", "1.9.9"))
        assertFalse(GithubReleaseLogic.isNewer("v1.2", "1.2.0"))
        assertFalse(GithubReleaseLogic.isNewer("1.0.0", "1.0.1"))
        assertEquals(0, GithubReleaseLogic.compareVersions("V1.2.0", "v1.2"))
        assertEquals(1, GithubReleaseLogic.compareVersions("1.2.1", "1.2"))
        assertEquals(-1, GithubReleaseLogic.compareVersions("1.2", "1.2.1"))
    }

    @Test
    fun compare_fourParts_andSuffix() {
        assertTrue(GithubReleaseLogic.isNewer("1.2.3.4", "1.2.3"))
        assertTrue(GithubReleaseLogic.isNewer("v1.3.0-beta", "1.2.0"))
    }

    @Test
    fun compare_invalid_neverNewer() {
        assertFalse(GithubReleaseLogic.isNewer("latest", "1.0.0"))
        assertFalse(GithubReleaseLogic.isNewer("1.0.1", "?"))
        assertFalse(GithubReleaseLogic.isNewer(null, "1.0"))
        assertFalse(GithubReleaseLogic.isNewer("1.2.3.4.5", "1.0"))
        assertNull(GithubReleaseLogic.parseVersion(""))
        assertNull(GithubReleaseLogic.parseVersion("1.a"))
    }

    private val json = """
        {
          "tag_name": "v1.7.0",
          "html_url": "https://github.com/toober77/MobileBarcode/releases/tag/v1.7.0",
          "draft": false,
          "prerelease": false,
          "body": "修正錯誤\n新增功能",
          "assets": [
            {"name": "mapping.txt", "browser_download_url": "https://example.com/mapping.txt", "size": 10},
            {"name": "other-1.7.0.apk", "browser_download_url": "https://example.com/other.apk", "size": 111},
            {"name": "MobileBarcode-v1.7.0.apk", "browser_download_url": "https://example.com/mb.apk", "size": 222}
          ]
        }
    """.trimIndent()

    @Test
    fun parse_prefersAppNameApk() {
        val r = GithubReleaseLogic.parseLatestRelease(json, "MobileBarcode")!!
        assertEquals("v1.7.0", r.tagName)
        assertEquals("MobileBarcode-v1.7.0.apk", r.apkName)
        assertEquals("https://example.com/mb.apk", r.apkUrl)
        assertEquals(222L, r.apkSize)
        assertEquals("修正錯誤\n新增功能", r.notes)
        assertEquals("https://github.com/toober77/MobileBarcode/releases/tag/v1.7.0", r.htmlUrl)
    }

    @Test
    fun parse_fallsBackToFirstApk() {
        val r = GithubReleaseLogic.parseLatestRelease(json, "SomethingElse")!!
        assertEquals("other-1.7.0.apk", r.apkName)
    }

    @Test
    fun parse_skipsDraftAndPrerelease() {
        assertNull(GithubReleaseLogic.parseLatestRelease(json.replace("\"draft\": false", "\"draft\": true"), "MobileBarcode"))
        assertNull(GithubReleaseLogic.parseLatestRelease(json.replace("\"prerelease\": false", "\"prerelease\": true"), "MobileBarcode"))
    }

    @Test
    fun parse_invalid() {
        assertNull(GithubReleaseLogic.parseLatestRelease(null, null))
        assertNull(GithubReleaseLogic.parseLatestRelease("", null))
        assertNull(GithubReleaseLogic.parseLatestRelease("not json", null))
        assertNull(GithubReleaseLogic.parseLatestRelease("{\"message\": \"Not Found\"}", null))
        assertNull(GithubReleaseLogic.parseLatestRelease("{\"tag_name\": \"nightly\"}", null))
    }

    @Test
    fun parse_noApkAsset_stillReturnsRelease() {
        val r = GithubReleaseLogic.parseLatestRelease("{\"tag_name\": \"v2.0.0\", \"assets\": []}", null)!!
        assertEquals("v2.0.0", r.tagName)
        assertNull(r.apkUrl)
    }

    @Test
    fun url() {
        assertEquals(
            "https://api.github.com/repos/toober77/MobileBarcode/releases/latest",
            GithubReleaseLogic.latestReleaseUrl("toober77/MobileBarcode"),
        )
    }
}
