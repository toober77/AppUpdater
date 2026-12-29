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
    enum class Field(val key: String, val suffix: String) {
        STORE_FILE("storeFile", "STORE_FILE"),
        STORE_PASSWORD("storePassword", "STORE_PASSWORD"),
        KEY_ALIAS("keyAlias", "KEY_ALIAS"),
        KEY_PASSWORD("keyPassword", "KEY_PASSWORD"),
        ;

        val gradleProperty: String get() = "appupdater." + key
    }

    const val DEFAULT_ENV_PREFIX = "APPUPDATER"

    fun envName(prefix: String, field: Field): String =
        prefix.trim().trimEnd('_') + "_" + field.suffix

    /**
     * 逐欄位合併簽章資訊。優先順序：
     * Gradle 參數 > app 專用前綴環境變數 > APPUPDATER_* 環境變數 > properties 檔。
     * 合併後欄位不齊、檔案不存在或讀取失敗時回傳 null（不簽章）。
     */
    fun resolve(
        propertiesFile: File?,
        projectDir: File,
        envPrefix: String?,
        gradleLookup: (String) -> String? = { null },
        envLookup: (String) -> String? = { System.getenv(it) },
    ): SigningCredentials? = try {
        val props = Properties()
        if (propertiesFile != null && propertiesFile.isFile) {
            try {
                propertiesFile.inputStream().use { props.load(it) }
            } catch (_: Exception) {
                props.clear()
            }
        }

        val customPrefix = envPrefix?.trim()?.trimEnd('_')?.takeIf { it.isNotEmpty() }
        var storeFromFileOverride = false

        fun nonBlank(v: String?): String? = v?.trim()?.takeIf { it.isNotEmpty() }

        val values = Field.values().associateWith { field ->
            val override = nonBlank(gradleLookup(field.gradleProperty))
                ?: customPrefix?.let { nonBlank(envLookup(envName(it, field))) }
                ?: nonBlank(envLookup(envName(DEFAULT_ENV_PREFIX, field)))
            if (field == Field.STORE_FILE && override != null) storeFromFileOverride = true
            override ?: nonBlank(props.getProperty(field.key))
        }

        val storePath = values[Field.STORE_FILE]
        val storePassword = values[Field.STORE_PASSWORD]
        val keyAlias = values[Field.KEY_ALIAS]
        val keyPassword = values[Field.KEY_PASSWORD]
        if (storePath == null || storePassword == null || keyAlias == null || keyPassword == null) {
            null
        } else {
            val raw = File(storePath)
            val resolved = when {
                raw.isAbsolute -> raw
                storeFromFileOverride -> File(projectDir, storePath)
                propertiesFile != null && propertiesFile.parentFile != null -> File(propertiesFile.parentFile, storePath)
                else -> File(projectDir, storePath)
            }
            if (!resolved.isFile) null
            else SigningCredentials(resolved, storePassword, keyAlias, keyPassword)
        }
    } catch (_: Exception) {
        null
    }

}
