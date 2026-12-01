package com.example.library

import android.content.Context
import android.os.StatFs
import java.io.File

data class StorageStats(
    val finalsBytes: Long,
    val sourceTakesBytes: Long,
    val draftsBytes: Long,
    val disposableTempBytes: Long,
    val availableDeviceMb: Long,
    val lowSpaceWarning: Boolean
) {
    val totalStudioBytes: Long
        get() = finalsBytes + sourceTakesBytes + draftsBytes + disposableTempBytes
}

/**
 * Monitors local storage usage and enforces Storage Hygiene:
 * - Warns on low available space (< 250 MB).
 * - Auto-cleans ONLY disposable temporary files in cacheDir;
 *   never deletes Drafts, Source Takes, or Final Recordings without explicit confirmation.
 */
class StorageHygieneManager(private val context: Context) {

    fun inspectStorage(): StorageStats {
        val finals = folderSize(File(context.filesDir, "studio/finals"))
        val sources = folderSize(File(context.filesDir, "studio/source_takes"))
        val drafts = folderSize(File(context.filesDir, "studio/drafts"))
        val temp = folderSize(File(context.cacheDir, "studio_temp")) +
            folderSize(File(context.cacheDir, "temp_ai")) +
            folderSize(File(context.cacheDir, "studio_preview")) +
            folderSize(File(context.cacheDir, "backing_tracks"))

        val stat = StatFs(context.filesDir.absolutePath)
        val availMb = stat.availableBytes / (1024L * 1024L)

        return StorageStats(
            finalsBytes = finals,
            sourceTakesBytes = sources,
            draftsBytes = drafts,
            disposableTempBytes = temp,
            availableDeviceMb = availMb,
            lowSpaceWarning = availMb < 250L
        )
    }

    /**
     * Cleans ONLY disposable temporary files. Returns reclaimed bytes.
     */
    fun cleanDisposableTempFiles(): Long {
        val tempDirs = listOf(
            File(context.cacheDir, "studio_temp"),
            File(context.cacheDir, "temp_ai"),
            File(context.cacheDir, "studio_preview")
        )
        var reclaimed = 0L
        for (dir in tempDirs) {
            if (dir.exists()) {
                reclaimed += folderSize(dir)
                dir.deleteRecursively()
                dir.mkdirs()
            }
        }
        return reclaimed
    }

    private fun folderSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }
}
