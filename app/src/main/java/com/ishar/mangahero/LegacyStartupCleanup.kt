package com.ishar.mangahero

import android.content.Context

/** One-time retired-state cleanup, invoked off the UI thread after the saved Library is visible. */
internal object LegacyStartupCleanup {
    fun run(context: Context) {
        val appContext = context.applicationContext
        runCatching { MusicLibraryRemovalMigration.run(appContext) }
        // The legacy WorkManager cancellation that used to live here was
        // removed together with the WorkManager dependency: Manga Hero never
        // enqueues work, and every install has long since passed the one-time
        // migration window from the MangaShelf transition.
    }
}
