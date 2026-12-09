package com.embel.android.ui.library

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.embel.android.data.AssetVersion
import com.embel.android.data.LibraryBrand
import com.embel.android.data.LibraryEntry
import com.embel.android.data.LibraryTab
import com.embel.android.data.Timestamps
import com.embel.android.data.WebApiError
import com.embel.android.ui.Embel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelEmptyState
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.components.PageLoading
import com.embel.android.ui.components.PageTitle
import com.embel.android.ui.components.SearchField
import com.embel.android.ui.shell.ShellModel
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The Library: every file Embel has made for the workspace's brands, grouped by brand and by the
 * journey's sections, in the web app's two views. On a wide screen the chosen file opens beside
 * the list; on a narrow one it opens over it.
 */
@Composable
fun LibraryScreen(shell: ShellModel, menuButton: @Composable () -> Unit) {
    val model = shell.library
    val api = Embel.backend?.webApi
    var search by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<LibraryEntry?>(null) }

    LaunchedEffect(Unit) { model.loadOnce(api) }

    // The names the Projects list shows, so a brand reads the same in both places.
    val names = shell.brands.brands.associate { it.id.lowercase() to it.name }
    val needle = search.trim()
    // Numbers are real only when every file of every brand is loaded and none is filtered out.
    val grouped = LibraryBrand.group(model.items, numbered = !model.hasMore && model.format == null, names = names)
    val brands = if (needle.isEmpty()) grouped else grouped.mapNotNull { brand ->
        val sections = brand.sections
            .map { (section, entries) ->
                section to entries.filter { it.name.contains(needle, ignoreCase = true) || it.brandName.contains(needle, ignoreCase = true) }
            }
            .filter { it.second.isNotEmpty() }
        if (sections.isEmpty()) null else brand.copy(sections = sections)
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.bgCanvas)) {
        val wide = maxWidth >= 720.dp && model.status == LibraryModel.Status.Loaded && model.items.isNotEmpty()
        val detailWidth = minOf(maxWidth * 0.45f, 520.dp)
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.s1), verticalAlignment = Alignment.CenterVertically) {
                    menuButton()
                    Box(Modifier.weight(1f))
                    FilterMenu(shell)
                }
                PageTitle("Library", Modifier.padding(horizontal = Space.s4))
                if (model.status == LibraryModel.Status.Loaded && model.items.isNotEmpty()) {
                    SearchField(search, { search = it }, "Search your library", Modifier.padding(horizontal = Space.s4, vertical = Space.s2))
                }
                Box(Modifier.weight(1f)) {
                    Content(shell, brands, needle, selected?.id.takeIf { wide }, onClearSearch = { search = "" }) { entry -> selected = entry }
                }
            }
            if (wide) {
                VerticalDivider(color = Palette.border)
                Box(Modifier.width(detailWidth).fillMaxHeight()) {
                    val entry = selected
                    if (entry != null) {
                        AssetDetail(entry, onClose = null)
                    } else {
                        EmbelEmptyState(Icons.Outlined.Image, "Choose a file", "Pick a file from the list to see it here.")
                    }
                }
            }
        }
        if (!wide) {
            selected?.let { entry ->
                BackHandler { selected = null }
                Box(Modifier.fillMaxSize().background(Palette.bgCanvas)) {
                    AssetDetail(entry, onClose = { selected = null })
                }
            }
        }
    }

}

