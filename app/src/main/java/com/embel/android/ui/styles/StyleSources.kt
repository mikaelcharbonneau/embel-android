package com.embel.android.ui.styles

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.embel.android.data.LibraryBrand
import com.embel.android.data.LibraryEntry
import com.embel.android.data.LibraryTab
import com.embel.android.data.StockPhoto
import com.embel.android.data.StyleLimits
import com.embel.android.data.WebApiError
import com.embel.android.ui.Embel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.SearchField
import com.embel.android.ui.components.Working
import com.embel.android.ui.library.AssetPicture
import com.embel.android.ui.library.LibraryModel
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

enum class StyleSourceTab(val title: String) { Stock("Stock"), Library("Library"), Upload("Upload") }

/** Where moodboard pictures come from: Stock (Unsplash), the Library, or the device. */
@Composable
fun StyleSources(model: StyleStudioModel, tab: StyleSourceTab, onTab: (StyleSourceTab) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        // A segmented control with Embel's square corners.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(Space.s4)
                .border(Size.border, Palette.border, EmbelShapes.control)
                .clip(EmbelShapes.control),
        ) {
            StyleSourceTab.entries.forEach { option ->
                val chosen = option == tab
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .background(if (chosen) Palette.accent else Palette.bgPaper)
                        .clickable(role = Role.Tab) { onTab(option) }
                        .semantics { selected = chosen },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(option.title, style = Type.label, color = if (chosen) Palette.onAccent else Palette.text)
                }
            }
        }
        when (tab) {
            StyleSourceTab.Stock -> StockSource(model)
            StyleSourceTab.Library -> LibrarySource(model)
            StyleSourceTab.Upload -> UploadSource(model)
        }
    }
}

/** A tile in a source grid: the picture, and a mark when it is on the board already. */
@Composable
private fun SourceTile(onBoard: Boolean, busy: Boolean = false, picture: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(EmbelShapes.inset).background(Palette.bgSunken)) {
        picture()
        if (busy) {
            Box(Modifier.align(Alignment.TopEnd).padding(Space.s1).background(Palette.bgPaper, EmbelShapes.inset).padding(Space.s1)) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Palette.textMuted)
            }
        } else if (onBoard) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(Space.s1).size(22.dp).background(Palette.accent, EmbelShapes.control),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Check, contentDescription = null, tint = Palette.onAccent, modifier = Modifier.size(14.dp))
            }
        }
    }
}

private val sourceColumns = GridCells.Adaptive(96.dp)

// Stock

private val categories = listOf("All", "Interiors", "Nature", "Landscapes", "Objects", "Ceramics", "Textures", "Architecture", "Type", "Print")
private val orientations = listOf(null to "Any", "landscape" to "Landscape", "portrait" to "Portrait", "squarish" to "Square")
private val colourFilters = listOf(
    null to "Any", "black_and_white" to "Black and white", "black" to "Black", "white" to "White", "yellow" to "Yellow",
    "orange" to "Orange", "red" to "Red", "purple" to "Purple", "magenta" to "Magenta", "green" to "Green",
    "teal" to "Teal", "blue" to "Blue",
)

/**
 * Stock searches kept for an hour while the app runs, as the web screen keeps them: switching tabs
 * or reopening the screen doesn't search Unsplash again (the key allows a limited number an hour).
 */
private object StockSearchCache {
    private val entries = HashMap<String, Pair<List<StockPhoto>, Long>>()
    private const val LIFETIME_MILLIS = 3_600_000L

    fun key(query: String, orientation: String?, colour: String?) = "${query.lowercase()}|${orientation.orEmpty()}|${colour.orEmpty()}"

    fun photos(key: String): List<StockPhoto>? {
        val (photos, at) = entries[key] ?: return null
        if (System.currentTimeMillis() - at >= LIFETIME_MILLIS) {
            entries.remove(key)
            return null
        }
        return photos
    }

    fun keep(photos: List<StockPhoto>, key: String) {
        entries[key] = photos to System.currentTimeMillis()
    }
}

