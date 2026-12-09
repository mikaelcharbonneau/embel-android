package com.embel.android.ui.styles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.embel.android.data.StockPhoto
import com.embel.android.data.StyleLimits
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.ConfirmDialog
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelComposer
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
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Create a custom style, as on the web app and the iPhone app: pictures from Stock, the Library or
 * the device go on a free-form moodboard; the person says what they like about each one (or the
 * whole board); Build style turns the board into rules, then Preview shows samples. It saves to the
 * workspace as the person works, so closing keeps a draft. On a wide screen the sources sit beside
 * the board; on a phone they open from Add images. It covers the whole window.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StyleStudioScreen(model: StyleStudioModel, onDone: (saved: Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var sourcesOpen by rememberSaveable { mutableStateOf(false) }
    var sourceTab by rememberSaveable { mutableStateOf(StyleSourceTab.Stock) }
    var closing by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmRebuild by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { model.open() }
    // A notice about the board belongs to the board step.
    LaunchedEffect(model.step) { model.notice = null }

    /** Waits for what is still being saved, then closes; asks only when the latest changes are lost. */
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            val kept = model.finish()
            closing = false
            if (kept) onDone(false) else confirmLeave = true
        }
    }

    val haptics = rememberHaptics()

    fun save() {
        if (closing) return
        closing = true
        scope.launch {
            val kept = model.saveStyle()
            closing = false
            if (kept) {
                haptics.play(Haptic.Success)
                onDone(true)
            }
        }
    }

    BackHandler { close() }

    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.bgCanvas).safeDrawingPadding().imePadding()) {
        val sideBySide = maxWidth >= 760.dp
        val title = when {
            model.openedName != null -> "Edit ${if (model.built) model.name else model.openedName}"
            // Once built, the style's own name: shorter, so it fits beside Preview and Save style.
            model.step == StyleStudioModel.Step.Board -> "Create a custom style"
            else -> model.name
        }
        Column(Modifier.fillMaxSize()) {
            // The bar: Close, the title, and the step's actions.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Space.s1),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s1),
            ) {
                if (closing) {
                    Box(Modifier.size(Size.control), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Palette.textMuted)
                    }
                } else {
                    IconAction(Icons.Outlined.Close, "Close", onClick = ::close)
                }
                if (model.status == StyleStudioModel.Status.Ready && model.step != StyleStudioModel.Step.Board && !sideBySide) {
                    IconAction(Icons.Outlined.Dashboard, "Moodboard", onClick = { model.step = StyleStudioModel.Step.Board })
                }
                Text(
                    title,
                    style = Type.titleSmall,
                    color = Palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = Space.s2).semantics { heading() },
                )
                if (model.status == StyleStudioModel.Status.Ready) {
                    when (model.step) {
                        StyleStudioModel.Step.Board -> {
                            if (!sideBySide) IconAction(Icons.Outlined.AddPhotoAlternate, "Add images", onClick = { sourcesOpen = true })
                            EmbelButton(
                                "Build style",
                                onClick = model::build,
                                enabled = model.canBuild,
                                busy = model.building,
                                fill = false,
                                modifier = Modifier.padding(end = Space.s2).semantics {
                                    if (!model.canBuild) contentDescription = "Build style. Add at least ${StyleLimits.MIN_IMAGES_TO_BUILD} images to build a style"
                                },
                            )
                        }
                        StyleStudioModel.Step.Rules, StyleStudioModel.Step.Preview -> {
                            if (model.step == StyleStudioModel.Step.Rules) {
                                EmbelButton("Preview", onClick = { model.step = StyleStudioModel.Step.Preview }, variant = ButtonVariant.Secondary, fill = false)
                            }
                            EmbelButton("Save style", onClick = ::save, enabled = !closing, fill = false, modifier = Modifier.padding(end = Space.s2))
                        }
                    }
                }
            }
            HorizontalDivider(thickness = Size.border, color = Palette.border)
            when (model.status) {
                StyleStudioModel.Status.Loading -> PageLoading("Opening the style")
                StyleStudioModel.Status.FailedToOpen -> EmbelEmptyState(
                    Icons.Outlined.ReportProblem,
                    "This style didn’t open",
                    "Check your connection and try again.",
                ) { EmbelButton("Try again", onClick = { scope.launch { model.open() } }, variant = ButtonVariant.Secondary, fill = false) }
                StyleStudioModel.Status.Ready -> Row(Modifier.fillMaxSize()) {
                    if (sideBySide) {
                        Box(Modifier.width(320.dp).fillMaxHeight().background(Palette.bgPaper)) {
                            if (model.step == StyleStudioModel.Step.Board) {
                                StyleSources(model, sourceTab, onTab = { sourceTab = it })
                            } else {
                                MoodboardSummary(model)
                            }
                        }
                        VerticalDivider(thickness = Size.border, color = Palette.border)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Messages(model)
                        when (model.step) {
                            StyleStudioModel.Step.Board -> {
                                Box(Modifier.weight(1f)) { MoodboardCanvas(model, sideBySide, onAddImages = { sourcesOpen = true }) }
                                Box(Modifier.fillMaxWidth().padding(horizontal = Space.s4, vertical = Space.s3), contentAlignment = Alignment.Center) {
                                    EmbelComposer(
                                        text = model.draft,
                                        onTextChange = { model.draft = it },
                                        placeholder = if (model.selected == null) "What do you like about these images?" else "What do you like about this image?",
                                        label = "Message",
                                        onSend = model::sendNote,
                                        enabled = model.board.isNotEmpty(),
                                        modifier = Modifier.widthIn(max = 640.dp),
                                    ) { ComposerContext(model) }
                                }
                            }
                            StyleStudioModel.Step.Rules -> StyleRulesView(model) {
                                if (model.rulesEdited) confirmRebuild = true else model.rebuild()
                            }
                            StyleStudioModel.Step.Preview -> StylePreviewView(model)
                        }
                    }
                }
            }
        }
    }

    if (sourcesOpen && model.status == StyleStudioModel.Status.Ready) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { sourcesOpen = false },
            sheetState = sheet,
            containerColor = Palette.bgPaper,
            shape = EmbelShapes.card,
            dragHandle = null,
        ) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f)) {
                Row(Modifier.fillMaxWidth().padding(start = Space.s4, end = Space.s1), verticalAlignment = Alignment.CenterVertically) {
                    Text("Add images", style = Type.titleSmall, color = Palette.text, modifier = Modifier.weight(1f).semantics { heading() })
                    EmbelButton("Done", onClick = { sourcesOpen = false }, variant = ButtonVariant.Secondary, fill = false)
                }
                StyleSources(model, sourceTab, onTab = { sourceTab = it })
            }
        }
    }
    if (confirmLeave) {
        ConfirmDialog(
            title = "Leave without saving your latest changes?",
            message = model.saveProblem?.message,
            action = "Leave",
            dismissText = "Keep editing",
            onConfirm = { onDone(false) },
            onDismiss = { confirmLeave = false },
        )
    }
    if (confirmRebuild) {
        ConfirmDialog(
            title = "Rebuild the rules?",
            message = "Rebuilding replaces your edits to the rules with a fresh reading of the moodboard.",
            action = "Rebuild",
            dismissText = "Keep my edits",
            destructive = false,
            onConfirm = model::rebuild,
            onDismiss = { confirmRebuild = false },
        )
    }
}

