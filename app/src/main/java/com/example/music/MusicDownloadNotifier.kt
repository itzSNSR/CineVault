package com.example.music

import android.content.Context
import android.os.SystemClock
import com.example.data.local.MovieDatabase
import com.example.data.model.MusicDownloadState
import com.example.notifications.CineVaultNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One unified ongoing notification for the whole music download batch:
 * real active / queued / completed / failed counts and byte progress, updated in place.
 * A 20-song batch never creates 20 notifications.
 */
object MusicDownloadNotifier {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var refreshJob: Job? = null
    private var lastRefreshMs = 0L
    private var trailingPending = false
    private var hadActive = false
    private var lastCompletedCount = -1
    private var lastFailedCount = -1

    data class Snapshot(
        val active: Int,
        val queued: Int,
        val paused: Int,
        val failed: Int,
        val completed: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    )

    fun requestThrottled(context: Context) {
        val app = context.applicationContext
        val now = SystemClock.elapsedRealtime()
        if (now - lastRefreshMs < 1_200L) {
            if (!trailingPending) {
                trailingPending = true
                scope.launch {
                    delay(1_200L)
                    trailingPending = false
                    lastRefreshMs = SystemClock.elapsedRealtime()
                    refresh(app, immediate = true)
                }
            }
            return
        }
        lastRefreshMs = now
        refresh(app, immediate = false)
    }

    fun refresh(context: Context, immediate: Boolean = false) {
        val app = context.applicationContext
        if (refreshJob?.isActive == true && !immediate) return
        refreshJob?.cancel()
        refreshJob = scope.launch {
            if (!immediate) delay(350)
            val snapshot = runCatching {
                val all = MovieDatabase.getDatabase(app).musicDao().getAllDownloadsSync()
                var active = 0
                var queued = 0
                var paused = 0
                var failed = 0
                var completed = 0
                var downloaded = 0L
                var total = 0L
                var knownSizeItems = 0
                var trackedItems = 0
                for (e in all) {
                    val st = e.downloadState
                    when (st) {
                        MusicDownloadState.COMPLETED -> {
                            completed++
                            downloaded += e.downloadedBytes.coerceAtLeast(0L)
                            total += e.downloadedBytes.coerceAtLeast(0L)
                        }
                        MusicDownloadState.FAILED -> failed++
                        MusicDownloadState.PAUSED -> paused++
                        MusicDownloadState.QUEUED, MusicDownloadState.PREPARING -> {
                            queued++
                            trackedItems++
                            downloaded += e.downloadedBytes.coerceAtLeast(0L)
                            if (e.expectedBytes > 0) {
                                total += e.expectedBytes
                                knownSizeItems++
                            }
                        }
                        MusicDownloadState.TRANSFERRING, MusicDownloadState.VALIDATING, MusicDownloadState.WAITING_NETWORK -> {
                            active++
                            trackedItems++
                            downloaded += e.downloadedBytes.coerceAtLeast(0L)
                            if (e.expectedBytes > 0) {
                                total += e.expectedBytes
                                knownSizeItems++
                            }
                        }
                        else -> {}
                    }
                }
                val inFlight = active + queued
                // Avoid backward jumps when only a subset of items know expectedBytes yet.
                val stableTotal = if (trackedItems > 0 && knownSizeItems == trackedItems) total else -1L
                Snapshot(inFlight, queued, paused, failed, completed, downloaded, stableTotal)
            }.getOrNull() ?: return@launch

            val hasActiveOrPaused = snapshot.active > 0 || snapshot.paused > 0
            if (snapshot.active > 0) {
                val itemFraction = if (snapshot.completed + snapshot.active > 0) {
                    (snapshot.completed * 100) / (snapshot.completed + snapshot.active + snapshot.failed)
                } else -1
                val percent = if (snapshot.totalBytes > 0L && snapshot.downloadedBytes <= snapshot.totalBytes) {
                    ((snapshot.downloadedBytes * 100L) / snapshot.totalBytes).toInt().coerceIn(0, 100)
                } else itemFraction
                CineVaultNotifications.showMusicBatchProgress(
                    context = app,
                    active = snapshot.active,
                    queued = snapshot.queued,
                    paused = snapshot.paused,
                    completed = snapshot.completed,
                    failed = snapshot.failed,
                    percent = percent
                )
                hadActive = true
                lastCompletedCount = snapshot.completed
                lastFailedCount = snapshot.failed
            } else {
                val fastSingleDone = lastCompletedCount >= 0 && snapshot.completed > lastCompletedCount && snapshot.failed <= lastFailedCount
                if (hadActive || fastSingleDone) {
                    if (snapshot.failed > 0 && snapshot.failed > lastFailedCount) {
                        CineVaultNotifications.showMusicBatchFailed(app, snapshot.failed)
                    } else if (snapshot.completed > 0 && snapshot.completed > lastCompletedCount) {
                        val newlyDone = snapshot.completed - lastCompletedCount.coerceAtLeast(0)
                        CineVaultNotifications.showMusicBatchComplete(app, newlyDone.coerceAtLeast(1))
                    }
                } else if (hasActiveOrPaused) {
                    // Paused-only state: keep the ongoing card with Resume action.
                    CineVaultNotifications.showMusicBatchProgress(
                        context = app,
                        active = 0,
                        queued = 0,
                        paused = snapshot.paused,
                        completed = snapshot.completed,
                        failed = snapshot.failed,
                        percent = -1
                    )
                } else {
                    CineVaultNotifications.cancelMusicBatch(app)
                }
                hadActive = false
                lastCompletedCount = snapshot.completed
                lastFailedCount = snapshot.failed
            }
        }
    }
}
