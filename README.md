# AppUpdater

HY（toober77）各 Android app 共用的「檢查更新」library 與共用 Gradle 建置外掛，取代每支 app 各自維護的更新程式、設定頁「關於與更新」區塊與重複的 flavor／簽章／Manifest 檢查設定。
由 Gradle flavor 決定要接 GitHub 版（下載 APK 安裝）或 Google Play 版（Play 應用程式內更新），app 本身的程式碼兩邊完全相同。

## 模組與外掛

| 項目 | 用途 | 誰會用到 |
| --- | --- | --- |
| `build-logic/`（included build） | 共用 Gradle 外掛 `com.github.toober77.appupdater.android-app`：flavor、外部簽章、`releaseGithub`／`releasePlay`、Play Manifest 權限檢查、預設 SDK 35 | 選用；任何 KTS 或 Groovy app |
| `updater-core` | `Updater` 介面、預設更新視窗、更新說明（`ReleaseNotes`）、View 版「關於與更新」（`AboutUpdateView`）、小紅點工具（`UpdateBadge`） | 兩個 flavor（由下面兩個模組自動帶入） |
| `updater-github` | 查 GitHub Releases、下載 APK、引導允許未知來源、叫出系統安裝畫面；自帶 `INTERNET`、`REQUEST_INSTALL_PACKAGES` 與專用 FileProvider | 只有 `github` flavor |
| `updater-play` | Google Play In-App Updates（`com.google.android.play:app-update-ktx`），無法使用時改開 Play 商店頁；**不含** APK 下載與 `REQUEST_INSTALL_PACKAGES` | 只有 `play` flavor |
| `updater-compose` | 選用 Compose Material 3 元件：`AboutUpdateSection`、`UpdateBadgeBox`、`UpdateIconButton` | 只有使用 Jetpack Compose 的 app（非 Compose app 不要 include，零額外依賴） |

### 不打擾原則
- 不會自動跳出更新視窗；有新版只透過 `hasUpdate()` 讓 app 顯示小紅點。
- 沒有背景排程（不使用 WorkManager），只有 app 主動呼叫時才連網。
- 自動檢查每天最多一次，結果會快取；失敗就安靜略過。
- 更新說明只在「從桌面圖示開啟」且「更新後第一次開」時顯示一次。

## 安裝（git submodule）

在 app repo 的根目錄加入 submodule，並固定在指定的 tag：
```bash
git submodule add https://github.com/toober77/AppUpdater.git AppUpdater
cd AppUpdater && git checkout v1.1.0
cd ..
git add .gitmodules AppUpdater
git commit -m "Add AppUpdater submodule v1.1.0"
```

### 下載含 submodule 的 app
```bash
git clone --recursive <app repo 網址>

# 已經下載好的 app：
git submodule update --init
```

### 升級
切換到新的 tag 後，提交 app repo 記錄的 submodule 版本：
```bash
cd AppUpdater && git fetch --tags && git checkout vX.Y.Z
cd ..
git add AppUpdater
git commit -m "Update AppUpdater to vX.Y.Z"
```

## 共用 Gradle 建置設定（`build-logic/`）

外掛 ID：`com.github.toober77.appupdater.android-app`，同時支援 **Kotlin DSL（`.gradle.kts`）** 與 **Groovy DSL（`.gradle`）**，且使用 `compileOnly(gradle-api)`，相容 AGP 8.5.x／8.7.3、Kotlin 2.0.21 與 Gradle 8.13。

外掛自動提供：
- 預設 `compileSdk = 35`、`defaultConfig.targetSdk = 35`（app 可在 `android { ... }` 或 `appUpdaterApp { ... }` 覆寫）。
- `flavorDimensions += "distribution"` 與 `github`／`play` 兩個 flavor（不加 `applicationIdSuffix`）。
- 外部 release 簽章：讀取含 `storeFile`／`storePassword`／`keyAlias`／`keyPassword` 的 properties 檔，優先順序：
  1. Gradle 參數 `-Pappupdater.signingProperties=/path/to/app.properties`
  2. 自訂環境變數（`appUpdaterApp.signingPropertiesEnvVar`）
  3. 預設環境變數 `APPUPDATER_SIGNING_PROPERTIES`
  4. `appUpdaterApp.signingPropertiesPath`
  找不到檔案或 keystore 不存在時會讓 release 維持未簽章，**不會讓建置失敗**。
