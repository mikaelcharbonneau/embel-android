package com.embel.android.ui.styles

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.embel.android.data.CustomStyleSummary
import com.embel.android.data.EmbelWebApi
import com.embel.android.data.StyleChanges
import com.embel.android.data.StyleLimits
import com.embel.android.data.StyleStatus
import com.embel.android.data.Wording
import com.embel.android.ui.Embel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.ConfirmDialog
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.components.PageTitle
import com.embel.android.ui.components.TextDialog
import com.embel.android.ui.shell.ShellModel
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Radius
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID
import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.embel.android.ui.components.PlaceholderText

/** The workspace's custom styles, as the Styles page lists them. */
class StylesModel {
    enum class Status { Loading, Loaded, Failed }

    var status by mutableStateOf(Status.Loading)
        private set
    val styles = mutableStateListOf<CustomStyleSummary>()
    /** A rename, duplicate or delete that failed. */
    var problem: String? by mutableStateOf(null)
    /** Shown after Save style closes the editor. */
    var saved by mutableStateOf(false)

    private val api: EmbelWebApi? get() = Embel.backend?.webApi

    suspend fun reload() {
        val api = api ?: return
        if (styles.isEmpty()) status = Status.Loading
        try {
            val loaded = api.styles()
            styles.clear()
            styles.addAll(loaded)
            status = Status.Loaded
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (styles.isEmpty()) status = Status.Failed
        }
    }

    suspend fun rename(style: CustomStyleSummary, to: String) {
        val trimmed = to.trim().take(StyleLimits.NAME_MAX_LENGTH)
        val api = api ?: return
        if (trimmed.isEmpty() || trimmed == style.name) return
        try {
            api.saveStyle(style.id, StyleChanges(expectedRevision = null, style = StyleChanges.Fields(name = trimmed)))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            problem = "“${Wording.shortened(style.name)}” couldn’t be renamed. Try again."
        }
        reload()
    }

    suspend fun duplicate(style: CustomStyleSummary) {
        val api = api ?: return
        try {
            api.duplicateStyle(style.id, UUID.randomUUID().toString().lowercase())
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            problem = "“${Wording.shortened(style.name)}” couldn’t be duplicated. Try again."
        }
        reload()
    }

    suspend fun delete(style: CustomStyleSummary) {
        val api = api ?: return
        try {
            api.deleteStyle(style.id)
            styles.removeAll { it.id == style.id }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            problem = "“${Wording.shortened(style.name)}” couldn’t be deleted. Try again."
        }
        reload()
    }
}

/**
 * The Styles page: a gallery of visual styles to browse, and a card to create one, as on the web
 * app and the iPhone app. A style opens in the Create a custom style screen; its menu (the ⋮
 * button, or a long press) renames, duplicates or deletes it. The placeholder card stands in for
 * Embel's own style library.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StylesScreen(shell: ShellModel, menuButton: @Composable () -> Unit) {
    val model = shell.styles
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf<CustomStyleSummary?>(null) }
    var newName by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<CustomStyleSummary?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    // How many styles this device last saw here. While the list loads, that many placeholder cards hold their
    // place, so the card that creates a style does not move from under a finger when the styles arrive.
    val context = LocalContext.current
    val layoutMemory = remember { context.getSharedPreferences("embel-layout", Context.MODE_PRIVATE) }
    val lastCount = remember { layoutMemory.getInt("styles.count", 0) }

    LaunchedEffect(Unit) { model.reload() }
    LaunchedEffect(model.status, model.styles.size) {
        if (model.status == StylesModel.Status.Loaded) layoutMemory.edit().putInt("styles.count", model.styles.size).apply()
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.bgCanvas)) {
        val minimum = if (maxWidth >= 600.dp) 240.dp else 160.dp
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(horizontal = Space.s1)) { menuButton() }
            PageTitle("Styles", Modifier.padding(horizontal = Space.s4))
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    scope.launch {
                        refreshing = true
                        model.reload()
                        refreshing = false
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minimum),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(Space.s4),
                    horizontalArrangement = Arrangement.spacedBy(Space.s4),
                    verticalArrangement = Arrangement.spacedBy(Space.s4),
                ) {
                    if (model.saved) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Notice("Style saved. It’s on your Styles page.") { model.saved = false }
                        }
                    }
                    model.problem?.let { problem ->
                        item(span = { GridItemSpan(maxLineSpan) }) { Notice(problem, danger = true) { model.problem = null } }
                    }
                    if (model.status == StylesModel.Status.Failed) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                                EmbelErrorMessage("Your styles didn’t load. Check your connection and try again.")
                                EmbelButton("Try again", onClick = { scope.launch { model.reload() } }, variant = ButtonVariant.Secondary, fill = false)
                            }
                        }
                    }
                    items(model.styles.toList(), key = { it.id }) { style ->
                        StyleCard(
                            style,
                            onOpen = { shell.openStyle(style) },
                            onRename = {
                                newName = style.name
                                renaming = style
                            },
                            onDuplicate = { scope.launch { model.duplicate(style) } },
                            onDelete = { deleting = style },
                        )
                    }
                    if (model.status == StylesModel.Status.Loading && model.styles.isEmpty()) {
                        items(minOf(lastCount, 12), key = { "loading-$it" }) { LoadingStyleCard() }
                    }
                    item(key = "placeholder") { PlaceholderStyleCard() }
                    item(key = "create") { CreateStyleCard(onClick = shell::createStyle) }
                    if (model.status == StylesModel.Status.Loading) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth().semantics { contentDescription = "Loading your styles" }, contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = Palette.textMuted)
                            }
                        }
                    }
                }
            }
        }
    }

    renaming?.let { style ->
        TextDialog(
            title = "Rename style",
            label = "Name",
            value = newName,
            onValueChange = { newName = it.take(StyleLimits.NAME_MAX_LENGTH) },
            action = "Rename",
            onConfirm = {
                val name = newName
                scope.launch { model.rename(style, name) }
            },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { style ->
        ConfirmDialog(
            title = "Delete “${Wording.shortened(style.name)}”?",
            message = null,
            action = "Delete style",
            onConfirm = { scope.launch { model.delete(style) } },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun Notice(text: String, danger: Boolean = false, onDismiss: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (danger) Palette.bgDangerSoft else Palette.bgPaper, EmbelShapes.control)
            .then(if (danger) Modifier else Modifier.border(Size.border, Palette.border, EmbelShapes.control))
            .padding(start = Space.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = Type.small, color = if (danger) Palette.textDanger else Palette.text, modifier = Modifier.weight(1f))
        IconAction(Icons.Outlined.Close, "Dismiss", onClick = onDismiss, tint = Palette.textMuted)
    }
}

/** A card: the picture area at 4:3, a hairline, then the name and a line under it. */
@Composable
private fun CardShell(
    modifier: Modifier = Modifier,
    media: @Composable BoxScope.() -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth().clip(EmbelShapes.card).background(Palette.bgPaper).border(Size.border, Palette.border, EmbelShapes.card)) {
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f)) { media() }
        HorizontalDivider(thickness = Size.border, color = Palette.border)
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(Space.s3), verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
            trailing?.invoke()
        }
    }
}

