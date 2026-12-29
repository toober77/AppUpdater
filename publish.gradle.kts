// 由三個 library 模組套用：讓 JitPack 能把每個模組發佈成獨立的 artifact。
// JitPack 會把 groupId 改寫成 com.github.toober77.AppUpdater，artifactId 為模組名稱。
apply(plugin = "maven-publish")

val libVersion: String = (findProperty("VERSION") as String?)?.takeIf { it.isNotBlank() && it != "unspecified" } ?: "1.0.0"

afterEvaluate {
    extensions.configure<PublishingExtension>("publishing") {
        publications {
            register<MavenPublication>("release") {
                from(components["release"])
                groupId = "com.github.toober77.AppUpdater"
                artifactId = project.name
                version = libVersion
            }
        }
    }
}
