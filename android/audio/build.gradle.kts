// Ses modülü: TTS, (ileride) konuşma tanıma ve önceden kaydedilmiş kısa uyarı sesleri.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.gormeasistani.audio"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":core"))
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
