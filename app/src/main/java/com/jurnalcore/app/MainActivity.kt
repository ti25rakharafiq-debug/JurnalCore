package com.jurnalcore.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.jurnalcore.app.ui.JurnalCoreRoot
import com.jurnalcore.app.ui.theme.JurnalCoreTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            JurnalCoreTheme {
                JurnalCoreRoot()
            }
        }
    }
}
