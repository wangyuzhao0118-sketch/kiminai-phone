import java.util.Properties
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
// 由 scripts/apk.sh 生成；没有它就只能打调试包
val signing = Properties().apply { File(System.getProperty("user.home"), ".config/kiminai-phone/signing.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
android {
    namespace = "app.kiminai"
    compileSdk = 36
    defaultConfig { applicationId = "app.kiminai.phone"; minSdk = 26; targetSdk = 36; versionCode = 1; versionName = "1.0" }
    signingConfigs {
        if (signing.containsKey("file")) create("release") {
            storeFile = file(signing.getProperty("file")); storePassword = signing.getProperty("password"); keyAlias = "kiminai"; keyPassword = signing.getProperty("password")
        }
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")); signingConfig = signingConfigs.findByName("release") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true; buildConfig = true }
    dependenciesInfo { includeInApk = false }
    androidResources { localeFilters += listOf("zh-rCN") }
}
// 许可和图片出处跟着安装包走
abstract class Licenses : DefaultTask() {
    @get:InputFiles abstract val from: ConfigurableFileCollection
    @get:OutputDirectory abstract val out: DirectoryProperty
    @TaskAction fun copy() { val d = out.get().asFile.resolve("licenses"); d.mkdirs(); from.forEach { it.copyTo(d.resolve(it.name), true) } }
}
val licenses = tasks.register<Licenses>("licenses") { from.from(listOf("LICENSE", "NOTICE", "CREDITS.md", "LICENSES/agy-meme-MIT.txt").map { rootDir.resolve("../$it") }) }
androidComponents { onVariants { it.sources.assets?.addGeneratedSourceDirectory(licenses, Licenses::out) } }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.06.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.4")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
