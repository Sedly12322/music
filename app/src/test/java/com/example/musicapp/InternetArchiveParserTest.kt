package com.example.musicapp.data

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class InternetArchiveParserTest {
    @Test
    fun parsesLosslessReleasesFromSearchResponse() {
        val response = """
            {
              "response": {
                "docs": [
                  {
                    "identifier": "gd1977-05-08",
                    "title": "Grateful Dead Live at Barton Hall",
                    "creator": "Grateful Dead",
                    "date": "1977-05-08T00:00:00Z"
                  },
                  {
                    "identifier": "various-artists",
                    "title": "Various Artists Live",
                    "creator": ["Artist One", "Artist Two"],
                    "date": "2024-06-01"
                  }
                ]
              }
            }
        """.trimIndent()

        val releases = InternetArchiveParser.parseReleases(response)

        assertEquals(2, releases.size)
        assertEquals("gd1977-05-08", releases[0].identifier)
        assertEquals("Grateful Dead Live at Barton Hall", releases[0].title)
        assertEquals("Grateful Dead", releases[0].artist)
        assertEquals(1977, releases[0].year)
        assertEquals(
            "https://archive.org/services/img/gd1977-05-08",
            releases[0].coverArt.toString()
        )
        assertEquals("Artist One, Artist Two", releases[1].artist)
    }

    @Test
    fun parsesOnlyFlacFilesAsPlayableSortedSongs() {
        val release = InternetArchiveParser.parseReleases(
            """{"response":{"docs":[{"identifier":"live item","title":"Live Album","creator":"Test Artist","date":"2024-01-01"}]}}"""
        ).single()
        val metadata = """
            {
              "files": [
                {"name":"checksums.txt","format":"Flac FingerPrint"},
                {"name":"cover.jpg","format":"JPEG"},
                {"name":"song.mp3","format":"VBR MP3","length":"10.0"},
                {"name":"Disc 1/My Song & More.flac","format":"Flac","length":"541.53","track":"2","title":"My Song","artist":"Guest Artist"},
                {"name":"intro.flac","format":"FLAC","length":"01:02.5","track":"1"}
              ]
            }
        """.trimIndent()

        val songs = InternetArchiveParser.parseTracks(release, metadata)

        assertEquals(2, songs.size)
        assertEquals("intro", songs[0].title)
        assertEquals("Test Artist", songs[0].artist)
        assertEquals(62_500L, songs[0].duration)
        assertEquals(1, songs[0].trackNumber)
        assertEquals("My Song", songs[1].title)
        assertEquals("Guest Artist", songs[1].artist)
        assertEquals(541_530L, songs[1].duration)
        assertEquals("FLAC", songs[1].fileType)
        assertEquals("Live Album", songs[1].albumName)
        assertEquals(
            "https://archive.org/download/live%20item/Disc%201/My%20Song%20%26%20More.flac",
            songs[1].uri.toString()
        )
        assertEquals(release.coverArt, songs[1].albumArt)
    }

    @Test
    fun jsonNullMetadataUsesEmptyFallback() {
        val release = InternetArchiveParser.parseReleases(
            """{"response":{"docs":[{"identifier":"null-metadata","title":"Live Album","creator":null}]}}"""
        ).single()

        assertEquals("Neznámý interpret", release.artist)

        val songs = InternetArchiveParser.parseTracks(
            release,
            """{"files":[{"name":"song.flac","title":null,"artist":null}]}"""
        )

        assertEquals("song", songs.single().title)
        assertEquals("Neznámý interpret", songs.single().artist)
    }
}
