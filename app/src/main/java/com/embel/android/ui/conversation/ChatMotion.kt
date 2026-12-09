package com.embel.android.ui.conversation

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.embel.android.data.ThoughtPart
import com.embel.android.data.thoughtDurationLabel
import com.embel.android.ui.components.Haptic
import com.embel.android.ui.components.rememberHaptics
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Motion
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// How the brand conversation moves, as on the web (docs/chat-feedback.md in the web app) and the
// iPhone app: a shimmer on status text, a thinking panel with Embel's thoughts, replies that appear
// word by word when they arrive, and Copy, Try again and thumbs up or down under each reply. With
// "Remove animations" on, nothing moves: the same text simply appears.

/** The system's "Remove animations" setting is on. */
@Composable
fun animationsOff(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * The options of a question that arrived while the conversation was open follow Embel's reply in:
 * they fade and rise 8 dp over 300 ms, 80 ms behind it, as on the web (its docs/motion.md, "Results
 * arriving"). Options that were already there when the conversation was opened are simply there,
 * and with animations off they are there at once. Returns how far in they are, from 0 to 1, for
 * [arriving]. [key] names the question, so the next one arrives anew and a rotation does not replay
 * this one.
 */
@Composable
fun rememberArrival(arrived: Boolean, key: String): () -> Float {
    if (!arrived || animationsOff()) return { 1f }
    var played by rememberSaveable(key) { mutableStateOf(false) }
    val progress = remember(key) { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(key) {
        progress.animateTo(1f, tween(Motion.slow, delayMillis = Motion.afterReply, easing = Motion.easeOut))
        played = true
    }
    return { progress.value }
}

/** Draws a block on its way in (see [rememberArrival]): clear and 8 dp low at 0, in place at 1. */
fun Modifier.arriving(progress: () -> Float): Modifier = graphicsLayer {
    val along = progress()
    alpha = along
    translationY = (1f - along) * 8.dp.toPx()
}

/** Status text with a light sweeping across it while Embel works ("Thinking", "Sending…"). */
@Composable
fun ShimmerText(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.small) {
    if (animationsOff()) {
        Text(text, style = style, color = Palette.textMuted, modifier = modifier)
        return
    }
    // One sweep every 2 seconds, left to right, as the web's `.e-shimmer`.
    val phase by rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_000, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer-phase",
    )
    val width = 600f
    val x = (phase * 3f - 1f) * width
    Text(
        text,
        style = style.copy(
            brush = Brush.linearGradient(
                colors = listOf(Palette.textMuted, Palette.text, Palette.textMuted),
                start = Offset(x - width / 2, 0f),
                end = Offset(x + width / 2, 0f),
            ),
        ),
        modifier = modifier,
    )
}

/**
 * Embel's thoughts on one turn. Live while it works: a shimmering label, a timer from 2 seconds on,
 * and the thoughts as they arrive. Afterwards a closed "Thought for N seconds" that opens to show
 * them; nothing at all when Embel left no thoughts.
 */
@Composable
fun ThinkingPanel(
    live: Boolean,
    parts: List<ThoughtPart>,
    modifier: Modifier = Modifier,
    label: String = "Thinking",
    seconds: Int? = null,
) {
    if (live) {
        // Counted from when this screen first saw the turn working.
        var elapsed by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(1_000)
                elapsed++
            }
        }
        Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            Row(
                Modifier.clearAndSetSemantics {
                    contentDescription = "Embel is thinking"
                    liveRegion = LiveRegionMode.Polite
                },
                horizontalArrangement = Arrangement.spacedBy(Space.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShimmerText(label, Modifier.weight(1f, fill = false))
                if (elapsed >= 2) Text("${elapsed}s", style = Type.caption, color = Palette.textMuted)
            }
            AnimatedVisibility(parts.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                Thoughts(parts, Modifier.clearAndSetSemantics { })
            }
        }
    } else if (parts.isNotEmpty()) {
        var open by rememberSaveable { mutableStateOf(false) }
        Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            Row(
                Modifier
                    .heightIn(min = 32.dp)
                    .clickable(role = Role.Button, onClickLabel = if (open) "Hide Embel’s thoughts" else "Show Embel’s thoughts") { open = !open },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s1),
            ) {
                Text(thoughtDurationLabel(seconds), style = Type.small, color = Palette.textMuted)
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = Palette.textMuted,
                    modifier = Modifier.size(18.dp).rotate(if (open) 90f else 0f),
                )
            }
            AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) { Thoughts(parts) }
        }
    }
}

