package com.example.musicapp.viewmodel

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import com.example.musicapp.data.InternetArchiveRepository
import com.example.musicapp.model.Album
import com.example.musicapp.model.Artist
import com.example.musicapp.model.OnlineRelease
import com.example.musicapp.model.Playlist
import com.example.musicapp.model.Song
import com.example.musicapp.service.MusicService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], packageName = "com.example.musicapp")
class MusicViewModelTest {
    private lateinit var application: Application
    private lateinit var server: MockWebServer
    private val viewModels = mutableListOf<MusicViewModel>()
    private val release = OnlineRelease(
        identifier = "live",
        title = "Live Album",
        artist = "Artist",
        year = 2024,
        coverArt = null
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        application = RuntimeEnvironment.getApplication()
        val serviceComponent = ComponentName(application, MusicService::class.java)
        shadowOf(application.packageManager).apply {
            addServiceIfNotPresent(serviceComponent)
            addIntentFilterForService(
                serviceComponent,
                IntentFilter("androidx.media3.session.MediaSessionService")
            )
        }
        application.getSharedPreferences("music_app_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        viewModels.forEach { viewModel ->
            val onCleared = MusicViewModel::class.java.getDeclaredMethod("onCleared")
            onCleared.isAccessible = true
            onCleared.invoke(viewModel)
        }
        viewModels.clear()
        server.shutdown()
        Dispatchers.resetMain()
    }

    @Test
    fun clearFilterCancelsPendingOnlineRelease() = runBlocking {
        val viewModel = newViewModel()
        startOnlineLoad(viewModel)

        viewModel.clearFilter()

        assertFalse(onlineJob(viewModel).isActive)
        awaitOnlineIdle(viewModel)
        assertNull(viewModel.filteredSongs.value)
    }

    @Test
    fun selectAlbumCancelsPendingOnlineRelease() = runBlocking {
        val viewModel = newViewModel()
        startOnlineLoad(viewModel)

        viewModel.selectAlbum(Album(1L, "Local Album", "Local Artist", null, 0, 2024))

        assertFalse(onlineJob(viewModel).isActive)
        awaitOnlineIdle(viewModel)
        assertEquals(emptyList<Song>(), viewModel.filteredSongs.value)
        assertEquals("Local Album", viewModel.filterTitle.value)
    }

    @Test
    fun selectArtistCancelsPendingOnlineRelease() = runBlocking {
        val viewModel = newViewModel()
        startOnlineLoad(viewModel)

        viewModel.selectArtist(Artist(1L, "Local Artist", 0, 0))

        assertFalse(onlineJob(viewModel).isActive)
        awaitOnlineIdle(viewModel)
        assertEquals(emptyList<Song>(), viewModel.filteredSongs.value)
        assertEquals("Local Artist", viewModel.filterTitle.value)
    }

    @Test
    fun selectPlaylistCancelsPendingOnlineRelease() = runBlocking {
        val viewModel = newViewModel()
        startOnlineLoad(viewModel)

        viewModel.selectPlaylist(Playlist(1L, "Local Playlist"))

        assertFalse(onlineJob(viewModel).isActive)
        awaitOnlineIdle(viewModel)
        assertEquals(emptyList<Song>(), viewModel.filteredSongs.value)
        assertEquals("Local Playlist", viewModel.filterTitle.value)
    }

    @Test
    fun onlineSongsSurviveLibraryRefresh() = runBlocking {
        val viewModel = newViewModel()
        startOnlineLoad(viewModel)
        awaitOnlineIdle(viewModel)
        val onlineSong = viewModel.filteredSongs.value!!.single()

        viewModel.loadLibrary()
        delay(200)

        assertEquals(onlineSong, songsByUri(viewModel)[onlineSong.uri.toString()])
    }

    @Test
    fun onlineSongsSurviveViewModelRecreation() = runBlocking {
        val firstViewModel = newViewModel()
        startOnlineLoad(firstViewModel)
        awaitOnlineIdle(firstViewModel)
        val onlineSong = firstViewModel.filteredSongs.value!!.single()

        val recreatedViewModel = newViewModel()
        recreatedViewModel.loadLibrary()
        delay(200)

        assertEquals(onlineSong, songsByUri(recreatedViewModel)[onlineSong.uri.toString()])
    }

    @Test
    fun searchOnlineUpdatesLastSubmittedQuery() = runBlocking {
        val viewModel = newViewModel()
        server.enqueue(MockResponse().setBody("""{"response":{"docs":[]}}"""))

        viewModel.searchOnline("Submitted Artist")

        assertEquals("Submitted Artist", viewModel.lastOnlineQuery.value)
        awaitOnlineIdle(viewModel)
        viewModel.clearFilter()
        assertEquals("Submitted Artist", viewModel.lastOnlineQuery.value)
    }

    private fun newViewModel(): MusicViewModel {
        val repository = InternetArchiveRepository(
            baseUrl = server.url("/").toString().trimEnd('/')
        )
        return MusicViewModel(application, repository).also(viewModels::add)
    }

    private fun startOnlineLoad(viewModel: MusicViewModel) {
        server.enqueue(
            MockResponse()
                .setBody("""{"files":[{"name":"online.flac","title":"Online Song","artist":"Artist"}]}""")
                .setBodyDelay(200, TimeUnit.MILLISECONDS)
        )
        viewModel.selectOnlineRelease(release)
    }

    private suspend fun awaitOnlineIdle(viewModel: MusicViewModel) {
        withTimeout(5_000) {
            while (viewModel.isOnlineLoading.value) delay(10)
        }
    }

    private fun onlineJob(viewModel: MusicViewModel): Job {
        val field = MusicViewModel::class.java.getDeclaredField("onlineJob")
        field.isAccessible = true
        return field.get(viewModel) as Job
    }

    @Suppress("UNCHECKED_CAST")
    private fun songsByUri(viewModel: MusicViewModel): Map<String, Song> {
        val field = MusicViewModel::class.java.getDeclaredField("songsByUri")
        field.isAccessible = true
        return field.get(viewModel) as Map<String, Song>
    }
}
