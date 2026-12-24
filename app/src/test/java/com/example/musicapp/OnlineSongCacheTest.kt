package com.example.musicapp.data

import android.content.Context
import android.net.Uri
import com.example.musicapp.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class OnlineSongCacheTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("online-song-cache-test", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun savedSongsSurviveNewCacheInstance() {
        val prefs = context.getSharedPreferences("online-song-cache-test", Context.MODE_PRIVATE)
        val songs = listOf(
            Song(
                id = 1L,
                uri = Uri.parse("https://archive.org/download/live/song%201.flac"),
                title = "Song \"One\"",
                artist = "Artist, Guest",
                albumId = 2L,
                albumName = "Live Album",
                albumArt = Uri.parse("https://archive.org/services/img/live"),
                fileType = "FLAC",
                trackNumber = 3,
                duration = 123_456L
            ),
            Song(
                id = 4L,
                uri = Uri.parse("https://archive.org/download/live/song2.flac"),
                title = "Druhá píseň",
                artist = "Interpret",
                albumId = 2L,
                albumName = "Live Album",
                albumArt = null,
                fileType = "FLAC",
                trackNumber = 0,
                duration = 0L
            )
        )

        OnlineSongCache(prefs).save(songs)

        assertEquals(songs, OnlineSongCache(prefs).load())
    }

    @Test
    fun cacheKeepsOnlyMostRecentSongs() {
        val prefs = context.getSharedPreferences("online-song-cache-test", Context.MODE_PRIVATE)
        val songs = List(OnlineSongCache.MAX_SONGS + 5) { index ->
            Song(
                id = index.toLong(),
                uri = Uri.parse("https://example.com/$index.flac"),
                title = "Song $index",
                artist = "Artist",
                albumId = 1L,
                albumName = "Album",
                fileType = "FLAC",
                trackNumber = index,
                duration = 1L
            )
        }

        OnlineSongCache(prefs).save(songs)
        val restored = OnlineSongCache(prefs).load()

        assertEquals(OnlineSongCache.MAX_SONGS, restored.size)
        assertEquals(songs.takeLast(OnlineSongCache.MAX_SONGS), restored)
    }

    @Test
    fun malformedCacheReturnsEmptyList() {
        val prefs = context.getSharedPreferences("online-song-cache-test", Context.MODE_PRIVATE)
        prefs.edit().putString("online_songs", "not json").commit()

        assertTrue(OnlineSongCache(prefs).load().isEmpty())
    }
}
