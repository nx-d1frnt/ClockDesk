package com.nxd1frnt.clockdesk2.connect

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import com.bumptech.glide.Glide
import com.nxd1frnt.clockdesk2.utils.Logger
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

class DeskConnectArtCache private constructor(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val fetchExecutor = Executors.newFixedThreadPool(2)

    // In-memory cache: up to 20MB of album art bitmaps
    private val memoryCache = object : LruCache<String, Bitmap>(20 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.byteCount
        }
    }

    private val listeners = CopyOnWriteArrayList<(url: String, bitmap: Bitmap) -> Unit>()
    private val fetchingUrls = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    fun registerListener(listener: (url: String, bitmap: Bitmap) -> Unit) {
        listeners.add(listener)
    }

    fun unregisterListener(listener: (url: String, bitmap: Bitmap) -> Unit) {
        listeners.remove(listener)
    }

    fun get(url: String?): Bitmap? {
        if (url.isNullOrEmpty()) return null
        return memoryCache.get(url)
    }

    fun put(url: String, bitmap: Bitmap) {
        memoryCache.put(url, bitmap)
        notifyArtAvailable(url, bitmap)
    }

    fun put(url: String, bytes: ByteArray): Bitmap? {
        return try {
            val bitmap = decodeSampledBitmap(bytes, MAX_ART_DIMENSION)
            if (bitmap != null) {
                memoryCache.put(url, bitmap)
                notifyArtAvailable(url, bitmap)
            }
            bitmap
        } catch (e: Exception) {
            Logger.e("DeskConnectArtCache") { "Failed to decode artwork bytes for $url: ${e.message}" }
            null
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        val inSampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    fun fetchHttpArt(url: String) {
        if (url.isEmpty() || (!url.startsWith("http://") && !url.startsWith("https://"))) return
        if (memoryCache.get(url) != null) return
        if (!fetchingUrls.add(url)) return

        fetchExecutor.execute {
            val appContext = context.applicationContext
            var futureTarget: com.bumptech.glide.request.FutureTarget<Bitmap>? = null
            try {
                Logger.d("DeskConnectArtCache") { "Fetching HTTP album art for: $url" }
                futureTarget = Glide.with(appContext)
                    .asBitmap()
                    .load(url)
                    .override(MAX_ART_DIMENSION, MAX_ART_DIMENSION)
                    .submit()
                val bitmap = futureTarget.get()

                if (bitmap != null) {
                    val safeCopy = try {
                        bitmap.copy(bitmap.config ?: Bitmap.Config.ARGB_8888, false)
                    } catch (_: OutOfMemoryError) {
                        null
                    }
                    if (safeCopy != null) {
                        mainHandler.post {
                            put(url, safeCopy)
                        }
                    }
                }
            } catch (e: Exception) {
                Logger.w("DeskConnectArtCache") { "Failed to fetch HTTP art for $url: ${e.message}" }
            } finally {
                if (futureTarget != null) {
                    Glide.with(appContext).clear(futureTarget)
                }
                fetchingUrls.remove(url)
            }
        }
    }

    private fun notifyArtAvailable(url: String, bitmap: Bitmap) {
        mainHandler.post {
            listeners.forEach { listener ->
                try {
                    listener(url, bitmap)
                } catch (e: Exception) {
                    Logger.e("DeskConnectArtCache") { "Error in art listener: ${e.message}" }
                }
            }
        }
    }

    companion object {
        private const val MAX_ART_DIMENSION = 512

        internal fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
            var inSampleSize = 1
            val maxSide = maxOf(width, height)
            if (maxSide > maxDim && maxDim > 0) {
                while ((maxSide / inSampleSize) > maxDim) {
                    inSampleSize *= 2
                }
            }
            return inSampleSize
        }

        @Volatile
        private var instance: DeskConnectArtCache? = null

        fun getInstance(context: Context): DeskConnectArtCache {
            return instance ?: synchronized(this) {
                instance ?: DeskConnectArtCache(context.applicationContext).also { instance = it }
            }
        }
    }
}
