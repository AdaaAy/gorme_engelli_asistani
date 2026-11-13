// ARCore'lu isteğe bağlı derinlik sağlayıcısı. Ayrı modül: ARCore'u desteklemeyen cihazda
// bu kod hiç çalışmaz (availability() Unsupported döner), ana algılama hattı etkilenmez.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.gormeasistani.perception.arcore"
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
    implementation(project(":perception"))
    implementation(libs.arcore)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
