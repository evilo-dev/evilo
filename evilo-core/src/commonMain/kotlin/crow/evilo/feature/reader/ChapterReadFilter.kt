package crow.evilo.feature.reader

/** Local chapter-list filter over the read/unread state of a validated work. */
enum class ChapterReadFilter {
    ALL,
    UNREAD,
    READ;

    fun matches(chapterId: String, readChapterIds: Set<String>): Boolean = when (this) {
        ALL -> true
        UNREAD -> chapterId !in readChapterIds
        READ -> chapterId in readChapterIds
    }
}
