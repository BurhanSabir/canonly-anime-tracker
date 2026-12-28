package com.canonly.app.ui.components

import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.atomic.AtomicBoolean

/**
 * App-wide Coil setup for cover images: more covers download at the same time, and covers
 * seen once stay on the phone so they also show offline.
 */
object CanonlyImageLoader {
    private const val DISK_CACHE_BYTES = 100L * 1024L * 1024L
    private const val MEMORY_CACHE_PERCENT = 0.20
    private const val PARALLEL_DOWNLOADS = 12

    private val installed = AtomicBoolean(false)

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        Coil.setImageLoader {
            ImageLoader.Builder(appContext)
                .okHttpClient {
                    OkHttpClient.Builder()
                        .dispatcher(Dispatcher().apply { maxRequestsPerHost = PARALLEL_DOWNLOADS })
                        .build()
                }
                .memoryCache {
                    MemoryCache.Builder(appContext)
                        .maxSizePercent(MEMORY_CACHE_PERCENT)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(appContext.cacheDir.resolve("cover_images"))
                        .maxSizeBytes(DISK_CACHE_BYTES)
                        .build()
                }
                .respectCacheHeaders(false)
                .build()
        }
    }
}
