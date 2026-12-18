package com.example.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object CustomAvatarStore {
    private const val DIR_NAME = "custom_avatars"
    private const val MAX_DIM = 720
    private val bitmapCache = LruCache<String, ImageBitmap>(24)

    fun isCustomKey(avatarKey: String): Boolean = avatarKey.startsWith("custom_")

    fun getCached(avatarKey: String): ImageBitmap? =
        if (isCustomKey(avatarKey)) bitmapCache.get(avatarKey) else null

    suspend fun loadBitmap(context: Context, avatarKey: String): ImageBitmap? {
        if (!isCustomKey(avatarKey)) return null
        bitmapCache.get(avatarKey)?.let { return it }

        return withContext(Dispatchers.IO) {
            val file = File(File(context.filesDir, DIR_NAME), avatarKey)
            if (!file.exists()) return@withContext null
            val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext null
            val imageBitmap = decoded.asImageBitmap()
            bitmapCache.put(avatarKey, imageBitmap)
            imageBitmap
        }
    }

    suspend fun importFromUri(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return@withContext Result.failure(IllegalArgumentException("Could not read selected image."))
            }

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > MAX_DIM * 2 || bounds.outHeight / sampleSize > MAX_DIM * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = resolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return@withContext Result.failure(IllegalArgumentException("Unable to decode image."))

            val scaled = scaleDownIfNeeded(rawBitmap, MAX_DIM)
            if (scaled !== rawBitmap) {
                rawBitmap.recycle()
            }

            val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
            val key = "custom_${UUID.randomUUID().toString().replace("-", "").take(16)}.jpg"
            val targetFile = File(dir, key)

            FileOutputStream(targetFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
            }
            bitmapCache.put(key, scaled.asImageBitmap())
            Result.success(key)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDim && height <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / width, maxDim.toFloat() / height)
        val newW = (width * ratio).toInt().coerceAtLeast(1)
        val newH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }
}
