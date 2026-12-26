import java.security.MessageDigest

plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// Opt in to running the real Engine against desktop ONNX Runtime under Robolectric.
val sanpoHost = providers.gradleProperty("sanpoHost").isPresent
android {
    if (sanpoHost) sourceSets.getByName("test").java.srcDir("src/hostTest/java")
    namespace = "dev.adim.lab"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "dev.adim.lab"
        minSdk = 28
        targetSdk = 36
        versionCode = 32
        versionName = "0.9.22"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    androidResources { noCompress += listOf("onnx") }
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
        "swift-e10-256.onnx" to "2e0fcf546340a5b2e11a609adea8c18ea9c94c34b9203a3bc679532b20fc4cea",
        "pidnet-sanpo-e05.onnx" to "1522ee189c8f9ca059f172c094108d28a6b96ddd25d1b65728d438b50a2748d8",
        "PP-1.onnx" to "5c233460fcd72a9714f1458227761752c808b03fd519a3973cff853199555f3f",
        "PP-2.onnx" to "f8c79a1f4b3cac2ec3a16d789ceb91242d346b9d8c9667c803bbc1a19a84ede6",
        "pp-sanpo-e03.onnx" to "24f53a7007565befc24712213e4f78279aa8ce0db85317ab4b63593423b76943",
        "PPV-1.onnx" to "2b9d089f4450d3524022055dcca7dc3465de7bfb6e312a7f626e94aa42e19db5",
        "PPV-2.onnx" to "00f6c885a393596362ae34275661b91b45fb90315430ffffeded385b325cb481",
        "pp-vistas50-sanpo09-portrait10.onnx" to "05dd870aee9f8c09b563c39633082602c3fa72c57a296854f916d459fee77df3",
        "swift-sanpo-e10.onnx" to "aa2a25dd07d9bbe1dc355908775792339f5450c9fa3ff791c81f287590f7bc92",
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
        // The demo screen is left out of a build without its model. A present file must be the right one.
        val demo = "yolo26n-320.onnx" to "bf4242a3d7b9a0a684f172d51db1328906e1341c420bf3803db80a1f4ffa5e88"
        val extra = if (folder.resolve(demo.first).exists()) mapOf(demo) else emptyMap()
        for ((name,expected) in trained+extra) {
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
                "SANPO ağırlığı eşleşmedi · $name"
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
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    if (sanpoHost) testRuntimeOnly("com.microsoft.onnxruntime:onnxruntime:1.22.0")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
