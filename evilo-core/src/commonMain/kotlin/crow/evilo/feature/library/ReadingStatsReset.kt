package crow.evilo.feature.library

/** Store-local reset identity for queued reader activity; it is not persisted or exported. */
data class ReadingStatsReset(
    val generation: Long,
    val clearedAtEpochMillis: Long,
) {
    companion object {
        val Initial = ReadingStatsReset(0L, 0L)
    }
}
