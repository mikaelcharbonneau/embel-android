package com.embel.android.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.embel.android.data.AttachedPicture
import com.embel.android.data.LibraryBrand
import com.embel.android.data.LibraryEntry
import com.embel.android.data.LibraryTab
import com.embel.android.ui.Embel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelEmptyState
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.Haptic
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.components.PageLoading
import com.embel.android.ui.components.rememberHaptics
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Choosing pictures from the Library to attach to a prompt or a reply, as the web app's "Add from
 * your Library" does. It lists the pictures made in the person's brands, newest brand first.
 * Tapping a picture ticks it; Add reads the ticked ones and hands them back as attached pictures.
 * It covers the whole window, as dialogs do on the web.
 */
@Composable
fun LibraryPicker(
    /** How many more pictures fit in the box. */
    room: Int,
    /** Library files already in the box: not offered again. */
    held: Set<String>,
    /** File names already in the box, so a new picture never shares one. */
    heldNames: Set<String>,
    names: Map<String, String>,
    onAdd: (List<AttachedPicture>) -> Unit,
    onDismiss: () -> Unit,
) {
    val model = remember { LibraryModel() }
    val api = Embel.backend?.webApi
    val scope = rememberCoroutineScope()
    val chosen = remember { mutableStateListOf<String>() }
    val haptics = rememberHaptics()
    var adding by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { model.show(api, tab = LibraryTab.EverythingMade) }

    // Only pictures can be attached; other files are left out. Numbered as the Library numbers them.
    val brands = LibraryBrand.group(
        model.items.filter { it.displayedVersion?.canPreview == true && it.id !in held },
        numbered = !model.hasMore,
        names = names,
    )
    val entries = brands.flatMap { brand -> brand.sections.flatMap { it.second } }

    /** Reads the ticked pictures, in the order they were ticked, and hands them on. */
    fun add() {
        if (api == null || adding) return
        val picked = chosen.mapNotNull { id -> entries.firstOrNull { it.id == id } }
        if (picked.isEmpty()) return
        adding = true
        error = null
        scope.launch {
            val pictures = mutableListOf<AttachedPicture>()
            val taken = heldNames.toMutableSet()
            try {
                for (entry in picked) {
                    val version = entry.item.displayedVersion ?: continue
                    try {
                        val data = api.file(version)
                        val picture = AttachedPicture.make(entry, data, version.previewMime, taken)
                        taken += picture.name
                        pictures += picture
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (_: Exception) {
                        error = "${entry.name} of ${entry.brandName} couldn’t be added. Untick it or try again."
                        return@launch
                    }
                }
                onAdd(pictures)
                onDismiss()
            } finally {
                adding = false
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!adding) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(Modifier.fillMaxSize().background(Palette.bgCanvas).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.s1), verticalAlignment = Alignment.CenterVertically) {
                IconAction(Icons.Outlined.Close, "Cancel", onClick = onDismiss, enabled = !adding)
                Text("Add from your Library", style = Type.titleSmall, color = Palette.text, modifier = Modifier.weight(1f))
                EmbelButton(
                    if (chosen.isEmpty()) "Add" else "Add ${chosen.size}",
                    onClick = ::add,
                    enabled = chosen.isNotEmpty(),
                    busy = adding,
                    fill = false,
                    modifier = Modifier.padding(end = Space.s3),
                )
            }
            HorizontalDivider(color = Palette.border)
            when (model.status) {
                LibraryModel.Status.Loading -> PageLoading("Loading your library")
                LibraryModel.Status.Failed -> EmbelEmptyState(
                    Icons.Outlined.ReportProblem,
                    "Your library couldn’t be loaded",
                    "Your files are saved. Check your connection, then try again.",
                ) { EmbelButton("Try again", onClick = { scope.launch { model.reload(api) } }, variant = ButtonVariant.Secondary, fill = false) }
                LibraryModel.Status.Loaded -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(120.dp),
                    contentPadding = PaddingValues(Space.s4),
                    horizontalArrangement = Arrangement.spacedBy(Space.s3),
                    verticalArrangement = Arrangement.spacedBy(Space.s3),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                            Text(
                                if (room == 1) "Choose 1 picture made in your brands." else "Choose up to $room pictures made in your brands.",
                                style = Type.small,
                                color = Palette.textMuted,
                            )
                            error?.let { EmbelErrorMessage(it) }
                        }
                    }
                    if (entries.isEmpty() && !model.hasMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmbelEmptyState(
                                Icons.Outlined.PhotoLibrary,
                                "No pictures to add yet",
                                "Logo concepts, direction boards and brand images you make will appear here.",
                            )
                        }
                    }
                    brands.forEach { brand ->
                        item(span = { GridItemSpan(maxLineSpan) }, key = "brand-${brand.id}") {
                            Text(brand.name, style = Type.label, color = Palette.text, modifier = Modifier.padding(top = Space.s3))
                        }
                        items(brand.sections.flatMap { it.second }, key = { it.id }) { entry ->
                            val selected = entry.id in chosen
                            Tile(
                                entry = entry,
                                selected = selected,
                                enabled = !adding && (selected || chosen.size < room),
                                onClick = {
                                    haptics.play(Haptic.Selection)
                                    if (selected) chosen.remove(entry.id) else chosen.add(entry.id)
                                },
                            )
                        }
                    }
                    if (model.hasMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmbelButton(
                                if (model.loadingMore) "Loading…" else "Load more",
                                onClick = { scope.launch { model.loadMore(api) } },
                                variant = ButtonVariant.Secondary,
                                enabled = !model.loadingMore && !adding,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(entry: LibraryEntry, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled || selected) 1f else 0.5f)
            .background(Palette.bgPaper, EmbelShapes.card)
            .border(if (selected) Size.border * 2 else Size.border, if (selected) Palette.borderSelected else Palette.border, EmbelShapes.card)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "${entry.name}, ${entry.brandName}"
                this.selected = selected
            },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Palette.bgSunken, EmbelShapes.card)) {
            AssetPicture(entry.item.displayedVersion, side = 320)
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(Space.s2).size(24.dp).background(Palette.accent, EmbelShapes.control),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Check, contentDescription = null, tint = Palette.onAccent, modifier = Modifier.size(16.dp))
                }
            }
        }
        Text(
            entry.name,
            style = Type.small,
            color = Palette.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Space.s3, vertical = Space.s2),
        )
    }
}
