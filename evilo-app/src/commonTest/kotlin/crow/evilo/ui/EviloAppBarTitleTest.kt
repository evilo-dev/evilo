package crow.evilo.ui

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EviloAppBarTitleTest {
    @Test
    fun morphWaveSweepsFromTheStartOfTheLineToTheEnd() {
        // Nothing has started revealing at the beginning of a phase.
        assertEquals(0f, eviloMorphWave(0, 10, 0f))
        assertEquals(0f, eviloMorphWave(9, 10, 0f))
        // Everything is revealed when it ends.
        assertEquals(1f, eviloMorphWave(0, 10, 1f))
        assertEquals(1f, eviloMorphWave(9, 10, 1f))
        // Half way through, leading characters are ahead of trailing ones.
        val lead = eviloMorphWave(0, 10, 0.5f)
        val middle = eviloMorphWave(4, 10, 0.5f)
        val tail = eviloMorphWave(9, 10, 0.5f)
        assertTrue(lead > middle)
        assertTrue(middle > tail)
        // The trailing character waits for the stagger window to open.
        assertEquals(0f, eviloMorphWave(9, 10, 0.5f))
    }

    @Test
    fun outgoingRetreatsBeforeTheIncomingLabelBlooms() {
        // Outgoing progress runs from 1 (settled) down to 0 (gone) as the transition advances.
        assertEquals(0f, eviloMorphPhase(1f, revealing = false))
        assertEquals(1f, eviloMorphPhase(0f, revealing = false))
        assertEquals(0f, eviloMorphPhase(0.35f, revealing = true))
        assertEquals(1f, eviloMorphPhase(1f, revealing = true))
        // At the handover the old label is gone and the new one is only beginning.
        assertTrue(eviloMorphPhase(0.5f, revealing = false) > 0.99f)
        assertTrue(eviloMorphPhase(0.5f, revealing = true) < 0.25f)
    }

    @Test
    fun morphWaveOnlyMovesForward() {
        for (index in 0 until 12) {
            var previous = 0f
            for (step in 0..100) {
                val value = eviloMorphWave(index, 12, step / 100f)
                assertTrue(value >= previous)
                assertTrue(value in 0f..1f)
                previous = value
            }
            assertEquals(1f, previous)
        }
    }

    @Test
    fun singleCharacterMorphStillAnimates() {
        assertEquals(0f, eviloMorphWave(0, 1, 0f))
        assertEquals(0.5f, eviloMorphWave(0, 1, 0.5f))
        assertEquals(1f, eviloMorphWave(0, 1, 1f))
    }

    @Test
    fun loneTitleSettlesOntoTheBarCentreLine() {
        assertEquals(0.dp, eviloTitleSettling(subtitlePresent = true, slotHeight = 16.dp))
        // The block is centred, so dropping its top by half an empty line centres the title.
        assertEquals(8.dp, eviloTitleSettling(subtitlePresent = false, slotHeight = 16.dp))
        assertEquals(10.dp, eviloTitleSettling(subtitlePresent = false, slotHeight = 20.dp))
    }

    @Test
    fun subtitleSlidesSymmetricallyFromAndToStartEdge() {
        // LTR: enters from left (-distance -> 0) and exits back to left (0 -> -distance).
        assertEquals(-24f, eviloSubtitleSlideX(progress = 0f, distancePx = 24f, rtl = false))
        assertEquals(-12f, eviloSubtitleSlideX(progress = 0.5f, distancePx = 24f, rtl = false))
        assertEquals(0f, eviloSubtitleSlideX(progress = 1f, distancePx = 24f, rtl = false))
        // RTL mirrors symmetrically to the right start edge.
        assertEquals(24f, eviloSubtitleSlideX(progress = 0f, distancePx = 24f, rtl = true))
        assertEquals(0f, eviloSubtitleSlideX(progress = 1f, distancePx = 24f, rtl = true))
    }
}