/** Saving trouble and notices about the board, above the step. */
@Composable
private fun Messages(model: StyleStudioModel) {
    val problem = model.saveProblem
    val notice = model.notice
    if (problem == null && notice == null) return
    Column(Modifier.fillMaxWidth().padding(start = Space.s4, end = Space.s4, top = Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        if (problem != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                EmbelErrorMessage(problem.message, Modifier.weight(1f))
                if (problem == StyleStudioModel.SaveProblem.Failed) {
                    EmbelButton("Try again", onClick = model::retry, variant = ButtonVariant.Secondary, fill = false)
                }
            }
        }
        if (notice != null) {
            Row(
                Modifier.fillMaxWidth().background(Palette.bgPaper, EmbelShapes.control).border(Size.border, Palette.border, EmbelShapes.control).padding(start = Space.s4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(notice, style = Type.small, color = Palette.text, modifier = Modifier.weight(1f))
                IconAction(Icons.Outlined.Close, "Dismiss", onClick = { model.notice = null }, tint = Palette.textMuted)
            }
        }
    }
}

// The moodboard

/**
 * The free-form board on the 8-point white grid. Drag a picture to move it, tap it to select it
 * (its note goes in the composer), and remove it with its × button.
 */
@Composable
private fun MoodboardCanvas(model: StyleStudioModel, sideBySide: Boolean, onAddImages: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Palette.bgCanvas).semantics { contentDescription = "Moodboard" }) {
        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState())) {
            Box(Modifier.size(StyleStudioModel.CANVAS_WIDTH.dp, StyleStudioModel.CANVAS_HEIGHT.dp)) {
                WhiteGrid(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { model.select(null) } })
                model.board.sortedBy { it.z }.forEach { picture ->
                    androidx.compose.runtime.key(picture.id) {
                        BoardTile(model, picture, selected = picture.id == model.selectedId)
                    }
                }
            }
        }
        // The hint under the bar: how many more pictures Build style needs, or that it is working.
        val hint = when {
            model.building -> "Reading each image, then combining them"
            model.board.isEmpty() || model.canBuild -> null
            else -> "Add at least ${StyleLimits.MIN_IMAGES_TO_BUILD} images to build a style"
        }
        if (hint != null) {
            Text(
                hint,
                style = Type.small,
                color = Palette.textMuted,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = Space.s3)
                    .background(Palette.bgPaper, EmbelShapes.control)
                    .border(Size.border, Palette.border, EmbelShapes.control)
                    .padding(horizontal = Space.s3, vertical = Space.s1),
            )
        }
        if (model.board.isEmpty()) {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(Space.s6)
                    .background(Palette.bgPaper, EmbelShapes.card)
                    .border(Size.border, Palette.border, EmbelShapes.card)
                    .padding(Space.s6),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Space.s2),
            ) {
                Text("Start your moodboard", style = Type.titleSmall, color = Palette.text)
                Text(
                    if (sideBySide) "Add images from the left: stock, your Library or your own." else "Add images from stock, your Library or your own.",
                    style = Type.small,
                    color = Palette.textMuted,
                )
                if (!sideBySide) {
                    EmbelButton("Add images", onClick = onAddImages, icon = Icons.Outlined.AddPhotoAlternate, fill = false, modifier = Modifier.padding(top = Space.s2))
                }
            }
        }
    }
}

