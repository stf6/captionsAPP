package com.captionsapp.studio

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.captionsapp.studio.ui.EditorScreen
import com.captionsapp.studio.ui.theme.CaptionsAppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.parseColor("#0F0F13")),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#0F0F13"))
        )
        setContent {
            CaptionsAppTheme {
                EditorScreen()
            }
        }
    }
}