@Composable
private fun Swatches(colours: List<String?>, modifier: Modifier = Modifier) {
    Row(modifier.padding(Space.s3)) {
        colours.take(5).forEach { hex ->
            Box(
                Modifier
                    .size(18.dp)
                    .background(hexColour(hex) ?: Palette.bgSunken)
                    .border(Size.border, Palette.border),
            )
        }
    }
}

@Composable
private fun Specimen() {
    Box(Modifier.fillMaxSize().background(Palette.bgSunken), contentAlignment = Alignment.Center) {
        Text("Aa", fontSize = 44.sp, fontWeight = FontWeight.Light, fontFamily = FontFamily.Serif, color = Palette.text)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StyleCard(
    style: CustomStyleSummary,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val line = when {
        style.status == StyleStatus.Draft -> "Draft · custom style"
        style.description.isNullOrBlank() -> "Custom style"
        else -> style.description?.trim().orEmpty()
    }
    CardShell(
        modifier = Modifier.combinedClickable(
            role = Role.Button,
            onClickLabel = "Open the style",
            onLongClickLabel = "Style options",
            onLongClick = { menu = true },
            onClick = onOpen,
        ),
        media = {
            val cover = style.coverUrl
            if (cover != null) StyleImage(BoardPreview.of(cover), Modifier.fillMaxSize()) else Specimen()
            if (style.palette.isNotEmpty()) Swatches(style.palette.map { it.hex }, Modifier.align(Alignment.BottomStart))
        },
        trailing = {
            Box {
                IconAction(Icons.Outlined.MoreVert, "Options for ${style.name}", onClick = { menu = true }, tint = Palette.textMuted)
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Palette.bgPaper) {
                    DropdownMenuItem(text = { Text("Open") }, onClick = { menu = false; onOpen() })
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; onDuplicate() })
                    DropdownMenuItem(text = { Text("Delete", color = Palette.textDanger) }, onClick = { menu = false; onDelete() })
                }
            }
        },
    ) {
        Text(style.name, style = Type.label, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(line, style = Type.small, color = Palette.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlaceholderStyleCard() {
    CardShell(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        media = {
            Specimen()
            Swatches(listOf(null, null, null, null), Modifier.align(Alignment.BottomStart))
        },
    ) {
        Text("Style name", style = Type.label, color = Palette.text)
        Text("A short description of the style goes here.", style = Type.small, color = Palette.textMuted, maxLines = 2)
    }
}

/** A style that is still being read: a card of the same size, its two lines drawn as grey bars. */
@Composable
private fun LoadingStyleCard() {
    CardShell(
        modifier = Modifier.clearAndSetSemantics {},
        media = { Box(Modifier.fillMaxSize().background(Palette.bgSunken)) },
        // A style's card has its options button here; the same room keeps the two cards one height.
        trailing = { Spacer(Modifier.size(Size.control)) },
    ) {
        PlaceholderText("Style name", Type.label)
        PlaceholderText("Custom style", Type.small)
    }
}

@Composable
private fun CreateStyleCard(onClick: () -> Unit) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 9f))
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 200.dp)
            .clip(EmbelShapes.card)
            .background(Palette.bgPaper)
            .drawBehind {
                val stroke = Size.border.toPx()
                drawRoundRect(
                    color = Palette.borderStrong,
                    topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(Radius.card.toPx()),
                    style = Stroke(width = stroke, pathEffect = dash),
                )
            }
            .combinedClickable(role = Role.Button, onClick = onClick)
            .padding(Space.s4)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s2, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(Size.control).background(Palette.bgSunken, EmbelShapes.control), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Add, contentDescription = null, tint = Palette.text)
        }
        Text("Create a custom style", style = Type.label, color = Palette.text)
        Text("Build a moodboard and turn it into rules.", style = Type.small, color = Palette.textMuted, textAlign = TextAlign.Center)
    }
}
