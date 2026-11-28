// Toplu taşıma modülü: ESHOT durak/hat verisi, durak takibi, iniş teyidi.
// Hat numarası OCR'ı kamerayı kullanır ama kamera sahibi perception'dır; ileride
// OCR için yalnızca perception'ın Frame akışı alınacak.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.gormeasistani.transit"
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
