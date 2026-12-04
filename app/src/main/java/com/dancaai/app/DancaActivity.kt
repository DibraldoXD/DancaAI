package com.dancaai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.dancaai.app.navigation.DancaApp

/**
 * Activity de entrada, e única, do app (UI em Jetpack Compose).
 *
 * A câmera e o MediaPipe vivem dentro da tela de Treino, pelo `PoseCameraView`:
 * não há mais uma activity separada para eles.
 */
class DancaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            DancaApp()
        }
    }
}