private enum class StockFailure { SignedOut, Unavailable, Busy, Failed }

/**
 * Unsplash photos, searched through Embel's route. Typing waits a moment before searching: the key
 * allows a limited number of searches an hour.
 */
@Composable
private fun StockSource(model: StyleStudioModel) {
    var search by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("All") }
    var orientation by remember { mutableStateOf<String?>(null) }
    var colour by remember { mutableStateOf<String?>(null) }
    var illustrations by remember { mutableStateOf<Boolean?>(null) }
    var photos by remember { mutableStateOf<List<StockPhoto>>(emptyList()) }
    var failure by remember { mutableStateOf<StockFailure?>(null) }
    var loading by remember { mutableStateOf(true) }
    var attempt by remember { mutableIntStateOf(0) }
    var filtersOpen by remember { mutableStateOf(false) }

    // The search box wins; otherwise the category, and "All" searches broadly (Unsplash needs words).
    val text = search.trim()
    val base = text.ifEmpty { if (category == "All") "aesthetic" else category.lowercase() }
    val query = if (illustrations == true) "$base illustration" else base
    val filtered = orientation != null || colour != null || illustrations != null

    LaunchedEffect(query, orientation, colour, attempt) {
        loading = true
        val key = StockSearchCache.key(query, orientation, colour)
        val cached = StockSearchCache.photos(key)
        if (cached != null) {
            photos = cached
            failure = null
            loading = false
            return@LaunchedEffect
        }
        delay(450)
        val api = Embel.backend?.webApi ?: return@LaunchedEffect
        try {
            val result = api.searchStock(query, orientation, colour)
            StockSearchCache.keep(result.photos, key)
            photos = result.photos
            failure = null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            photos = emptyList()
            failure = when (error) {
                WebApiError.SignedOut -> StockFailure.SignedOut
                WebApiError.Unavailable -> StockFailure.Unavailable
                WebApiError.TooManyRequests, WebApiError.DailyLimit -> StockFailure.Busy
                else -> StockFailure.Failed
            }
        }
        loading = false
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        Row(Modifier.padding(horizontal = Space.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            SearchField(search, { search = it }, "Search stock photos", Modifier.weight(1f))
            Box {
                Box(
                    Modifier
                        .size(Size.control)
                        .background(if (filtered) Palette.accent else Palette.bgPaper, EmbelShapes.control)
                        .border(Size.border, Palette.border, EmbelShapes.control)
                        .clickable(role = Role.Button) { filtersOpen = true }
                        .semantics { contentDescription = if (filtered) "Filters, on" else "Filters" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = null, tint = if (filtered) Palette.onAccent else Palette.text)
                }
                DropdownMenu(expanded = filtersOpen, onDismissRequest = { filtersOpen = false }, containerColor = Palette.bgPaper) {
                    MenuHeader("Orientation")
                    orientations.forEach { (value, label) -> MenuChoice(label, orientation == value) { orientation = value } }
                    HorizontalDivider(color = Palette.border)
                    MenuHeader("Colour")
                    colourFilters.forEach { (value, label) -> MenuChoice(label, colour == value) { colour = value } }
                    HorizontalDivider(color = Palette.border)
                    MenuHeader("Kind")
                    MenuChoice("Any", illustrations == null) { illustrations = null }
                    MenuChoice("Photos", illustrations == false) { illustrations = false }
                    MenuChoice("Illustrations", illustrations == true) { illustrations = true }
                    if (filtered) {
                        HorizontalDivider(color = Palette.border)
                        DropdownMenuItem(text = { Text("Clear filters") }, onClick = {
                            orientation = null
                            colour = null
                            illustrations = null
                            filtersOpen = false
                        })
                    }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.s4), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            categories.forEach { name ->
                val chosen = name == category
                Box(
                    Modifier
                        .heightIn(min = 32.dp)
                        .background(if (chosen) Palette.accent else Palette.bgPaper, EmbelShapes.control)
                        .border(Size.border, if (chosen) Palette.accent else Palette.border, EmbelShapes.control)
                        .clickable(role = Role.Button) { category = name }
                        .semantics { selected = chosen }
                        .padding(horizontal = Space.s3),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(name, style = Type.small, color = if (chosen) Palette.onAccent else Palette.text)
                }
            }
        }
        val onBoard = model.keysOnBoard
        LazyVerticalGrid(
            columns = sourceColumns,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = Space.s4, end = Space.s4, bottom = Space.s4),
            horizontalArrangement = Arrangement.spacedBy(Space.s2),
            verticalArrangement = Arrangement.spacedBy(Space.s3),
        ) {
            val wide: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> androidx.compose.foundation.lazy.grid.GridItemSpan) = { GridItemSpan(maxLineSpan) }
            val problem = failure
            when {
                problem != null -> item(span = wide) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                        when (problem) {
                            StockFailure.SignedOut -> Text("Sign in to search stock photos from Unsplash.", style = Type.small, color = Palette.textMuted)
                            StockFailure.Unavailable -> Text("Stock photos aren’t available right now.", style = Type.small, color = Palette.text)
                            StockFailure.Busy, StockFailure.Failed -> {
                                EmbelErrorMessage(
                                    if (problem == StockFailure.Busy) "Stock photos are busy right now. Try again in a few minutes." else "Stock photos couldn’t load.",
                                )
                                EmbelButton("Try again", onClick = { attempt += 1 }, variant = ButtonVariant.Secondary, fill = false)
                            }
                        }
                    }
                }
                loading && photos.isEmpty() -> item(span = wide) {
                    Box(Modifier.fillMaxWidth().padding(top = Space.s6), contentAlignment = Alignment.Center) { Working("Loading images…") }
                }
                photos.isEmpty() -> item(span = wide) {
                    Text("No images match that search.", style = Type.small, color = Palette.textMuted)
                }
                else -> {
                    item(span = wide) { Text("Tap an image to add it to the board.", style = Type.small, color = Palette.textMuted) }
                    // Pictures only, as on the web app: the credit shows under the photo once it is
                    // on the board and selected (there is no hover on a touch screen).
                    items(photos, key = { it.id }) { photo ->
                        val there = "stock:${photo.id}" in onBoard
                        Box(
                            Modifier
                                .clickable(role = Role.Button) { model.addStock(photo) }
                                .semantics {
                                    contentDescription = "${if (there) "On the board" else "Add to board"}: ${photo.label}, photo by ${photo.photographerName} on Unsplash"
                                },
                        ) {
                            SourceTile(onBoard = there) {
                                StyleImage(BoardPreview.Remote(photo.thumbUrl), Modifier.fillMaxSize(), colour = photo.colour)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuHeader(text: String) {
    Text(text, style = Type.caption, color = Palette.textMuted, modifier = Modifier.padding(horizontal = Space.s4, vertical = Space.s1))
}

@Composable
private fun MenuChoice(text: String, chosen: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = Type.body) },
        onClick = onClick,
        trailingIcon = if (chosen) ({ Icon(Icons.Outlined.Check, contentDescription = "Chosen", tint = Palette.text) }) else null,
    )
}

// Library

/** Pictures made in the person's brands. Tapping one copies it onto the board. */
@Composable
private fun LibrarySource(model: StyleStudioModel) {
    val library = remember { LibraryModel() }
    val api = Embel.backend?.webApi
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    /** Pictures being read from the Library, by entry. */
    val adding = remember { mutableStateListOf<String>() }
    var failed by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { library.show(api, tab = LibraryTab.EverythingMade) }

    val pictures = library.items.filter { it.displayedVersion?.canPreview == true }
    val all = LibraryBrand.group(pictures, numbered = !library.hasMore, names = emptyMap()).flatMap { brand -> brand.sections.flatMap { it.second } }
    val needle = search.trim()
    val entries = if (needle.isEmpty()) all else all.filter { it.name.contains(needle, ignoreCase = true) || it.brandName.contains(needle, ignoreCase = true) }

    fun add(entry: LibraryEntry) {
        val version = entry.item.displayedVersion ?: return
        if (api == null || entry.id in adding) return
        val key = "library:${version.versionId.lowercase()}"
        if (key in model.keysOnBoard) {
            model.addLibrary(version.versionId, entry.name, ByteArray(0))
            return
        }
        adding += entry.id
        failed = null
        scope.launch {
            try {
                val data = api.file(version)
                model.addLibrary(version.versionId, entry.name, data)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                failed = "${entry.name} of ${entry.brandName} couldn’t be added. Try again."
            } finally {
                adding -= entry.id
            }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        SearchField(search, { search = it }, "Search your Library", Modifier.padding(horizontal = Space.s4))
        val onBoard = model.keysOnBoard
        LazyVerticalGrid(
            columns = sourceColumns,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = Space.s4, end = Space.s4, bottom = Space.s4),
            horizontalArrangement = Arrangement.spacedBy(Space.s2),
            verticalArrangement = Arrangement.spacedBy(Space.s3),
        ) {
            failed?.let { message -> item(span = { GridItemSpan(maxLineSpan) }) { EmbelErrorMessage(message) } }
            when (library.status) {
                LibraryModel.Status.Loading -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(top = Space.s6), contentAlignment = Alignment.Center) { Working("Loading your library…") }
                }
                LibraryModel.Status.Failed -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                        EmbelErrorMessage("Your library couldn’t be loaded. Check your connection, then try again.")
                        EmbelButton("Try again", onClick = { scope.launch { library.reload(api) } }, variant = ButtonVariant.Secondary, fill = false)
                    }
                }
                LibraryModel.Status.Loaded -> {
                    if (entries.isEmpty() && !library.hasMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "No pictures in your Library yet. Logo concepts, direction boards and brand images you make appear here.",
                                style = Type.small,
                                color = Palette.textMuted,
                            )
                        }
                    }
                    items(entries, key = { it.id }) { entry ->
                        val version = entry.item.displayedVersion
                        val there = "library:${version?.versionId?.lowercase().orEmpty()}" in onBoard
                        Column(
                            Modifier
                                .clickable(enabled = entry.id !in adding, role = Role.Button) { add(entry) }
                                .semantics(mergeDescendants = true) {
                                    contentDescription = "${if (there) "On the board" else "Add to board"}: ${entry.name}, ${entry.brandName}"
                                },
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            SourceTile(onBoard = there, busy = entry.id in adding) { AssetPicture(version, side = 320) }
                            Text(entry.name, style = Type.caption, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(entry.brandName, style = Type.caption, color = Palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (library.hasMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmbelButton(
                                if (library.loadingMore) "Loading…" else "Load more",
                                onClick = { scope.launch { library.loadMore(api) } },
                                variant = ButtonVariant.Secondary,
                                enabled = !library.loadingMore,
                            )
                        }
                    }
                }
            }
        }
    }
}

