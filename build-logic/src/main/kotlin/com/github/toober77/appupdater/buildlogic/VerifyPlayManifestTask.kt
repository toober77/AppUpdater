package com.github.toober77.appupdater.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

object PlayManifestVerifier {
    const val FORBIDDEN_PERMISSION = "android.permission.REQUEST_INSTALL_PACKAGES"
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    fun findForbiddenPermissions(manifestXml: String): List<String> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(manifestXml)))
        val found = mutableListOf<String>()
        for (tag in listOf("uses-permission", "uses-permission-sdk-23")) {
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as? Element ?: continue
                val name = el.getAttributeNS(ANDROID_NS, "name").ifEmpty { el.getAttribute("android:name") }
                if (name == FORBIDDEN_PERMISSION || name.endsWith(".REQUEST_INSTALL_PACKAGES")) {
                    found.add(name)
                }
            }
        }
        return found
    }
}

/**
 * 檢查 play variant 合併後的 AndroidManifest.xml 不含 REQUEST_INSTALL_PACKAGES。
 */
@CacheableTask
abstract class VerifyPlayManifestTask : DefaultTask() {
    @get:Input
    abstract val variantName: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:OutputFile
    abstract val reportFile: RegularFileProperty

    @TaskAction
    fun verify() {
        val manifestFile = mergedManifest.get().asFile
        val xml = manifestFile.readText(Charsets.UTF_8)
        val forbidden = PlayManifestVerifier.findForbiddenPermissions(xml)
        if (forbidden.isNotEmpty()) {
            throw GradleException(
                "Play variant '${variantName.get()}' 的合併 AndroidManifest.xml 不可包含 " +
                    "${forbidden.joinToString(", ")}（檔案：${manifestFile.absolutePath}）。" +
                    "請確認 play flavor 沒有引用 updater-github 或自行宣告安裝套件權限。",
            )
        }
        val out = reportFile.get().asFile
        out.parentFile.mkdirs()
        out.writeText("OK: ${variantName.get()} has no REQUEST_INSTALL_PACKAGES\n", Charsets.UTF_8)
    }
}
