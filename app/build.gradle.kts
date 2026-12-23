plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "dev.adim.lab"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "dev.adim.lab"
        minSdk = 28
        targetSdk = 36
        versionCode = 5
        versionName = "0.5.0"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    androidResources { noCompress += listOf("tflite", "onnx") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging { resources.excludes += setOf("META-INF/DEPENDENCIES","META-INF/INDEX.LIST") }
}
kotlin { compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
// Conscrypt on Windows incorrectly lowercases "Windows" under a Turkish JVM locale.
tasks.withType<Test>().configureEach {
    systemProperty("user.language","en")
    systemProperty("user.country","US")
    maxHeapSize = "2g"
}
val checkModels by tasks.registering {
    val models = listOf("pidnet_s.tflite","yolo26n-sem.onnx","pp-tiny.onnx","PP-1.onnx","PP-2.onnx",
        "YOLO-1.onnx","YOLO-2.onnx","dav2-q8.onnx")
    inputs.files(models.map { file("src/main/assets/models/$it") })
    doLast {
        check(models.all { file("src/main/assets/models/$it").length() > 0 }) {
            "Eksik model dosyası. Önce tools/prepare_models.py çalıştırılmalı."
        }
    }
}
tasks.named("preBuild").configure { dependsOn(checkModels) }
dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2026.05.01"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("com.google.ar:core:1.54.0")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    implementation("com.google.ai.edge.litert:litert:1.4.1")
    implementation("com.google.ai.edge.litert:litert-gpu:1.4.1")
    implementation("com.google.ai.edge.litert:litert-gpu-api:1.4.1")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
