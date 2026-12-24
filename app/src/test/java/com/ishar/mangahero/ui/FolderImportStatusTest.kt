package com.ishar.mangahero.ui

import com.ishar.mangahero.data.FolderImportProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderImportStatusTest {
    @Test fun scanShowsCheckedFoldersAndFoundFilesWithoutInventingPercentage() {
        assertEquals(
            "Scanning folders: 4 checked · 2 CBZ(s) found · Provider",
            formatFolderImportProgress(FolderImportProgress(
                phase = "scanning-directory", scannedDirectories = 4,
                discoveredFiles = 2, currentName = "Provider"
            ))
        )
    }

    @Test fun importShowsCompletedCountAndCurrentFile() {
        assertEquals(
            "Processing CBZs: 1 / 3 · Chapter 2.cbz",
            formatFolderImportProgress(FolderImportProgress(
                phase = "import-started", completedFiles = 1,
                totalFiles = 3, currentName = "Chapter 2.cbz"
            ))
        )
    }

    @Test fun completedImportShowsFullCount() {
        assertEquals(
            "Processing CBZs: 3 / 3",
            formatFolderImportProgress(FolderImportProgress(
                phase = "import-completed", completedFiles = 3, totalFiles = 3
            ))
        )
    }
}
