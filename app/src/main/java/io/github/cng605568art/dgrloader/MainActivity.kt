package io.github.cng605568art.dgrloader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import io.github.cng605568art.dgrloader.ui.navigation.DgrNavHost
import io.github.cng605568art.dgrloader.ui.theme.DgrTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Show the previous crash (if any) before touching anything that could crash again.
        if (CrashReporter.showIfPending(this) { recreate() }) return
        enableEdgeToEdge()
        val container = appContainer
        setContent {
            DgrTheme {
                // The session service asks for the display (Termux:X11) to be brought to the front once
                // the X server is up; launching from the visible activity is always allowed.
                LaunchedEffect(Unit) {
                    container.runtimeBridge.displayRequests.collect { intent ->
                        runCatching { startActivity(intent) }
                    }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    DgrNavHost()
                }
            }
        }
    }
}
