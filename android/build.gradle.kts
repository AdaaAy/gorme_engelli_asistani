// Kök build dosyası: eklentiler burada sürümüyle tanımlanır, modüllerde uygulanır.
// kotlin-jvm'i burada tanımlamak, AGP'nin built-in Kotlin'i için kullandığı KGP
// sürümünü de katalogdaki "kotlin" sürümüne yükseltir.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
