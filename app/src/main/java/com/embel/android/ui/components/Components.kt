package com.embel.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.embel.android.ui.conversation.AiModelChoice
import com.embel.android.ui.conversation.AiModelMenu
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type

enum class ButtonVariant { Primary, Secondary }

/**
 * The web app's `.e-button`: 44 dp tall, 6 dp corners, flat. Primary is ink with paper text. Pressed, it
 * changes colour at once and keeps its size (`docs/motion.md` in the web app's repository).
 */
@Composable
fun EmbelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    enabled: Boolean = true,
    busy: Boolean = false,
    icon: ImageVector? = null,
    fill: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val primary = variant == ButtonVariant.Primary
    // Disabled buttons stay readable: a muted fill, not a faded control.
    val background = when {
        !enabled -> Palette.bgSunken
        primary && pressed -> Palette.accentPressed
        primary -> Palette.accent
        pressed -> Palette.bgPressed
        else -> Palette.bgPaper
    }
    val foreground = when {
        !enabled -> Palette.textMuted
        primary -> Palette.onAccent
        else -> Palette.text
    }
    Row(
        modifier = modifier
            .then(if (fill) Modifier.fillMaxWidth() else Modifier)
            .heightIn(min = Size.control)
            .background(background, EmbelShapes.control)
            .then(if (enabled && !primary) Modifier.border(Size.border, Palette.border, EmbelShapes.control) else Modifier)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled && !busy,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = Space.s4),
        horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A busy button keeps its size, so the controls beside it stay where they are. With an icon, the
        // spinner takes the icon's place. A button that hugs its label and has no icon shows the spinner
        // over the words, which stay in the layout unseen. A full-width button has room for both.
        val spinner = @Composable {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = foreground)
        }
        val label = @Composable { labelModifier: Modifier ->
            Text(text, style = Type.label, color = foreground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = labelModifier)
        }
        when {
            icon != null -> {
                Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                    if (busy) spinner() else Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(18.dp))
                }
                label(Modifier)
            }
            busy && !fill -> Box(contentAlignment = Alignment.Center) {
                label(Modifier.alpha(0f))
                spinner()
            }
            else -> {
                if (busy) spinner()
                label(Modifier)
            }
        }
    }
}

/** A labelled text field (`.e-field`): the label above, a 1 dp control border, 6 dp corners. */
@Composable
fun EmbelField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    focusRequester: FocusRequester? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Text(label, style = Type.label, color = Palette.text)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Size.control)
                .background(Palette.bgPaper, EmbelShapes.control)
                .border(Size.border, if (error == null) Palette.borderControl else Palette.textDanger, EmbelShapes.control)
                .padding(start = Space.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).padding(vertical = Space.s3, horizontal = 0.dp)) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = Type.body, color = Palette.textDisabled)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = Type.body.copy(color = Palette.text),
                    cursorBrush = SolidColor(Palette.text),
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    visualTransformation = visualTransformation,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                        .semantics { contentDescription = label },
                )
            }
            if (trailing != null) trailing() else Spacer(Modifier.size(Space.s3))
        }
        if (error != null) Text(error, style = Type.small, color = Palette.textDanger)
    }
}

/**
 * The prompt box: a growing text field with its Send button, on one bordered surface. Anything
 * placed in [above] (choices to send, attached pictures) sits on the same surface, over the field.
 * Where the person can choose an AI model, the buttons get a row of their own under the field.
 */
