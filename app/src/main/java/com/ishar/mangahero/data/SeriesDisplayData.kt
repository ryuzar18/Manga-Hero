package com.ishar.mangahero.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything a title card renders, computed once per Library state instead of per card
 * per frame: reading progress, category, recency inputs and missing-chapter ranges.
 * Persisted next to the Library summary, keyed by the summary fingerprint, so opening
 * the app does not recompute it unless the Library or reading state actually changed.
 */
data class SeriesDisplayData(
    val progressPercent: Int,
    val neverOpened: Boolean,
    val category: MangaCategory,
    val latestImportModified: Long,
    val lastReadAt: Long?,
    val missingRanges: List<String>
)

internal object SeriesDisplayDataJson {
    private fun entryJson(data: SeriesDisplayData): JSONObject {
        val item = JSONObject()
        item.put("p", data.progressPercent)
        item.put("n", data.neverOpened)
        item.put("c", data.category.name)
        item.put("m", data.latestImportModified)
        item.put("r", data.lastReadAt ?: -1L)
        item.put("g", JSONArray(data.missingRanges))
        return item
    }

    private fun entryData(item: JSONObject): SeriesDisplayData {
        val ranges = item.getJSONArray("g")
        return SeriesDisplayData(
            progressPercent = item.getInt("p"),
            neverOpened = item.getBoolean("n"),
            category = runCatching { MangaCategory.valueOf(item.getString("c")) }
                .getOrDefault(MangaCategory.NoCategory),
            latestImportModified = item.getLong("m"),
            lastReadAt = item.getLong("r").takeIf { it >= 0 },
            missingRanges = List(ranges.length()) { index -> ranges.getString(index) }
        )
    }

    /** v2: every series carries its own input key, so one changed title never
     *  invalidates the whole cache (the v1 format keyed everything by one global
     *  fingerprint that changed whenever any reading progress changed). */
    fun writeV2(entries: Map<String, Pair<String, SeriesDisplayData>>): String {
        val root = JSONObject()
        root.put("v", 2)
        val map = JSONObject()
        entries.forEach { (identity, keyed) ->
            val item = entryJson(keyed.second)
            item.put("k", keyed.first)
            map.put(identity, item)
        }
        root.put("entries", map)
        return root.toString()
    }

    fun readV2(text: String): MutableMap<String, Pair<String, SeriesDisplayData>> = runCatching {
        val root = JSONObject(text)
        val map = root.getJSONObject("entries")
        val result = HashMap<String, Pair<String, SeriesDisplayData>>(map.length())
        val keys = map.keys()
        while (keys.hasNext()) {
            val identity = keys.next()
            val item = map.getJSONObject(identity)
            result[identity] = item.getString("k") to entryData(item)
        }
        result
    }.getOrElse { mutableMapOf() }

}
