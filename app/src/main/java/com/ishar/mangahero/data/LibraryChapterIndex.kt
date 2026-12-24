package com.ishar.mangahero.data

import java.math.BigDecimal
import java.util.Locale

/** In-memory chapter identity index built once from the Library snapshot for a folder scan. */
internal class LibraryChapterIndex(books: Iterable<MangaBook> = emptyList()) {
    private val chapterNamesByTitle = mutableMapOf<String, MutableSet<String>>()
    private val chapterNumbersByTitle = mutableMapOf<String, MutableSet<BigDecimal>>()

    init {
        books.forEach(::add)
    }

    fun contains(book: MangaBook): Boolean {
        val title = book.displayTitle.lowercase(Locale.ROOT)
        val chapterName = (book.chapterName ?: book.chapter).lowercase(Locale.ROOT)
        if (chapterNamesByTitle[title]?.contains(chapterName) == true) return true
        val number = parsedChapterNumber(book) ?: return false
        return chapterNumbersByTitle[title]?.contains(number) == true
    }

    fun add(book: MangaBook) {
        val title = book.displayTitle.lowercase(Locale.ROOT)
        chapterNamesByTitle.getOrPut(title, ::mutableSetOf)
            .add((book.chapterName ?: book.chapter).lowercase(Locale.ROOT))
        parsedChapterNumber(book)?.let { number ->
            chapterNumbersByTitle.getOrPut(title, ::mutableSetOf).add(number)
        }
    }
}