@Composable
fun EmbelComposer(
    text: String,
    onTextChange: (String) -> Unit,
    placeholder: String,
    label: String,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    /** Send is off while the field is empty, and whenever this is false. */
    enabled: Boolean = true,
    /** Shows the "Add from your Library" button before the field when set. */
    onAttach: (() -> Unit)? = null,
    attachEnabled: Boolean = true,
    /** Offers the AI model that answers, once the server lists more than Embel's default. */
    models: AiModelChoice? = null,
    above: @Composable ColumnScope.() -> Unit = {},
) {
    val trimmed = text.trim()
    val canSend = enabled && trimmed.isNotEmpty() && trimmed.length <= 12_000
    // The buttons sit under the field instead of beside it.
    val stacked = models?.selection?.hasChoice == true
    Column(
        modifier
            .fillMaxWidth()
            .background(Palette.bgPaper, EmbelShapes.card)
            .border(Size.border, Palette.borderControl, EmbelShapes.card),
    ) {
        above()
        // The field keeps its place in both layouts, so it keeps the keyboard when the model list
        // arrives while someone is typing.
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.padding(
                start = if (stacked || onAttach == null) Space.s4 else Space.s1,
                end = if (stacked) Space.s4 else Space.s1,
            ),
        ) {
            if (!stacked && onAttach != null) AttachButton(enabled && attachEnabled, onAttach)
            Box(Modifier.weight(1f).padding(vertical = Space.s3)) {
                if (text.isEmpty()) Text(placeholder, style = Type.body, color = Palette.textDisabled)
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    textStyle = Type.body.copy(color = Palette.text),
                    cursorBrush = SolidColor(Palette.text),
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                )
            }
            if (!stacked) SendButton(canSend, onSend)
        }
        if (stacked && models != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = Space.s1)) {
                if (onAttach != null) AttachButton(enabled && attachEnabled, onAttach)
                Box(Modifier.weight(1f)) { AiModelMenu(models) }
                SendButton(canSend, onSend)
            }
        }
    }
}

@Composable
private fun AttachButton(enabled: Boolean, onClick: () -> Unit) =
    IconAction(icon = Icons.Outlined.Image, description = "Add from your Library", enabled = enabled, onClick = onClick)

@Composable
private fun SendButton(enabled: Boolean, onSend: () -> Unit) {
    val haptics = rememberHaptics()
    Box(
        modifier = Modifier
            .size(Size.control)
            .clickable(enabled = enabled, role = Role.Button) {
                haptics.play(Haptic.Send)
                onSend()
            }
            .semantics { contentDescription = "Send" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(36.dp).background(if (enabled) Palette.accent else Palette.bgSunken, EmbelShapes.control),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.ArrowUpward,
                contentDescription = null,
                tint = if (enabled) Palette.onAccent else Palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** A 44 dp icon button with no chrome of its own. */
@Composable
fun IconAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Palette.text,
) {
    Box(
        modifier = modifier
            .size(Size.control)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) tint else Palette.textDisabled, modifier = Modifier.size(22.dp))
    }
}

/**
 * A titled group of rows on one paper surface, with hairlines between the rows: Embel's flat take
 * on a settings list.
 */
@Composable
fun EmbelGroup(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Text(
            title,
            style = Type.small,
            color = Palette.textMuted,
            modifier = Modifier.padding(horizontal = Space.s4).semantics { heading() },
        )
        Column(
            Modifier
                .fillMaxWidth()
                .background(Palette.bgPaper, EmbelShapes.card)
                .border(Size.border, Palette.border, EmbelShapes.card),
            content = content,
        )
    }
}

/** The hairline between two rows of an [EmbelGroup], inset to the rows' text. */
@Composable
fun EmbelGroupDivider() {
    HorizontalDivider(Modifier.padding(start = Space.s4), thickness = Size.border, color = Palette.border)
}

/**
 * Rows that hold a section's place while it loads: the shape of the real rows, their text drawn as grey bars. A lone
 * spinner is shorter than the rows that replace it, so everything under it moved when they arrived.
 * [description] is what TalkBack says for the whole block ("Loading the plan").
 */
@Composable
fun EmbelLoadingRows(description: String, count: Int = 3, subtitles: Boolean = false) {
    Column(Modifier.clearAndSetSemantics { contentDescription = description }) {
        repeat(count.coerceAtLeast(1)) { index ->
            if (index > 0) EmbelGroupDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Size.control)
                    .padding(horizontal = Space.s4, vertical = Space.s3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s3),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    PlaceholderText("Loading this row", Type.body)
                    if (subtitles) PlaceholderText("Loading", Type.small)
                }
                PlaceholderText("Loading", Type.small)
            }
        }
    }
}

