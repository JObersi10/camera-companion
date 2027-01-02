package app.jobersi10.cameracompanion.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import kotlinx.coroutines.launch

class WatchActivity : ComponentActivity() {
    private val link by viewModels<PhoneLink>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { link.run() } }
        setContent {
            MaterialTheme {
                AppScaffold {
                    val phone by link.phone.collectAsStateWithLifecycle()
                    val state by link.state.collectAsStateWithLifecycle()
                    val picture by link.picture.collectAsStateWithLifecycle()
                    WatchApp(phone, state, picture, link)
                }
            }
        }
    }
}
