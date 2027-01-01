# AppUpdater

HY（toober77）各 Android app 共用的「檢查更新」library 與共用 Gradle 建置外掛，取代每支 app 各自維護的更新程式、設定頁「應用程式更新」列與重複的 flavor／簽章／Manifest 檢查設定。
由 Gradle flavor 決定要接 GitHub 版（下載 APK 安裝）或 Google Play 版（Play 應用程式內更新），app 本身的程式碼兩邊完全相同。

## 模組與外掛

| 項目 | 用途 | 誰會用到 |
| --- | --- | --- |
| `build-logic/`（included build） | 共用 Gradle 外掛 `com.github.toober77.appupdater.android-app`：flavor、外部簽章、`releaseGithub`／`releasePlay`、Play Manifest 權限檢查、預設 SDK 35 | 選用；任何 KTS 或 Groovy app |
| `updater-core` | `Updater` 介面、預設更新視窗、更新說明（`ReleaseNotes`）、固定的更新圖示、View 版工具列入口（`UpdateMenuItem`）、設定頁「應用程式更新」列（`AboutUpdateView`） | 兩個 flavor（由下面兩個模組自動帶入） |
| `updater-github` | 查 GitHub Releases、下載 APK、引導允許未知來源、叫出系統安裝畫面；自帶 `INTERNET`、`REQUEST_INSTALL_PACKAGES` 與專用 FileProvider | 只有 `github` flavor |
| `updater-play` | Google Play In-App Updates（`com.google.android.play:app-update-ktx`），無法使用時改開 Play 商店頁；**不含** APK 下載與 `REQUEST_INSTALL_PACKAGES` | 只有 `play` flavor |
| `updater-compose` | 選用 Compose Material 3 元件：`UpdateIconButton`、`AboutUpdateSection` | 只有使用 Jetpack Compose 的 app（非 Compose app 不要 include，零額外依賴） |

### 不打擾原則
- 不會自動跳出更新視窗；有新版只透過 `hasUpdate()` 讓 app 顯示小紅點。
- 沒有背景排程（不使用 WorkManager），只有 app 主動呼叫時才連網。
- 自動檢查每天最多一次，結果會快取；失敗就安靜略過。
- 更新說明只在「從桌面圖示開啟」且「更新後第一次開」時顯示一次。

## 安裝（git submodule）