@Composable
private fun BoardTile(model: StyleStudioModel, picture: BoardPicture, selected: Boolean) {
    var drag by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val description = listOfNotNull(
        picture.label,
        picture.credit?.let { "photo by ${it.photographerName} on Unsplash" },
        if (picture.note != null) "has a note" else null,
    ).joinToString(", ")
    Box(
        Modifier
            .offset { IntOffset((picture.x.dp.toPx() + drag.x).roundToInt(), (picture.y.dp.toPx() + drag.y).roundToInt()) }
            .width(picture.w.dp),
    ) {
        Box(
            Modifier
                .size(picture.w.dp, picture.height.dp)
                .pointerInput(picture.id) {
                    detectDragGestures(
                        onDragEnd = {
                            model.select(picture.id)
                            with(density) { model.moveBy(picture.id, drag.x.toDp().value, drag.y.toDp().value) }
                            drag = Offset.Zero
                        },
                        onDragCancel = { drag = Offset.Zero },
                    ) { change, amount ->
                        change.consume()
                        drag += amount
                    }
                }
                .clickable(role = Role.Button) { model.select(picture.id) }
                .semantics {
                    contentDescription = description
                    this.selected = selected
                    customActions = listOf(CustomAccessibilityAction("Remove") { model.remove(picture.id); true })
                },
        ) {
            StyleImage(picture.preview, Modifier.fillMaxSize(), colour = picture.colour)
            Box(
                Modifier
                    .matchParentSize()
                    .border(if (selected) 2.dp else Size.border, if (selected) Palette.borderSelected else Palette.border),
            )
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(Size.control)
                        .clickable(role = Role.Button) { model.remove(picture.id) }
                        .semantics { contentDescription = "Remove ${picture.label}" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(28.dp).background(Palette.accent, EmbelShapes.control), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Close, contentDescription = null, tint = Palette.onAccent, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Row(Modifier.align(Alignment.BottomStart).padding(Space.s1), horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
                if (picture.note != null) {
                    Box(Modifier.background(Palette.bgPaper, EmbelShapes.inset).padding(Space.s1)) {
                        Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, tint = Palette.text, modifier = Modifier.size(14.dp))
                    }
                }
                if (!picture.sent) {
                    Box(Modifier.background(Palette.bgPaper, EmbelShapes.inset).padding(Space.s1)) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Palette.textMuted)
                    }
                }
            }
        }
        // The Unsplash credit, under the selected photo: on a touch screen this is where people
        // see it (the web app also shows it on hover in the source grid).
        val photo = picture.credit
        if (selected && photo != null) {
            Text(credit(photo), style = Type.caption.copy(color = Palette.textMuted), maxLines = 2, modifier = Modifier.padding(top = Space.s1))
        }
    }
}

