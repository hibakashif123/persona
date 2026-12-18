package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.PersonaCatalog
import com.example.data.storage.CustomAvatarStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object PortraitResourceCache {
    private val cache = LruCache<Int, ImageBitmap>(16)

    fun getCached(@DrawableRes resId: Int): ImageBitmap? = cache.get(resId)

    suspend fun load(context: Context, @DrawableRes resId: Int): ImageBitmap? {
        cache.get(resId)?.let { return it }
        return withContext(Dispatchers.IO) {
            cache.get(resId)?.let { return@withContext it }
            val decoded = BitmapFactory.decodeResource(context.resources, resId) ?: return@withContext null
            val imageBitmap = decoded.asImageBitmap()
            cache.put(resId, imageBitmap)
            imageBitmap
        }
    }

    suspend fun prewarmAll(context: Context) {
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            PersonaCatalog.avatarOptions.forEach { option ->
                val resId = option.drawableRes ?: return@forEach
                if (cache.get(resId) == null) {
                    BitmapFactory.decodeResource(appContext.resources, resId)?.let { bmp ->
                        cache.put(resId, bmp.asImageBitmap())
                    }
                }
            }
        }
    }
}

@Composable
fun rememberCustomAvatarBitmap(avatarKey: String): ImageBitmap? {
    if (!CustomAvatarStore.isCustomKey(avatarKey)) return null
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = CustomAvatarStore.getCached(avatarKey),
        key1 = avatarKey
    ) {
        value = CustomAvatarStore.loadBitmap(context, avatarKey)
    }
    return bitmap
}

@Composable
fun rememberPresetAvatarBitmap(@DrawableRes resId: Int?): ImageBitmap? {
    if (resId == null) return null
    val context = LocalContext.current
    val cached = PortraitResourceCache.getCached(resId)
    if (cached != null) return cached
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = resId
    ) {
        value = PortraitResourceCache.load(context, resId)
    }
    return bitmap
}

@Composable
fun PersonaAvatar(
    avatarKey: String,
    accentKey: String,
    name: String,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier
) {
    val customBitmap = rememberCustomAvatarBitmap(avatarKey)
    val avatar = remember(avatarKey) { PersonaCatalog.resolveAvatar(avatarKey) }
    val presetBitmap = if (customBitmap == null) rememberPresetAvatarBitmap(avatar.drawableRes) else null
    val accent = remember(accentKey) { PersonaCatalog.resolveAccent(accentKey) }
    val emblemBrush = remember(accentKey) {
        Brush.linearGradient(
            colors = listOf(
                accent.container,
                accent.primary.copy(alpha = 0.35f)
            )
        )
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .border(
                width = 1.5.dp,
                color = accent.primary.copy(alpha = 0.65f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        val bitmapToDraw = customBitmap ?: presetBitmap
        if (bitmapToDraw != null) {
            Image(
                bitmap = bitmapToDraw,
                contentDescription = "$name portrait",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(emblemBrush),
                contentAlignment = Alignment.Center
            ) {
                val icon = avatar.icon
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = "$name emblem",
                        tint = accent.primary,
                        modifier = Modifier.size(size * 0.48f)
                    )
                } else {
                    Text(
                        text = name.take(1).uppercase().ifEmpty { "?" },
                        style = MaterialTheme.typography.titleLarge,
                        color = accent.primary
                    )
                }
            }
        }
    }
}

@Composable
fun PersonaPortraitBanner(
    avatarKey: String,
    accentKey: String,
    name: String,
    modifier: Modifier = Modifier
) {
    val customBitmap = rememberCustomAvatarBitmap(avatarKey)
    val avatar = remember(avatarKey) { PersonaCatalog.resolveAvatar(avatarKey) }
    val presetBitmap = if (customBitmap == null) rememberPresetAvatarBitmap(avatar.drawableRes) else null
    val accent = remember(accentKey) { PersonaCatalog.resolveAccent(accentKey) }
    val surfaceColor = MaterialTheme.colorScheme.surface
    val backdropBrush = remember(accentKey, surfaceColor) {
        Brush.verticalGradient(
            colors = listOf(
                accent.container,
                accent.primary.copy(alpha = 0.28f),
                surfaceColor.copy(alpha = 0.92f)
            )
        )
    }
    val bottomScrimBrush = remember(surfaceColor) {
        Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color.Transparent,
                surfaceColor.copy(alpha = 0.72f)
            )
        )
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val bitmapToDraw = customBitmap ?: presetBitmap
        if (bitmapToDraw != null) {
            Image(
                bitmap = bitmapToDraw,
                contentDescription = "$name portrait",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bottomScrimBrush)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(backdropBrush),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(accent.primary.copy(alpha = 0.18f))
                        .border(1.5.dp, accent.primary.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    val icon = avatar.icon
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = "$name emblem",
                            tint = accent.primary,
                            modifier = Modifier.size(36.dp)
                        )
                    } else {
                        Text(
                            text = name.take(1).uppercase().ifEmpty { "?" },
                            style = MaterialTheme.typography.headlineMedium,
                            color = accent.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TraitPill(
    text: String,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = accentColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.3f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss error",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
