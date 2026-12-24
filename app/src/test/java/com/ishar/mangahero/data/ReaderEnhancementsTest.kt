package com.ishar.mangahero.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Bookmark storage tests. Written only; the suite cannot run on the build machine. */
@RunWith(RobolectricTestRunner::class)
class ReaderEnhancementsTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun clearPreferences() {
        context.getSharedPreferences(
            LocalUserFeatures.DEFAULT_PREFERENCES_NAME, Context.MODE_PRIVATE
        ).edit().clear().commit()
    }

    @Test
    fun bookmarkToggleListRemoveAndRename() {
        val features = LocalUserFeatures(context)
        val bookmark = PageBookmark("title:alpha", "ch1.cbz", "Chapter 1", 7, 123L)
        assertTrue(features.toggleBookmark(bookmark))
        assertTrue(features.isBookmarked("title:alpha", "ch1.cbz", 7))
        assertEquals(1, features.bookmarksForTitle("title:alpha").size)
        assertEquals(1, features.totalBookmarkCount())
        features.renameTitleId("title:alpha", "title:beta")
        assertEquals(1, features.bookmarksForTitle("title:beta").size)
        assertFalse(features.toggleBookmark(bookmark.copy(titleId = "title:beta")))
        assertTrue(features.bookmarksForTitle("title:beta").isEmpty())
    }

    @Test
    fun perTitleModeOverrideRoundTrips() {
        val features = LocalUserFeatures(context)
        val settings = features.getReaderSettings("title:alpha")
            .copy(readerModeOverride = ReaderMode.VERTICAL_CONTINUOUS)
        features.setReaderSettings("title:alpha", settings)
        assertEquals(
            ReaderMode.VERTICAL_CONTINUOUS,
            LocalUserFeatures(context).getReaderSettings("title:alpha").readerModeOverride
        )
    }
}
