package com.ishar.mangahero

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Removes only the retired local Music Library state; manga storage and grants are left alone. */
internal object MusicLibraryRemovalMigration {
    private const val MANGA_PREFERENCES = "manga-reader"
    private const val MUSIC_PREFERENCES = "music_library"
    private const val LEGACY_SOUND_PREFERENCES = "mirror_audio"
    private const val LEGACY_SOUND_ENABLED = "enabled"
    private const val MIGRATION_KEY = "migration_music_library_removed_2_0_18"

    fun run(context: Context) {
        val appContext = context.applicationContext
        val mangaPreferences = appContext.getSharedPreferences(MANGA_PREFERENCES, Context.MODE_PRIVATE)
        if (mangaPreferences.getBoolean(MIGRATION_KEY, false)) return

        val musicPreferences = appContext.getSharedPreferences(MUSIC_PREFERENCES, Context.MODE_PRIVATE)
        val musicUris = setOf("folder_uri", "playlist_folder")
            .mapNotNull { key -> musicPreferences.getString(key, null)?.let(::parseUri) }
            .toSet()
        val mangaUris = mangaUrisFromPreferenceValues(mangaPreferences.all)
        val persistedUris = runCatching {
            appContext.contentResolver.persistedUriPermissions.map { it.uri }.toSet()
        }.getOrDefault(emptySet())

        musicOnlyUrisToRelease(musicUris, mangaUris, persistedUris).forEach { uri ->
            val grant = runCatching {
                appContext.contentResolver.persistedUriPermissions.firstOrNull { it.uri == uri }
            }.getOrNull() ?: return@forEach
            var flags = 0
            if (grant.isReadPermission) flags = flags or Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (grant.isWritePermission) flags = flags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            if (flags != 0) {
                runCatching { appContext.contentResolver.releasePersistableUriPermission(uri, flags) }
            }
        }

        // This preference file contains only retired Music Library state.
        musicPreferences.edit().clear().commit()
        appContext.deleteSharedPreferences(MUSIC_PREFERENCES)

        // Preserve the old opt-in switch for the bundled mirror soundtrack, but discard
        // any other legacy keys so no track/playlist state can survive the migration.
        val legacySoundPreferences = appContext.getSharedPreferences(LEGACY_SOUND_PREFERENCES, Context.MODE_PRIVATE)
        val legacySoundEnabled = legacySoundPreferences.getBoolean(LEGACY_SOUND_ENABLED, false)
        legacySoundPreferences.edit().clear().putBoolean(LEGACY_SOUND_ENABLED, legacySoundEnabled).commit()

        mangaPreferences.edit().putBoolean(MIGRATION_KEY, true).commit()
    }

    internal fun musicOnlyUrisToRelease(
        musicUris: Set<Uri>,
        mangaUris: Set<Uri>,
        persistedUris: Set<Uri>
    ): Set<Uri> = musicUris.intersect(persistedUris).subtract(mangaUris)

    internal fun mangaUrisFromPreferenceValues(values: Map<String, *>): Set<Uri> =
        values.values.asSequence()
            .mapNotNull { (it as? String)?.let(::parseUri) }
            .toSet()

    private fun parseUri(value: String): Uri? = runCatching { Uri.parse(value) }.getOrNull()
}
