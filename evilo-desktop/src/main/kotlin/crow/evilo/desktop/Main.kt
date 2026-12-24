package crow.evilo.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import crow.evilo.app.App
import crow.evilo.ui.EviloPlatformBackDelegate
import crow.evilo.ui.LocalEviloPlatformBackDelegate
import java.awt.Dimension

private const val DESKTOP_MIN_WINDOW_WIDTH = 380
private const val DESKTOP_MIN_WINDOW_HEIGHT = 540

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "evilo",
        state = rememberWindowState(
            width = 1080.dp,
            height = 800.dp,
            position = WindowPosition(Alignment.Center),
        ),
    ) {
        LaunchedEffect(window) {
            window.minimumSize = Dimension(DESKTOP_MIN_WINDOW_WIDTH, DESKTOP_MIN_WINDOW_HEIGHT)
        }
        val platformBack = remember {
            object : EviloPlatformBackDelegate {
                override fun exit(): Boolean {
                    exitApplication()
                    return true
                }
            }
        }
        CompositionLocalProvider(LocalEviloPlatformBackDelegate provides platformBack) { App() }
    }
}
