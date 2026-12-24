package com.ishar.mangahero.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * Small, offline-only store for user reading preferences and activity.
 *
 * All values are keyed by the caller's stable title/chapter identities. Malformed or
 * missing preference values are treated as empty defaults so old/corrupt local data
 * cannot prevent the reader from starting.
 */
class LocalUserFeatures(
    context: Context,
    preferencesName: String = DEFAULT_PREFERENCES_NAME
) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    private val lock = Any()


    fun setFavorite(titleId: String, favorite: Boolean) = synchronized(lock) {
        if (!titleId.isUsable()) return@synchronized
        val favorites = readStringSet(KEY_FAVORITES)
        if (favorite) favorites.add(titleId) else favorites.remove(titleId)
        writeStringSet(KEY_FAVORITES, favorites)
    }


    fun getFavoriteTitleIds(): List<String> = synchronized(lock) {
        readStringSet(KEY_FAVORITES).toList().sorted()
    }

    fun addRecentSearch(query: String) = synchronized(lock) {
        val value = query.trim()
        if (value.isEmpty()) return@synchronized
        val searches = readStringList(KEY_RECENT_SEARCHES).toMutableList()
        searches.removeAll { it == value }
        searches.add(0, value)
        writeStringList(KEY_RECENT_SEARCHES, searches.take(MAX_RECENT_SEARCHES))
    }

    fun getRecentSearches(): List<String> = synchronized(lock) {
        readStringList(KEY_RECENT_SEARCHES).take(MAX_RECENT_SEARCHES)
    }

    fun clearRecentSearches() = synchronized(lock) {
        preferences.edit().remove(KEY_RECENT_SEARCHES).apply()
    }

    fun hideNsfwCategories(): Boolean = synchronized(lock) {
        safeBoolean(KEY_HIDE_NSFW_CATEGORIES, false)
    }

    fun setHideNsfwCategories(hide: Boolean) = synchronized(lock) {
        preferences.edit().putBoolean(KEY_HIDE_NSFW_CATEGORIES, hide).apply()
    }

    /** 1.9.0: app theme (light + night redesign). Default follows the phone. */
    fun themeMode(): ThemeMode = synchronized(lock) {
        safeString(KEY_THEME_MODE)
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.AUTO
    }

    fun setThemeMode(mode: ThemeMode) = synchronized(lock) {
        preferences.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }













    fun setChapterCompleted(titleId: String, chapterId: String, completed: Boolean) = synchronized(lock) {
        if (!titleId.isUsable() || !chapterId.isUsable()) return@synchronized
        val completedIds = readStringSet(completedKey(titleId))
        if (completed) completedIds.add(chapterId) else completedIds.remove(chapterId)
        writeStringSet(completedKey(titleId), completedIds)
    }

    fun getCompletedChapterIds(titleId: String): Set<String> = synchronized(lock) {
        if (!titleId.isUsable()) emptySet() else readStringSet(completedKey(titleId))
    }

    /** Removes completion progress for deleted chapters, or all completion progress for a removed title. */
    fun removeCompletedChapters(titleId: String, chapterIds: Set<String>? = null): Boolean = synchronized(lock) {
        if (!titleId.isUsable()) return@synchronized false
        val key = completedKey(titleId)
        if (chapterIds == null) return@synchronized preferences.edit().remove(key).commit()
        if (chapterIds.isEmpty()) return@synchronized true
        val completed = readStringSet(key)
        if (!completed.removeAll(chapterIds)) return@synchronized true
        val editor = preferences.edit()
        if (completed.isEmpty()) {
            editor.remove(key)
        } else {
            val array = JSONArray()
            completed.sorted().forEach(array::put)
            editor.putString(key, array.toString())
        }
        editor.commit()
    }

    fun recordChapterOpened(date: String = today()): ReadingStats = incrementStats(date, true)

    fun recordPageTurn(date: String = today()): ReadingStats = incrementStats(date, false)


    fun getWeeklySummary(referenceDate: String = today()): WeeklyReadingSummary = synchronized(lock) {
        val end = parseDate(referenceDate) ?: LocalDate.now()
        val daily = linkedMapOf<String, ReadingStats>()
        var chapters = 0
        var pages = 0
        for (offset in 6 downTo 0) {
            val date = end.minusDays(offset.toLong()).format(DATE_FORMAT)
            val stats = statsForDate(readObject(KEY_READING_STATS), date)
            daily[date] = stats
            chapters += stats.chapterOpenCount
            pages += stats.pageTurnCount
        }
        WeeklyReadingSummary(end.format(DATE_FORMAT), chapters, pages, daily)
    }

    fun getReaderSettings(titleId: String): ReaderSettings = synchronized(lock) {
        if (!titleId.isUsable()) return@synchronized ReaderSettings()
        val item = readObject(KEY_READER_SETTINGS).optJSONObject(titleId) ?: return@synchronized ReaderSettings()
        ReaderSettings.fromJson(item)
    }

    fun setReaderSettings(titleId: String, settings: ReaderSettings) = synchronized(lock) {
        if (!titleId.isUsable()) return@synchronized
        val all = readObject(KEY_READER_SETTINGS)
        all.put(titleId, settings.toJson())
        writeJson(KEY_READER_SETTINGS, all)
    }

    fun getGlobalReaderMode(): ReaderMode = synchronized(lock) {
        safeString(KEY_GLOBAL_READER_MODE)
            ?.let { runCatching { ReaderMode.valueOf(it) }.getOrDefault(ReaderMode.HORIZONTAL) }
            ?: ReaderMode.HORIZONTAL
    }

    fun setGlobalReaderMode(mode: ReaderMode) = synchronized(lock) {
        preferences.edit().putString(KEY_GLOBAL_READER_MODE, mode.name).apply()
    }

    /** Returns null until the global vertical mirror preference has been explicitly saved. */
    fun getGlobalVerticalMirrorMode(): VerticalMirrorMode? = synchronized(lock) {
        if (!preferences.contains(KEY_GLOBAL_VERTICAL_MIRROR_MODE)) return@synchronized null
        safeString(KEY_GLOBAL_VERTICAL_MIRROR_MODE)
            ?.let { runCatching { VerticalMirrorMode.valueOf(it) }.getOrNull() }
    }

    fun setGlobalVerticalMirrorMode(mode: VerticalMirrorMode) = synchronized(lock) {
        preferences.edit().putString(KEY_GLOBAL_VERTICAL_MIRROR_MODE, mode.name).apply()
    }

    fun getEffectiveVerticalMirrorMode(titleId: String): VerticalMirrorMode =
        getGlobalVerticalMirrorMode() ?: getReaderSettings(titleId).verticalMirrorMode


    // Bookmarks (storage only; UI removed). 1.10.5 removed the reader
    // appearance accessors (color filter, brightness, border crop, reader
    // background, orientation lock); any stored values stay unread.

    fun bookmarksForTitle(titleId: String): List<PageBookmark> = synchronized(lock) {
        if (!titleId.isUsable()) return@synchronized emptyList()
        val array = readObject(KEY_BOOKMARKS).optJSONArray(titleId) ?: return@synchronized emptyList()
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val fileName = item.optString("chapter_file", "")
            if (fileName.isBlank()) null else PageBookmark(
                titleId = titleId,
                chapterFileName = fileName,
                chapterLabel = item.optString("chapter_label", ""),
                pageIndex = item.optInt("page_index", 0).coerceAtLeast(0),
                createdAt = item.optLong("created_at", 0L)
            )
        }.sortedWith(compareBy({ it.chapterLabel.lowercase() }, { it.pageIndex }))
    }

    fun isBookmarked(titleId: String, chapterFileName: String, pageIndex: Int): Boolean =
        bookmarksForTitle(titleId).any { it.chapterFileName == chapterFileName && it.pageIndex == pageIndex }

    /** Toggles a bookmark; returns true when the page is now bookmarked. */
    fun toggleBookmark(bookmark: PageBookmark): Boolean = synchronized(lock) {
        if (!bookmark.titleId.isUsable() || bookmark.chapterFileName.isBlank()) return@synchronized false
        val existing = bookmarksForTitle(bookmark.titleId)
        val nowBookmarked = existing.none {
            it.chapterFileName == bookmark.chapterFileName && it.pageIndex == bookmark.pageIndex
        }
        val updated = if (nowBookmarked) existing + bookmark else existing.filterNot {
            it.chapterFileName == bookmark.chapterFileName && it.pageIndex == bookmark.pageIndex
        }
        writeBookmarks(bookmark.titleId, updated)
        nowBookmarked
    }

    fun removeBookmark(titleId: String, chapterFileName: String, pageIndex: Int) = synchronized(lock) {
        if (!titleId.isUsable()) return@synchronized
        writeBookmarks(
            titleId,
            bookmarksForTitle(titleId).filterNot {
                it.chapterFileName == chapterFileName && it.pageIndex == pageIndex
            }
        )
    }

    private fun writeBookmarks(titleId: String, bookmarks: List<PageBookmark>) {
        val all = readObject(KEY_BOOKMARKS)
        if (bookmarks.isEmpty()) {
            all.remove(titleId)
        } else {
            val array = JSONArray()
            bookmarks.forEach { bookmark ->
                array.put(
                    JSONObject()
                        .put("chapter_file", bookmark.chapterFileName)
                        .put("chapter_label", bookmark.chapterLabel)
                        .put("page_index", bookmark.pageIndex)
                        .put("created_at", bookmark.createdAt)
                )
            }
            all.put(titleId, array)
        }
        writeJson(KEY_BOOKMARKS, all)
    }

    /** Total completed chapters across every title, for the stats card. */
    fun totalCompletedChapterCount(): Int = synchronized(lock) {
        preferences.all.keys
            .filter { it.startsWith("$KEY_COMPLETED:") }
            .sumOf { key -> readStringSet(key).size }
    }

    fun totalBookmarkCount(): Int = synchronized(lock) {
        val all = readObject(KEY_BOOKMARKS)
        var total = 0
        all.keys().forEach { titleId -> total += all.optJSONArray(titleId)?.length() ?: 0 }
        total
    }

    /** Migrate per-title personal data when a local title is renamed (collision merges are refused by the repository). */
    fun renameTitleId(oldTitleId: String, newTitleId: String) = synchronized(lock) {
        if (!oldTitleId.isUsable() || !newTitleId.isUsable() || oldTitleId == newTitleId) return@synchronized
        val favorites = readStringSet(KEY_FAVORITES)
        if (favorites.remove(oldTitleId)) favorites.add(newTitleId)
        writeStringSet(KEY_FAVORITES, favorites)
        listOf(KEY_READER_SETTINGS).forEach { key ->
            val values = readObject(key)
            val oldValue = values.opt(oldTitleId)
            if (oldValue != null && !values.has(newTitleId)) values.put(newTitleId, oldValue)
            values.remove(oldTitleId)
            writeJson(key, values)
        }
        val completed = readStringSet(completedKey(oldTitleId))
        if (completed.isNotEmpty()) {
            val target = readStringSet(completedKey(newTitleId))
            target.addAll(completed)
            writeStringSet(completedKey(newTitleId), target)
        }
        preferences.edit().remove(completedKey(oldTitleId)).apply()
        val bookmarks = readObject(KEY_BOOKMARKS)
        val oldBookmarks = bookmarks.opt(oldTitleId)
        if (oldBookmarks != null && !bookmarks.has(newTitleId)) bookmarks.put(newTitleId, oldBookmarks)
        bookmarks.remove(oldTitleId)
        writeJson(KEY_BOOKMARKS, bookmarks)
    }

    private fun incrementStats(date: String, chapterOpened: Boolean): ReadingStats = synchronized(lock) {
        val safeDate = parseDate(date)?.format(DATE_FORMAT) ?: today()
        val all = readObject(KEY_READING_STATS)
        val current = statsForDate(all, safeDate)
        val updated = if (chapterOpened) current.copy(chapterOpenCount = current.chapterOpenCount + 1)
        else current.copy(pageTurnCount = current.pageTurnCount + 1)
        all.put(safeDate, updated.toJson())
        // Deferred persistence: page turns can fire many times per minute, and
        // each one used to serialize the whole stats blob to SharedPreferences.
        // The in-memory cache is authoritative; disk is updated at most once
        // per interval and on flushDeferredWrites() (chapter open, app dispose).
        writeJsonDeferred(KEY_READING_STATS, all)
        if (chapterOpened) flushDeferredWritesLocked()
        updated
    }

    private var statsDirty = false
    private var lastStatsPersistMs = 0L

    private fun writeJsonDeferred(key: String, value: JSONObject) {
        objectCache[key] = value
        statsDirty = true
        val now = System.currentTimeMillis()
        if (now - lastStatsPersistMs >= STATS_PERSIST_INTERVAL_MS) {
            lastStatsPersistMs = now
            statsDirty = false
            preferences.edit().putString(key, value.toString()).apply()
        }
    }

    private fun flushDeferredWritesLocked() {
        if (!statsDirty) return
        statsDirty = false
        lastStatsPersistMs = System.currentTimeMillis()
        val cached = objectCache[KEY_READING_STATS] ?: return
        preferences.edit().putString(KEY_READING_STATS, cached.toString()).apply()
    }

    /** Persists any deferred reading-stats writes; call when the app UI closes. */
    fun flushDeferredWrites() = synchronized(lock) { flushDeferredWritesLocked() }

    /** Drops cached JSON after the underlying preferences were restored from a backup. */
    fun reloadFromStorage() = synchronized(lock) {
        objectCache.clear()
        statsDirty = false
    }

    // Wrong-type values (corrupt or hand-restored prefs) read as defaults
    // instead of throwing ClassCastException during composition.
    private fun safeString(key: String): String? = preferences.all[key] as? String
    private fun safeBoolean(key: String, default: Boolean): Boolean =
        preferences.all[key] as? Boolean ?: default
    private fun safeFloat(key: String, default: Float): Float =
        (preferences.all[key] as? Number)?.toFloat() ?: default

    private fun readStringList(key: String): List<String> {
        val array = try {
            JSONArray(safeString(key) ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        val result = ArrayList<String>(array.length())
        for (index in 0 until array.length()) array.optString(index, "").takeIf { it.isNotEmpty() }?.let(result::add)
        return result.distinct()
    }

    private fun writeStringList(key: String, values: List<String>) {
        val array = JSONArray()
        values.distinct().forEach(array::put)
        preferences.edit().putString(key, array.toString()).apply()
    }

    private fun readStringSet(key: String): MutableSet<String> = readStringList(key).toMutableSet()

    private fun writeStringSet(key: String, values: Set<String>) = writeStringList(key, values.toList().sorted())

    // Manga Hero: parsed once per instance instead of re-parsing the whole blob on
    // every call (a single page turn used to parse it, and the weekly summary 7 times).
    private val objectCache = mutableMapOf<String, JSONObject>()

    private fun readObject(key: String): JSONObject {
        objectCache[key]?.let { return it }
        val parsed = try {
            JSONObject(safeString(key) ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
        objectCache[key] = parsed
        return parsed
    }

    private fun readObjectArray(parent: JSONObject, key: String): JSONArray =
        parent.optJSONArray(key) ?: JSONArray()

    private fun writeJson(key: String, value: JSONObject) {
        objectCache[key] = value
        preferences.edit().putString(key, value.toString()).apply()
    }

    private fun statsForDate(all: JSONObject, date: String): ReadingStats =
        ReadingStats.fromJson(date, all.optJSONObject(date))

    private fun today(): String = LocalDate.now().format(DATE_FORMAT)

    private fun parseDate(value: String): LocalDate? = try {
        LocalDate.parse(value, DATE_FORMAT)
    } catch (_: DateTimeParseException) {
        null
    }

    private fun String.isUsable(): Boolean = isNotBlank()

    private fun completedKey(titleId: String): String = "$KEY_COMPLETED:$titleId"

    companion object {
        const val DEFAULT_PREFERENCES_NAME = "local_user_features"
        const val MAX_RECENT_SEARCHES = 8
        private const val MAX_VALUE_LENGTH = 2 * 1024 * 1024
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_RECENT_SEARCHES = "recent_searches"
        private const val KEY_READING_STATS = "reading_stats"
        private const val STATS_PERSIST_INTERVAL_MS = 30_000L
        private const val KEY_READER_SETTINGS = "reader_settings"
        private const val KEY_GLOBAL_READER_MODE = "reader_mode_global"
        private const val KEY_GLOBAL_VERTICAL_MIRROR_MODE = "vertical_mirror_mode_global"
        private const val KEY_COMPLETED = "completed_chapters"
        private const val KEY_HIDE_NSFW_CATEGORIES = "hide_nsfw_categories"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_BOOKMARKS = "page_bookmarks"
        private const val JSON_PAGE_INDEX = "page_index"
        private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    }
}


data class ReadingStats(
    val date: String,
    val chapterOpenCount: Int = 0,
    val pageTurnCount: Int = 0
) {
    internal fun toJson(): JSONObject = JSONObject()
        .put("chapter_open_count", chapterOpenCount.coerceAtLeast(0))
        .put("page_turn_count", pageTurnCount.coerceAtLeast(0))

    companion object {
        internal fun fromJson(date: String, value: JSONObject?): ReadingStats = ReadingStats(
            date = date,
            chapterOpenCount = value?.optInt("chapter_open_count", 0)?.coerceAtLeast(0) ?: 0,
            pageTurnCount = value?.optInt("page_turn_count", 0)?.coerceAtLeast(0) ?: 0
        )
    }
}

data class WeeklyReadingSummary(
    val endingDate: String,
    val chapterOpenCount: Int,
    val pageTurnCount: Int,
    val daily: Map<String, ReadingStats>
)

enum class ThemeMode { AUTO, LIGHT, DARK }

enum class ReadingDirection { LTR, RTL }

enum class ReaderMode { HORIZONTAL, VERTICAL_CONTINUOUS }

enum class VerticalMirrorMode { ROTATED_90, UPRIGHT, FOLLOW_SCROLL_SEGMENTS }

enum class TapAction { PREVIOUS_PAGE, NEXT_PAGE, TOGGLE_UI, NONE }

data class TapZoneConfig(
    val left: TapAction = TapAction.PREVIOUS_PAGE,
    val center: TapAction = TapAction.TOGGLE_UI,
    val right: TapAction = TapAction.NEXT_PAGE
) {
    internal fun toJson(): JSONObject = JSONObject()
        .put("left", left.name).put("center", center.name).put("right", right.name)

    companion object {
        internal fun fromJson(value: JSONObject?): TapZoneConfig = TapZoneConfig(
            action(value?.optString("left"), TapAction.PREVIOUS_PAGE),
            action(value?.optString("center"), TapAction.TOGGLE_UI),
            action(value?.optString("right"), TapAction.NEXT_PAGE)
        )

        private fun action(value: String?, fallback: TapAction): TapAction =
            value?.let { runCatching { TapAction.valueOf(it) }.getOrNull() } ?: fallback
    }
}

enum class HorizontalAutoMode { AUTO_SCROLL, AUTO_SWIPE }

data class ReaderSettings(
    val direction: ReadingDirection = ReadingDirection.LTR,
    val tapZones: TapZoneConfig = TapZoneConfig(),
    val presetName: String = "default",
    val presetFields: Map<String, String> = emptyMap(),
    val autoAdvanceIntervalSeconds: Int = DEFAULT_AUTO_ADVANCE_INTERVAL_SECONDS,
    val horizontalAutoMode: HorizontalAutoMode = HorizontalAutoMode.AUTO_SCROLL,
    val verticalMirrorMode: VerticalMirrorMode = VerticalMirrorMode.ROTATED_90,
    val autoScrollSpeedDpPerSecond: Int = DEFAULT_AUTO_SCROLL_SPEED_DP_PER_SECOND,
    /** 1.10.0: per-title reader mode; null means auto-detect, then global. */
    val readerModeOverride: ReaderMode? = null
) {
    internal fun toJson(): JSONObject {
        val fields = JSONObject()
        presetFields.forEach { (key, value) -> fields.put(key, value) }
        return JSONObject()
            .put("direction", direction.name)
            .put("tap_zones", tapZones.toJson())
            .put("preset_name", presetName)
            .put("preset_fields", fields)
            .put("auto_advance_interval_seconds", autoAdvanceIntervalSeconds.coerceIn(1, 30))
            .put("horizontal_auto_mode", horizontalAutoMode.name)
            .put("vertical_mirror_mode", verticalMirrorMode.name)
            .put("auto_scroll_speed_dp_per_second", autoScrollSpeedDpPerSecond.coerceIn(
                MIN_AUTO_SCROLL_SPEED_DP_PER_SECOND, MAX_AUTO_SCROLL_SPEED_DP_PER_SECOND
            ))
            .put("reader_mode_override", readerModeOverride?.name ?: JSONObject.NULL)
    }

    companion object {
        const val DEFAULT_AUTO_ADVANCE_INTERVAL_SECONDS = 5
        const val DEFAULT_AUTO_SCROLL_SPEED_DP_PER_SECOND = 60
        const val MIN_AUTO_SCROLL_SPEED_DP_PER_SECOND = 20
        const val MAX_AUTO_SCROLL_SPEED_DP_PER_SECOND = 200
        const val AUTO_SCROLL_SPEED_STEP_DP_PER_SECOND = 5

        internal fun fromJson(value: JSONObject): ReaderSettings {
            val direction = value.optString("direction", ReadingDirection.LTR.name)
                .let { runCatching { ReadingDirection.valueOf(it) }.getOrDefault(ReadingDirection.LTR) }
            val fields = linkedMapOf<String, String>()
            value.optJSONObject("preset_fields")?.keys()?.forEach { key ->
                value.optJSONObject("preset_fields")?.optString(key, null)?.let { fields[key] = it }
            }
            return ReaderSettings(
                direction = direction,
                tapZones = TapZoneConfig.fromJson(value.optJSONObject("tap_zones")),
                presetName = value.optString("preset_name", "default"),
                presetFields = fields,
                autoAdvanceIntervalSeconds = value.optInt(
                    "auto_advance_interval_seconds",
                    DEFAULT_AUTO_ADVANCE_INTERVAL_SECONDS
                ).coerceIn(1, 30),
                horizontalAutoMode = value.optString("horizontal_auto_mode", HorizontalAutoMode.AUTO_SCROLL.name)
                    .let { runCatching { HorizontalAutoMode.valueOf(it) }.getOrDefault(HorizontalAutoMode.AUTO_SCROLL) },
                verticalMirrorMode = value.optString("vertical_mirror_mode", VerticalMirrorMode.ROTATED_90.name)
                    .let { runCatching { VerticalMirrorMode.valueOf(it) }.getOrDefault(VerticalMirrorMode.ROTATED_90) },
                autoScrollSpeedDpPerSecond = value.optInt(
                    "auto_scroll_speed_dp_per_second",
                    DEFAULT_AUTO_SCROLL_SPEED_DP_PER_SECOND
                ).coerceIn(MIN_AUTO_SCROLL_SPEED_DP_PER_SECOND, MAX_AUTO_SCROLL_SPEED_DP_PER_SECOND),
                readerModeOverride = value.optString("reader_mode_override", "")
                    .takeIf { it.isNotBlank() }
                    ?.let { runCatching { ReaderMode.valueOf(it) }.getOrNull() }
            )
        }
    }
}
