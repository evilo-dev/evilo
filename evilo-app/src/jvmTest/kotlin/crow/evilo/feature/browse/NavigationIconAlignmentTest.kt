package crow.evilo.feature.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class)
class NavigationIconAlignmentTest {
    @Test
    fun navigationIconsShareTheSameOpticalCenter() = runTest {
        val icons = listOf(EviloIcons.Browse, EviloIcons.History, EviloIcons.Updates, EviloIcons.Favorite)
        val scene = ImageComposeScene(icons.size * 48, 48, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Row(Modifier.background(Color.White)) {
                    icons.forEach { icon ->
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            Icon(icon, null, Modifier.size(24.dp), tint = Color.Black)
                        }
                    }
                }
            }
        }
        try {
            scene.render(0L).use { frame ->
                val pixels = frame.toComposeImageBitmap().toPixelMap()
                icons.forEachIndexed { index, icon ->
                    var minX = 48; var minY = 48; var maxX = -1; var maxY = -1
                    for (y in 0 until 48) for (x in 0 until 48) {
                        if (pixels[index * 48 + x, y].red < 0.5f) {
                            if (x < minX) minX = x
                            if (x > maxX) maxX = x
                            if (y < minY) minY = y
                            if (y > maxY) maxY = y
                        }
                    }
                    val centerX = (minX + maxX + 1) / 2f
                    val centerY = (minY + maxY + 1) / 2f
                    // The heart's mass sits above its outline, so its optical center is 1px lower.
                    // Re-evaluate this offset if the Favorite glyph is replaced.
                    val expectedY = if (icon == EviloIcons.Favorite) 25f else 24f
                    assertTrue(kotlin.math.abs(centerX - 24f) <= 0.25f,
                        "${icon.name} horizontal center $centerX must match 24")
                    assertTrue(kotlin.math.abs(centerY - expectedY) <= 0.25f,
                        "${icon.name} vertical center $centerY must match $expectedY")
                }
            }
        } finally { scene.close() }
    }
}
