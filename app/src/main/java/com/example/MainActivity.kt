package com.example

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.ui.MainAppNavigation
import com.example.ui.theme.MyApplicationTheme
import io.reactivex.rxjava3.plugins.RxJavaPlugins

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    
    // Globally handle RxJava's UndeliverableException to prevent socket termination crashes from SignalR
    try {
      RxJavaPlugins.setErrorHandler { throwable ->
        Log.e("MainActivity", "RxJava captured undeliverable exception to prevent app crash", throwable)
      }
    } catch (e: Exception) {
      Log.e("MainActivity", "RxJavaPlugins error handler registration failed", e)
    }

    enableEdgeToEdge()
    setContent {
      MyApplicationTheme {
        MainAppNavigation()
      }
    }
  }
}