// Upload

/** A picture from the device, ready to send. */
private class Upload(val key: String, val data: ByteArray, val mimeType: String, val name: String, val width: Int, val height: Int)

/**
 * Pictures from the device: the photo picker or Files. PNG, JPEG or WebP, at most 10 MB each;
 * larger or other pictures are redrawn as JPEG to fit.
 */
@Composable
private fun UploadSource(model: StyleStudioModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uploads = remember { mutableStateListOf<Upload>() }
    var reading by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val room = maxOf(0, StyleLimits.MAX_IMAGES - model.board.size)

    fun add(upload: Upload) = model.addUpload(upload.key, upload.data, upload.mimeType, upload.name, upload.width, upload.height)

    fun read(uris: List<Uri>) {
        if (uris.isEmpty()) return
        reading = true
        scope.launch {
            var skipped = 0
            uris.take(maxOf(1, room)).forEachIndexed { index, uri ->
                val upload = withContext(Dispatchers.IO) { prepare(context, uri, "Photo ${uploads.size + index + 1}") }
                if (upload == null) {
                    skipped += 1
                } else {
                    uploads.add(0, upload)
                    add(upload)
                }
            }
            skipped += maxOf(0, uris.size - maxOf(1, room))
            problem = if (skipped == 0) null else
                "${if (skipped == 1) "1 file wasn’t" else "$skipped files weren’t"} added. Use PNG, JPEG or WebP pictures; the board holds ${StyleLimits.MAX_IMAGES} images."
            reading = false
        }
    }

    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(StyleLimits.MAX_IMAGES)) { read(it) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { read(it) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Text("Photos, posters, packaging, anything with a look you like. PNG, JPEG or WebP.", style = Type.small, color = Palette.textMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                EmbelButton(
                    "Photos",
                    onClick = { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    icon = Icons.Outlined.PhotoLibrary,
                    enabled = room > 0 && !reading,
                    fill = false,
                )
                EmbelButton(
                    "Files",
                    onClick = { files.launch(arrayOf("image/png", "image/jpeg", "image/webp", "image/*")) },
                    icon = Icons.Outlined.Folder,
                    variant = ButtonVariant.Secondary,
                    enabled = room > 0 && !reading,
                    fill = false,
                )
            }
            if (reading) Working("Reading pictures…")
            problem?.let { EmbelErrorMessage(it) }
        }
        if (uploads.isNotEmpty()) {
            val onBoard = model.keysOnBoard
            LazyVerticalGrid(
                columns = sourceColumns,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(Space.s4),
                horizontalArrangement = Arrangement.spacedBy(Space.s2),
                verticalArrangement = Arrangement.spacedBy(Space.s3),
            ) {
                items(uploads.toList(), key = { it.key }) { upload ->
                    val there = upload.key in onBoard
                    Box(
                        Modifier
                            .clickable(role = Role.Button) { add(upload) }
                            .semantics { contentDescription = "${if (there) "On the board" else "Add to board"}: ${upload.name}" },
                    ) {
                        SourceTile(onBoard = there) {
                            StyleImage(BoardPreview.Local(upload.key, upload.data), Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}

/**
 * A PNG, JPEG or WebP within the limit is sent as it is; anything else is redrawn as JPEG on
 * white, at most 2048 pixels on its long side (the size the board keeps).
 */
private fun prepare(context: Context, uri: Uri, fallbackName: String): Upload? {
    return try {
        readUpload(context, uri, fallbackName)
    } catch (_: Exception) {
        null
    }
}

private fun readUpload(context: Context, uri: Uri, fallbackName: String): Upload? {
    val resolver = context.contentResolver
    val data = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    val (width, height) = StyleImages.size(data) ?: return null
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0)?.substringBeforeLast('.')?.trim()?.ifEmpty { null } else null
    } ?: fallbackName
    val key = "upload:${UUID.randomUUID().toString().lowercase()}"
    val mime = resolver.getType(uri)?.lowercase()
    if (mime != null && mime in setOf("image/png", "image/jpeg", "image/webp") && data.size <= StyleLimits.UPLOAD_MAX_BYTES) {
        return Upload(key, data, mime, name, width, height)
    }
    var sample = 1
    while (maxOf(width, height) / (sample * 2) >= 2048) sample *= 2
    val decoded = BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    val scale = minOf(1f, 2048f / maxOf(decoded.width, decoded.height))
    val targetWidth = maxOf(1, (decoded.width * scale).toInt())
    val targetHeight = maxOf(1, (decoded.height * scale).toInt())
    val redrawn = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
    Canvas(redrawn).apply {
        drawColor(android.graphics.Color.WHITE)
        drawBitmap(decoded, null, Rect(0, 0, targetWidth, targetHeight), null)
    }
    val jpeg = ByteArrayOutputStream().use { out ->
        redrawn.compress(Bitmap.CompressFormat.JPEG, 88, out)
        out.toByteArray()
    }
    return if (jpeg.size > StyleLimits.UPLOAD_MAX_BYTES) null else Upload(key, jpeg, "image/jpeg", name, targetWidth, targetHeight)
}
