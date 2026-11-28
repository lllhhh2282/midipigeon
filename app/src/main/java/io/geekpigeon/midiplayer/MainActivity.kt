package io.geekpigeon.midiplayer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme

/**
 * P0 stub: real themed navigation shell is delivered by W-shell (T0.1).
 * Kept minimal but compiling so the app assembles before the theme lands.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MidiPigeonTheme {
                androidx.compose.material3.Text("MIDIPigeon")
            }
        }
    }
}
