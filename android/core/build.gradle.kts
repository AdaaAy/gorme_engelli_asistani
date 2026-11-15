import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Saf Kotlin (JVM) modülü: Android'e bağımlı değil, testleri emülatörsüz saniyeler içinde koşar.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
}
