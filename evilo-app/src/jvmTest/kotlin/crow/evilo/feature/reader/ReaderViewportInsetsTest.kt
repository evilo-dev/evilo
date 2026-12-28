package crow.evilo.feature.reader

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderViewportInsetsTest {
    @Test
    fun immersiveImageContentDropsTopCutoutWhileTextAndBottomStayProtected() {
        val cutout = WindowInsets(left = 4, top = 12, right = 6, bottom = 2)
        val safe = WindowInsets(left = 1, top = 20, right = 2, bottom = 30)
        val density = Density(1f)

        val immersive = readerContentViewportInsets(cutout, safe, immersive = true)
        assertEquals(4, immersive.getLeft(density, LayoutDirection.Ltr))
        assertEquals(6, immersive.getRight(density, LayoutDirection.Ltr))
        assertEquals(0, immersive.getTop(density))
        assertEquals(2, immersive.getBottom(density))

        val text = readerContentViewportInsets(cutout, safe, immersive = true, textContent = true)
        assertEquals(4, text.getLeft(density, LayoutDirection.Ltr))
        assertEquals(12, text.getTop(density))
        assertEquals(6, text.getRight(density, LayoutDirection.Ltr))
        assertEquals(2, text.getBottom(density))

        val ordinary = readerContentViewportInsets(cutout, safe, immersive = false)
        assertEquals(1, ordinary.getLeft(density, LayoutDirection.Ltr))
        assertEquals(20, ordinary.getTop(density))
        assertEquals(2, ordinary.getRight(density, LayoutDirection.Ltr))
        assertEquals(30, ordinary.getBottom(density))
    }
}
