package com.ishar.mangahero.data

/**
 * Bookmark storage record. The bookmark UI was removed at Ishar's request
 * (detail list in 1.10.3, reader toggle in 1.10.4); stored bookmarks stay in
 * the backup format, unread. The 1.10.0 color-filter/brightness/border-crop
 * logic that lived here was removed in 1.10.5 (reader simplification).
 */
data class PageBookmark(
    val titleId: String,
    val chapterFileName: String,
    val chapterLabel: String,
    val pageIndex: Int,
    val createdAt: Long
) {
    val key: String get() = "$chapterFileName#$pageIndex"
}
