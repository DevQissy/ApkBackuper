package com.devqissy.backapp

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.devqissy.backapp.ui.AppBackupScreen
import com.devqissy.backapp.viewmodel.AppBackupViewModel
import com.devqissy.backapp.ui.theme.AppBackuperTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AppBackupViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        viewModel.setContext(applicationContext)

        // Guard against re-processing the launch intent on config change
        // (rotation), which would otherwise kick off a duplicate install.
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            AppBackuperTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    AppBackupScreen(
                        modifier = Modifier.padding(innerPadding),
                        viewModel = viewModel
                    )
                }
            }
        }
    }

    // singleTop means a second file-open lands here instead of onCreate;
    // setIntent() keeps getIntent() consistent with what we just handled.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action != Intent.ACTION_VIEW) return

        val uri = intent.data ?: return
        Log.d("AppBackuper", "Incoming view intent: $uri (type=${intent.type})")
        viewModel.handleIncomingUri(applicationContext, uri)
    }
}