- 便利指令：`releaseGithub`（= `assembleGithubRelease`）、`releasePlay`（= `bundlePlayRelease`）。
- 自動檢查所有 `play` variant（`assemblePlayDebug`／`assemblePlayRelease`／`bundlePlayRelease`／`releasePlay`／`check`）合併後的 `AndroidManifest.xml`，若含 `REQUEST_INSTALL_PACKAGES` 直接讓建置失敗。

### Kotlin DSL 接法

`settings.gradle.kts`：
```kotlin
pluginManagement {
    includeBuild("AppUpdater/build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

include(":app", ":updater-core", ":updater-github", ":updater-play")
project(":updater-core").projectDir = file("AppUpdater/updater-core")
project(":updater-github").projectDir = file("AppUpdater/updater-github")
project(":updater-play").projectDir = file("AppUpdater/updater-play")

// 選用：只有 Compose app 才需要加下面兩行
// include(":updater-compose")
// project(":updater-compose").projectDir = file("AppUpdater/updater-compose")
```

`app/build.gradle.kts`：
```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.github.toober77.appupdater.android-app")
}

appUpdaterApp {
    signingPropertiesPath.set("/home/box/keystores/myapp.properties")
    signingPropertiesEnvVar.set("MYAPP_SIGNING_PROPERTIES") // 選用
    // compileSdk.set(35)  // 選用覆寫，預設 35
    // targetSdk.set(35)   // 選用覆寫，預設 35
}

android {
    namespace = "com.github.toober77.myapp"
    defaultConfig {
        applicationId = "com.github.toober77.myapp"
        minSdk = 26
        versionCode = 1
        versionName = "1.0.0"
    }
}

dependencies {
    "githubImplementation"(project(":updater-github"))
    "playImplementation"(project(":updater-play"))
    // 選用（Compose app）：implementation(project(":updater-compose"))
}
```

### Groovy DSL 接法（例如 FishTTS）

`settings.gradle`：
```groovy
pluginManagement {
    includeBuild 'AppUpdater/build-logic'
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

include ':app', ':updater-core', ':updater-github', ':updater-play'
project(':updater-core').projectDir = file('AppUpdater/updater-core')
project(':updater-github').projectDir = file('AppUpdater/updater-github')
project(':updater-play').projectDir = file('AppUpdater/updater-play')
```

`app/build.gradle`：
```groovy
plugins {
    id 'com.android.application'
    id 'org.jetbrains.kotlin.android'
    id 'com.github.toober77.appupdater.android-app'
}

appUpdaterApp {
    signingPropertiesPath = '/home/box/keystores/fishtts.properties'
    signingPropertiesEnvVar = 'FISHTTS_SIGNING_PROPERTIES'
}

android {
    namespace 'com.toober77.fishtts'
    defaultConfig {
        applicationId 'com.toober77.fishtts'
        minSdk 29
        versionCode 2
        versionName '1.1.0'
    }
}

dependencies {
    githubImplementation project(':updater-github')
    playImplementation project(':updater-play')
}
```

### 各 App 改用 `build-logic` 的遷移清單（可刪除項目與衝突注意）
套用 `com.github.toober77.appupdater.android-app` 後，請從 app 的 `app/build.gradle(.kts)` 刪除以下重複設定：
1. **flavor 設定**：刪除 `flavorDimensions += "distribution"` 與 `productFlavors { create("github") ... create("play") ... }`。
   - **衝突注意（KTS）**：若 app 仍須為 `github` flavor 加上額外設定（如 `manifestPlaceholders`），請把 `create("github")` 改成 `named("github")`，否則 Gradle 會報「ProductFlavor 'github' already exists」。Groovy 直接寫 `github { ... }` 即可。
