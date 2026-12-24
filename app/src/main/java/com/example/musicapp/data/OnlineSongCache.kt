package com.example.musicapp.data

import android.content.SharedPreferences
import android.net.Uri
import com.example.musicapp.model.Song
import org.json.JSONArray
import org.json.JSONObject

internal class OnlineSongCache(
    private val prefs: SharedPreferences
) {
    fun load(): List<Song> {
        val json = prefs.getString(KEY_ONLINE_SONGS, null) ?: return emptyList()
        val array = try {
            JSONArray(json)
        } catch (_: Exception) {
            return emptyList()
        }

        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val uri = item.optString("uri")
                if (uri.isEmpty()) continue
                val albumArt = item.opt("albumArt")
                    ?.takeUnless { it == JSONObject.NULL }
                    ?.toString()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(Uri::parse)
                add(
                    Song(
                        id = item.optLong("id"),
                        uri = Uri.parse(uri),
                        title = item.optString("title"),
                        artist = item.optString("artist"),
                        albumId = item.optLong("albumId"),
                        albumName = item.optString("albumName"),
                        albumArt = albumArt,
                        fileType = item.optString("fileType"),
                        trackNumber = item.optInt("trackNumber"),
                        duration = item.optLong("duration")
                    )
                )
            }
        }.takeLast(MAX_SONGS)
    }

    fun save(songs: List<Song>) {
        val array = JSONArray()
        songs.takeLast(MAX_SONGS).forEach { song ->
            array.put(
                JSONObject()
                    .put("id", song.id)
                    .put("uri", song.uri.toString())
                    .put("title", song.title)
                    .put("artist", song.artist)
                    .put("albumId", song.albumId)
                    .put("albumName", song.albumName)
                    .put("albumArt", song.albumArt?.toString() ?: JSONObject.NULL)
                    .put("fileType", song.fileType)
                    .put("trackNumber", song.trackNumber)
                    .put("duration", song.duration)
            )
        }
        prefs.edit().putString(KEY_ONLINE_SONGS, array.toString()).apply()
    }

    companion object {
        const val MAX_SONGS = 500
        private const val KEY_ONLINE_SONGS = "online_songs"
    }
}
