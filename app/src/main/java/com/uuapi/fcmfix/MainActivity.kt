package com.uuapi.fcmfix

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.uuapi.fcmfix.ui.FcmFixApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // After super.onCreate: the window is attached by then, which is what it configures.
        enableEdgeToEdge()
        setContent {
            FcmFixApp(viewModel())
        }
    }
}
