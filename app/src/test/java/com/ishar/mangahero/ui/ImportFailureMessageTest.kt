package com.ishar.mangahero.ui

import com.ishar.mangahero.data.ImportFailure
import org.junit.Assert.*
import org.junit.Test

class ImportFailureMessageTest {
    @Test fun messageIsFileNameAndReasonOnly() {
        val message = formatImportFailure(ImportFailure("chapter 8.cbz", "Archive contains no readable images", 1, false, null))
        assertEquals("chapter 8.cbz: Archive contains no readable images", message)
    }

    @Test fun messageNeverMentionsAttemptsOrSourceDeletion() {
        val message = formatImportFailure(ImportFailure("bad.cbz", "Invalid ZIP", 3, true, null))
        assertEquals("bad.cbz: Invalid ZIP", message)
        assertFalse(message.contains("attempt"))
        assertFalse(message.contains("deleted"))
    }
}
