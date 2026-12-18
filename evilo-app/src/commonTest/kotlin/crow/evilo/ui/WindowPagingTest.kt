package crow.evilo.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableIntStateOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowPagingTest {
    @Test fun refreshAndFailureSuppressLoadMore() {
        assertEquals(PageFooterState.Error, pageFooterState(false, true, true))
        assertEquals(PageFooterState.Hidden, pageFooterState(false, false, true, refreshing = true))
        assertEquals(PageFooterState.Loading, pageFooterState(true, false, true))
        assertEquals(PageFooterState.More, pageFooterState(false, false, true))
        assertEquals(PageFooterState.End, pageFooterState(false, false, false, showEnd = true))
        assertEquals(PageFooterState.Hidden, pageFooterState(false, false, false))
    }

    @Test fun pendingWindowRetainsRowsWithoutExposingSentinelAndRetriesOnce() {
        val paging = WindowPaging(LazyListState(), mutableIntStateOf(2), 2)
        val query = WindowQuery<Int>(paging)
        assertTrue(query.initialLoad)
        query.accept(listOf(1, 2, 3), 3)
        paging.loadMore()
        assertEquals(listOf(1, 2), query.page?.rows)
        assertTrue(query.page!!.hasMore)
        query.fail()
        query.retry()
        query.retry()
        assertEquals(1, query.attempt)
        assertTrue(query.loading)
        assertFalse(query.initialLoad)
        assertFalse(query.failed)
        query.accept(listOf(1, 2, 3, 4), 9)
        assertFalse(query.page!!.hasMore)
        assertEquals(4, query.page?.rows?.size)
    }
}