在 app repo 的根目錄加入 submodule，並固定在指定的 tag：
```bash
git submodule add https://github.com/toober77/AppUpdater.git AppUpdater
cd AppUpdater && git checkout v1.1.1
cd ..
git add .gitmodules AppUpdater
git commit -m "Add AppUpdater submodule v1.1.1"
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

### 逐欄位覆寫簽章設定

除了指定 properties 檔，也可以逐欄位提供簽章資料。可以只用這些欄位（不需要 properties 檔），也可以只覆寫其中幾個欄位，其餘沿用檔案內容。

| 欄位 | Gradle 參數 | 預設環境變數 | app 專用環境變數（`signingEnvPrefix = "MOBILEBARCODE"`） |
| --- | --- | --- | --- |
| `storeFile` | `-Pappupdater.storeFile=...` | `APPUPDATER_STORE_FILE` | `MOBILEBARCODE_STORE_FILE` |
| `storePassword` | `-Pappupdater.storePassword=...` | `APPUPDATER_STORE_PASSWORD` | `MOBILEBARCODE_STORE_PASSWORD` |
| `keyAlias` | `-Pappupdater.keyAlias=...` | `APPUPDATER_KEY_ALIAS` | `MOBILEBARCODE_KEY_ALIAS` |
| `keyPassword` | `-Pappupdater.keyPassword=...` | `APPUPDATER_KEY_PASSWORD` | `MOBILEBARCODE_KEY_PASSWORD` |

每個欄位的優先順序（空白值視為未設定）：
1. Gradle 參數 `appupdater.storeFile` 等（`-P`、`gradle.properties`，或 Gradle 自己的 `ORG_GRADLE_PROJECT_…` 環境變數）
2. app 專用前綴環境變數 `<PREFIX>_STORE_FILE` 等
3. 預設環境變數 `APPUPDATER_STORE_FILE` 等
4. properties 檔內的值

Kotlin DSL（`app/build.gradle.kts`）：
```kotlin
appUpdaterApp {
    signingPropertiesPath.set("/home/box/keystores/mobilebarcode-release.properties") // 選填
    signingEnvPrefix.set("MOBILEBARCODE")
}
```

Groovy DSL（`app/build.gradle`）：
```groovy
appUpdaterApp {
    signingPropertiesPath = '/home/box/keystores/fishtts.properties' // 選填
    signingEnvPrefix = 'FISHTTS'
}
```

由環境變數或 Gradle 參數提供的相對 `storeFile` 路徑，以目前 Gradle 模組目錄為基準；properties 檔內的相對路徑仍以該檔案所在目錄為基準。合併後缺少任何欄位、或 keystore 不存在時，release **維持未簽章，不會讓建置失敗**。請不要把密碼寫進會 commit 的檔案。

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
    // signingEnvPrefix.set("MYAPP") // 選用逐欄位環境變數前綴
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
    signingEnvPrefix = 'FISHTTS' // 選用：FISHTTS_STORE_FILE 等逐欄位環境變數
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
每個 app 只放**一個**更新入口。不論選設定頁「應用程式更新」列或工具列圖示，點擊後都應呼叫 `updater.showDialog(activity)`，開啟同一個預設更新視窗：
- 開啟時**立即顯示**目前版本與**本版更新內容**（自動讀取 app 傳給 `ReleaseNotes.showIfLaunchedFromLauncher`、`ReleaseNotes.setCurrentNotes` 或設定頁元件的本版說明），同時於背景自動檢查更新。
- 視窗內不再放多餘的「檢查更新」按鈕；只有在檢查失敗／離線時才顯示「重試」按鈕，並仍保留本版更新內容。左下角常駐連結：github 版「GitHub」（開最新發佈頁）、play 版「Google Play」（開商店頁），點擊不關閉視窗。
- **已是最新版本**：顯示目前版本 +「目前已是最新版本」+「本版更新內容」。
- **有新版本**：顯示最新版本 +「新版 vX 更新內容」（遠端 Release notes）+ 更新／下載按鈕（或 Play 已下載時的「已下載，點此重新啟動並安裝」），隱藏本版說明以免干擾。
- **各 App 可移除設定頁原本獨立的「查看更新說明」按鈕**（`ReleaseNotes.show` API 仍完整保留供相容或特殊需求使用）。

### 入口怎麼放

圖示、文字、小紅點位置都由 lib 固定，沒有外觀參數。圖示是 Material Symbols Outlined 的 `system_update`，顏色跟隨主題（View 用 `?android:attr/colorControlNormal`，Compose 用 `LocalContentColor`）。有新版時，小紅點疊在圖示右上角，不會改變圖示大小。任何入口點下去都呼叫 `showDialog`，開啟同一個更新視窗；更新視窗絕不自動跳出。

**每個 app 只放一個更新入口。**
- **有設定頁的 app**：在設定頁最下方放「應用程式更新」列（`AboutUpdateView`／`AboutUpdateSection`），**不要**再在工具列或其他地方放更新圖示。捷徑型 app（QuickMenu、SharpQRLauncher、ScreenLock）也適用。
- **沒有設定頁的 app**：才在主畫面工具列放只有圖示的更新入口（`UpdateMenuItem`／`UpdateIconButton`）。

設定頁由 lib 固定成單一「應用程式更新」列（沒有區塊標題、沒有 GitHub 列）：更新圖示（有新版時右上角小紅點）＋標題「應用程式更新」＋副標題。沒有新版時副標題是「目前 vX.Y.Z」；有新版時是「目前 vX.Y.Z・有新版 vA.B.C」。點擊開啟共用更新視窗，GitHub／Google Play 連結在視窗左下角。

設定頁**沒有**「查看更新說明」列。本版更新內容顯示在更新視窗裡。各 app 可以拿掉自己設定頁原本的「查看更新說明」按鈕；`ReleaseNotes.show` 仍保留，供相容或特殊需求使用。

#### 設定頁：View 版（`AboutUpdateView`，內建於 `updater-core`）

```kotlin
val aboutView = AboutUpdateView(this).apply {
    setReleaseNotesRes(R.string.release_notes) // 選填：登記本版更新內容，給更新視窗顯示
    // setReleaseNotes("…") 或 setReleaseNotesRawRes(R.raw.release_notes) 也可以
    // setAutoCheck(false)                     // 選填：加入畫面時不要安靜檢查，預設 true
}
settingsContainer.addView(aboutView)
```

也可以放進 XML：

```xml
<com.github.toober77.appupdater.AboutUpdateView
    android:id="@+id/aboutUpdateView"
    android:layout_width="match_parent"
    android:layout_height="wrap_content" />
