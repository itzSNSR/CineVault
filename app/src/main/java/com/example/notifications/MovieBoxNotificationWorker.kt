/*
 * MovieBox background release-check scheduling for CineVault, with MovieBox-only
 * notifications, zero external branding, and strict opt-in gating (defaults OFF).
 */

package com.example.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.network.MovieBoxRetrofitClient
import com.example.data.preferences.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class MovieBoxNotificationWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!CineVaultNotifications.movieBoxEnabled || !CineVaultNotifications.hasPostPermission(applicationContext)) {
            return@withContext Result.success()
        }
        val prefs = PreferencesManager(applicationContext)
        val statePrefs = applicationContext.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
        val lastNotifiedId = statePrefs.getString(KEY_LAST_NOTIFIED_ID, null)

        runCatching {
            val api = MovieBoxRetrofitClient.getApi(prefs)
            val resp = api.getTrending(page = 1, pageSize = 10)
            val items = resp.data?.let { d -> if (d.list.isNotEmpty()) d.list else d.items }.orEmpty()
            val candidate = items.firstOrNull { it.id.isNotBlank() && it.name.isNotBlank() && it.id != lastNotifiedId }
            if (candidate != null) {
                val desc = buildString {
                    if (!candidate.year.isNullOrBlank()) append(candidate.year).append(" · ")
                    append("Available on MovieBox")
                }
                CineVaultNotifications.showMovieBoxRelease(
                    context = applicationContext,
                    title = "MovieBox: ${candidate.name}",
                    message = desc
                )
                statePrefs.edit().putString(KEY_LAST_NOTIFIED_ID, candidate.id).apply()
            }
        }
        Result.success()
    }

    companion object {
        private const val UNIQUE_WORK = "cinevault_moviebox_notifications"
        private const val STATE_PREFS = "cinevault_moviebox_notif_state"
        private const val KEY_LAST_NOTIFIED_ID = "last_notified_id"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<MovieBoxNotificationWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
        }
    }
}