2. **外部簽章樣板**：刪除 `Properties()` 讀檔、`signingConfigs { create("release") ... }` 與 `buildTypes.release` 裡手動指定 `signingConfig` 的程式，改用 `appUpdaterApp { signingPropertiesPath ... }`。
   - **衝突注意**：若 `buildTypes.release` 已經明確設定 `signingConfig`（例如範例 app 設為 `debug`），外掛會尊重 app 的設定不覆寫。
3. **便利指令**：刪除自己寫的 `tasks.register("releaseGithub")` 與 `tasks.register("releasePlay")`（若沒刪也不會報錯，外掛會略過重複註冊）。
4. **Play Manifest 檢查**：刪除 app 自己寫的 `REQUEST_INSTALL_PACKAGES` 檢查 task（外掛已內建並自動掛載到所有 play 建置）。
5. **SDK 版本**：若本來就是 `compileSdk = 35` 與 `targetSdk = 35`，可直接刪除這兩行改吃預設。

### 設定 GitHub repo（只有 github 版需要）
在 `app/src/github/AndroidManifest.xml` 加上 meta-data：
```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application>
        <meta-data
            android:name="com.github.toober77.appupdater.GITHUB_REPO"
            android:value="toober77/MobileBarcode" />
    </application>
</manifest>
```
或在程式中設定（優先於 manifest，此類別只在 github 版可用）：
```kotlin
GithubUpdaterConfig.configure("toober77/MobileBarcode") // 第二個參數可指定偏好的 APK 檔名前綴，預設為 repo 名稱
```

## 使用方式

### 單一入口設計與預設更新視窗
所有更新入口（Toolbar／標題列圖示、一般按鈕、設定頁「關於與更新」列）點擊後都應呼叫 `updater.showDialog(activity)`，開啟同一個預設更新視窗：
- 開啟時**立即顯示**目前版本與**本版更新內容**（自動讀取 app 傳給 `ReleaseNotes.showIfLaunchedFromLauncher`、`ReleaseNotes.setCurrentNotes` 或設定頁元件的本版說明），同時於背景自動檢查更新。
- 視窗內不再放多餘的「檢查更新」按鈕；只有在檢查失敗／離線時才顯示「重試」按鈕，並仍保留本版更新內容。
- **已是最新版本**：顯示目前版本 +「目前已是最新版本」+「本版更新內容」。
- **有新版本**：顯示最新版本 +「新版 vX 更新內容」（遠端 Release notes）+ 更新／下載按鈕（或 Play 已下載時的「已下載，點此重新啟動並安裝」），隱藏本版說明以免干擾。
- **各 App 可移除設定頁原本獨立的「查看更新說明」按鈕**（`ReleaseNotes.show` API 仍完整保留供相容或特殊需求使用）。

### 1. 設定頁「關於與更新」元件

#### View 版（`AboutUpdateView`，內建於 `updater-core`，零額外 UI 依賴）
顯示目前版本、單一「檢查更新」列（含小紅點；點擊開啟共用更新視窗）與「GitHub 專案頁面」列（讀取 `GITHUB_REPO` meta-data；play 版無設定時自動隱藏）：
```kotlin
val aboutView = AboutUpdateView(this).apply {
    configure(
        releaseNotesRes = R.string.release_notes, // 選填：登記本版更新內容給更新視窗
        // githubRepo = "toober77/MyApp",         // 選填：預設讀 manifest meta-data
        checkQuietlyOnAttach = true,              // 捷徑型 app 可改為 false
    )
}
```
也可直接放進 XML layout：
```xml
<com.github.toober77.appupdater.AboutUpdateView
    android:id="@+id/aboutUpdateView"
    android:layout_width="match_parent"
    android:layout_height="wrap_content" />
```

#### Compose 版（`AboutUpdateSection`，選用模組 `:updater-compose`）
只有在 Compose app 的 `settings.gradle.kts` include `:updater-compose` 並加上 `implementation(project(":updater-compose"))` 後才使用（非 Compose app 不受影響）：
```kotlin
AboutUpdateSection(
    releaseNotesRes = R.string.release_notes, // 選填
    // githubRepo = "toober77/MyApp",         // 選填：預設讀 manifest meta-data
)
```