@Composable
private fun Thoughts(parts: List<ThoughtPart>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        Box(Modifier.width(Size.border).heightIn(min = 16.dp).background(Palette.border))
        Column(Modifier.padding(start = Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            parts.forEach { part ->
                Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                    part.title?.let { Text(it, style = Type.small.copy(fontWeight = FontWeight.Medium), color = Palette.text) }
                    if (part.text.isNotEmpty()) Text(part.text, style = Type.small, color = Palette.textMuted)
                }
            }
        }
    }
}

/**
 * A reply's text. When [animate], its words fade in one after another (at most 1.6 seconds in all),
 * once; otherwise, and with animations off, it is all there at once.
 */
@Composable
fun RevealText(text: String, animate: Boolean, modifier: Modifier = Modifier, style: TextStyle = Type.body) {
    val words = remember(text) { text.split(" ") }
    val still = !animate || animationsOff()
    var shown by rememberSaveable(text) { mutableIntStateOf(if (still) words.size else 0) }
    LaunchedEffect(text, still) {
        if (still) {
            shown = words.size
            return@LaunchedEffect
        }
        val step = minOf(32L, 1_600L / maxOf(words.size, 1))
        while (shown < words.size) {
            delay(step.coerceAtLeast(1))
            shown++
        }
    }
    val annotated = if (shown >= words.size) AnnotatedString(text) else buildAnnotatedString {
        words.forEachIndexed { index, word ->
            val piece = if (index == 0) word else " $word"
            if (index < shown) append(piece) else withStyle(SpanStyle(color = Color.Transparent)) { append(piece) }
        }
    }
    Text(annotated, style = style, color = Palette.text, modifier = modifier.semantics { contentDescription = text })
}

/** Copy, Try again and thumbs up or down, under one of Embel's replies. */
@Composable
fun ReplyActions(
    text: String,
    rating: String?,
    onRate: (String) -> Unit,
    /** Null when Try again is not offered here. */
    onRetry: (() -> Unit)?,
    retryEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    var copiedAt by remember { mutableLongStateOf(0L) }
    Row(modifier.padding(start = 0.dp), verticalAlignment = Alignment.CenterVertically) {
        SmallAction(if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy, if (copied) "Copied" else "Copy") {
            clipboard.setText(AnnotatedString(text))
            haptics.play(Haptic.Selection)
            copied = true
            val at = System.currentTimeMillis().also { copiedAt = it }
            scope.launch {
                delay(1_500)
                if (copiedAt == at) copied = false
            }
        }
        if (onRetry != null) SmallAction(Icons.Outlined.Refresh, "Try again", enabled = retryEnabled, onClick = onRetry)
        Thumb("up", rating, onRate)
        Thumb("down", rating, onRate)
    }
}

@Composable
private fun Thumb(value: String, rating: String?, onRate: (String) -> Unit) {
    val pressed = rating == value
    val haptics = rememberHaptics()
    val icon = when {
        value == "up" && pressed -> Icons.Filled.ThumbUp
        value == "up" -> Icons.Outlined.ThumbUp
        pressed -> Icons.Filled.ThumbDown
        else -> Icons.Outlined.ThumbDown
    }
    SmallAction(
        icon,
        if (value == "up") "Good reply" else "Bad reply",
        tint = if (pressed) Palette.text else Palette.textMuted,
        modifier = Modifier.semantics { selected = pressed },
    ) {
        haptics.play(Haptic.Selection)
        onRate(value)
    }
}

@Composable
private fun SmallAction(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Palette.textMuted,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(40.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) tint else Palette.textDisabled, modifier = Modifier.size(18.dp))
    }
}

/** "Jump to latest", over the bottom of the conversation when the person has scrolled up. */
@Composable
fun JumpToLatest(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .height(32.dp)
            .background(Palette.bgPaper, EmbelShapes.control)
            .border(Size.border, Palette.border, EmbelShapes.control)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s1),
    ) {
        Icon(Icons.Outlined.ArrowDownward, contentDescription = null, tint = Palette.text, modifier = Modifier.size(16.dp))
        Text("Jump to latest", style = Type.label, color = Palette.text)
    }
}