/** Text that takes the room of real text in [style] and is drawn as a grey bar. */
@Composable
fun PlaceholderText(sample: String, style: TextStyle, modifier: Modifier = Modifier) {
    Text(
        sample,
        style = style,
        color = Color.Transparent,
        maxLines = 1,
        modifier = modifier.drawBehind {
            val inset = size.height * 0.22f
            drawRoundRect(
                color = Palette.bgSunken,
                topLeft = Offset(0f, inset),
                size = androidx.compose.ui.geometry.Size(size.width, size.height - 2 * inset),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
        },
    )
}

enum class RowRole { Normal, Destructive }

/** One row of an [EmbelGroup]: a title, an optional line under it, a value, and a chevron when it goes somewhere. */
@Composable
fun EmbelGroupRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    role: RowRole = RowRole.Normal,
    showsChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.control)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = Space.s4, vertical = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = Type.body,
                color = if (role == RowRole.Destructive) Palette.textDanger else Palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, style = Type.small, color = Palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (value != null) Text(value, style = Type.small, color = Palette.textMuted, maxLines = 1)
        if (showsChevron) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Palette.borderStrong,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** An inline error message (`.form-error`). */
@Composable
fun EmbelErrorMessage(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = Type.small,
        color = Palette.textDanger,
        modifier = modifier
            .fillMaxWidth()
            .background(Palette.bgDangerSoft, EmbelShapes.control)
            .padding(horizontal = Space.s4, vertical = Space.s3),
    )
}

/** The page empty state: a small visual, a title, a sentence and an optional action. */
@Composable
fun EmbelEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Box(modifier.fillMaxSize().padding(Space.s6), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 360.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.s3),
        ) {
            Box(
                Modifier.size(Size.emptyVisual).background(Palette.bgSunken, EmbelShapes.control),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = Palette.textMuted)
            }
            Text(title, style = Type.titleMedium, color = Palette.text, textAlign = TextAlign.Center)
            Text(message, style = Type.small, color = Palette.textMuted, textAlign = TextAlign.Center)
            if (action != null) Box(Modifier.padding(top = Space.s2)) { action() }
        }
    }
}

/** A spinner with a short line saying what Embel is doing. */
@Composable
fun Working(text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Palette.textMuted)
        Text(text, style = Type.small, color = Palette.textMuted)
    }
}

/** A quiet line of explanation. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, style = Type.small, color = Palette.textMuted, modifier = modifier)
}

/** A full-width spinner for a page that is loading. */
@Composable
fun PageLoading(description: String) {
    Box(Modifier.fillMaxSize().semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Palette.textMuted)
    }
}

/** A card on paper: 8 dp corners, a hairline border, no shadow. */
fun Modifier.card(selected: Boolean = false): Modifier = this
    .background(Palette.bgPaper, EmbelShapes.card)
    .border(Size.border, if (selected) Palette.borderSelected else Palette.border, EmbelShapes.card)

/** A page title, as the large title on iPhone. */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = Type.display,
        color = Palette.text,
        modifier = modifier.semantics { heading() },
    )
}


/** A search box for the names on screen (Projects, Library). */
@Composable
fun SearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Size.control)
            .background(Palette.bgPaper, EmbelShapes.control)
            .border(Size.border, Palette.border, EmbelShapes.control)
            .padding(start = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = Palette.textMuted, modifier = Modifier.size(18.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = Type.body, color = Palette.textDisabled)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = Type.body.copy(color = Palette.text),
                cursorBrush = SolidColor(Palette.text),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = placeholder },
            )
        }
        if (value.isNotEmpty()) {
            IconAction(Icons.Outlined.Close, "Clear search", onClick = { onValueChange("") }, tint = Palette.textMuted)
        } else {
            Spacer(Modifier.size(Space.s3))
        }
    }
}
