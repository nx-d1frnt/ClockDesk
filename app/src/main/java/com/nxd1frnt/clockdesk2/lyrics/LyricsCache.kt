package com.nxd1frnt.clockdesk2.lyrics

import android.content.Context
import android.util.LruCache
import com.nxd1frnt.clockdesk2.music.MusicTrack
import com.nxd1frnt.clockdesk2.utils.Logger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Two-tier (in-memory + bounded disk LRU) cache for fetched lyrics.
 */
class LyricsCache(
    context: Context,
    private val maxDiskBytes: Long = DEFAULT_MAX_DISK_BYTES,
    private val maxDiskEntries: Int = DEFAULT_MAX_DISK_ENTRIES
) {
    private val cacheDir = File(context.cacheDir, CACHE_DIR_NAME)
    private val memoryCache = LruCache<String, LyricsData>(MEMORY_CACHE_SIZE)
    private val diskLock = Any()

    fun buildKey(track: MusicTrack): String {
        val artist = track.artist.trim().lowercase()
        val title = track.title.trim().lowercase()
        return "$artist|$title"
    }

    fun get(key: String): LyricsData? {
        memoryCache.get(key)?.let { return it }

        synchronized(diskLock) {
            val file = fileForKey(key)
            if (!file.exists()) return null
            return try {
                val json = JSONObject(file.readText(Charsets.UTF_8))
                val data = fromJson(json)
                // Touch mtime for LRU tracking
                file.setLastModified(System.currentTimeMillis())
                memoryCache.put(key, data)
                data
            } catch (e: Exception) {
                Logger.w(TAG) { "Failed to read cached lyrics for $key: ${e.message}" }
                file.delete()
                null
            }
        }
    }

    fun put(key: String, data: LyricsData) {
        if (!data.hasAnyLyrics) return
        memoryCache.put(key, data)

        synchronized(diskLock) {
            try {
                if (!cacheDir.exists()) cacheDir.mkdirs()
                val file = fileForKey(key)
                file.writeText(toJson(data).toString(), Charsets.UTF_8)
                trimDiskCacheLocked()
            } catch (e: Exception) {
                Logger.w(TAG) { "Failed to write cached lyrics for $key: ${e.message}" }
            }
        }
    }

    fun clear() {
        memoryCache.evictAll()
        synchronized(diskLock) {
            cacheDir.listFiles()?.forEach { it.delete() }
        }
    }

    fun getDiskCacheSizeBytes(): Long {
        synchronized(diskLock) {
            if (!cacheDir.exists()) return 0L
            return cacheDir.listFiles()?.sumOf { it.length() } ?: 0L
        }
    }

    private fun trimDiskCacheLocked() {
        val files = cacheDir.listFiles()?.toMutableList() ?: return
        var totalBytes = files.sumOf { it.length() }
        if (files.size <= maxDiskEntries && totalBytes <= maxDiskBytes) return

        // Oldest modified first
        files.sortBy { it.lastModified() }
        val iterator = files.iterator()
        while (iterator.hasNext() && (files.size > maxDiskEntries || totalBytes > maxDiskBytes)) {
            val oldest = iterator.next()
            val len = oldest.length()
            if (oldest.delete()) {
                totalBytes -= len
                iterator.remove()
            }
        }
    }

    private fun fileForKey(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(cacheDir, "$digest.json")
    }

    private fun toJson(data: LyricsData): JSONObject {
        val linesArray = JSONArray()
        for (line in data.syncedLines) {
            linesArray.put(
                JSONObject().apply {
                    put("t", line.timeMs)
                    put("s", line.text)
                }
            )
        }
        return JSONObject().apply {
            put("providerId", data.providerId)
            put("plainLyrics", data.plainLyrics ?: JSONObject.NULL)
            put("syncedLines", linesArray)
        }
    }

    private fun fromJson(json: JSONObject): LyricsData {
        val providerId = json.optString("providerId", "cache")
        val plain = if (json.isNull("plainLyrics")) null else json.optString("plainLyrics", "").takeIf { it.isNotBlank() }
        val linesArray = json.optJSONArray("syncedLines") ?: JSONArray()
        val lines = ArrayList<LyricLine>(linesArray.length())
        for (i in 0 until linesArray.length()) {
            val item = linesArray.optJSONObject(i) ?: continue
            lines.add(LyricLine(item.optLong("t", 0L), item.optString("s", "")))
        }
        return LyricsData(syncedLines = lines, plainLyrics = plain, providerId = providerId)
    }

    companion object {
        private const val TAG = "LyricsCache"
        private const val CACHE_DIR_NAME = "lyrics_cache"
        private const val MEMORY_CACHE_SIZE = 30
        private const val DEFAULT_MAX_DISK_BYTES = 10L * 1024L * 1024L // 10 MB
        private const val DEFAULT_MAX_DISK_ENTRIES = 500
    }
}
