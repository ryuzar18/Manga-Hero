package com.ishar.mangahero.data

import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Durable invalidation records for incremental summary removal. A prepared entry means the
 * underlying delete may have stopped part-way through; startup must rebuild from per-book indexes.
 * Committed entries allow the current process to keep using its indexed delta snapshot, while a
 * later full summary rebuild can safely fold all entries into the cache and clear the journal.
 */
internal class LibrarySummaryRemovalJournal(private val directory: File) {
    internal class Token internal constructor(
        val file: File,
        val identity: String,
        val paths: List<String>,
        val reusesCommittedEntry: Boolean
    )

    fun prepare(identity: String, paths: Set<String>): Token? {
        if (identity.isBlank() || paths.isEmpty() || paths.size > MAX_PATHS) return null
        val entries = entryFiles()
        if (entries.any { !isCommitted(it) }) return null
        if (!directory.isDirectory && !directory.mkdirs()) return null
        val reusableEntry = entries.firstOrNull()
        if (reusableEntry == null && entries.size >= MAX_ENTRIES) return null
        val token = Token(
            reusableEntry ?: File(directory, "${UUID.randomUUID()}.json"),
            identity,
            paths.sorted(),
            reusesCommittedEntry = reusableEntry != null
        )
        return token.takeIf { write(it, PREPARED) }
    }

    fun commit(token: Token): Boolean = write(token, COMMITTED)

    fun discard(token: Token): Boolean {
        if (token.reusesCommittedEntry) return commit(token)
        AtomicFile(token.file).delete()
        return !token.file.exists() && !File(token.file.path + ".bak").exists()
    }

    /** Invalid/corrupt entries are treated as pending recovery, never as evidence of a safe delta. */
    fun hasPendingRecovery(): Boolean = entryFiles().any { !isCommitted(it) }

    fun hasEntries(): Boolean = entryFiles().isNotEmpty()

    /** Call only after a stable full rebuild has been written to the summary cache. */
    fun clearAfterFullRebuild(): Boolean {
        val entries = entryFiles()
        entries.forEach { AtomicFile(it).delete() }
        val remaining = entryFiles()
        if (remaining.isEmpty()) directory.delete()
        return remaining.isEmpty()
    }

    private fun entryFiles(): List<File> = directory.listFiles()
        ?.filter { it.isFile && it.extension == "json" }
        .orEmpty()

    private fun isCommitted(file: File): Boolean = runCatching {
        if (file.length() !in 1..MAX_ENTRY_BYTES) return false
        val value = JSONObject(file.readText(StandardCharsets.UTF_8))
        value.optInt("version") == VERSION &&
            value.optString("state") == COMMITTED &&
            value.optString("identity").isNotBlank() &&
            value.optJSONArray("paths")?.length()?.let { it in 1..MAX_PATHS } == true
    }.getOrDefault(false)

    private fun write(token: Token, state: String): Boolean {
        return runCatching {
            val payload = JSONObject()
                .put("version", VERSION)
                .put("state", state)
                .put("identity", token.identity)
                .put("paths", JSONArray(token.paths))
                .toString()
                .toByteArray(StandardCharsets.UTF_8)
            if (payload.size > MAX_ENTRY_BYTES) return false
            token.file.parentFile?.let { check(it.isDirectory || it.mkdirs()) }
            val atomic = AtomicFile(token.file)
            var output: FileOutputStream? = null
            try {
                output = atomic.startWrite()
                output.write(payload)
                output.fd.sync()
                atomic.finishWrite(output)
                output = null
            } catch (error: Exception) {
                output?.let(atomic::failWrite)
                throw error
            }
            true
        }.getOrDefault(false)
    }

    private companion object {
        const val VERSION = 1
        const val PREPARED = "prepared"
        const val COMMITTED = "committed"
        const val MAX_PATHS = 100_000
        const val MAX_ENTRY_BYTES = 8L * 1024 * 1024
        const val MAX_ENTRIES = 256
    }
}
