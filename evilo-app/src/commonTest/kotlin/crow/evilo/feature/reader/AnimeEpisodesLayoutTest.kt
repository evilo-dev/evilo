package crow.evilo.feature.reader

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class AnimeEpisodesLayoutTest {
    @Test
    fun animeEpisodeGridColumnsScalesAcrossBreakpoints() {
        assertEquals(3, animeEpisodeGridColumns(360.dp))
        assertEquals(4, animeEpisodeGridColumns(420.dp))
        assertEquals(5, animeEpisodeGridColumns(600.dp))
        assertEquals(6, animeEpisodeGridColumns(840.dp))
        assertEquals(6, animeEpisodeGridColumns(1200.dp))
    }

    @Test
    fun parseAnimeCommentsFiltersBlankEntriesAndHandlesMalformedInput() {
        assertEquals(emptyList(), parseAnimeComments(null))
        assertEquals(emptyList(), parseAnimeComments("not-json"))
        val parsed = parseAnimeComments(
            """[
                {"author":"Alice","content":"Great episode!","date":"2026-12-20"},
                {"author":"","content":"Nice art"},
                {"author":"Empty","content":"   "}
            ]""",
        )
        assertEquals(
            listOf(
                AnimeCommentItem("Alice", "Great episode!", "2026-12-20"),
                AnimeCommentItem("Anonymous", "Nice art", ""),
            ),
            parsed,
        )
    }
}
