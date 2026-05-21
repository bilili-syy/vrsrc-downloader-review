import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun configValue(localName: String, envName: String): String =
    localProperties.getProperty(localName) ?: System.getenv(envName) ?: ""

fun buildConfigString(value: String): String =
    "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

android {
    namespace = "com.vrp.downloader"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.vrp.downloader"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        manifestPlaceholders["appLabel"] = "vrSrc Downloader"
        buildConfigField("String", "VRSRC_API_KEY", buildConfigString(configValue("vrsrc.apiKey", "VRSRC_API_KEY")))
        buildConfigField("String", "VRSRC_API_HEADER", buildConfigString(configValue("vrsrc.apiHeader", "VRSRC_API_HEADER").ifBlank { "Authorization" }))
        buildConfigField("String", "VRSRC_DOWNLOAD_BASE_URL", buildConfigString(configValue("vrsrc.downloadBaseUrl", "VRSRC_DOWNLOAD_BASE_URL")))
        buildConfigField("String", "VRSRC_ARCHIVE_PASSWORD", buildConfigString(configValue("vrsrc.archivePassword", "VRSRC_ARCHIVE_PASSWORD")))
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        jniLibs.useLegacyPackaging = true
    }

}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.activity:activity-ktx:1.8.2")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("io.coil-kt:coil:2.5.0")
    implementation("org.tukaani:xz:1.9")
    implementation("org.apache.commons:commons-compress:1.25.0")
    implementation("net.sf.sevenzipjbinding:sevenzipjbinding:16.02-2.01")
    testImplementation("junit:junit:4.13.2")
}
