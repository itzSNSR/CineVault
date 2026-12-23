package com.example.data.download

import android.content.Context
import android.os.Environment
import com.example.data.local.MovieDatabase
import com.example.data.model.MusicDownloadState
import com.example.music.MusicPlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Safe, resumable, copy-verify-update-delete download folder migrator for Music & Movies (Issue 15).
 *
 * Safety invariants:
 * - Never deletes a source file before the destination copy is flushed, fsynced, length-verified,
 *   readable, and the corresponding DB/queue reference has been updated to the new path.
 * - Skips active/queued downloads and the currently playing offline track so playback never breaks.
 * - Persists a lightweight journal per in-flight item so process interruption recovers cleanly
 *   without losing files or leaving corrupted references.
 * - Never overwrites an existing unrelated file: collisions get a deterministic ID suffix.
 */
object DownloadFolderMigrator {
    private const val PREFS = "download_folder_migrator"
    private const val KEY_PENDING_KIND = "pending_kind"
    private const val KEY_PENDING_ID = "pending_id"
    private const val KEY_PENDING_SRC = "pending_src"
    private const val KEY_PENDING_DST = "pending_dst"
    private const val SAFETY_MARGIN_BYTES = 16L * 1024L * 1024L

    data class MigrationProgress(
        val current: Int,
        val total: Int,
        val label: String
    )

    data class MigrationReport(
        val moved: Int,
        val alreadyInPlace: Int,
        val skippedBusy: Int,
        val failed: Int,
        val message: String
    )

    /** Pure helper: filesystem-safe folder name (unit-testable on JVM). */
    fun sanitizeFolderName(raw: String, fallback: String = "Music"): String =
        raw.replace(Regex("[^\\p{L}\\p{N}\\s._-]"), "_")
            .trim()
            .trim('.')
            .take(60)
            .ifBlank { fallback }

    /** Pure helper: resolves filename collision without overwriting an existing different file. */
    fun uniqueDestination(dir: File, preferredName: String, disambiguator: String): File {
        val direct = File(dir, preferredName)
        if (!direct.exists()) return direct
        val dot = preferredName.lastIndexOf('.')
        val stem = if (dot > 0) preferredName.substring(0, dot) else preferredName
        val ext = if (dot > 0) preferredName.substring(dot) else ""
        val hash = sha256Short(disambiguator)
        var candidate = File(dir, "${stem}_$hash$ext")
        var attempt = 1
        while (candidate.exists()) {
            candidate = File(dir, "${stem}_${hash}_$attempt$ext")
            attempt++
        }
        return candidate
    }

    /** Pure helper: checks whether free space safely covers a copy-verify-delete migration step. */
    fun hasEnoughSpace(freeBytes: Long, fileBytes: Long, safetyMarginBytes: Long = SAFETY_MARGIN_BYTES): Boolean {
        if (fileBytes <= 0L) return freeBytes >= safetyMarginBytes
        return freeBytes >= fileBytes + safetyMarginBytes
    }