### 2. 工具列／標題列圖示小紅點模式
想在主畫面右上角放更新圖示，同樣使用 `checkQuietly` 控制小紅點，點擊呼叫 `showDialog`：

- **View 版（`UpdateBadge`，內建於 `updater-core`）**：
```kotlin
// 方式一：一行綁定現有的 ImageButton／Button（自動加小紅點 + checkQuietly + 點擊開視窗）
val badge = UpdateBadge.bindIcon(this, headerUpdateButton)

// 在 onResume 同步快取狀態（例如從更新視窗返回後）
badge.setHasUpdate(Updater.get(this).hasUpdate())

// 方式二：綁定 Toolbar／ActionBar 的 MenuItem
Updater.get(this).checkQuietly { hasUpdate ->
    UpdateBadge.applyToMenuItem(this, updateMenuItem, hasUpdate)
}
// onOptionsItemSelected 點擊時呼叫 Updater.get(this).showDialog(this)
```

- **Compose 版（`:updater-compose`）**：
```kotlin
UpdateIconButton {
    Icon(Icons.Default.SystemUpdateAlt, contentDescription = "檢查更新")
}
// 或搭配既有的按鈕自行包一層小紅點：
UpdateBadgeBox(hasUpdate = hasUpdate) {
    IconButton(onClick = { updater.showDialog(activity) }) { /* ... */ }
}
```

### 3. 直接呼叫 `Updater` API
```kotlin
val updater = Updater.get(this)

// 開主畫面時：每天最多查一次，安靜地查；有新版就顯示小紅點
updater.checkQuietly { hasUpdate ->
    updateDot.visibility = if (hasUpdate) View.VISIBLE else View.GONE
}

// 只看快取、不連網（例如畫面重建時恢復小紅點）
updateDot.isVisible = updater.hasUpdate()

// 使用者點了小紅點或設定頁按鈕：顯示預設更新視窗
updater.showDialog(this)

// 手動檢查並自行處理結果
updater.checkNow { result ->
    when (result) {
        is CheckResult.Success -> { /* result.info.latestVersion / notes / isNewer */ }
        is CheckResult.Failed -> { /* 檢查失敗，result.cachedHasUpdate 為上次結果 */ }
    }
}
```

### 更新說明（What's new）
說明內容打包在 app 內（字串、字串資源或 `res/raw` 文字檔），GitHub 版與 Play 版共用。

```kotlin
// 主畫面 Activity 的 onCreate 最後：
// 只有從桌面圖示開啟（ACTION_MAIN + CATEGORY_LAUNCHER）、savedInstanceState == null、
// 且是 versionCode 變大後第一次開啟時才顯示。第一次安裝只默默記下版本，不顯示；
// 從尚未使用本 lib 的舊版升級時，會依首次安裝與最後更新時間判斷，顯示一次更新說明。
// 呼叫時也會自動登記為「本版更新內容」，讓預設更新視窗直接顯示。
ReleaseNotes.showIfLaunchedFromLauncher(this, savedInstanceState, R.string.release_notes)
ReleaseNotes.showIfLaunchedFromLauncherRaw(this, savedInstanceState, R.raw.release_notes)

// 捷徑型 app 不呼叫 showIfLaunchedFromLauncher，可改用 setCurrentNotes 登記本版說明給更新視窗：
ReleaseNotes.setCurrentNotes(R.string.release_notes)

// 仍保留手動顯示 API（相容舊版）
ReleaseNotes.show(this, R.string.release_notes)
```

> **注意**：ScreenLock、SharpQRLauncher 這類「點圖示就直接執行動作」的 app **不要**呼叫 `showIfLaunchedFromLauncher`，避免擋住原本的動作；只在設定頁放 `AboutUpdateView`（`checkQuietlyOnAttach = false`）或呼叫 `ReleaseNotes.setCurrentNotes(...)`。

## 自訂畫面（覆寫預設視窗）

lib 附預設視窗，但 app 也可以只使用邏輯、自己畫畫面。

