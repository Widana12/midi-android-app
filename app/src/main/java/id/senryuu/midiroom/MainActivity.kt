package id.senryuu.midiroom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import id.senryuu.midiroom.data.AppPrefs
import id.senryuu.midiroom.ui.AudioWebState
import id.senryuu.midiroom.ui.ConverterState
import id.senryuu.midiroom.ui.MidiRoomApp
import id.senryuu.midiroom.ui.MidiRoomTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class MainActivity : ComponentActivity() {
    private lateinit var controller: MidiRoomController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        controller = MidiRoomController(scope, AppPrefs(applicationContext))
        setContent {
            val converter = remember { ConverterState() }
            val audioState = remember { AudioWebState() }
            MidiRoomTheme {
                MidiRoomApp(controller, converter, audioState)
            }
        }
    }

    override fun onDestroy() {
        if (::controller.isInitialized) controller.dispose()
        super.onDestroy()
    }
}