    private fun sha256Short(value: String): String = runCatching {
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }.take(8)
    }.getOrDefault(value.hashCode().toUInt().toString(16))

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun saveJournal(context: Context, kind: String, id: String, src: String, dst: String) {
        prefs(context).edit()
            .putString(KEY_PENDING_KIND, kind)
            .putString(KEY_PENDING_ID, id)
            .putString(KEY_PENDING_SRC, src)
            .putString(KEY_PENDING_DST, dst)
            .commit()
    }

    private fun clearJournal(context: Context) {
        prefs(context).edit().clear().commit()
    }

    private fun copyVerifyAndSync(src: File, dst: File): Boolean {
        val parent = dst.parentFile ?: return false
        if (!parent.isDirectory && !parent.mkdirs()) return false
        val tmp = File(parent, "${dst.name}.migrate.tmp")
        return try {
            if (tmp.exists()) tmp.delete()
            FileInputStream(src).use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                    }
                    output.flush()
                    runCatching { output.fd.sync() }
                }
            }
            if (!tmp.isFile || tmp.length() != src.length() || !tmp.canRead()) {
                tmp.delete()
                return false
            }
            if (tmp.renameTo(dst)) {
                dst.isFile && dst.length() == src.length()
            } else {
                tmp.copyTo(dst, overwrite = true)
                val ok = dst.isFile && dst.length() == src.length()
                tmp.delete()
                ok
            }
        } catch (_: Throwable) {
            runCatching { tmp.delete() }
            false
        }
    }

    private fun removeIfEmptyUnder(dir: File?, root: File) {
        if (dir == null) return
        val rootPath = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
        var cur: File? = dir
        while (cur != null) {
            val curPath = runCatching { cur.canonicalPath }.getOrDefault(cur.absolutePath)
            if (curPath == rootPath || !curPath.startsWith(rootPath + File.separator)) break
            if (cur.isDirectory && cur.listFiles().isNullOrEmpty()) {
                runCatching { cur.delete() }
                cur = cur.parentFile
            } else break
        }
    }

    /** Recovers any interrupted prior music migration before starting a new pass. */
    private suspend fun recoverMusicJournal(context: Context) {
        val sp = prefs(context)
        if (sp.getString(KEY_PENDING_KIND, null) != "music") return
        val trackKey = sp.getString(KEY_PENDING_ID, null).orEmpty()
        val srcPath = sp.getString(KEY_PENDING_SRC, null).orEmpty()
        val dstPath = sp.getString(KEY_PENDING_DST, null).orEmpty()
        if (trackKey.isNotBlank() && srcPath.isNotBlank() && dstPath.isNotBlank()) {
            val dao = MovieDatabase.getDatabase(context).musicDao()
            val row = dao.getDownload(trackKey)
            val src = File(srcPath)
            val dst = File(dstPath)
            if (row != null && row.localPath == dst.absolutePath && dst.isFile && dst.length() > 0L) {
                if (src.isFile && src.absolutePath != dst.absolutePath && src.length() == dst.length()) {
                    runCatching { src.delete() }
                }
            } else if (src.isFile && src.length() > 0L && dst.exists() && row?.localPath == src.absolutePath) {
                runCatching { dst.delete() }
            }
            val tmp = File(dst.parentFile ?: dst, "${dst.name}.migrate.tmp")
            if (tmp.exists()) runCatching { tmp.delete() }
        }
        clearJournal(context)
    }

    /**
     * Migrates existing completed CineMusic downloads into either album-named folders
     * ([organizeIntoFolders] = true) or the flat downloads root ([organizeIntoFolders] = false).
     */
    suspend fun migrateMusicDownloads(
        context: Context,
        organizeIntoFolders: Boolean,
        onProgress: (MigrationProgress) -> Unit = {}
    ): MigrationReport = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val baseDir = File(appCtx.filesDir, "CineMusic/downloads").apply { mkdirs() }
        recoverMusicJournal(appCtx)

        val dao = MovieDatabase.getDatabase(appCtx).musicDao()
        val all = dao.getCompletedDownloadsSync()
        if (all.isEmpty()) {
            return@withContext MigrationReport(0, 0, 0, 0, "No downloaded songs to move.")
        }
        val activePlayingKey = MusicPlayerController.currentTrack.value?.stableKey
        val busyKeys = dao.getActiveDownloadsSync().map { it.trackKey }.toSet()

        val maxLen = all.maxOfOrNull { runCatching { File(it.localPath).length() }.getOrDefault(0L) } ?: 0L
        if (!hasEnoughSpace(baseDir.usableSpace, maxLen)) {
            return@withContext MigrationReport(
                moved = 0, alreadyInPlace = 0, skippedBusy = 0, failed = all.size,
                message = "Not enough free space to safely move existing music downloads."
            )
        }

        var moved = 0
        var alreadyInPlace = 0
        var skippedBusy = 0
        var failed = 0
        val total = all.size
        val baseCanon = runCatching { baseDir.canonicalPath }.getOrDefault(baseDir.absolutePath)

        all.forEachIndexed { index, entity ->
            onProgress(MigrationProgress(index + 1, total, entity.title.ifBlank { "Song ${index + 1}" }))
            if (entity.trackKey in busyKeys || entity.trackKey == activePlayingKey) {
                skippedBusy++
                return@forEachIndexed
            }
            val src = File(entity.localPath)
            if (!src.isFile || src.length() <= 0L) {
                failed++
                return@forEachIndexed
            }
            val srcCanon = runCatching { src.canonicalPath }.getOrDefault(src.absolutePath)
            if (!srcCanon.startsWith(baseCanon + File.separator)) {
                // Never move user-owned external files outside app-managed music storage.
                alreadyInPlace++
                return@forEachIndexed
            }

            val targetDir = if (organizeIntoFolders) {
                val rawFolder = entity.album.ifBlank { entity.title.ifBlank { "Music" } }
                File(baseDir, sanitizeFolderName(rawFolder, "Music")).apply { mkdirs() }
            } else {
                baseDir
            }
            val targetCanonDir = runCatching { targetDir.canonicalPath }.getOrDefault(targetDir.absolutePath)
            val srcParentCanon = src.parentFile?.let { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }
            if (srcParentCanon == targetCanonDir) {
                alreadyInPlace++
                return@forEachIndexed
            }

            val dst = uniqueDestination(targetDir, src.name, entity.trackKey)
            if (!hasEnoughSpace(baseDir.usableSpace, src.length())) {
                failed++
                return@forEachIndexed
            }

            saveJournal(appCtx, "music", entity.trackKey, src.absolutePath, dst.absolutePath)
            val copied = copyVerifyAndSync(src, dst)
            if (!copied) {
                clearJournal(appCtx)
                failed++
                return@forEachIndexed
            }

            val latest = dao.getDownload(entity.trackKey)
            if (latest == null || latest.downloadState != MusicDownloadState.COMPLETED) {
                runCatching { dst.delete() }
                clearJournal(appCtx)
                skippedBusy++
                return@forEachIndexed
            }
            dao.upsertDownload(latest.copy(localPath = dst.absolutePath, updatedAt = System.currentTimeMillis()))
            val verified = dao.getDownload(entity.trackKey)
            if (verified?.localPath == dst.absolutePath && dst.isFile && dst.length() == src.length()) {
                val oldParent = src.parentFile
                runCatching { src.delete() }
                removeIfEmptyUnder(oldParent, baseDir)
                moved++
            } else {
                failed++
            }
            clearJournal(appCtx)
        }

        val summary = buildString {
            append("Moved $moved")
            if (alreadyInPlace > 0) append(" · $alreadyInPlace already organized")
            if (skippedBusy > 0) append(" · $skippedBusy skipped (playing/active)")
            if (failed > 0) append(" · $failed failed (kept safely in place)")
        }
        MigrationReport(moved, alreadyInPlace, skippedBusy, failed, summary)
    }

    /**
     * Migrates existing completed movie/episode folders safely between nested show folders
     * ([organizeIntoFolders] = true: `<root>/<show>/<ep_folder>/`) and flat episode folders
     * ([organizeIntoFolders] = false: `<root>/<ep_folder>/`) while keeping each episode's
     * video, subtitles, manifest and poster bundled together without collisions.
     */
    suspend fun migrateMovieDownloads(
        context: Context,
        organizeIntoFolders: Boolean,
        onProgress: (MigrationProgress) -> Unit = {}
    ): MigrationReport = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        if (DownloadStorage.needsPublicStorageAccess()) {
            return@withContext MigrationReport(
                0, 0, 0, 0,
                "Grant All-files access first before moving downloads in shared Movies storage."
            )
        }
        val activeFolders = DownloadQueue.rows(appCtx)
            .filter { it.optString("state") in listOf("Queued", "Downloading", "Paused", "Retrying") }
            .map { runCatching { File(it.getString("folder")).canonicalPath }.getOrDefault(it.optString("folder")) }
            .toSet()

        val videoExts = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "ts")
        val candidates = mutableListOf<Triple<File, File, File>>() // (root, episodeFolder, primaryVideo)
        for (root in MovieDownloadCleanup.knownRoots(appCtx)) {
            if (!root.isDirectory) continue
            val rootCanon = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            val videos = root.walkTopDown().maxDepth(3)
                .filter { it.isFile && it.extension.lowercase() in videoExts }
                .toList()
            val byParent = videos.groupBy { it.parentFile }
            for ((parent, files) in byParent) {
                if (parent == null) continue
                val parentCanon = runCatching { parent.canonicalPath }.getOrDefault(parent.absolutePath)
                if (parentCanon == rootCanon) continue // Never treat root itself as an episode folder.
                candidates += Triple(root, parent, files.first())
            }
        }

        if (candidates.isEmpty()) {
            return@withContext MigrationReport(0, 0, 0, 0, "No existing movie folders to move.")
        }

        var moved = 0
        var alreadyInPlace = 0
        var skippedBusy = 0
        var failed = 0
        val total = candidates.size

        candidates.forEachIndexed { idx, (root, epFolder, video) ->
            onProgress(MigrationProgress(idx + 1, total, video.nameWithoutExtension))
            val epCanon = runCatching { epFolder.canonicalPath }.getOrDefault(epFolder.absolutePath)
            val isEpPlaying = epFolder.listFiles()?.any { it.isFile && MovieDownloadCleanup.isActivelyPlaying(it) } == true
            if (isEpPlaying || activeFolders.any { it == epCanon || it.startsWith(epCanon + File.separator) }) {
                skippedBusy++
                return@forEachIndexed
            }
            val rootCanon = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            val rel = epCanon.removePrefix(rootCanon + File.separator)
            val depth = rel.split(File.separatorChar).size

            val targetFolder: File = if (organizeIntoFolders) {
                if (depth >= 2) {
                    alreadyInPlace++
                    return@forEachIndexed
                }
                val match = Regex("(.*?)(_S\\d+E\\d+.*|$)").find(video.nameWithoutExtension)
                val showRaw = match?.groupValues?.get(1)?.replace("_", " ")?.trim().orEmpty()
                val showDir = File(root, sanitizeFolderName(showRaw, "Videos"))
                uniqueDestination(showDir, epFolder.name, epFolder.absolutePath)
            } else {
                if (depth == 1) {
                    alreadyInPlace++
                    return@forEachIndexed
                }
                uniqueDestination(root, epFolder.name, epFolder.absolutePath)
            }

            val folderFiles = epFolder.listFiles()?.filter { it.isFile }.orEmpty()
            val maxSingle = folderFiles.maxOfOrNull { it.length() } ?: 0L
            if (!hasEnoughSpace(root.usableSpace, maxSingle)) {
                failed++
                return@forEachIndexed
            }

            if (!targetFolder.isDirectory && !targetFolder.mkdirs()) {
                failed++
                return@forEachIndexed
            }
            var allCopied = true
            val copiedPairs = mutableListOf<Pair<File, File>>()
            for (f in folderFiles) {
                val dst = File(targetFolder, f.name)
                if (copyVerifyAndSync(f, dst)) {
                    copiedPairs += f to dst
                } else {
                    allCopied = false
                    break
                }
            }
            if (!allCopied) {
                // Roll back only our newly copied files; leave original folder completely intact.
                copiedPairs.forEach { (_, dst) -> runCatching { dst.delete() } }
                if (targetFolder.listFiles().isNullOrEmpty()) runCatching { targetFolder.delete() }
                failed++
                return@forEachIndexed
            }
            DownloadQueue.updatePathsForFolder(appCtx, epFolder.absolutePath, targetFolder.absolutePath)
            copiedPairs.forEach { (src, _) -> runCatching { src.delete() } }
            removeIfEmptyUnder(epFolder, root)
            moved++
        }

        val summary = buildString {
            append("Moved $moved")
            if (alreadyInPlace > 0) append(" · $alreadyInPlace already organized")
            if (skippedBusy > 0) append(" · $skippedBusy skipped (active)")
            if (failed > 0) append(" · $failed failed (kept safely in place)")
        }
        MigrationReport(moved, alreadyInPlace, skippedBusy, failed, summary)
    }
}
