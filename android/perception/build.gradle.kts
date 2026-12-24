// Algılama modülü: kamera, tespit, derinlik, risk. İnternete ve navigation/transit'e
// bağımlılığı YOKTUR (harita servisi çökse bile engel uyarıları sürmeli).
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.gormeasistani.perception"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents.onVariants { variant ->
    val modelAssets = providers.gradleProperty("perceptionModelAssetsDir").orElse("model-assets")
    variant.sources.assets?.addStaticSourceDirectory(rootProject.file(modelAssets.get()).absolutePath)
}

dependencies {
    implementation(libs.mlkit.text.recognition)
    implementation(libs.onnxruntime)
    api(project(":core"))

    implementation(libs.kotlinx.coroutines.android)
    api(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
