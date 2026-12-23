package com.example.music

import android.content.Context
import com.example.data.local.MovieDatabase
import com.example.data.local.MusicHiddenTrackEntity
import com.example.data.model.MusicTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Process-wide cache of user-hidden ("Not Interested") songs backed by Room.
 *
 * Excludes matching recordings across both JioSaavn and YouTube Music using the
 * version-preserving [MusicMatching.recordingKey] (so hiding an original recording
 * never hides an unrelated title or a distinct remix/live version).
 *
 * Never deletes downloaded files as a side effect.
 */
object MusicHiddenTracksStore {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var started = false

    private val _entities = MutableStateFlow<List<MusicHiddenTrackEntity>>(emptyList())
    val entities: StateFlow<List<MusicHiddenTrackEntity>> = _entities.asStateFlow()

    @Volatile
    private var hiddenTrackKeys: Set<String> = emptySet()

    @Volatile
    private var hiddenRecordingKeys: Set<String> = emptySet()

    fun initialize(context: Context) {
        if (started) return
        started = true
        val dao = MovieDatabase.getDatabase(context.applicationContext).musicDao()
        scope.launch {
            dao.observeHiddenTracks().collect { list ->
                updateSnapshot(list)
            }
        }
    }

    private fun updateSnapshot(list: List<MusicHiddenTrackEntity>) {
        _entities.value = list
        hiddenTrackKeys = list.map { it.trackKey }.toSet()
        hiddenRecordingKeys = list.mapNotNull { e ->
            e.recordingKey.takeIf { it.isNotBlank() }
                ?: MusicMatching.recordingKey(e.title, e.artist).takeIf { it.isNotBlank() }
        }.toSet()
    }

    /** Test/direct helper matching the exact Room snapshot logic. */
    fun setSnapshotForTesting(list: List<MusicHiddenTrackEntity>) {
        updateSnapshot(list)
    }

    fun isHidden(track: MusicTrack): Boolean {
        if (track.isRadioStream || track.isPodcast) return false
        if (track.stableKey in hiddenTrackKeys) return true
        val rec = MusicMatching.recordingKey(track.title, track.artist)
        return rec.isNotBlank() && rec in hiddenRecordingKeys
    }

    fun isHiddenKey(trackKey: String): Boolean = trackKey in hiddenTrackKeys

    fun blockedKeysForPlanner(): Set<String> =
        hiddenTrackKeys + hiddenRecordingKeys.map { "rec:$it" }

    fun filterVisible(tracks: List<MusicTrack>): List<MusicTrack> {
        if (hiddenTrackKeys.isEmpty() && hiddenRecordingKeys.isEmpty()) return tracks
        return tracks.filterNot { isHidden(it) }
    }

    suspend fun hide(context: Context, track: MusicTrack) {
        if (track.isRadioStream || track.isPodcast) return
        val rec = MusicMatching.recordingKey(track.title, track.artist)
        val entity = MusicHiddenTrackEntity(
            trackKey = track.stableKey,
            source = track.source.id,
            rawId = track.id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            artworkUrl = track.artworkUrl,
            durationSec = track.durationSec,
            recordingKey = rec
        )
        // Update in-memory set immediately so synchronous skips/refills see it right away.
        hiddenTrackKeys = hiddenTrackKeys + entity.trackKey
        if (rec.isNotBlank()) hiddenRecordingKeys = hiddenRecordingKeys + rec
        MovieDatabase.getDatabase(context.applicationContext).musicDao().hideTrack(entity)
    }

    suspend fun unhide(context: Context, trackKey: String) {
        MovieDatabase.getDatabase(context.applicationContext).musicDao().unhideTrack(trackKey)
    }

    suspend fun unhideBulk(context: Context, trackKeys: List<String>) {
        if (trackKeys.isEmpty()) return
        MovieDatabase.getDatabase(context.applicationContext).musicDao().unhideTracks(trackKeys)
    }
}
