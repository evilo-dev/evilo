package crow.evilo.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import crow.evilo.feature.library.LibraryMatchWindow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn

internal class WindowPaging(val list: LazyListState, private val visible: MutableIntState, val pageSize: Int) {
    val limit: Int get() = visible.intValue

    fun loadMore() {
        visible.intValue = nextPageLimit(limit, pageSize)
    }
}

@Composable
internal fun rememberWindowPaging(pageSize: Int = 30): WindowPaging {
    val list = rememberLazyListState()
    val visible = rememberSaveable(pageSize) { mutableIntStateOf(pageSize) }
    return remember(list, visible, pageSize) { WindowPaging(list, visible, pageSize) }
}

internal class WindowPage<T>(values: List<T>, limit: Int) {
    val rows: List<T> = if (values.size <= limit) values else values.subList(0, limit)
    val hasMore: Boolean = values.size > limit
}

internal class WindowQuery<T>(paging: WindowPaging) {
    private var window by mutableStateOf<List<T>?>(null)
    private var loadedLimit by mutableIntStateOf(0)
    val page by derivedStateOf { window?.let { WindowPage(it, minOf(paging.limit, loadedLimit)) } }
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set
    var attempt by mutableIntStateOf(0)
        private set
    /** Exact matching total for a filtered query; null for ordinary unfiltered windows. */
    var total by mutableStateOf<Int?>(null)
        private set

    fun begin() {
        failed = false
        loading = true
        total = null
    }

    fun accept(values: List<T>, windowSize: Int, total: Int? = null) {
        loadedLimit = windowSize - 1
        window = values
        this.total = total
        failed = false
        loading = false
    }

    fun fail() {
        failed = true
        loading = false
    }

    fun retry() {
        if (!failed || loading) return
        begin()
        attempt++
    }

    val initialLoad: Boolean get() = page == null && loading
}

@Composable
internal fun <T> rememberWindowQuery(owner: Any, key: Any, paging: WindowPaging, read: (Int) -> Flow<List<T>>): WindowQuery<T> {
    val query = remember(owner, key, paging) { WindowQuery<T>(paging) }
    val windowSize = pagingWindowSize(paging.limit, paging.pageSize)
    LaunchedEffect(query, windowSize, query.attempt) {
        query.begin()
        try {
            // Decode snapshots and map Room rows off the composition dispatcher.
            read(windowSize).flowOn(Dispatchers.Default).collect { values ->
                query.accept(values, windowSize)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            query.fail()
        }
    }
    return query
}

/** Same window contract for store-side filtered queries that also report the exact match total. */
@Composable
internal fun <T> rememberMatchWindowQuery(
    owner: Any,
    key: Any,
    paging: WindowPaging,
    read: (Int) -> Flow<LibraryMatchWindow<T>>,
): WindowQuery<T> {
    val query = remember(owner, key, paging) { WindowQuery<T>(paging) }
    val windowSize = pagingWindowSize(paging.limit, paging.pageSize)
    LaunchedEffect(query, windowSize, query.attempt) {
        query.begin()
        try {
            read(windowSize).flowOn(Dispatchers.Default).collect { window ->
                query.accept(window.rows, windowSize, window.total)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            query.fail()
        }
    }
    return query
}
