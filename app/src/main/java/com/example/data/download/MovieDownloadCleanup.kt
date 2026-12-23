package com.example.data.download

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * Ownership-safe movie/episode download deletion & orphan scanner (Issue 14).
 *
 * Cleans up exclusively owned video files, subtitles, manifests, lock files,
 * temporary fragments, posters (only when no sibling episodes share the show folder),
 * and genuinely empty app-created directories. Never recursively deletes a folder
 * solely by name match.
 */
object MovieDownloadCleanup {
    private val VIDEO_EXTS = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "ts")
    private val SUBTITLE_EXTS = setOf("srt", "vtt", "ass", "ssa")

    data class DeleteReport(
        val reclaimedBytes: Long,
        val deletedFiles: Int,
        val failedPaths: List<String>
    )

    data class OrphanItem(
        val file: File,
        val sizeBytes: Long,
        val reason: String
    )

    /** Canonical/absolute path of a downloaded video currently open in OfflinePlayerScreen. */
    @Volatile
    var activePlayingVideoPath: String? = null

    fun isActivelyPlaying(file: File, activePathOverride: String? = null): Boolean {
        val active = activePathOverride ?: activePlayingVideoPath ?: return false
        val targetCanon = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        val activeCanon = runCatching { File(active).canonicalPath }.getOrDefault(active)
        return targetCanon == activeCanon
    }

    /** App-managed movie download roots (public, app external, and internal). */
    fun knownRoots(context: Context): List<File> = buildList {
        runCatching {
            add(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "CineVault"))
        }
        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)?.let { add(File(it, "CineVault")) }
        add(File(context.filesDir, "CineVault"))
        add(File(context.filesDir, "CineVaultDownloads"))
    }.distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }

    private fun isUnderRoot(file: File, roots: List<File>): Boolean {
        val path = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        return roots.any { root ->
            val rPath = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            path.startsWith(rPath + File.separator)
        }
    }

    /** Deletes one downloaded movie or episode file along with its exclusively owned artifacts. */
    fun deleteVideoWithArtifacts(context: Context, videoFile: File): DeleteReport {
        val roots = knownRoots(context)
        var reclaimed = 0L
        var deletedCount = 0
        val failed = mutableListOf<String>()

        fun removeFile(f: File): Boolean {
            if (!f.exists()) return true
            val len = if (f.isFile) f.length() else 0L
            return if (runCatching { f.delete() }.getOrDefault(false)) {
                reclaimed += len
                deletedCount++
                true
            } else {
                failed.add(f.name)
                false
            }
        }

        val epDir = videoFile.parentFile
        val showDir = epDir?.parentFile

        // 1. Delete the video file itself.
        if (videoFile.exists()) {
            removeFile(videoFile)
        }
        DownloadQueue.removeRowsForFile(context, videoFile.absolutePath)

        // 2. Delete exclusively owned sidecars inside the episode/movie directory.
        if (epDir != null && epDir.isDirectory && isUnderRoot(epDir, roots)) {
            val remainingVideosInEp = epDir.listFiles()?.count {
                it.isFile && it.extension.lowercase() in VIDEO_EXTS
            } ?: 0
            if (remainingVideosInEp == 0) {
                val baseName = videoFile.nameWithoutExtension
                epDir.listFiles()?.forEach { f ->
                    if (f.isFile) {
                        val lower = f.name.lowercase()
                        val ext = f.extension.lowercase()
                        val owned = ext in SUBTITLE_EXTS ||
                            lower == "subtitles.json" ||
                            lower == ".cv-subtitles.lock" ||
                            lower.startsWith(".cv-") && (lower.endsWith(".part") || lower.contains(".batch-")) ||
                            lower == "poster.jpg" ||
                            (f.nameWithoutExtension == baseName && ext == "jpg")
                        if (owned) removeFile(f)
                    }
                }
                if (epDir.listFiles().isNullOrEmpty()) {
                    runCatching { epDir.delete() }
                }
            } else {
                // Sibling videos still live here — only remove matching baseName subtitles.
                val baseName = videoFile.nameWithoutExtension
                epDir.listFiles()?.forEach { f ->
                    if (f.isFile && f.nameWithoutExtension.startsWith(baseName) && f.extension.lowercase() in SUBTITLE_EXTS) {
                        removeFile(f)
                    }
                }
            }
        }

        // 3. Remove show-level posters ONLY when NO sibling video files remain in the show folder.
        if (showDir != null && showDir.isDirectory && isUnderRoot(showDir, roots)) {
            val hasAnyVideo = showDir.walkTopDown().maxDepth(3).any {
                it.isFile && it.extension.lowercase() in VIDEO_EXTS
            }
            if (!hasAnyVideo) {
                val showBase = showDir.name
                showDir.listFiles()?.forEach { f ->
                    if (f.isFile && f.extension.equals("jpg", ignoreCase = true)) {
                        val nameNoExt = f.nameWithoutExtension
                        if (nameNoExt.equals("poster", true) || nameNoExt.equals(showBase, true)) {
                            removeFile(f)
                        }
                    }
                }
                // Remove empty subdirectories inside showDir, then showDir itself if empty.
                showDir.listFiles()?.forEach { child ->
                    if (child.isDirectory && child.listFiles().isNullOrEmpty()) {
                        runCatching { child.delete() }
                    }
                }
                if (showDir.listFiles().isNullOrEmpty()) {
                    runCatching { showDir.delete() }
                }
            }
        }

        return DeleteReport(reclaimed, deletedCount, failed)
    }

    /** Safe bulk delete combining per-item artifact cleanup. */
    fun deleteVideosBulk(context: Context, files: Collection<File>): DeleteReport {
        var reclaimed = 0L
        var deletedCount = 0
        val failed = mutableListOf<String>()
        for (f in files.distinctBy { it.absolutePath }) {
            val r = deleteVideoWithArtifacts(context, f)
            reclaimed += r.reclaimedBytes
            deletedCount += r.deletedFiles
            failed += r.failedPaths
        }
        return DeleteReport(reclaimed, deletedCount, failed)
    }

    /**
     * Identifies leftover orphan artifacts (sidecars/posters/empty dirs) inside
     * app-managed CineVault movie folders where NO video files remain.
     * Never returns uncertain files or folders containing active downloads.
     */
    fun scanOrphans(context: Context): List<OrphanItem> {
        val activeFolders = DownloadQueue.rows(context)
            .filter { it.optString("state") in listOf("Queued", "Downloading", "Paused", "Retrying") }
            .map { runCatching { File(it.getString("folder")).canonicalPath }.getOrDefault(it.optString("folder")) }
            .toSet()

        val found = mutableListOf<OrphanItem>()
        for (root in knownRoots(context)) {
            if (!root.isDirectory) continue
            root.listFiles()?.forEach { showDir ->
                if (!showDir.isDirectory) return@forEach
                val canonical = runCatching { showDir.canonicalPath }.getOrDefault(showDir.absolutePath)
                if (activeFolders.any { it == canonical || it.startsWith(canonical + File.separator) }) return@forEach
                val hasVideo = showDir.walkTopDown().maxDepth(3).any {
                    it.isFile && it.extension.lowercase() in VIDEO_EXTS
                }
                if (!hasVideo) {
                    showDir.walkBottomUp().forEach { f ->
                        if (f == root) return@forEach
                        if (f.isFile) {
                            val lower = f.name.lowercase()
                            val ext = f.extension.lowercase()
                            val knownAppArtifact = ext in SUBTITLE_EXTS ||
                                lower == "subtitles.json" ||
                                lower == ".cv-subtitles.lock" ||
                                lower == "poster.jpg" ||
                                (ext == "jpg" && f.nameWithoutExtension.equals(showDir.name, true)) ||
                                (lower.startsWith(".cv-") && (lower.endsWith(".part") || lower.contains(".batch-")))
                            if (knownAppArtifact) {
                                found.add(OrphanItem(f, f.length(), "Leftover from removed download"))
                            }
                        } else if (f.isDirectory && f.listFiles().isNullOrEmpty()) {
                            found.add(OrphanItem(f, 0L, "Empty folder"))
                        }
                    }
                }
            }
        }
        return found
    }

    fun removeOrphans(items: Collection<OrphanItem>): DeleteReport {
        var reclaimed = 0L
        var count = 0
        val failed = mutableListOf<String>()
        // Delete files first, then empty folders bottom-up.
        val sorted = items.sortedByDescending { if (it.file.isFile) 1 else 0 }
        for (item in sorted) {
            if (!item.file.exists()) continue
            if (item.file.isDirectory && !item.file.listFiles().isNullOrEmpty()) continue
            val len = if (item.file.isFile) item.file.length() else 0L
            if (runCatching { item.file.delete() }.getOrDefault(false)) {
                reclaimed += len
                count++
            } else {
                failed.add(item.file.name)
            }
        }
        return DeleteReport(reclaimed, count, failed)
    }
}
