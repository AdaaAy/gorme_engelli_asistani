// Uygulama modülü: ekranlar, izinler ve modülleri birbirine bağlayan AppContainer.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.gormeasistani"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.gormeasistani"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
    }

    // İki sürüm tek koddan çıkar. `bitirme`: sunum sürümü, toplu taşıma kapalı.
    // `tubitak`: toplu taşıma açık; yan yana kurulabilsin diye farklı applicationId alır.
    flavorDimensions += "kapsam"
    productFlavors {
        create("bitirme") {
            dimension = "kapsam"
            buildConfigField("boolean", "TRANSIT_ENABLED", "false")
        }
        create("tubitak") {
            dimension = "kapsam"
            applicationIdSuffix = ".tubitak"
            versionNameSuffix = "-tubitak"
            buildConfigField("boolean", "TRANSIT_ENABLED", "true")
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":audio"))
    implementation(project(":perception"))
    implementation(project(":perception-arcore"))
    implementation(project(":navigation"))
    implementation(project(":transit"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.camerax.compose)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