/** "Photo by NAME on Unsplash", both linked, as Unsplash's guidelines ask. */
fun credit(photo: StockPhoto) = buildAnnotatedString {
    val link = TextLinkStyles(SpanStyle(color = Palette.text, textDecoration = TextDecoration.Underline))
    append("Photo by ")
    withLink(LinkAnnotation.Url(StockPhoto.withUtm(photo.photographerUrl), link)) { append(photo.photographerName) }
    append(" on ")
    withLink(LinkAnnotation.Url(StockPhoto.unsplashHome, link)) { append("Unsplash") }
}

/** Over the composer: which picture the message is about, and the note already given. */
@Composable
private fun ComposerContext(model: StyleStudioModel) {
    val selected = model.selected
    val note = if (selected == null) model.boardNote else selected.note
    if (selected == null && note == null) return
    Column(Modifier.padding(start = Space.s3, end = Space.s1, top = Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
        if (selected != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                StyleImage(selected.preview, Modifier.size(24.dp).background(Palette.bgSunken, EmbelShapes.inset), colour = selected.colour)
                Text(selected.label, style = Type.small, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconAction(Icons.Outlined.Close, "Remove this image from the message", onClick = { model.select(null) }, tint = Palette.textMuted)
            }
        }
        if (note != null) {
            Text(
                if (selected == null) "Your note on the moodboard: $note" else "Your note: $note",
                style = Type.caption,
                color = Palette.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Beside the Rules and Preview steps on a wide screen: the board's pictures and a way back to it. */
@Composable
private fun MoodboardSummary(model: StyleStudioModel) {
    Column(Modifier.fillMaxSize().padding(Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        Text("Moodboard", style = Type.titleSmall, color = Palette.text, modifier = Modifier.semantics { heading() })
        Text(if (model.board.size == 1) "1 image" else "${model.board.size} images", style = Type.small, color = Palette.textMuted)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(80.dp),
            modifier = Modifier.weight(1f, fill = false),
            horizontalArrangement = Arrangement.spacedBy(Space.s2),
            verticalArrangement = Arrangement.spacedBy(Space.s2),
        ) {
            items(model.board.toList(), key = { it.id }) { picture ->
                StyleImage(picture.preview, Modifier.aspectRatio(1f).background(Palette.bgSunken, EmbelShapes.inset), colour = picture.colour)
            }
        }
        EmbelButton("Edit moodboard", onClick = { model.step = StyleStudioModel.Step.Board }, variant = ButtonVariant.Secondary)
    }
}
