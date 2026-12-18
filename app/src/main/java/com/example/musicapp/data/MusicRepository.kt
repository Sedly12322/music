package com.example.musicapp.data

import android.content.Context
import android.net.Uri
import com.example.musicapp.model.*
import com.example.musicapp.utils.generateSmartArtists
import com.example.musicapp.utils.getAllAlbums
import com.example.musicapp.utils.getAllSongs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

class MusicRepository(private val context: Context, private val db: MusicDatabase) {

    private val playlistDao = db.playlistDao()

    // --- CACHE (MEZIPAMĚŤ) PRO TEXTY ---
    // Ukládá se: "Interpret - Název" -> Seznam řádků
    // Díky tomu se text načte z internetu jen jednou a pak už se bere z paměti (bleskurychlé).
    private val lyricsCache = ConcurrentHashMap<String, List<LyricLine>>()
    private val artistImageCache = ConcurrentHashMap<String, String>()

    companion object {
        private val LRC_TIMESTAMP_REGEX = Regex("\\[(\\d+):(\\d+)(?:[\\.:](\\d+))?\\]")
        private val BRACKETS_REGEX = Regex("\\(.*?\\)|\\[.*?\\]")
        private val FEAT_REGEX = Regex("(?i)\\s+(feat\\.|ft\\.|&|x|vs\\.).*")

        /** Parses synced LRC text including multi-timestamp lines and 1/2/3-digit fractional seconds. */
        internal fun parseLrcLyrics(lrc: String): List<LyricLine> {
            val lines = mutableListOf<LyricLine>()

            lrc.lines().forEach { line ->
                val matches = LRC_TIMESTAMP_REGEX.findAll(line).toList()
                if (matches.isNotEmpty()) {
                    val text = line.replace(LRC_TIMESTAMP_REGEX, "").trim()
                    if (text.isNotBlank()) {
                        for (match in matches) {
                            val min = match.groupValues[1].toLong()
                            val sec = match.groupValues[2].toLong()
                            val frac = match.groupValues[3]
                            val ms = when (frac.length) {
                                0 -> 0L
                                1 -> frac.toLong() * 100L
                                2 -> frac.toLong() * 10L
                                else -> frac.take(3).toLong()
                            }
                            val timeMs = (min * 60_000L) + (sec * 1_000L) + ms
                            lines.add(LyricLine(timeMs, text))
                        }
                    }
                }
            }
            return lines.sortedBy { it.time }
        }
    }

    fun clearCaches() {
        lyricsCache.clear()
        artistImageCache.clear()
    }

    fun getCachedCount(): Int = lyricsCache.size + artistImageCache.size

    // --- KNIHOVNA (Utils) ---

    suspend fun loadSongs(): List<Song> = withContext(Dispatchers.IO) {
        getAllSongs(context)
    }

    suspend fun loadAlbums(): List<Album> = withContext(Dispatchers.IO) {
        getAllAlbums(context)
    }

    suspend fun loadArtists(songs: List<Song>): List<Artist> = withContext(Dispatchers.Default) {
        generateSmartArtists(songs)
    }

    // --- DATABÁZE (Playlisty & Oblíbené) ---

    fun getAllPlaylists(): Flow<List<Playlist>> = playlistDao.getAllPlaylists()

    fun getSongUrisForPlaylist(playlistId: Long): Flow<List<String>> = playlistDao.getSongUrisForPlaylist(playlistId)

    fun getFavoriteSongUris(): Flow<List<String>> = playlistDao.getFavoriteSongUris()

    suspend fun getOrCreateFavoritesPlaylist(): Playlist {
        return playlistDao.getFavoritesPlaylist() ?: run {
            val id = playlistDao.insertPlaylist(Playlist(name = "Oblíbené", isSystem = true))
            Playlist(playlistId = id, name = "Oblíbené", isSystem = true)
        }
    }

    suspend fun createPlaylist(name: String) {
        if (name.isNotBlank()) {
            playlistDao.insertPlaylist(Playlist(name = name.trim()))
        }
    }

    suspend fun deletePlaylist(playlist: Playlist) {
        if (!playlist.isSystem) {
            playlistDao.clearPlaylistSongs(playlist.playlistId)
            playlistDao.deletePlaylist(playlist.playlistId)
        }
    }

    suspend fun addSongToPlaylist(playlistId: Long, songUri: String) {
        playlistDao.insertPlaylistSong(PlaylistSongCrossRef(playlistId, songUri))
    }

    suspend fun removeSongFromPlaylist(playlistId: Long, songUri: String) {
        playlistDao.removeSongFromPlaylist(playlistId, songUri)
    }

