package com.ishar.mangahero.data

/**
 * Page-entry names of one CBZ, loaded on demand. The Library keeps only each book's page count;
 * names are read from the saved metadata index when accessed. This keeps tens of thousands of
 * chapters from holding every page name on the heap unless an operation needs the full list.
 *
 * [identity] identifies the source used by the loader, but is not an equality shortcut: List
 * equality and hashing must be based on page names, including when two instances share a path.
 *
 * [MangaBook] is a data class, so Library comparisons can walk every page and load names through
 * this wrapper. A path and page count alone cannot preserve List equality and hashing when content
 * differs or is compared with an ordinary List.
 */
internal class LazyPageEntries(
    override val size: Int,
    private val identity: String? = null,
    private val loader: () -> List<String>
) : AbstractList<String>(), RandomAccess {
    override fun get(index: Int): String {
        if (index < 0 || index >= size) throw IndexOutOfBoundsException("index=$index size=$size")
        val pages = loader()
        if (index >= pages.size) throw IndexOutOfBoundsException("index=$index loaded=${pages.size}")
        return pages[index]
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        return super.equals(other)
    }

    override fun hashCode(): Int = super.hashCode()
}
