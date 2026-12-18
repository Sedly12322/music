package com.example.musicapp

import com.example.musicapp.data.MusicRepository
import com.example.musicapp.utils.buildSmartArtists
import com.example.musicapp.utils.formatTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicAppUnitTest {

    @Test
    fun parseLrcLyrics_handlesMultiTimestampsAndFractionalFormats() {
        val lrc = """
            [ar:Test Artist]
            [00:15.20][01:02.40]Refrén
            [00:15.5]Desetiny
            [00:05.123]Milisekundy
            [00:02]Bez desetinné části
            [00:20.00]
        """.trimIndent()

        val parsed = MusicRepository.parseLrcLyrics(lrc)
        assertEquals(5, parsed.size)

        assertEquals(2_000L, parsed[0].time)
        assertEquals("Bez desetinné části", parsed[0].text)

        assertEquals(5_123L, parsed[1].time)
        assertEquals("Milisekundy", parsed[1].text)

        assertEquals(15_200L, parsed[2].time)
        assertEquals("Refrén", parsed[2].text)

        assertEquals(15_500L, parsed[3].time)
        assertEquals("Desetiny", parsed[3].text)

        assertEquals(62_400L, parsed[4].time)
        assertEquals("Refrén", parsed[4].text)

        assertTrue(parsed.all { it.isSynced })
    }

    @Test
    fun buildSmartArtists_mergesCaseInsensitiveAndSplitsCollabs() {
        val entries = listOf(
            "Eminem feat. Rihanna" to 10L,
            "eminem & Dr. Dre" to 11L,
            "rihanna, Calvin Harris" to 12L
        )

        val artists = buildSmartArtists(entries)
        assertEquals(listOf("Calvin Harris", "Dr. Dre", "Eminem", "Rihanna"), artists.map { it.name })

        val eminem = artists.first { it.name.equals("Eminem", ignoreCase = true) }
        assertEquals(2, eminem.numberOfTracks)
        assertEquals(2, eminem.numberOfAlbums)

        val rihanna = artists.first { it.name.equals("Rihanna", ignoreCase = true) }
        assertEquals(2, rihanna.numberOfTracks)
        assertEquals(2, rihanna.numberOfAlbums)

        assertEquals(artists.map { it.id }.toSet().size, artists.size)
    }

    @Test
    fun formatTime_formatsVariousDurations() {
        assertEquals("00:00", formatTime(0L))
        assertEquals("00:00", formatTime(-5000L))
        assertEquals("00:07", formatTime(7_000L))
        assertEquals("01:05", formatTime(65_000L))
        assertEquals("12:30", formatTime(750_000L))
    }
}
