# AppUpdater

HY（toober77）各 Android app 共用的「檢查更新」library，取代每支 app 在 `app/src/github/` 各自維護的一份更新程式碼。
由 Gradle flavor 決定要接 GitHub 版（下載 APK 安裝）或 Google Play 版（Play 應用程式內更新），app 本身的程式碼兩邊完全相同。

## 模組

| 模組 | 用途 | 誰會用到 |
| --- | --- | --- |
| `updater-core` | `Updater` 介面、預設更新視窗、更新說明（What's new）視窗、每日節流邏輯 | 兩個 flavor（由下面兩個模組自動帶入） |
| `updater-github` | 查 GitHub Releases、下載 APK、引導允許未知來源、叫出系統安裝畫面；自帶 `INTERNET`、`REQUEST_INSTALL_PACKAGES` 與專用 FileProvider | 只有 `github` flavor |
| `updater-play` | Google Play In-App Updates（`com.google.android.play:app-update-ktx`），無法使用時改開 Play 商店頁；**不含** APK 下載與 `REQUEST_INSTALL_PACKAGES` | 只有 `play` flavor |

### 不打擾原則
- 不會自動跳出更新視窗；有新版只透過 `hasUpdate()` 讓 app 顯示小紅點。
- 沒有背景排程（不使用 WorkManager），只有 app 主動呼叫時才連網。
- 自動檢查每天最多一次，結果會快取；失敗就安靜略過。
- 更新說明只在「從桌面圖示開啟」且「更新後第一次開」時顯示一次。

## 安裝（git submodule）

在 app repo 的根目錄加入 submodule，並固定在指定的 tag：
```bash
git submodule add https://github.com/toober77/AppUpdater.git AppUpdater
cd AppUpdater && git checkout v1.0.2
cd ..
git add .gitmodules AppUpdater
git commit -m "Add AppUpdater submodule v1.0.2"
```

`settings.gradle.kts`（只需要原本的 `google()` 和 `mavenCentral()`）：
```kotlin
include(":updater-core", ":updater-github", ":updater-play")
project(":updater-core").projectDir = file("AppUpdater/updater-core")
project(":updater-github").projectDir = file("AppUpdater/updater-github")
project(":updater-play").projectDir = file("AppUpdater/updater-play")
```
submodule 只會使用上面三個模組，AGP 與 Kotlin 的版本由 app 自己的根目錄 `build.gradle.kts` 決定。不要把 `sample` 加進來。

`app/build.gradle.kts`：
```kotlin
android {
    flavorDimensions += "distribution"
    productFlavors {
        create("github") { dimension = "distribution" }
        create("play") { dimension = "distribution" }
    }
}

dependencies {
    // GitHub 版：查 GitHub Release + 下載 APK + 安裝
    "githubImplementation"(project(":updater-github"))
    // Play 版：In-App Updates，或打開 Play 商店頁
    "playImplementation"(project(":updater-play"))
}
```
`updater-core` 會自動帶入，app 不用另外引用它，但 `settings.gradle.kts` 仍要 include 三個模組。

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
```

預設更新視窗會顯示目前版本、最新版本、更新說明、「檢查更新」按鈕、「下載並安裝」（GitHub）或「更新」（Play）按鈕與下載進度條。
打開視窗時會手動檢查一次以取得最新狀態；檢查期間無法開始下載或更新。

手動檢查並自行處理結果：
```kotlin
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
// 且是 versionCode 變大後第一次開啟時才顯示。第一次安裝只默默記下版本，不顯示；從尚未使用本 lib 的舊版升級時，會依首次安裝與最後更新時間判斷，顯示一次更新說明。
// 從分享選單、捷徑、小工具、通知開啟都不顯示；從最近使用切回來也不會重跳。
ReleaseNotes.showIfLaunchedFromLauncher(this, savedInstanceState, "• 修正…\n• 新增…")
ReleaseNotes.showIfLaunchedFromLauncher(this, savedInstanceState, R.string.release_notes)
ReleaseNotes.showIfLaunchedFromLauncherRaw(this, savedInstanceState, R.raw.release_notes)

