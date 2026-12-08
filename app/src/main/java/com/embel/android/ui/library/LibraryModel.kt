package com.embel.android.ui.library

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.embel.android.data.AssetVersion
import com.embel.android.data.EmbelWebApi
import com.embel.android.data.LibraryCursor
import com.embel.android.data.LibraryItem
import com.embel.android.data.LibraryTab
import com.embel.android.ui.Embel
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** The Library: the workspace's files in one of its two views, read a page at a time. */
class LibraryModel {
    enum class Status { Loading, Loaded, Failed }

    var status by mutableStateOf(Status.Loading)
        private set
    val items = mutableStateListOf<LibraryItem>()
    var loadingMore by mutableStateOf(false)
        private set
    var loadMoreFailed by mutableStateOf(false)
        private set
    var tab by mutableStateOf(LibraryTab.InYourBrands)
        private set
    /** Only this brand's files, or every brand's. */
    var projectId: String? by mutableStateOf(null)
        private set
    /** Only this file type ("png", "svg", …), or every type. */
    var format: String? by mutableStateOf(null)
        private set
    private var next: LibraryCursor? by mutableStateOf(null)
    private var generation = 0
    private var loadedOnce = false

    val filtered: Boolean get() = projectId != null || format != null
    val hasMore: Boolean get() = next != null

    /** Reads the first page once; later visits keep what is on screen. */
    suspend fun loadOnce(api: EmbelWebApi?) {
        if (loadedOnce) return
        loadedOnce = true
        reload(api)
    }

    /** Reads the first page of the current view. What is on screen stays until the new page arrives. */
    suspend fun reload(api: EmbelWebApi?) {
        api ?: return
        generation += 1
        val mine = generation
        if (items.isEmpty()) status = Status.Loading
        try {
            val page = api.library(tab, projectId, format, after = null)
            if (mine != generation) return
            items.clear()
            items.addAll(page.items)
            next = page.nextCursor
            loadMoreFailed = false
            status = Status.Loaded
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (mine != generation) return
            items.clear()
            status = Status.Failed
        }
    }

    /** Changes the view or the filters and reads the Library again from the start. */
    suspend fun show(api: EmbelWebApi?, tab: LibraryTab = this.tab, projectId: String? = this.projectId, format: String? = this.format) {
        if (tab == this.tab && projectId == this.projectId && format == this.format) return
        this.tab = tab
        this.projectId = projectId
        this.format = format
        items.clear()
        next = null
        loadedOnce = true
        reload(api)
    }

    suspend fun loadMore(api: EmbelWebApi?) {
        val cursor = next ?: return
        if (api == null || loadingMore) return
        val mine = generation
        loadingMore = true
        loadMoreFailed = false
        try {
            val page = api.library(tab, projectId, format, after = cursor)
            if (mine != generation) return
            val known = items.map { it.id }.toSet()
            items.addAll(page.items.filter { it.id !in known })
            next = page.nextCursor
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (mine == generation) loadMoreFailed = true
        } finally {
            loadingMore = false
        }
    }

    companion object {
        /** The file types the Library can be narrowed to (`assetFileTypeSchema`). */
        val formats = listOf("png", "jpeg", "webp", "svg", "pdf", "zip", "json", "other")
    }
}

/**
 * Reads the Library's pictures: each file once, a few at a time, and keeps small copies for the
 * grid in memory. Files are private, so nothing is written to disk here.
 */
object LibraryImages {
    private val thumbnails = LruCache<String, ImageBitmap>(120)
    private val gate = Semaphore(4)

    /** A copy of the picture no larger than [side] pixels on its long edge, or `null` if it cannot be read. */
    suspend fun thumbnail(version: AssetVersion, side: Int, api: EmbelWebApi): ImageBitmap? {
        val key = "${version.versionId}-$side"
        thumbnails.get(key)?.let { return it }
        return gate.withPermit {
            thumbnails.get(key)?.let { return@withPermit it }
            val data = try {
                api.file(version)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                return@withPermit null
            }
            val image = withContext(Dispatchers.Default) { decode(data, side) } ?: return@withPermit null
            thumbnails.put(key, image)
            image
        }
    }

    private fun decode(data: ByteArray, side: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(data, 0, data.size, options)?.asImageBitmap()
    }
}

/**
 * A stored picture, read when it comes on screen. A file that is not a picture, or cannot be read,
 * says so instead of showing a blank.
 */
@Composable
fun AssetPicture(version: AssetVersion?, side: Int, modifier: Modifier = Modifier) {
    var image by remember(version?.versionId) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(version?.versionId) { mutableStateOf(false) }
    LaunchedEffect(version?.versionId, side) {
        val api = Embel.backend?.webApi
        if (version == null || !version.canPreview || api == null) return@LaunchedEffect
        val loaded = LibraryImages.thumbnail(version, side, api)
        image = loaded
        failed = loaded == null
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val loaded = image
        when {
            loaded != null -> Image(loaded, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            version != null && version.canPreview && !failed ->
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Palette.textMuted)
            else -> {
                val unavailable = failed || version?.canRead == false
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                    Icon(
                        if (unavailable) Icons.Outlined.ReportProblem else Icons.Outlined.Description,
                        contentDescription = null,
                        tint = Palette.textMuted,
                    )
                    Text(
                        if (unavailable) "Preview unavailable" else version?.formatName ?: "No file",
                        style = Type.caption,
                        color = Palette.textMuted,
                    )
                }
            }
        }
    }
}
