package com.example.musicapp.data

import android.net.Uri
import com.example.musicapp.model.OnlineRelease
import com.example.musicapp.model.Song
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.MessageDigest

object InternetArchiveParser {
    fun parseReleases(response: String): List<OnlineRelease> {
        val docs = JSONObject(response).optJSONObject("response")?.optJSONArray("docs")
            ?: return emptyList()

        return buildList {
            for (index in 0 until docs.length()) {
                val doc = docs.optJSONObject(index) ?: continue
                val identifier = doc.optString("identifier").trim()
                if (identifier.isEmpty()) continue

                val title = doc.optString("title").trim().ifEmpty { identifier }
                val artist = metadataText(doc.opt("creator")).ifEmpty { "Neznámý interpret" }
                val year = doc.optString("date").take(4).toIntOrNull() ?: 0
                add(
                    OnlineRelease(
                        identifier = identifier,
                        title = title,
                        artist = artist,
                        year = year,
                        coverArt = Uri.parse("https://archive.org/services/img/${Uri.encode(identifier)}")
                    )
                )
            }
        }
    }

    fun parseTracks(release: OnlineRelease, response: String): List<Song> {
        val files = JSONObject(response).optJSONArray("files") ?: return emptyList()
        val albumId = stableId(release.identifier)

        return buildList {
            for (index in 0 until files.length()) {
                val file = files.optJSONObject(index) ?: continue
                val name = file.optString("name").trim()
                if (!name.endsWith(".flac", ignoreCase = true)) continue

                val title = metadataText(file.opt("title")).ifEmpty {
                    name.substringAfterLast('/').substringBeforeLast('.')
                }
                val trackNumber = file.optString("track")
                    .substringBefore('/')
                    .trim()
                    .toIntOrNull() ?: 0
                val streamUrl = "https://archive.org/download/${Uri.encode(release.identifier)}/${Uri.encode(name, "/")}"

                add(
                    Song(
                        id = stableId("${release.identifier}/$name"),
                        uri = Uri.parse(streamUrl),
                        title = title,
                        artist = metadataText(file.opt("artist")).ifEmpty { release.artist },
                        albumId = albumId,
                        albumName = release.title,
                        albumArt = release.coverArt,
                        fileType = "FLAC",
                        trackNumber = trackNumber,
                        duration = parseDurationMs(file.optString("length"))
                    )
                )
            }
        }.sortedWith(compareBy({ if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }, { it.title.lowercase() }))
    }

    private fun parseDurationMs(value: String): Long {
        val text = value.trim()
        if (text.isEmpty()) return 0L

        val seconds = if (':' in text) {
            val parts = text.split(':')
            if (parts.size !in 2..3 || parts.any { it.toDoubleOrNull() == null }) return 0L
            parts.fold(0.0) { total, part -> total * 60.0 + part.toDouble() }
        } else {
            text.toDoubleOrNull() ?: return 0L
        }
        return (seconds * 1000.0).toLong().coerceAtLeast(0L)
    }

    private fun stableId(value: String): Long {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return ByteBuffer.wrap(digest, 0, Long.SIZE_BYTES).long and Long.MAX_VALUE
    }

    private fun metadataText(value: Any?): String = when (value) {
        JSONObject.NULL -> ""
        is JSONArray -> buildList {
            for (index in 0 until value.length()) {
                value.optString(index).trim().takeIf { it.isNotEmpty() }?.let(::add)
            }
        }.joinToString(", ")
        else -> value?.toString()?.trim().orEmpty()
    }
}