// 設定頁的「查看更新說明」：隨時手動顯示
ReleaseNotes.show(this, R.string.release_notes)
```

> **注意**：ScreenLock、SharpQRLauncher 這類「點圖示就直接執行動作」的 app **不要**呼叫 `showIfLaunchedFromLauncher`，避免擋住原本的動作；只在設定頁用 `ReleaseNotes.show(...)` 提供「查看更新說明」。

## 自訂畫面（覆寫預設視窗）

lib 附預設視窗，但 app 也可以只使用邏輯、自己畫畫面。

```kotlin
// 方式一：這一次用自訂視窗
updater.showDialog(activity, UpdateDialogPresenter { act, up -> myDialog(act, up) })

// 方式二：全域覆寫
Updater.dialogPresenter = UpdateDialogPresenter { act, up -> myDialog(act, up) }

// 自訂畫面可用的邏輯
up.currentVersion
up.hasUpdate()
up.cachedUpdateInfo()
up.checkNow { result -> }
up.startUpdate(activity, object : UpdateActionListener {
    override fun onDownloadProgress(downloadedBytes: Long, totalBytes: Long) {}
    override fun onInstallLaunched() {}
    override fun onFailed(message: String) {}
})
up.cancelUpdate()
up.openReleasePage(context)

// 更新說明視窗
ReleaseNotes.presenter = ReleaseNotesPresenter { act, versionName, notes -> myNotesDialog(act, versionName, notes) }
```

## 建議的便利指令

保留 flavor，另外加兩個好記的指令：
```kotlin
// app/build.gradle.kts
tasks.register("releaseGithub") {
    group = "build"
    description = "建置 GitHub 版 APK"
    dependsOn("assembleGithubRelease")
}
tasks.register("releasePlay") {
    group = "build"
    description = "建置 Play 版 AAB"
    dependsOn("bundlePlayRelease")
}
```
`./gradlew releaseGithub` 產生 GitHub 版 APK，`./gradlew releasePlay` 產生 Play 版 AAB。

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
- 已下載完成的 Play 更新會讓 hasUpdate() 與 checkQuietly() 回傳有新版；重新開啟預設更新視窗仍可點擊重新啟動。此功能使用 androidx.lifecycle:lifecycle-process。
- 自訂畫面在 Play 更新已下載完成時，仍可由使用者主動呼叫 startUpdate() 完成安裝。
- 無法使用應用程式內更新時，改開 `market://details?id=<pkg>`，失敗再改用 `https://play.google.com/store/apps/details?id=<pkg>`。
- Play 沒有 API 可取得更新說明，所以更新說明請用 `ReleaseNotes`（打包在 app 內）。

## 環境需求
- minSdk 26、compileSdk 35、Kotlin、JDK 17。

## 從舊的更新程式遷移

接上後移除 app 自己的舊程式碼：

- `app/src/github/` 裡的 UpdateChecker、UpdateLogic、UpdateUi、UpdateManager、UpdateNetwork、UpdateStore、UpdateViewModel、UpdateDialog、ApkDownloader、ApkInstaller 等，以及 `app/src/play/` 裡對應的空實作。其他跟更新無關的檔案請保留。
- 舊的 `app/src/github/res/xml/file_paths.xml`（若 app 其他功能還有使用，請保留）。
- `app/src/github/AndroidManifest.xml` 裡原本只給更新用的 `REQUEST_INSTALL_PACKAGES` 和 FileProvider；`INTERNET` 若 app 其他功能也需要，請保留。lib 會自動合併自己需要的權限和 FileProvider。
- 小紅點的畫面留在 app，改成讀取 `Updater.get(this).hasUpdate()`。

## 範例
`sample/` 模組示範 github／play 兩個 flavor 的接法（不發佈）。
```
./gradlew :sample:assembleGithubRelease :sample:bundlePlayRelease
./gradlew :updater-core:testDebugUnitTest :updater-github:testDebugUnitTest
```
