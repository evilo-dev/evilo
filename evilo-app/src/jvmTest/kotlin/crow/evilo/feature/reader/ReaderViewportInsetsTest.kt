package crow.evilo.feature.reader

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderViewportInsetsTest {
    @Test
    fun immersiveContentDropsTopAndBottomCutoutPaddingButKeepsHorizontalSafeArea() {
        val cutout = WindowInsets(left = 4, top = 12, right = 6, bottom = 2)
        val safe = WindowInsets(left = 1, top = 20, right = 2, bottom = 30)
        val density = Density(1f)

        val immersive = readerContentViewportInsets(cutout, safe, immersive = true)
        assertEquals(4, immersive.getLeft(density, LayoutDirection.Ltr))
        assertEquals(6, immersive.getRight(density, LayoutDirection.Ltr))
        assertEquals(0, immersive.getTop(density))
        assertEquals(0, immersive.getBottom(density))

        val ordinary = readerContentViewportInsets(cutout, safe, immersive = false)
        assertEquals(1, ordinary.getLeft(density, LayoutDirection.Ltr))
        assertEquals(20, ordinary.getTop(density))
        assertEquals(2, ordinary.getRight(density, LayoutDirection.Ltr))
        assertEquals(30, ordinary.getBottom(density))
    }
}
