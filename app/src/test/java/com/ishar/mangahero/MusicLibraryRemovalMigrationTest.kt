package com.ishar.mangahero

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MusicLibraryRemovalMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun resetMigrationFixtures() {
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("music_library", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("mirror_audio", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun migrationClearsOnlyRetiredMusicStateAndPreservesMangaDataAndSoundOptIn() {
        val mangaFolder = Uri.parse("content://example.documents/tree/manga-root")
        val musicFolder = Uri.parse("content://example.documents/tree/music-root")
        val mangaPreferences = context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE)
        mangaPreferences.edit()
            .putString("import-folder-uri", musicFolder.toString())
            .putString("source-folder-uri:Chapter 4.cbz", mangaFolder.toString())
            .putInt("progress:Chapter 4.cbz", 12)
            .putLong("history:Chapter 4.cbz", 123L)
            .commit()
        context.getSharedPreferences("music_library", Context.MODE_PRIVATE).edit()
            .putString("folder_uri", musicFolder.toString())
            .putString("playlist_folder", musicFolder.toString())
            .putString("playlist", "[\"track-uri\"]")
            .putInt("current_index", 3)
            .putInt("playback_position", 4567)
            .putBoolean("shuffle", true)
            .commit()
        context.getSharedPreferences("mirror_audio", Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", true)
            .putInt("current_index", 1)
            .commit()
        val mangaLibraryFile = File(context.filesDir, "manga-library/Chapter 4.cbz").apply {
            parentFile?.mkdirs()
            writeText("preserve manga library copy")
        }
        val musicSourceFile = File(context.cacheDir, "user-music-source.mp3").apply { writeText("source file stays untouched") }

        MusicLibraryRemovalMigration.run(context)

        assertTrue(context.getSharedPreferences("music_library", Context.MODE_PRIVATE).all.isEmpty())
        assertEquals(true, context.getSharedPreferences("mirror_audio", Context.MODE_PRIVATE).getBoolean("enabled", false))
        assertFalse(context.getSharedPreferences("mirror_audio", Context.MODE_PRIVATE).contains("current_index"))
        assertEquals(mangaFolder.toString(), mangaPreferences.getString("source-folder-uri:Chapter 4.cbz", null))
        assertEquals(musicFolder.toString(), mangaPreferences.getString("import-folder-uri", null))
        assertEquals(12, mangaPreferences.getInt("progress:Chapter 4.cbz", -1))
        assertEquals(123L, mangaPreferences.getLong("history:Chapter 4.cbz", -1L))
        assertTrue(mangaLibraryFile.exists())
        assertEquals("preserve manga library copy", mangaLibraryFile.readText())
        assertTrue(musicSourceFile.exists())
        assertEquals("source file stays untouched", musicSourceFile.readText())
    }

    @Test
    fun migrationOnlySelectsPersistedMusicGrantNotAnyGrantReferencedByManga() {
        val musicUri = Uri.parse("content://example.documents/tree/music")
        val mangaUri = Uri.parse("content://example.documents/tree/manga")
        val sharedUri = Uri.parse("content://example.documents/tree/shared")

        assertEquals(
            setOf(musicUri),
            MusicLibraryRemovalMigration.musicOnlyUrisToRelease(
                musicUris = setOf(musicUri, sharedUri),
                mangaUris = setOf(mangaUri, sharedUri),
                persistedUris = setOf(musicUri, mangaUri, sharedUri)
            )
        )
        assertTrue(
            MusicLibraryRemovalMigration.musicOnlyUrisToRelease(
                musicUris = setOf(musicUri),
                mangaUris = emptySet(),
                persistedUris = emptySet()
            ).isEmpty()
        )
    }

    @Test
    fun mainMangaImportFolderUriIsAmongTheGrantsProtectedFromMusicCleanup() {
        val mainImportFolder = Uri.parse("content://example.documents/tree/shared-root")
        val chapterSource = Uri.parse("content://example.documents/tree/chapter-source")
        val mangaUris = MusicLibraryRemovalMigration.mangaUrisFromPreferenceValues(
            mapOf(
                "import-folder-uri" to mainImportFolder.toString(),
                "source-folder-uri:Chapter.cbz" to chapterSource.toString(),
                "progress:Chapter.cbz" to 12
            )
        )

        assertEquals(setOf(mainImportFolder, chapterSource), mangaUris)
        assertTrue(
            MusicLibraryRemovalMigration.musicOnlyUrisToRelease(
                musicUris = setOf(mainImportFolder),
                mangaUris = mangaUris,
                persistedUris = setOf(mainImportFolder)
            ).isEmpty()
        )
    }
}
