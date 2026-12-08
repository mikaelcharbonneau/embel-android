package com.embel.android.ui.styles

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.embel.android.data.Http
import com.embel.android.data.SampleStyle
import com.embel.android.ui.Embel
import com.embel.android.ui.theme.Palette
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Where a picture of a style comes from. */
sealed interface BoardPreview {
    /** A public address (Unsplash). */
    data class Remote(val url: String) : BoardPreview
    /** The private route of a stored picture, read with the person's login. */
    data class Stored(val path: String) : BoardPreview
    /** Bytes on this device, until the server has its copy. [key] names them. */
    class Local(val key: String, val data: ByteArray) : BoardPreview {
        override fun equals(other: Any?) = other is Local && other.key == key
        override fun hashCode() = key.hashCode()
    }

    val cacheKey: String
        get() = when (this) {
            is Remote -> url
            is Stored -> path
            is Local -> "local:$key"
        }

    companion object {
        /** An address the server gave: Unsplash's own, or a private route of Embel's. */
        fun of(address: String): BoardPreview = if (address.startsWith("https://")) Remote(address) else Stored(address)
    }
}

/**
 * Pictures for the Styles page and the moodboard: Unsplash photos from their own addresses (as
 * Unsplash's guidelines ask: never copied), stored pictures from their private route with the
 * person's login. Each is read once at a modest size and kept in memory while the app runs.
 */
object StyleImages {
    private val cache = LruCache<String, ImageBitmap>(200)
    private val gate = Semaphore(6)

    fun cached(preview: BoardPreview): ImageBitmap? = cache.get(preview.cacheKey)

    suspend fun image(preview: BoardPreview): ImageBitmap? {
        cache.get(preview.cacheKey)?.let { return it }
        return gate.withPermit {
            cache.get(preview.cacheKey)?.let { return@withPermit it }
            val data: ByteArray = try {
                when (preview) {
                    is BoardPreview.Local -> preview.data
                    is BoardPreview.Remote -> {
                        val response = Http.client.get(preview.url)
                        if (!response.status.isSuccess()) return@withPermit null
                        response.bodyAsBytes()
                    }
                    is BoardPreview.Stored -> Embel.backend?.webApi?.styleImage(preview.path) ?: return@withPermit null
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                return@withPermit null
            }
            val image = withContext(Dispatchers.Default) { decode(data, 1000) } ?: return@withPermit null
            cache.put(preview.cacheKey, image)
            image
        }
    }

    /** The picture's size in pixels, or null when it isn't a picture Android can read. */
    fun size(data: ByteArray): Pair<Int, Int>? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        return if (bounds.outWidth > 0 && bounds.outHeight > 0) bounds.outWidth to bounds.outHeight else null
    }

    /** At most [side] pixels on the long edge: enough for the board and the cards. */
    private fun decode(data: ByteArray, side: Int): ImageBitmap? {
        val (width, height) = size(data) ?: return null
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= side) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(data, 0, data.size, options)?.asImageBitmap()
    }
}

/** A colour from "#rrggbb", or null when it isn't one. */
fun hexColour(hex: String?): Color? {
    val value = hex?.lowercase() ?: return null
    if (!SampleStyle.isHex(value)) return null
    val (r, g, b) = SampleStyle.channels(value)
    return Color(r.toFloat() / 255f, g.toFloat() / 255f, b.toFloat() / 255f)
}

/** One picture, filling its frame. While it loads, its average colour (when known) or a sunken fill. */
@Composable
fun StyleImage(preview: BoardPreview?, modifier: Modifier = Modifier, colour: String? = null, contentScale: ContentScale = ContentScale.Crop) {
    var image by remember(preview?.cacheKey) { mutableStateOf(preview?.let(StyleImages::cached)) }
    var failed by remember(preview?.cacheKey) { mutableStateOf(false) }
    LaunchedEffect(preview?.cacheKey) {
        if (preview == null || image != null) return@LaunchedEffect
        val loaded = StyleImages.image(preview)
        image = loaded
        failed = loaded == null
    }
    Box(modifier.background(hexColour(colour) ?: Palette.bgSunken).clipToBounds(), contentAlignment = Alignment.Center) {
        val loaded = image
        if (loaded != null) {
            Image(loaded, contentDescription = null, contentScale = contentScale, modifier = Modifier.matchParentSize())
        } else if (failed) {
            Icon(Icons.Outlined.Image, contentDescription = null, tint = Palette.textMuted)
        }
    }
}

/** The 8-point white grid behind Home and the moodboard, as on the web app. */
@Composable
fun WhiteGrid(modifier: Modifier = Modifier, spacing: Float = 8f) {
    Canvas(modifier.background(Palette.bgCanvas)) {
        val step = spacing * density
        val line = 1.dp.toPx()
        var x = 0f
        while (x <= size.width) {
            drawRect(Color.White, topLeft = Offset(x, 0f), size = Size(line, size.height))
            x += step
        }
        var y = 0f
        while (y <= size.height) {
            drawRect(Color.White, topLeft = Offset(0f, y), size = Size(size.width, line))
            y += step
        }
    }
}
