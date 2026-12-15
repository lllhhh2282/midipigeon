// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import dagger.hilt.android.AndroidEntryPoint
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import io.geekpigeon.midiplayer.navigation.MidiPigeonNavHost
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var playbackController: PlaybackController

    /** Bumped whenever an external MIDI file is opened so the shell expands Now Playing. */
    private val openNowPlayingSignal = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MidiPigeonTheme {
                MidiPigeonNavHost(openNowPlayingSignal = openNowPlayingSignal.intValue)
            }
        }
        // Only on a fresh launch: a configuration change must not re-open (and restart) the file.
        if (savedInstanceState == null) handleMidiIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleMidiIntent(intent)
    }

    /** plan §7.1: open a single MIDI file shared/viewed from other apps. */
    private fun handleMidiIntent(intent: Intent?) {
        val uri: Uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        } ?: return
        if (uri.scheme != "content" && uri.scheme != "file") return
        playbackController.openSong(uri.toString())
        openNowPlayingSignal.intValue += 1
    }
}
