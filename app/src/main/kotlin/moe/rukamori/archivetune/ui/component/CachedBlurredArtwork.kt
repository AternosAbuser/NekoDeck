/*
 * Sonora Cached Blurred Artwork Backdrop.
 * Downsamples artwork to a small thumbnail and applies a one-shot off-thread stack blur
 * cached in an LRU memory cache, eliminating per-frame GPU RenderEffect blur overhead.
 */
package moe.rukamori.archivetune.ui.component

import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.utils.ImageBlurUtils
import kotlin.math.roundToInt

private const val BLUR_SAMPLE_SIZE_PX = 96
private const val BLUR_CACHE_MAX_ENTRIES = 20

private object BlurredArtworkMemoryCache {
    private val cache = LruCache<String, ImageBitmap>(BLUR_CACHE_MAX_ENTRIES)

    fun get(key: String): ImageBitmap? = synchronized(cache) { cache.get(key) }

    fun put(key: String, bitmap: ImageBitmap) {
        synchronized(cache) { cache.put(key, bitmap) }
    }
}

@Composable
fun CachedBlurredArtwork(
    model: Any?,
    modifier: Modifier = Modifier,
    blurIntensity: Float = 1f,
    alpha: Float = 1f,
    contentScale: ContentScale = ContentScale.Crop,
    colorFilter: ColorFilter? = null,
    crossfadeMillis: Int = 360,
) {
    val context = LocalContext.current
    val animationsDisabled = LocalAnimationsDisabled.current
    val clampedIntensity = blurIntensity.coerceIn(0f, 1f)
    val radiusBucket = (clampedIntensity * 16f).roundToInt().coerceAtLeast(2)
    val cacheKey = remember(model, radiusBucket) {
        model?.let { "${it.hashCode()}:$it:$radiusBucket" }
    }

    var blurredBitmap by remember(cacheKey) {
        mutableStateOf(cacheKey?.let { BlurredArtworkMemoryCache.get(it) })
    }

    LaunchedEffect(model, cacheKey, radiusBucket) {
        if (model == null || cacheKey == null) {
            blurredBitmap = null
            return@LaunchedEffect
        }
        BlurredArtworkMemoryCache.get(cacheKey)?.let { cached ->
            blurredBitmap = cached
            return@LaunchedEffect
        }

        val computed =
            runCatching {
                val request =
                    ImageRequest
                        .Builder(context)
                        .data(model)
                        .size(BLUR_SAMPLE_SIZE_PX, BLUR_SAMPLE_SIZE_PX)
                        .allowHardware(false)
                        .build()
                val result = context.imageLoader.execute(request)
                val rawBitmap = result.image?.toBitmap() ?: return@runCatching null
                withContext(Dispatchers.Default) {
                    val radius = (radiusBucket.toFloat()).coerceIn(2f, 20f)
                    ImageBlurUtils.blur(rawBitmap, radius).asImageBitmap()
                }
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                null
            }

        if (computed != null) {
            BlurredArtworkMemoryCache.put(cacheKey, computed)
            blurredBitmap = computed
        }
    }

    if (animationsDisabled || crossfadeMillis <= 0) {
        val bmp = blurredBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = contentScale,
                alpha = alpha,
                colorFilter = colorFilter,
                modifier = modifier,
            )
        } else {
            Box(modifier = modifier)
        }
    } else {
        Crossfade(
            targetState = blurredBitmap,
            animationSpec = tween(durationMillis = crossfadeMillis),
            label = "cachedBlurredArtwork",
            modifier = modifier,
        ) { bmp ->
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = contentScale,
                    alpha = alpha,
                    colorFilter = colorFilter,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(modifier = Modifier.fillMaxSize())
            }
        }
    }
}
