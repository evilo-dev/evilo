package crow.evilo.feature.reader

import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentHashSetOf
import kotlinx.collections.immutable.persistentListOf

/** A retained list carries its own index so search, catalog and old snapshots stay independent. */
internal class CatalogItems private constructor(
    private val rows: PersistentList<MediaItem>,
    private val ids: PersistentSet<MediaId>,
) : AbstractList<MediaItem>(), RandomAccess {
    override val size get() = rows.size
    override fun get(index: Int) = rows[index]

    fun append(page: List<MediaItem>): CatalogItems {
        if (page.isEmpty()) return this
        val seen = ids.builder()
        val next = rows.builder()
        for (item in page) if (seen.add(item.id)) next.add(item)
        return if (next.size == size) this else CatalogItems(next.build(), seen.build())
    }

    companion object {
        val Empty = CatalogItems(persistentListOf(), persistentHashSetOf())
        fun from(items: List<MediaItem>) = items as? CatalogItems ?: Empty.append(items)
    }
}
