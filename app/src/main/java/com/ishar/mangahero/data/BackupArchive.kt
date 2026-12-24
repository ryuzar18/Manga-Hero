package com.ishar.mangahero.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Exports and restores Manga Hero's small user data — reading progress,
 * categories, favorites, bookmarks, stats, reader settings, and the library
 * index — as one ZIP the user keeps in their own folder. CBZ files themselves
 * are never included; they already live in the user's folders or the library
 * directory and are re-matched by the restored index.
 */
object BackupArchive {
    private const val META_ENTRY = "meta.json"
    private const val APP_TAG = "Manga Hero"
    private val PREFS_NAMES = listOf("manga-reader", LocalUserFeatures.DEFAULT_PREFERENCES_NAME, "manga-home-ui")
    private const val INDEX_DIR_NAME = "manga-library-index-v1"
    private const val SUMMARY_NAME = "manga-library-summary-v2.json"
    private const val MAX_BACKUP_BYTES = 64L * 1024 * 1024

    data class Result(val preferencesRestored: Int, val indexFilesRestored: Int)

    fun write(context: Context, output: OutputStream) {
        val appContext = context.applicationContext
        ZipOutputStream(output.buffered()).use { zip ->
            val meta = JSONObject()
                .put("app", APP_TAG)
                .put("format", 1)
                .put("createdAt", System.currentTimeMillis())
            zip.putNextEntry(ZipEntry(META_ENTRY))
            zip.write(meta.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            // 1.8.0: after the Room migration, the live per-book metadata and book
            // index are in the database — the on-disk preferences/index copies are
            // frozen at migration time. Export the database state in the same v1
            // format (metadata as preference cells, books as index properties), so a
            // backup always holds current data and restores re-migrate on next load.
            val dao = roomDaoIfMigrated(appContext)

            for (name in PREFS_NAMES) {
                val prefs = appContext.getSharedPreferences(name, Context.MODE_PRIVATE)
                zip.putNextEntry(ZipEntry("prefs/$name.json"))
                val json = if (name == "manga-reader" && dao != null) {
                    overlayRoomMetadata(JSONObject(encodePreferences(prefs)), dao)
                } else {
                    encodePreferences(prefs)
                }
                zip.write(json.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            if (dao != null) {
                dao.allBooks().forEach { row ->
                    zip.putNextEntry(ZipEntry("index/${digestHex(row.identityPath)}.properties"))
                    zip.write(encodeBookIndex(row))
                    zip.closeEntry()
                }
            } else {
                val indexDir = File(appContext.filesDir, INDEX_DIR_NAME)
                indexDir.listFiles().orEmpty()
                    .filter { it.isFile && it.extension == "properties" }
                    .forEach { file ->
                        zip.putNextEntry(ZipEntry("index/${file.name}"))
                        file.inputStream().buffered().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
            }
            // The summary file is intentionally not exported: the app rebuilds
            // it from the restored index on the next library load.
        }
    }

    fun read(context: Context, input: InputStream): Result {
        val appContext = context.applicationContext
        var preferencesRestored = 0
        var indexFilesRestored = 0
        var sawMeta = false
        val indexDir = File(appContext.filesDir, INDEX_DIR_NAME)
        val stagedIndex = mutableListOf<Pair<String, ByteArray>>()
        var total = 0L
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                // I-4: stream each entry against the remaining budget — checking
                // only after a full readBytes() lets one inflating entry OOM
                // before the cap can fire.
                val bytes = readEntryCapped(zip, MAX_BACKUP_BYTES - total)
                total += bytes.size
                when {
                    entry.name == META_ENTRY -> {
                        val meta = JSONObject(bytes.toString(Charsets.UTF_8))
                        require(meta.optString("app") == APP_TAG) { "This is not a Manga Hero backup." }
                        sawMeta = true
                    }
                    entry.name.startsWith("prefs/") && entry.name.endsWith(".json") -> {
                        val name = entry.name.removePrefix("prefs/").removeSuffix(".json")
                        require(name in PREFS_NAMES) { "Unknown preferences in backup: $name" }
                        val prefs = appContext.getSharedPreferences(name, Context.MODE_PRIVATE)
                        decodePreferences(prefs, JSONObject(bytes.toString(Charsets.UTF_8)))
                        if (name == "manga-reader") {
                            // Restored data is in the legacy stores; force the Room
                            // migration to rebuild the database from it on next load.
                            prefs.edit().remove(ROOM_MIGRATION_DONE_KEY).commit()
                        }
                        preferencesRestored++
                    }
                    entry.name.startsWith("index/") && entry.name.endsWith(".properties") -> {
                        stagedIndex += entry.name.removePrefix("index/") to bytes
                    }
                }
                zip.closeEntry()
            }
        }
        require(sawMeta) { "This is not a Manga Hero backup." }
        if (!indexDir.exists()) indexDir.mkdirs()
        // I-3: restore REPLACES the library index, the same semantics
        // decodePreferences applies to preferences. Without clearing, titles
        // deleted after the backup was taken resurrect from their leftover
        // index files when the restore re-migrates.
        indexDir.listFiles().orEmpty()
            .filter { it.isFile && it.extension == "properties" }
            .forEach { it.delete() }
        val indexRoot = indexDir.canonicalFile
        stagedIndex.forEach { (name, bytes) ->
            // I-2: a crafted entry name ("../../x.properties") must never write
            // outside the index directory — the zip-slip posture applies to the
            // app's own backup format too.
            val target = File(indexRoot, name).canonicalFile
            require(target.path.startsWith(indexRoot.path + File.separator)) {
                "Invalid index entry in backup: $name"
            }
            target.outputStream().buffered().use { it.write(bytes) }
            indexFilesRestored++
        }
        // Force a summary rebuild from the restored index on the next load.
        File(appContext.filesDir, SUMMARY_NAME).delete()
        return Result(preferencesRestored, indexFilesRestored)
    }

    /** Reads one ZIP entry fully, aborting the moment the accumulated bytes
     *  cross [remaining] instead of materializing an unbounded entry first. */
    private fun readEntryCapped(zip: ZipInputStream, remaining: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var readTotal = 0L
        while (true) {
            val read = zip.read(buffer)
            if (read < 0) break
            readTotal += read
            require(readTotal <= remaining) { "Backup file is too large." }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private const val ROOM_MIGRATION_DONE_KEY = "room-migration-v1-done"

    private fun roomDaoIfMigrated(context: Context): LibraryDao? {
        val prefs = context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE)
        if (!prefs.getBoolean(ROOM_MIGRATION_DONE_KEY, false)) return null
        return runCatching { LibraryDatabase.get(context).dao() }.getOrNull()
    }

    /** Merges the Room meta table + reference registry into the exported
     *  "manga-reader" preference JSON, in the backup's typed-cell format. */
    private fun overlayRoomMetadata(root: JSONObject, dao: LibraryDao): String {
        // The done flag must not travel: a restore has to re-run the migration.
        root.remove(ROOM_MIGRATION_DONE_KEY)
        dao.allMeta().forEach { row ->
            val cell = JSONObject()
            when (row.type) {
                1 -> cell.put("t", "i").put("v", row.value.toIntOrNull() ?: 0)
                2 -> cell.put("t", "l").put("v", row.value.toLongOrNull() ?: 0L)
                3 -> cell.put("t", "b").put("v", row.value == "1")
                else -> cell.put("t", "s").put("v", row.value)
            }
            root.put(row.key, cell)
        }
        val references = dao.allReferences()
        val paths = JSONArray()
        references.forEach { paths.put(it.identityPath) }
        root.put(
            "reference-source-paths-v1",
            JSONObject().put("t", "ss").put("v", paths)
        )
        val uris = JSONArray()
        references.forEach { row ->
            row.documentUri?.let { uris.put(row.identityPath + "\u0001" + it) }
        }
        root.put(
            "reference-source-uris-v1",
            JSONObject().put("t", "ss").put("v", uris)
        )
        return root.toString()
    }

    private fun encodeBookIndex(row: BookRow): ByteArray {
        val properties = java.util.Properties().apply {
            setProperty("version", "1")
            setProperty("path", row.identityPath)
            setProperty("size", row.size.toString())
            setProperty("modified", row.modified.toString())
            setProperty("page-count", row.pageCount.toString())
            val pages = if (row.pageEntries.isEmpty()) emptyList() else row.pageEntries.split("\u0001")
            pages.forEachIndexed { index, entry -> setProperty("page.$index", entry) }
            setProperty("title", row.title)
            setProperty("chapter", row.chapter)
            setProperty("category", row.category)
            setProperty("chapter-name", row.chapterName.orEmpty())
            setProperty("chapter-number", row.chapterNumber.orEmpty())
            setProperty("category-metadata-version", row.categoryMetadataVersion.toString())
        }
        val out = java.io.ByteArrayOutputStream()
        properties.store(out, null)
        return out.toByteArray()
    }

    private fun digestHex(value: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }

    private fun encodePreferences(prefs: SharedPreferences): String {
        val root = JSONObject()
        for ((key, value) in prefs.all) {
            val cell = JSONObject()
            when (value) {
                is String -> cell.put("t", "s").put("v", value)
                is Int -> cell.put("t", "i").put("v", value)
                is Long -> cell.put("t", "l").put("v", value)
                is Float -> cell.put("t", "f").put("v", value.toDouble())
                is Boolean -> cell.put("t", "b").put("v", value)
                is Set<*> -> {
                    val array = JSONArray()
                    value.filterIsInstance<String>().forEach(array::put)
                    cell.put("t", "ss").put("v", array)
                }
                else -> continue
            }
            root.put(key, cell)
        }
        return root.toString()
    }

    private fun decodePreferences(prefs: SharedPreferences, root: JSONObject) {
        val editor = prefs.edit().clear()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val cell = root.optJSONObject(key) ?: continue
            when (cell.optString("t")) {
                "s" -> editor.putString(key, cell.optString("v"))
                "i" -> editor.putInt(key, cell.optInt("v"))
                "l" -> editor.putLong(key, cell.optLong("v"))
                "f" -> editor.putFloat(key, cell.optDouble("v").toFloat())
                "b" -> editor.putBoolean(key, cell.optBoolean("v"))
                "ss" -> {
                    val array = cell.optJSONArray("v") ?: JSONArray()
                    val set = mutableSetOf<String>()
                    for (i in 0 until array.length()) array.optString(i)?.let(set::add)
                    editor.putStringSet(key, set)
                }
            }
        }
        editor.commit()
    }
}
