package com.gormeasistani

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import com.gormeasistani.ui.MainScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as GormeAsistaniApp).container

        // React'teki ReactDOM.render'a benzer: kök composable burada verilir.
        setContent {
            // Yüksek kontrast koyu tema (az gören kullanıcılar için de okunaklı).
            MaterialTheme(colorScheme = darkColorScheme()) {
                MainScreen(container = container)
            }
        }
    }
}