@Composable
private fun Content(
    shell: ShellModel,
    brands: List<LibraryBrand>,
    needle: String,
    selectedId: String?,
    onClearSearch: () -> Unit,
    onOpen: (LibraryEntry) -> Unit,
) {
    val model = shell.library
    val api = Embel.backend?.webApi
    val scope = rememberCoroutineScope()
    when {
        model.status == LibraryModel.Status.Loading -> PageLoading("Loading your library")
        model.status == LibraryModel.Status.Failed -> EmbelEmptyState(
            Icons.Outlined.ReportProblem,
            "Your library couldn’t be loaded",
            "Your files are saved. Check your connection, then try again.",
        ) { EmbelButton("Try again", onClick = { scope.launch { model.reload(api) } }, variant = ButtonVariant.Secondary, fill = false) }
        model.items.isEmpty() && model.filtered -> EmbelEmptyState(
            Icons.Outlined.Tune,
            "No files match these filters",
            "${model.tab.title}, with the project or file type you chose.",
        ) {
            EmbelButton(
                "Clear filters",
                onClick = { scope.launch { model.show(api, projectId = null, format = null) } },
                variant = ButtonVariant.Secondary,
                fill = false,
            )
        }
        model.items.isEmpty() && model.tab == LibraryTab.InYourBrands -> EmbelEmptyState(
            Icons.Outlined.PhotoLibrary,
            "Nothing in your brands yet",
            "Files you choose, like or save appear here.",
        ) {
            EmbelButton(
                "See everything made",
                onClick = { scope.launch { model.show(api, tab = LibraryTab.EverythingMade) } },
                variant = ButtonVariant.Secondary,
                fill = false,
            )
        }
        model.items.isEmpty() -> EmbelEmptyState(
            Icons.Outlined.PhotoLibrary,
            "Your library is empty",
            "Logos, images and files from your brands are kept here. Start a brand to fill it.",
        ) { EmbelButton("New brand", onClick = shell::newBrand, fill = false) }
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Space.s4, end = Space.s4, top = Space.s2, bottom = Space.s8),
            horizontalArrangement = Arrangement.spacedBy(Space.s3),
            verticalArrangement = Arrangement.spacedBy(Space.s3),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(model.tab.title, style = Type.small, color = Palette.textMuted)
            }
            if (brands.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        Modifier.fillMaxWidth().padding(top = Space.s8),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Space.s3),
                    ) {
                        Text("No files match “$needle”", style = Type.titleSmall, color = Palette.text)
                        EmbelButton("Clear search", onClick = onClearSearch, variant = ButtonVariant.Secondary, fill = false)
                    }
                }
            }
            brands.forEach { brand ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "brand-${brand.id}") {
                    Text(
                        brand.name,
                        style = Type.titleMedium,
                        color = Palette.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = Space.s5).semantics { heading() },
                    )
                }
                brand.sections.forEach { (section, entries) ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "section-${brand.id}-${section.name}") {
                        Text(section.title, style = Type.small, color = Palette.textMuted)
                    }
                    items(entries, key = { it.id }) { entry ->
                        AssetTile(entry, selected = entry.id == selectedId, onClick = { onOpen(entry) })
                    }
                }
            }
            if (model.hasMore) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    // The next page is read when the end of the list comes on screen; after a failure it waits for a tap.
                    if (model.loadMoreFailed) {
                        EmbelButton("Couldn’t load more. Try again", onClick = { scope.launch { model.loadMore(api) } }, variant = ButtonVariant.Secondary)
                    } else {
                        Box(Modifier.fillMaxWidth().heightIn(min = Size.control), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Palette.textMuted)
                        }
                        LaunchedEffect(model.items.size) { model.loadMore(api) }
                    }
                }
            }
        }
    }
}

/** Show (the two views), Project and File type, as on the web. */
@Composable
private fun FilterMenu(shell: ShellModel) {
    val model = shell.library
    val api = Embel.backend?.webApi
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(Icons.Outlined.FilterList, if (model.filtered) "Filter, on" else "Filter", onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Palette.bgPaper) {
            MenuHeader("Show")
            LibraryTab.entries.forEach { tab ->
                Choice(tab.title, model.tab == tab) { open = false; scope.launch { model.show(api, tab = tab) } }
            }
            HorizontalDivider(color = Palette.border)
            MenuHeader("Project")
            Choice("All projects", model.projectId == null) { open = false; scope.launch { model.show(api, projectId = null) } }
            shell.brands.brands.forEach { brand ->
                val title = if (brand.name == "Untitled brand") brand.idea ?: brand.name else brand.name
                Choice(title, model.projectId == brand.id) { open = false; scope.launch { model.show(api, projectId = brand.id) } }
            }
            HorizontalDivider(color = Palette.border)
            MenuHeader("File type")
            Choice("All formats", model.format == null) { open = false; scope.launch { model.show(api, format = null) } }
            LibraryModel.formats.forEach { format ->
                Choice(if (format == "other") "Other files" else format.uppercase(), model.format == format) {
                    open = false
                    scope.launch { model.show(api, format = format) }
                }
            }
        }
    }
}

@Composable
private fun MenuHeader(text: String) {
    Text(text, style = Type.small, color = Palette.textMuted, modifier = Modifier.padding(horizontal = Space.s4, vertical = Space.s2))
}

@Composable
private fun Choice(text: String, chosen: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = if (chosen) {
            { Icon(Icons.Outlined.Check, contentDescription = "Chosen") }
        } else null,
        onClick = onClick,
        modifier = Modifier.widthIn(min = 200.dp),
    )
}

