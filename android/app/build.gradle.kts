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
    androidResources { localeFilters += listOf("zh-rCN") }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.06.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.4")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
