package crow.evilo.feature.browse

import crow.evilo.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SelectableMediaKindsTest {
    @Test
    fun filmTvKindIsRetiredFromSelection() {
        assertEquals(listOf(MediaKind.MANGA, MediaKind.NOVEL, MediaKind.ANIME), selectableMediaKinds)
        assertFalse(MediaKind.FILM in selectableMediaKinds)
    }
}
