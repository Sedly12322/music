package com.example.musicapp.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class InternetArchiveRepositoryTest {
    @Test
    fun downloadsSearchResultsAndFlacTracksOverHttp() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """{"response":{"docs":[{"identifier":"item","title":"Live","creator":"Artist","date":"2024-01-01"}]}}"""
            )
        )
        server.enqueue(
            MockResponse().setBody(
                """{"files":[{"name":"song.flac","format":"Flac","title":"Song","length":"12.5"}]}"""
            )
        )
        server.start()

        try {
            val repository = InternetArchiveRepository(
                baseUrl = server.url("/").toString().trimEnd('/')
            )
            val releases = runBlocking { repository.searchReleases("Grateful Dead") }
            val tracks = runBlocking { repository.loadTracks(releases.single()) }

            assertEquals("item", releases.single().identifier)
            assertEquals("Song", tracks.single().title)
            assertEquals(12_500L, tracks.single().duration)
            val searchRequest = server.takeRequest()
            val metadataRequest = server.takeRequest()
            assertTrue(searchRequest.path.orEmpty().contains("advancedsearch.php"))
            assertTrue(searchRequest.requestUrl.toString().contains("Grateful"))
            assertTrue(searchRequest.requestUrl?.queryParameter("q").orEmpty().contains("format:\"FLAC\""))
            assertTrue(metadataRequest.path.orEmpty().startsWith("/metadata/item"))
        } finally {
            server.shutdown()
        }
    }
}
