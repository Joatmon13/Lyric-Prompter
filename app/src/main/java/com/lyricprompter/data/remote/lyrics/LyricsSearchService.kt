package com.lyricprompter.data.remote.lyrics

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Service that orchestrates lyrics search across available sources.
 */
@Singleton
class LyricsSearchService @Inject constructor(
    private val lrcLibApi: LrcLibApi
) {
    companion object {
        private const val TAG = "LyricsSearchService"
    }

    /**
     * Search for lyrics across available sources.
     * Results with synced timestamps are sorted ahead of plain-only matches.
     */
    suspend fun search(query: String): Result<List<LyricsSearchResult>> {
        return try {
            val results = lrcLibApi.search(query)

            val mappedResults = results
                .map { result ->
                    LyricsSearchResult(
                        source = LyricsSource.LRCLIB,
                        id = result.id.toString(),
                        title = result.trackName,
                        artist = result.artistName,
                        album = result.albumName,
                        duration = result.duration?.toInt(),
                        hasSyncedLyrics = !result.syncedLyrics.isNullOrBlank(),
                        cachedSyncedLyrics = result.syncedLyrics,
                        cachedPlainLyrics = result.plainLyrics
                    )
                }
                .sortedByDescending { it.hasSyncedLyrics }

            Log.i(TAG, "Found ${mappedResults.size} results for: $query")
            Result.success(mappedResults)
        } catch (e: Exception) {
            Log.e(TAG, "Search failed for: $query", e)
            Result.failure(e)
        }
    }

    /**
     * Fetch full lyrics for a search result.
     * Prefers synced LRC lyrics (preserving `[mm:ss.xx]` timestamps) over plain lyrics.
     */
    suspend fun fetchLyrics(result: LyricsSearchResult): Result<String> {
        return try {
            when (result.source) {
                LyricsSource.LRCLIB -> {
                    // Use lyrics already returned by /api/search if present, else fetch via /api/get
                    val prefetched = result.cachedSyncedLyrics?.takeIf { it.isNotBlank() }
                        ?: result.cachedPlainLyrics?.takeIf { it.isNotBlank() }

                    val lyricsText = prefetched ?: run {
                        val lyrics = lrcLibApi.getLyrics(
                            artist = result.artist,
                            track = result.title
                        )
                        lyrics.syncedLyrics?.takeIf { it.isNotBlank() }
                            ?: lyrics.plainLyrics
                    }

                    if (lyricsText.isNullOrBlank()) {
                        Result.failure(Exception("No lyrics found"))
                    } else {
                        Result.success(lyricsText)
                    }
                }
                LyricsSource.GENIUS -> {
                    Result.failure(Exception("Genius lyrics not implemented"))
                }
                LyricsSource.MANUAL -> {
                    Result.failure(Exception("Manual entry - no fetch needed"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch lyrics for: ${result.title}", e)
            Result.failure(e)
        }
    }
}

data class LyricsSearchResult(
    val source: LyricsSource,
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val duration: Int? = null,
    val previewText: String? = null,
    val hasSyncedLyrics: Boolean = false,
    val cachedSyncedLyrics: String? = null,
    val cachedPlainLyrics: String? = null
)

enum class LyricsSource {
    LRCLIB,
    GENIUS,
    MANUAL
}