```kotlin
// 方式一：這一次用自訂視窗
updater.showDialog(activity, UpdateDialogPresenter { act, up -> myDialog(act, up) })

// 方式二：全域覆寫
Updater.dialogPresenter = UpdateDialogPresenter { act, up -> myDialog(act, up) }

// 更新說明視窗
ReleaseNotes.presenter = ReleaseNotesPresenter { act, versionName, notes -> myNotesDialog(act, versionName, notes) }
```

## GitHub 版行為細節
- 查詢 `https://api.github.com/repos/<repo>/releases/latest`，略過草稿與預覽版。
- APK 附件優先選檔名以 repo 名稱開頭者，否則取第一個 `.apk`。
- 版本比較為語意化數字比較（可有前導 v，缺少的段視為 0，`1.10 > 1.9`）。
- 下載到 `cacheDir/updates/`：先清掉舊檔，寫入 `.part` 再改名；有進度、可取消；核對 Content-Length 與 Release 附件大小。
- 下載完成後、開啟系統安裝畫面前會再次確認；已取消下載或預設更新視窗已關閉時，不會開啟安裝畫面。
- 沒開「安裝未知的應用程式」時先顯示引導，從設定返回且已允許時自動繼續下載／安裝。
- FileProvider authority 為 `${applicationId}.appupdater.fileprovider`。

## Play 版行為細節
- 用 Play In-App Updates 查詢是否有新版（以 versionCode 比較）。
- 使用者按下「更新」才叫出 Play 的更新流程（優先彈性更新；否則立即更新）。
- 彈性更新下載完成後，不會在前景自動重新啟動 app。若預設更新視窗開著，會顯示「已下載，點此重新啟動並安裝」按鈕，點擊後才安裝；否則等 app 進入背景時由 Play 完成安裝。app 進入背景時，即使更新視窗仍開著，也會完成安裝。
- 已下載完成的 Play 更新會讓 `hasUpdate()` 與 `checkQuietly()` 回傳有新版；重新開啟預設更新視窗仍可點擊重新啟動。此功能使用 `androidx.lifecycle:lifecycle-process`。
- 自訂畫面在 Play 更新已下載完成時，仍可由使用者主動呼叫 `startUpdate()` 完成安裝。
- 無法使用應用程式內更新時，改開 `market://details?id=<pkg>`，失敗再改用 `https://play.google.com/store/apps/details?id=<pkg>`。
- Play 沒有 API 可取得更新說明，所以更新說明請用 `ReleaseNotes`（打包在 app 內）。

## 環境需求
- minSdk 26、compileSdk 35、Kotlin 2.0.21、AGP 8.7.3（`build-logic` 亦相容 AGP 8.5.x）、Gradle 8.13、JDK 17。

## 從舊的更新程式遷移

接上後移除 app 自己的舊程式碼：

- `app/src/github/` 裡的 UpdateChecker、UpdateLogic、UpdateUi、UpdateManager、UpdateNetwork、UpdateStore、UpdateViewModel、UpdateDialog、ApkDownloader、ApkInstaller 等，以及 `app/src/play/` 裡對應的空實作。其他跟更新無關的檔案請保留。
- 舊的 `app/src/github/res/xml/file_paths.xml`（若 app 其他功能還有使用，請保留）。
- `app/src/github/AndroidManifest.xml` 裡原本只給更新用的 `REQUEST_INSTALL_PACKAGES` 和 FileProvider；`INTERNET` 若 app 其他功能也需要，請保留。lib 會自動合併自己需要的權限和 FileProvider。
- 小紅點與設定頁更新區塊可改用 `AboutUpdateView`／`AboutUpdateSection` 與 `UpdateBadge`／`UpdateIconButton`，並可移除重複的「查看更新說明」按鈕。

## 範例與測試
`sample/` 模組示範 `build-logic` 外掛、`github`／`play` flavor、`UpdateBadge` 與 `AboutUpdateView` 的接法（不發佈）。
```bash
./gradlew -p build-logic test
./gradlew test :sample:assemble :sample:releasePlay :updater-compose:assembleRelease
```
