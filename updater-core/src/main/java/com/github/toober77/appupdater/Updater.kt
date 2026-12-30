package com.github.toober77.appupdater

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 共用的更新功能入口。兩個 flavor 的 app 程式碼完全相同：
 * `Updater.get(context)` 會回傳 classpath 上 updater-github 或 updater-play 提供的實作
 * （由各模組 manifest 內的初始化 ContentProvider 註冊，不使用反射，R8 安全）。
 *
 * 不打擾原則：lib 不會自動跳出更新視窗、不會在背景排程檢查（沒有 WorkManager），
 * 只有 app 主動呼叫時才會連網。
 */
abstract class Updater protected constructor(context: Context) {

    protected val appContext: Context = context.applicationContext

    /** 這個實作屬於哪個發行管道 */
    abstract val source: UpdateSource

    /** 目前安裝的版本名稱 */
    abstract val currentVersion: String

    /** 依上次檢查結果（快取，不連網）判斷是否有新版；給小紅點用 */
    abstract fun hasUpdate(): Boolean

    /** 上次檢查到的最新版本資訊（快取，不連網）；從未成功檢查過時為 null */
    abstract fun cachedUpdateInfo(): UpdateInfo?

    /**
     * 安靜檢查：每天最多連網一次（24 小時內直接回傳快取結果），任何失敗都安靜略過。
     * [callback] 在主執行緒呼叫，參數為「目前是否有新版」。
     * 只應在主畫面／設定頁開啟時呼叫，不要在捷徑、小工具觸發時呼叫。
     */
    abstract fun checkQuietly(callback: (hasUpdate: Boolean) -> Unit)

    /** 手動檢查（設定頁「應用程式更新」列／更新視窗）：不受每日節流限制，結果會更新快取 */
    abstract fun checkNow(callback: (result: CheckResult) -> Unit)

    /**
     * 使用者主動操作後開始更新：
     * GitHub 版下載 APK 並叫出系統安裝畫面（必要時先引導允許未知來源）；
     * Play 版叫出 Google Play 的應用程式內更新畫面，無法使用時改開 Play 商店頁。
     */
    abstract fun startUpdate(activity: Activity, listener: UpdateActionListener? = null)

    /** 取消進行中的下載（GitHub 版）；Play 版不做事 */
    open fun cancelUpdate() {}

    /** 開啟最新版本的發佈頁（GitHub 版 dialog 左下角「GitHub」）或 Play 商店頁（play 版「Google Play」） */
    abstract fun openReleasePage(context: Context)

    private val stateLock = Any()
    private var sharedState: UpdateState? = null
    private var sharedDownloadState: UpdateDownloadState? = null
    private val stateListeners = java.util.concurrent.CopyOnWriteArrayList<UpdateStateListener>()

    /** 最後已知的共用更新狀態（不連網）。工具列與設定頁入口都會觀察這個狀態。 */
    val updateState: UpdateState
        get() = synchronized(stateLock) {
            sharedState ?: snapshotState().also { sharedState = it }
        }

    /** 訂閱共用更新狀態；狀態改變時在主執行緒通知。記得呼叫 [removeUpdateStateListener] 取消訂閱。 */
    fun addUpdateStateListener(listener: UpdateStateListener) {
        updateState
        stateListeners.addIfAbsent(listener)
    }

    fun removeUpdateStateListener(listener: UpdateStateListener) {
        stateListeners.remove(listener)
    }

    private fun snapshotState(): UpdateState {
        val download = sharedDownloadState
            ?: if ((this as? DeferredPlayInstall)?.hasDownloadedPlayUpdate() == true) {
                UpdateDownloadState.DOWNLOADED
            } else {
                UpdateDownloadState.IDLE
            }
        return UpdateState(hasUpdate(), cachedUpdateInfo(), download)
    }

    /** 檢查或下載狀態改變後，依目前快取更新共用狀態並通知訂閱者。 */
    protected fun publishUpdateState() {
        publishSharedState(null)
    }

    /** 更新下載狀態，並同步共用更新狀態。 */
    protected fun publishUpdateState(downloadState: UpdateDownloadState) {
        publishSharedState(downloadState)
    }

    internal fun refreshSharedState() {
        publishSharedState(null)
    }

    internal fun refreshSharedState(downloadState: UpdateDownloadState) {
        publishSharedState(downloadState)
    }

    private fun publishSharedState(downloadState: UpdateDownloadState?) {
        val changed = synchronized(stateLock) {
            if (downloadState != null) sharedDownloadState = downloadState
            val next = snapshotState()
            val previous = sharedState
            sharedState = next
            previous != next
        }
        if (changed && stateListeners.isNotEmpty()) {
            runOnMain {
                val current = updateState
                for (listener in stateListeners) {
                    listener.onUpdateStateChanged(current)
                }
            }
        }
    }

    /** 顯示預設更新視窗（只有使用者主動點擊時才呼叫） */
    fun showDialog(activity: Activity) {
        showDialog(activity, dialogPresenter ?: DefaultUpdateDialog)
    }

    /** 顯示自訂更新視窗 */
    fun showDialog(activity: Activity, presenter: UpdateDialogPresenter) {
        presenter.show(activity, this)
    }

    protected val executor get() = Companion.executor

    protected fun runOnMain(block: () -> Unit) = Companion.runOnMain(block)

    companion object {
        /** 全域覆寫預設更新視窗（所有 showDialog(activity) 都會改用它） */
        @JvmStatic
        var dialogPresenter: UpdateDialogPresenter? = null

        @Volatile
        private var factory: ((Context) -> Updater)? = null

        @Volatile
        private var instance: Updater? = null

        /** 由 updater-github／updater-play 的初始化 Provider 呼叫；app 不需要呼叫 */
        @JvmStatic
        fun registerFactory(factory: (Context) -> Updater) {
            this.factory = factory
            instance = null
        }

        /** 取得目前 flavor 對應的 Updater（單例） */
        @JvmStatic
        fun get(context: Context): Updater {
            instance?.let { return it }
            synchronized(this) {
                instance?.let { return it }
                val f = factory ?: throw IllegalStateException(
                    "找不到 Updater 實作：請在 github flavor 加入 updater-github、play flavor 加入 updater-play",
                )
                return f(context.applicationContext).also { instance = it }
            }
        }

        @JvmStatic
        val mainHandler = Handler(Looper.getMainLooper())
        val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
            Thread(r, "AppUpdater").apply { isDaemon = true }
        }

        fun runOnMain(block: () -> Unit) {
            if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
        }
    }
}

/** 更新視窗的呈現方式；app 可自行實作以完全自訂畫面，只使用 [Updater] 的邏輯 */
fun interface UpdateDialogPresenter {
    fun show(activity: Activity, updater: Updater)
}
