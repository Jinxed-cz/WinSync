package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.ui.BackupViewModel
import com.example.ui.PcZalohaApp
import com.example.ui.theme.PcZalohaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as BackupApplication
        val viewModel = ViewModelProvider(
            this,
            BackupViewModel.Factory(app, app.container)
        )[BackupViewModel::class.java]

        viewModel.refreshKeepAliveIfEnabled()

        setContent {
            PcZalohaTheme {
                PcZalohaApp(viewModel = viewModel)
            }
        }
    }
}
