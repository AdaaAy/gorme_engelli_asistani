// Navigasyon modülü: rota, konum, yaya yönlendirmesi. perception'a bağımlı DEĞİL.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.gormeasistani.navigation"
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
}
