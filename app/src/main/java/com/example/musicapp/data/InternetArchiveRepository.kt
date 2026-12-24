package com.example.musicapp.data

import android.net.Uri
import com.example.musicapp.model.OnlineRelease
import com.example.musicapp.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class InternetArchiveRepository(
    private val baseUrl: String = "https://archive.org"
) {
    suspend fun searchReleases(query: String): List<OnlineRelease> = withContext(Dispatchers.IO) {
        val phrase = query.trim().replace("\\", "\\\\").replace("\"", "\\\"")
        val archiveQuery = buildString {
            append("collection:etree AND mediatype:etree AND format:\"FLAC\"")
            if (phrase.isNotEmpty()) {
                append(" AND (title:(\"")
                append(phrase)
                append("\") OR creator:(\"")
                append(phrase)
                append("\"))")
            }
        }
        val url = Uri.parse(baseUrl).buildUpon()
            .appendPath("advancedsearch.php")
            .appendQueryParameter("q", archiveQuery)
            .appendQueryParameter("fl[]", "identifier")
            .appendQueryParameter("fl[]", "title")
            .appendQueryParameter("fl[]", "creator")
            .appendQueryParameter("fl[]", "date")
            .appendQueryParameter("sort[]", "downloads desc")
            .appendQueryParameter("rows", "24")
            .appendQueryParameter("page", "1")
            .appendQueryParameter("output", "json")
            .build()
            .toString()

        InternetArchiveParser.parseReleases(get(url))
    }

    suspend fun loadTracks(release: OnlineRelease): List<Song> = withContext(Dispatchers.IO) {
        val url = Uri.parse(baseUrl).buildUpon()
            .appendPath("metadata")
            .appendPath(release.identifier)
            .build()
            .toString()
        InternetArchiveParser.parseTracks(release, get(url))
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "MusicApp/1.0 (Internet Archive lossless client)")
            val status = connection.responseCode
            if (status !in 200..299) throw IOException("Internet Archive HTTP $status")
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
