package com.github.toober77.appupdater.buildlogic

import org.gradle.api.provider.Property

/**
 * [AppUpdaterAndroidAppPlugin] 的設定區塊（appUpdaterApp { ... }），
 * 同時支援 Kotlin DSL 與 Groovy DSL。
 */
abstract class AppUpdaterAppExtension {
    /** 預設 35；也可直接在 android { compileSdk = ... } 覆寫 */
    abstract val compileSdk: Property<Int>

    /** 預設 35；也可直接在 android { defaultConfig { targetSdk = ... } } 覆寫 */
    abstract val targetSdk: Property<Int>

    /** 外部 release 簽章 properties 檔路徑；找不到時不簽章，不會讓建置失敗 */
    abstract val signingPropertiesPath: Property<String>

    /** 可覆寫 signingPropertiesPath 的自訂環境變數名稱（例如 "FISHTTS_SIGNING_PROPERTIES"） */
    abstract val signingPropertiesEnvVar: Property<String>

    /** app 專用的簽章環境變數前綴，例如 "MOBILEBARCODE" → MOBILEBARCODE_STORE_FILE */
    abstract val signingEnvPrefix: Property<String>
}
