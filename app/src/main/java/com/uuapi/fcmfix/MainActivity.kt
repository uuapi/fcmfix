package com.uuapi.fcmfix

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.uuapi.fcmfix.ui.FcmFixApp
import com.uuapi.fcmfix.util.L10n
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Follow the current configuration locale on every (re)creation.
        L10n.useLocale(Locale.getDefault())
        // After super.onCreate: the window is attached by then, which is what it configures.
        enableEdgeToEdge()
        setContent {
            FcmFixApp(viewModel())
        }
    }
}
