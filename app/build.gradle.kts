import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// Opt in to running the real Engine against desktop ONNX Runtime under Robolectric.
val sanpoHost = providers.gradleProperty("sanpoHost").isPresent
// The key stays out of Git: google.routes.key in local.properties. An empty key builds the app without Google routes.
val routesKey = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}.getProperty("google.routes.key", "").trim().also {
    require(it.isEmpty() || it.matches(Regex("[A-Za-z0-9_-]{20,160}"))) { "google.routes.key geçerli değil." }
}
android {
    if (sanpoHost) sourceSets.getByName("test").java.srcDir("src/hostTest/java")
    namespace = "dev.adim.lab"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "dev.adim.lab"
        minSdk = 28
        targetSdk = 36
        versionCode = 47
        versionName = "0.17.2"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        buildConfigField("String", "ROUTES_KEY", "\"$routesKey\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    androidResources {
        noCompress += listOf("onnx")
        // Older workspaces can keep the retired weights without packaging them.
        ignoreAssetsPatterns.addAll(listOf("swift-e10-256.onnx", "swift-sanpo-e10.onnx",
            "PP-1.onnx", "PP-2.onnx", "pp-sanpo-e03.onnx", "pidnet-sanpo-e05.onnx"))
    }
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
    val trained = mapOf(
        // Without it object names and the warning for walking people would be missing without a word.
        "yolo26n-320.onnx" to "bf4242a3d7b9a0a684f172d51db1328906e1341c420bf3803db80a1f4ffa5e88",
        "pidnet-vistas57-sanpo05.onnx" to "871b50b52fd7208c77da9bf0ee1d0260890fbec0eea6c6eebff153046dfb31cc",
        "PPV-1.onnx" to "2b9d089f4450d3524022055dcca7dc3465de7bfb6e312a7f626e94aa42e19db5",
        "PPV-2.onnx" to "00f6c885a393596362ae34275661b91b45fb90315430ffffeded385b325cb481",
        "pp-vistas50-sanpo09-portrait10.onnx" to "05dd870aee9f8c09b563c39633082602c3fa72c57a296854f916d459fee77df3",
        "YOLO-1.onnx" to "51f1054a85f5a45c2049d214b2a50a8a06e9725825f87510f187c52bf918fde4",
        "YOLO-2.onnx" to "b8c050f409510ebdad8e2c268fab5904cacf7c73b076eeed856b0fb6c999c0ee",
        "yolo-vistas62-sanpo07-mixed10.onnx" to "c3cbb7128ae20024e3f94fc09c1d63d40d2bbfac93e0485dc4033e293dfd21c6"
    )
    val folder = file("src/main/assets/models")
    val required = trained.keys + "dav2-q8.onnx"
    inputs.dir(folder)
    doLast {
        check(required.all { folder.resolve(it).length() > 0 }) {
            "Eksik model dosyası. README içindeki SANPO hazırlığını tamamlayın."
        }
        check(listOf("pp-tiny.onnx","pidnet_s.tflite","walk8.onnx","yolo26n-sem.onnx","pp-vistas-sanpo-e07.onnx","yolo-sanpo-e07.onnx").none { folder.resolve(it).exists() }) {
            "Eski model ağırlıklarını assets/models dışına taşıyın."
        }
        for ((name,expected) in trained) {
            val sha = MessageDigest.getInstance("SHA-256")
            folder.resolve(name).inputStream().buffered().use { input ->
                val data = ByteArray(65536)
                while (true) {
                    val count = input.read(data)
                    if (count < 0) break
                    sha.update(data, 0, count)
                }
            }
            check(sha.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == expected) {
                "Model ağırlığı eşleşmedi · $name"
            }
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
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("com.google.ar:core:1.54.0")
    // The Latin model is inside the app, so reading works offline.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    if (sanpoHost) testRuntimeOnly("com.microsoft.onnxruntime:onnxruntime:1.22.0")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
