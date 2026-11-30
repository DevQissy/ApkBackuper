package com.devqissy.backapp.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Async app-icon loading with an LruCache.
 *
 * Icons used to be rendered inside the Composable on the main thread — for
 * lists of hundreds of apps that caused scroll jank and memory spikes (a
 * single launcher icon can be 512×512, i.e. ~1 MB per entry). Now each icon
 * is rendered once at a small size and cached.
 */
object AppIconLoader {

    private const val TARGET_PX = 128

    private val cache = object : LruCache<String, ImageBitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            value.width * value.height * 4
    }

    // Non-suspending cache read, so the first frame can paint without any IO.
    fun peek(packageName: String): ImageBitmap? = cache.get(packageName)

    suspend fun load(context: Context, packageName: String): ImageBitmap? {
        cache.get(packageName)?.let { return it }
        return withContext(Dispatchers.IO) {
            cache.get(packageName) ?: try {
                renderIcon(context, packageName)?.let { bitmap ->
                    bitmap.asImageBitmap().also { cache.put(packageName, it) }
                }
            } catch (e: Throwable) {
                null
            }
        }
    }

    private fun renderIcon(context: Context, packageName: String): Bitmap? {
        val drawable = try {
            context.packageManager.getApplicationIcon(packageName)
        } catch (e: Exception) {
            return null
        }

        return try {
            val bitmap = Bitmap.createBitmap(TARGET_PX, TARGET_PX, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, TARGET_PX, TARGET_PX)
            drawable.draw(canvas)
            bitmap
        } catch (e: Throwable) {
            null
        }
    }

    fun clear() = cache.evictAll()
}