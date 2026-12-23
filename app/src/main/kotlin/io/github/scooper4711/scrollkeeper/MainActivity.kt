package io.github.scooper4711.scrollkeeper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.scooper4711.scrollkeeper.ui.NoLibraryYet
import io.github.scooper4711.scrollkeeper.ui.ScrollkeeperTheme

/** The app's one window. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { ScrollkeeperTheme { NoLibraryYet() } }
    }
}