/** A file in the grid: its picture, its name, and whether it is in use in its brand. */
@Composable
private fun AssetTile(entry: LibraryEntry, selected: Boolean, onClick: () -> Unit) {
    val version = entry.item.displayedVersion
    val detail = when {
        version == null || !version.canRead -> "Unavailable"
        entry.item.chosen -> "Chosen · ${version.formatName}"
        else -> version.formatName
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(Palette.bgPaper, EmbelShapes.card)
            .border(Size.border, if (selected) Palette.borderSelected else Palette.border, EmbelShapes.card)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { this.selected = selected },
    ) {
        // Inset, so a mark drawn to its edges doesn't touch the tile's.
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Palette.bgSunken, EmbelShapes.card).padding(Space.s4)) {
            AssetPicture(version, side = 480)
        }
        Column(Modifier.padding(Space.s3)) {
            Text(entry.name, style = Type.label, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = Type.caption, color = Palette.textMuted)
        }
    }
}

/** One file: its picture at full size, what it is, and a way to save or share it. */
@Composable
fun AssetDetail(entry: LibraryEntry, onClose: (() -> Unit)?) {
    val version = entry.item.displayedVersion
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preparing by remember(entry.id) { mutableStateOf(false) }
    var error by remember(entry.id) { mutableStateOf<String?>(null) }

    fun share(version: AssetVersion) {
        val api = Embel.backend?.webApi ?: return
        if (preparing) return
        preparing = true
        error = null
        scope.launch {
            try {
                val data = api.file(version)
                val file = withContext(Dispatchers.IO) { writeShared(context, entry, version, data) }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = version.previewMime.ifEmpty { "application/octet-stream" }
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(file.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Save or share"))
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: WebApiError) {
                error = failure.text
            } catch (_: Exception) {
                error = "The file couldn’t be saved on this device. Free some space and try again."
            } finally {
                preparing = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Palette.bgCanvas)) {
        if (onClose != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.s1), verticalAlignment = Alignment.CenterVertically) {
                IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onClick = onClose)
                Text(entry.name, style = Type.titleSmall, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(Space.s6),
            verticalArrangement = Arrangement.spacedBy(Space.s5),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 520.dp)
                    .aspectRatio(1f, matchHeightConstraintsFirst = true)
                    .background(Palette.bgSunken, EmbelShapes.card),
            ) {
                AssetPicture(version, side = 2048)
            }
            Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                Text(entry.name, style = Type.titleLarge, color = Palette.text, modifier = Modifier.semantics { heading() })
                Text(entry.brandName, style = Type.body, color = Palette.textMuted)
            }
            Column {
                entry.section.step?.let { Fact("Made in", it) }
                Timestamps.parse(version?.createdAt ?: entry.item.createdAt)?.let { made ->
                    Fact("Made on", DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(made.atZone(ZoneId.systemDefault())))
                }
                version?.let { Fact("File type", it.formatName) }
                if (entry.item.chosen) Fact("Status", "Chosen for this brand")
            }
        }
        // Always in reach, whatever the picture's height.
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.s6, vertical = Space.s3),
            verticalArrangement = Arrangement.spacedBy(Space.s2),
        ) {
            error?.let { EmbelErrorMessage(it) }
            if (version != null && version.canRead) {
                EmbelButton(
                    if (preparing) "Getting the file…" else "Save or share",
                    onClick = { share(version) },
                    busy = preparing,
                    icon = Icons.Outlined.Share,
                )
            } else {
                Text("This file isn’t available to download.", style = Type.small, color = Palette.textMuted)
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 36.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Text(label, style = Type.small, color = Palette.textMuted, modifier = Modifier.width(96.dp))
        Text(value, style = Type.body, color = Palette.text)
    }
}

/** Writes the checked bytes to a private cache file named for people, for the share sheet. */
private fun writeShared(context: Context, entry: LibraryEntry, version: AssetVersion, data: ByteArray): File {
    val name = "${entry.brandName} ${entry.name}".map { if (it in "/\\:?%*|\"<>" || it.isISOControl()) ' ' else it }.joinToString("").trim()
    val folder = File(context.cacheDir, "shared/${version.versionId}").apply { mkdirs() }
    return File(folder, "${name.ifEmpty { "Embel file" }}.${version.fileExtension}").apply { writeBytes(data) }
}
