package crow.evilo.ui

private const val PAGES_PER_WINDOW = 4L
private const val SENTINEL_COUNT = 1L
private const val MAX_PAGE_LIMIT = Int.MAX_VALUE - 1

internal fun pagingWindowSize(limit: Int, pageSize: Int): Int {
    require(limit > 0) { "limit must be positive: $limit" }
    require(pageSize > 0) { "pageSize must be positive: $pageSize" }

    val limitLong = limit.toLong()
    val baseWindow = if (limit <= pageSize) {
        limitLong
    } else {
        val windowUnit = PAGES_PER_WINDOW * pageSize.toLong()
        val windowCount = ((limitLong - 1L) / windowUnit) + 1L
        windowCount * windowUnit
    }
    return (baseWindow + SENTINEL_COUNT)
        .coerceAtMost(Int.MAX_VALUE.toLong())
        .toInt()
}

internal fun nextPageLimit(limit: Int, pageSize: Int): Int {
    require(limit > 0) { "limit must be positive: $limit" }
    require(pageSize > 0) { "pageSize must be positive: $pageSize" }

    return (limit.toLong() + pageSize.toLong())
        .coerceAtMost(MAX_PAGE_LIMIT.toLong())
        .toInt()
}