    // --- SÍŤOVÉ VOLÁNÍ (API) ---

    // 1. Obrázky umělců (Deezer) - s mezipamětí i pro prázdné výsledky (zabraňuje opakovaným dotazům při scrollování)
    suspend fun fetchArtistImageUrl(artistName: String): String? = withContext(Dispatchers.IO) {
        artistImageCache[artistName]?.let { cached ->
            return@withContext cached.ifEmpty { null }
        }
        var connection: HttpURLConnection? = null
        try {
            val query = Uri.encode(artistName)
            val urlStr = "https://api.deezer.com/search/artist?q=$query&limit=1"
            connection = URL(urlStr).openConnection() as HttpURLConnection
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            val foundUrl = if (connection.responseCode == 200) {
                val stream = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(stream)
                val data = json.optJSONArray("data")
                if (data != null && data.length() > 0) {
                    val artistObj = data.getJSONObject(0)
                    artistObj.optString("picture_xl").takeIf { it.isNotEmpty() }
                        ?: artistObj.optString("picture_medium").takeIf { it.isNotEmpty() }
                } else null
            } else null
            artistImageCache[artistName] = foundUrl ?: ""
            foundUrl
        } catch (e: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    // 2. Texty písní (LrcLib + Fallback na Lyrics.ovh)
    suspend fun fetchLyrics(artist: String, title: String, forceRefresh: Boolean = false): List<LyricLine> = withContext(Dispatchers.IO) {
        val cacheKey = "$artist - $title"

        // 1. KONTROLA CACHE: Pokud už text máme (a není vynuceno obnovení), vrátíme ho hned
        if (!forceRefresh) {
            lyricsCache[cacheKey]?.let { return@withContext it }
        }

        // 2. POKUS A: Vyčištěné názvy (největší šance na úspěch)
        val cleanArtist = cleanString(artist)
        val cleanTitle = cleanString(title)

        var lines = attemptFetchLyrics(cleanArtist, cleanTitle)

        // 3. POKUS B: Původní názvy (pokud čištění selhalo nebo smazalo důležitou část)
        if (lines == null && (cleanArtist != artist || cleanTitle != title)) {
            lines = attemptFetchLyrics(artist, title)
        }

        val result = lines ?: listOf(LyricLine(0, "Text nebyl nalezen", false))
        lyricsCache[cacheKey] = result

        result
    }

    // Pomocná metoda pro jeden pokus o stažení
    private fun attemptFetchLyrics(artist: String, title: String): List<LyricLine>? {
        var result = fetchLyricsFromLrcLib(artist, title)
        if (result == null) {
            val plainText = fetchLyricsFromOvh(artist, title)
            if (plainText != null) result = parsePlainLyrics(plainText)
        }
        return result
    }

    private fun fetchLyricsFromLrcLib(artist: String, title: String): List<LyricLine>? {
        var connection: HttpURLConnection? = null
        return try {
            val urlStr = "https://lrclib.net/api/get?artist_name=${Uri.encode(artist)}&track_name=${Uri.encode(title)}"
            connection = URL(urlStr).openConnection() as HttpURLConnection
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            if (connection.responseCode == 200) {
                val stream = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(stream)

                val syncedLyrics = json.optString("syncedLyrics")
                if (syncedLyrics.isNotEmpty() && syncedLyrics != "null") {
                    parseLrcLyrics(syncedLyrics)
                } else {
                    val plain = json.optString("plainLyrics")
                    if (plain.isNotEmpty() && plain != "null") parsePlainLyrics(plain) else null
                }
            } else null
        } catch (e: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun fetchLyricsFromOvh(artist: String, title: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            val urlStr = "https://api.lyrics.ovh/v1/${Uri.encode(artist)}/${Uri.encode(title)}"
            connection = URL(urlStr).openConnection() as HttpURLConnection
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            if (connection.responseCode == 200) {
                val stream = connection.inputStream.bufferedReader().use { it.readText() }
                JSONObject(stream).optString("lyrics").takeIf { it.isNotEmpty() && it != "null" }
            } else null
        } catch (e: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    // --- PARSOVÁNÍ ---

    private fun parsePlainLyrics(text: String) = text.lines()
        .filter { it.isNotBlank() }
        .map { LyricLine(0, it.trim(), false) }

    // --- CHYTRÉ ČIŠTĚNÍ NÁZVŮ ---
    private fun cleanString(input: String): String {
        var text = input.replace(BRACKETS_REGEX, "")
        text = text.replace(FEAT_REGEX, "")
        if (text.contains(" - ")) {
            text = text.substringBefore(" - ")
        }
        return text.trim()
    }
}