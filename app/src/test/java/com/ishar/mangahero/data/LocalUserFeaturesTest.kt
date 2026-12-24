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

@RunWith(RobolectricTestRunner::class)
class LocalUserFeaturesTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun clearPreferences() {
        context.getSharedPreferences(LocalUserFeatures.DEFAULT_PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("local_user_features_copy", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun favoritesSearchAndCompletionPersist() {
        val features = LocalUserFeatures(context)
        features.setFavorite("title:alpha", true)
        features.addRecentSearch("  Alpha  ")
        features.addRecentSearch("Beta")
        features.setChapterCompleted("title:alpha", "chapter-1.cbz", true)

        val restored = LocalUserFeatures(context)
        assertTrue(restored.getFavoriteTitleIds().contains("title:alpha"))
        assertEquals(listOf("Beta", "Alpha"), restored.getRecentSearches())
        assertTrue(restored.getCompletedChapterIds("title:alpha").contains("chapter-1.cbz"))
        restored.setChapterCompleted("title:alpha", "chapter-1.cbz", false)
        assertFalse(restored.getCompletedChapterIds("title:alpha").contains("chapter-1.cbz"))
    }

    @Test
    fun removingCompletedChapterProgressPreservesOtherChaptersAndTitles() {
        val features = LocalUserFeatures(context)
        features.setChapterCompleted("title:alpha", "chapter-1.cbz", true)
        features.setChapterCompleted("title:alpha", "chapter-2.cbz", true)
        features.setChapterCompleted("title:beta", "chapter-1.cbz", true)

        assertTrue(features.removeCompletedChapters("title:alpha", setOf("chapter-1.cbz")))
        assertFalse(features.getCompletedChapterIds("title:alpha").contains("chapter-1.cbz"))
        assertTrue(features.getCompletedChapterIds("title:alpha").contains("chapter-2.cbz"))
        assertTrue(features.getCompletedChapterIds("title:beta").contains("chapter-1.cbz"))

        assertTrue(features.removeCompletedChapters("title:alpha"))
        assertTrue(features.getCompletedChapterIds("title:alpha").isEmpty())
        assertTrue(features.getCompletedChapterIds("title:beta").contains("chapter-1.cbz"))
    }

    @Test
    fun settingsAndReadingStatsPersistAcrossInstances() {
        val features = LocalUserFeatures(context)
        features.setReaderSettings(
            "title:alpha",
            ReaderSettings(
                direction = ReadingDirection.RTL,
                tapZones = TapZoneConfig(TapAction.NEXT_PAGE, TapAction.TOGGLE_UI, TapAction.PREVIOUS_PAGE),
                presetName = "minimal",
                presetFields = mapOf("schema" to "reader-settings-v1"),
                autoAdvanceIntervalSeconds = 13,
                horizontalAutoMode = HorizontalAutoMode.AUTO_SWIPE,
                verticalMirrorMode = VerticalMirrorMode.UPRIGHT,
                autoScrollSpeedDpPerSecond = 140
            )
        )
        features.setGlobalReaderMode(ReaderMode.VERTICAL_CONTINUOUS)
        features.recordChapterOpened("2026-10-29")
        features.recordPageTurn("2026-10-29")
        features.setFavorite("title:alpha", true)
        // Reading stats persist on a deferred schedule (30 s window, chapter
        // open, or an explicit flush); flush before checking cross-instance
        // visibility, which is the contract the app itself relies on.
        features.flushDeferredWrites()

        val restored = LocalUserFeatures(context)
        assertEquals(ReadingDirection.RTL, restored.getReaderSettings("title:alpha").direction)
        assertEquals("minimal", restored.getReaderSettings("title:alpha").presetName)
        assertEquals(13, restored.getReaderSettings("title:alpha").autoAdvanceIntervalSeconds)
        assertEquals(HorizontalAutoMode.AUTO_SWIPE, restored.getReaderSettings("title:alpha").horizontalAutoMode)
        assertEquals(ReaderMode.VERTICAL_CONTINUOUS, restored.getGlobalReaderMode())
        assertEquals(VerticalMirrorMode.UPRIGHT, restored.getReaderSettings("title:alpha").verticalMirrorMode)
        assertEquals(140, restored.getReaderSettings("title:alpha").autoScrollSpeedDpPerSecond)
        assertTrue(restored.getFavoriteTitleIds().contains("title:alpha"))
        assertEquals(1, restored.getWeeklySummary("2026-10-29").chapterOpenCount)
    }

    @Test
    fun olderReaderSettingsUseTheSafeDefaultAutoAdvanceInterval() {
        context.getSharedPreferences(LocalUserFeatures.DEFAULT_PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("reader_settings", "{\"title:legacy\":{\"direction\":\"RTL\",\"preset_name\":\"minimal\"}}")
            .commit()

        val settings = LocalUserFeatures(context).getReaderSettings("title:legacy")
        assertEquals(ReadingDirection.RTL, settings.direction)
        assertEquals(5, settings.autoAdvanceIntervalSeconds)
        assertEquals(ReaderMode.HORIZONTAL, LocalUserFeatures(context).getGlobalReaderMode())
        assertEquals(VerticalMirrorMode.ROTATED_90, settings.verticalMirrorMode)
        assertEquals(ReaderSettings.DEFAULT_AUTO_SCROLL_SPEED_DP_PER_SECOND, settings.autoScrollSpeedDpPerSecond)
        assertEquals(HorizontalAutoMode.AUTO_SCROLL, settings.horizontalAutoMode)
    }

    @Test
    fun horizontalAutomaticModeIsStoredIndependentlyPerTitle() {
        val features = LocalUserFeatures(context)
        features.setReaderSettings("title:swipe", ReaderSettings(horizontalAutoMode = HorizontalAutoMode.AUTO_SWIPE))
        features.setReaderSettings("title:scroll", ReaderSettings(horizontalAutoMode = HorizontalAutoMode.AUTO_SCROLL))

        val restored = LocalUserFeatures(context)
        assertEquals(HorizontalAutoMode.AUTO_SWIPE, restored.getReaderSettings("title:swipe").horizontalAutoMode)
        assertEquals(HorizontalAutoMode.AUTO_SCROLL, restored.getReaderSettings("title:scroll").horizontalAutoMode)
    }

    @Test
    fun followScrollVerticalMirrorModePersistsAcrossInstances() {
        LocalUserFeatures(context).setReaderSettings(
            "title:alpha",
            ReaderSettings(
                verticalMirrorMode = VerticalMirrorMode.FOLLOW_SCROLL_SEGMENTS
            )
        )

        assertEquals(
            VerticalMirrorMode.FOLLOW_SCROLL_SEGMENTS,
            LocalUserFeatures(context).getReaderSettings("title:alpha").verticalMirrorMode
        )
    }

    @Test
    fun globalReaderModePersistsAcrossTitlesAndIsNotStoredInPerTitleSettings() {
        val features = LocalUserFeatures(context)
        assertEquals(ReaderMode.HORIZONTAL, features.getGlobalReaderMode())
        features.setGlobalReaderMode(ReaderMode.VERTICAL_CONTINUOUS)
        features.setReaderSettings("title:alpha", ReaderSettings(direction = ReadingDirection.RTL))
        features.setReaderSettings("title:beta", ReaderSettings(direction = ReadingDirection.LTR))

        val restored = LocalUserFeatures(context)
        assertEquals(ReaderMode.VERTICAL_CONTINUOUS, restored.getGlobalReaderMode())
        assertEquals(ReadingDirection.RTL, restored.getReaderSettings("title:alpha").direction)
        assertEquals(ReadingDirection.LTR, restored.getReaderSettings("title:beta").direction)
        val rawSettings = context.getSharedPreferences(LocalUserFeatures.DEFAULT_PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getString("reader_settings", "")
        assertFalse(rawSettings.orEmpty().contains("reader_mode"))
    }

    @Test
    fun globalVerticalMirrorModeIsEffectiveAcrossTitlesAndSurvivesNewInstances() {
        val features = LocalUserFeatures(context)
        features.setReaderSettings("title:alpha", ReaderSettings(verticalMirrorMode = VerticalMirrorMode.UPRIGHT))
        features.setReaderSettings("title:beta", ReaderSettings(verticalMirrorMode = VerticalMirrorMode.ROTATED_90))

        assertEquals(null, features.getGlobalVerticalMirrorMode())
        features.setGlobalVerticalMirrorMode(VerticalMirrorMode.UPRIGHT)

        val restored = LocalUserFeatures(context)
        assertEquals(VerticalMirrorMode.UPRIGHT, restored.getGlobalVerticalMirrorMode())
        assertEquals(VerticalMirrorMode.UPRIGHT, restored.getEffectiveVerticalMirrorMode("title:alpha"))
        assertEquals(VerticalMirrorMode.UPRIGHT, restored.getEffectiveVerticalMirrorMode("title:beta"))
    }

    @Test
    fun hideNsfwCategoryPreferenceDefaultsOffAndPersists() {
        val features = LocalUserFeatures(context)
        assertFalse(features.hideNsfwCategories())
        features.setHideNsfwCategories(true)

        assertTrue(LocalUserFeatures(context).hideNsfwCategories())
        LocalUserFeatures(context).setHideNsfwCategories(false)
        assertFalse(LocalUserFeatures(context).hideNsfwCategories())
    }
    @Test
    fun renamingTitleMigratesPersonalFeatures() {
        val features = LocalUserFeatures(context)
        features.setGlobalReaderMode(ReaderMode.VERTICAL_CONTINUOUS)
        features.setFavorite("title:alpha", true)
        features.setReaderSettings("title:alpha", ReaderSettings(direction = ReadingDirection.RTL))
        features.setChapterCompleted("title:alpha", "alpha-1.cbz", true)

        features.renameTitleId("title:alpha", "title:beta alpha")

        assertFalse(features.getFavoriteTitleIds().contains("title:alpha"))
        assertTrue(features.getFavoriteTitleIds().contains("title:beta alpha"))
        assertEquals(ReadingDirection.RTL, features.getReaderSettings("title:beta alpha").direction)
        assertEquals(ReaderMode.VERTICAL_CONTINUOUS, features.getGlobalReaderMode())
        assertTrue(features.getCompletedChapterIds("title:beta alpha").contains("alpha-1.cbz"))
    }

}