```

從更新視窗回來後，可在 `onResume` 呼叫 `aboutView.refresh()`，依快取更新小紅點與副標題（不連網）。

#### 設定頁：Compose 版（`AboutUpdateSection`，選用模組 `:updater-compose`）

只有 Compose app 才 include `:updater-compose`。

```kotlin
AboutUpdateSection(
    releaseNotes = stringResource(R.string.release_notes), // 選填：登記本版更新內容
)
```

#### 替代做法：工具列 View 版（`UpdateMenuItem`，內建於 `updater-core`）

只給**沒有設定頁**的 app。選單項目只有圖示、沒有文字、永遠顯示。`contentDescription` 與長按提示是「檢查更新」；有新版時後面加上「，有新版本可用」。

```xml
<item
    android:id="@+id/action_update"
    android:title="@string/appupdater_check"
    app:showAsAction="always" />
```

```kotlin
private var updateEntry: UpdateMenuItem.Handle? = null

override fun onCreateOptionsMenu(menu: Menu): Boolean {
    menuInflater.inflate(R.menu.main, menu)
    updateEntry = UpdateMenuItem.bind(this, menu.findItem(R.id.action_update))
    return true
}

override fun onResume() {
    super.onResume()
    updateEntry?.refresh() // 依快取更新小紅點，不連網
}
```

`bind` 會設定 ActionView、點擊開啟 `showDialog`，並安靜檢查一次（`checkQuietly`，每天最多連網一次）。需要再查時呼叫 `updateEntry?.checkQuietly()`。

#### 替代做法：工具列 Compose 版（`UpdateIconButton`）

只給**沒有設定頁**的 app。無障礙描述是「檢查更新」。

```kotlin
TopAppBar(
    title = { Text("標題") },
    actions = { UpdateIconButton() },
)
```

`UpdateIconButton` 沒有圖示參數，固定使用 `system_update`，點擊開啟 `showDialog`。

#### 所有入口共用的更新狀態

`UpdateMenuItem`、`AboutUpdateView`、`UpdateIconButton`、`AboutUpdateSection` 都觀察同一個 `Updater.updateState`。安靜檢查、手動檢查、更新視窗內的檢查，以及下載狀態改變時，所有入口會立即更新小紅點與版本副標題，不必等畫面回到前景。離開畫面時元件會自動取消訂閱。

自訂畫面也可以訂閱（`updater-core` 不依賴協程）：
```kotlin
val updater = Updater.get(this)
val listener = UpdateStateListener { state ->
    // state.hasUpdate、state.latestInfo、state.downloadState；在主執行緒呼叫
}
updater.addUpdateStateListener(listener)
val current = updater.updateState // 訂閱前／目前的狀態
// 不再需要時：
updater.removeUpdateStateListener(listener)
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

> **注意**：ScreenLock、SharpQRLauncher 這類「點圖示就直接執行動作」的 app **不要**呼叫 `showIfLaunchedFromLauncher`，避免擋住原本的動作；只在設定頁放 `AboutUpdateView` 或 `AboutUpdateSection`，或呼叫 `ReleaseNotes.setCurrentNotes(...)`。這類捷徑型 app 不要在主畫面放工具列更新圖示。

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
- 設定頁底部可換成 `AboutUpdateView`（View）或 `AboutUpdateSection`（Compose）。區塊只有「應用程式更新」一列（無標題、無 GitHub 列），沒有「查看更新說明」列；GitHub／Google Play 連結在更新視窗左下角。app 可以移除自己原本的「查看更新說明」按鈕；`ReleaseNotes.show` 仍保留。
- 從 v1.1.0 升級：每個 app 只保留一個更新入口。若 app 同時有工具列更新圖示和設定頁的更新列，**移除工具列更新圖示**，保留設定頁最下方的「應用程式更新」列。只有沒有設定頁的 app 才使用 `UpdateMenuItem.bind`（View）或 `UpdateIconButton`（Compose）。
- GitHub／Google Play 連結已移到更新視窗左下角。`AboutUpdateView.setGithubRepo` 已標記為不建議使用且不再有作用，可以刪除呼叫；GitHub repo 請用 manifest meta-data 或 `GithubUpdaterConfig.configure` 設定。

## 範例與測試
`sample/` 模組示範 `build-logic` 外掛與 `github`／`play` flavor（不發佈）。主要示範是設定頁底部的 `AboutUpdateView`／`AboutUpdateSection`；另外有獨立的替代示範，展示沒有設定頁的 app 如何使用工具列 `UpdateMenuItem`／`UpdateIconButton`。
```bash
./gradlew -p build-logic test
./gradlew test :sample:assemble :sample:releasePlay :updater-compose:assembleRelease
```
