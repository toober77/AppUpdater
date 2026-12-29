package com.github.toober77.appupdater.buildlogic

import java.io.File
import java.util.Properties

data class SigningCredentials(
    val storeFile: File,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
)

/**
 * 從外部 properties 檔解析 release 簽章資訊。
 * 找不到檔案、欄位不齊或 keystore 檔案不存在時回傳 null（不中斷建置）。
 */
object SigningConfigResolver {
    const val GRADLE_PROPERTY = "appupdater.signingProperties"
    const val DEFAULT_ENV_VAR = "APPUPDATER_SIGNING_PROPERTIES"

    fun resolvePath(
        gradlePropertyPath: String?,
        customEnvVarName: String?,
        extensionPath: String?,
        envLookup: (String) -> String? = { System.getenv(it) },
    ): String? {
        gradlePropertyPath?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        customEnvVarName?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
            envLookup(name)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        envLookup(DEFAULT_ENV_VAR)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        extensionPath?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return null
    }

    fun load(propertiesFile: File): SigningCredentials? {
        if (!propertiesFile.isFile) return null
        val props = Properties()
        propertiesFile.inputStream().use { props.load(it) }
        val storePath = props.getProperty("storeFile")?.trim().orEmpty()
        val storePassword = props.getProperty("storePassword")?.trim().orEmpty()
        val keyAlias = props.getProperty("keyAlias")?.trim().orEmpty()
        val keyPassword = props.getProperty("keyPassword")?.trim().orEmpty()
        if (storePath.isEmpty() || storePassword.isEmpty() || keyAlias.isEmpty() || keyPassword.isEmpty()) {
            return null
        }
        val rawFile = File(storePath)
        val resolvedStore = if (rawFile.isAbsolute) rawFile else File(propertiesFile.parentFile, storePath)
        if (!resolvedStore.isFile) return null
        return SigningCredentials(
            storeFile = resolvedStore,
            storePassword = storePassword,
            keyAlias = keyAlias,
            keyPassword = keyPassword,
        )
    }
}
