# 由 manifest 以類別名稱註冊的初始化 ContentProvider（manifest merger 會保留，這裡再保險一次）
-keep class com.github.toober77.appupdater.github.GithubUpdaterInitProvider { *; }
-keep class com.github.toober77.appupdater.play.PlayUpdaterInitProvider { *; }
