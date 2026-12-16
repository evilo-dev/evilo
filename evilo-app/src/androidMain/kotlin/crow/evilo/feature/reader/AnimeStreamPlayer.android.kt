package crow.evilo.feature.reader

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import crow.evilo.ui.EviloMotion

@Composable
internal actual fun PlatformInlineStreamPlayer(
    url: String,
    headers: Map<String, String>,
    title: String,
    modifier: Modifier,
): Boolean {
    var buffering by remember(url) { mutableStateOf(true) }
    var failed by remember(url) { mutableStateOf(false) }
    if (failed) return false

    Box(modifier = modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                VideoView(context).apply {
                    val controller = MediaController(context)
                    controller.setAnchorView(this)
                    setMediaController(controller)
                    setOnPreparedListener { mp ->
                        buffering = false
                        mp.start()
                    }
                    setOnErrorListener { _, _, _ ->
                        buffering = false
                        failed = true
                        true
                    }
                    setVideoURI(Uri.parse(url), headers)
                }
            },
            update = { view ->
                if (view.tag != url) {
                    view.tag = url
                    buffering = true
                    view.setVideoURI(Uri.parse(url), headers)
                }
            },
        )
        AnimatedVisibility(
            visible = buffering,
            enter = fadeIn(EviloMotion.componentSpec()),
            exit = fadeOut(EviloMotion.exitSpec()),
        ) {
            CircularProgressIndicator(color = Color.White)
        }
    }
    return true
}
