package com.embel.android.ui.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.embel.android.data.SampleStyle
import com.embel.android.data.StyleLimits
import com.embel.android.data.StyleRuleHeading
import com.embel.android.data.StyleRuleLevel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.Haptic
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.components.rememberHaptics
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type

/** A panel of the Rules and Preview steps: paper, a hairline border, 8 dp corners. */
@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Palette.bgPaper, EmbelShapes.card)
            .border(Size.border, Palette.border, EmbelShapes.card)
            .padding(Space.s4),
        verticalArrangement = Arrangement.spacedBy(Space.s3),
        content = content,
    )
}

@Composable
private fun InfoNote(text: String) {
    Row(
        Modifier.fillMaxWidth().background(Palette.bgSunken, EmbelShapes.control).padding(Space.s3),
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = Palette.textMuted, modifier = Modifier.size(18.dp))
        Text(text, style = Type.small, color = Palette.text)
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = Type.titleSmall, color = Palette.text, modifier = Modifier.semantics { heading() })
}

/** The Rules step: the palette, the five rule cards and the style prompt written from them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StyleRulesView(model: StyleStudioModel, onRebuild: () -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).padding(Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                Text(model.name, style = Type.titleLarge, color = Palette.text, modifier = Modifier.semantics { heading() })
                Text("MUST makes the style, SHOULD is typical, NEVER breaks it. Tap a label to change it.", style = Type.small, color = Palette.textMuted)
            }
            EmbelButton("Rebuild from moodboard", onClick = onRebuild, variant = ButtonVariant.Secondary, icon = Icons.Outlined.Refresh, fill = false)
            InfoNote("These are example rules: reading your images isn’t connected yet, so every moodboard gets the same ones.")
            Panel {
                Heading("Palette")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                    model.palette.forEach { swatch ->
                        Column(Modifier.width(96.dp).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Box(Modifier.fillMaxWidth().height(48.dp).background(hexColour(swatch.hex) ?: Palette.bgSunken).border(Size.border, Palette.border))
                            swatch.name?.let { Text(it, style = Type.small, color = Palette.text) }
                            Text(swatch.hex, style = Type.caption.copy(fontFamily = FontFamily.Monospace), color = Palette.textMuted)
                        }
                    }
                }
            }
            StyleRuleHeading.entries.forEach { heading -> RuleCard(model, heading) }
            Panel {
                Heading("Style prompt")
                Text("Written from the rules. It changes as you edit them.", style = Type.small, color = Palette.textMuted)
                SelectionContainer { Text(model.prompt, style = Type.body, color = Palette.text) }
            }
        }
    }
}

@Composable
private fun RuleCard(model: StyleStudioModel, heading: StyleRuleHeading) {
    val rules = model.rules.filter { it.heading == heading }
    val haptics = rememberHaptics()
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            Heading(heading.title)
            if (rules.any { it.inferred }) {
                Text(
                    "Inferred",
                    style = Type.caption,
                    color = Palette.textMuted,
                    modifier = Modifier
                        .border(Size.border, Palette.border, EmbelShapes.inset)
                        .padding(horizontal = Space.s2, vertical = 2.dp)
                        .semantics { contentDescription = "Inferred: guessed from pictures without a logo or lettering" },
                )
            }
        }
        rules.forEachIndexed { index, rule ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                Box(
                    Modifier
                        .heightIn(min = Size.control)
                        .clickable(role = Role.Button) {
                            haptics.play(Haptic.Selection)
                            model.cycle(rule.id)
                        }
                        .semantics { contentDescription = "${rule.level.label}, change level" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(64.dp, 28.dp)
                            .background(
                                when (rule.level) {
                                    StyleRuleLevel.Must -> Palette.accent
                                    StyleRuleLevel.Never -> Palette.bgDangerSoft
                                    StyleRuleLevel.Should -> Palette.bgSunken
                                },
                                EmbelShapes.control,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            rule.level.label,
                            style = Type.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = if (rule.level == StyleRuleLevel.Must) Palette.onAccent else Palette.text,
                        )
                    }
                }
                Box(Modifier.weight(1f)) {
                    if (rule.text.isEmpty()) Text("Describe a rule", style = Type.body, color = Palette.textDisabled)
                    BasicTextField(
                        value = rule.text,
                        onValueChange = { model.edit(rule.id, it) },
                        textStyle = Type.body.copy(color = Palette.text),
                        cursorBrush = SolidColor(Palette.text),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "${heading.title} rule ${index + 1}" },
                    )
                }
                IconAction(Icons.Outlined.Close, "Remove rule", onClick = { model.removeRule(rule.id) }, tint = Palette.textMuted)
            }
        }
        if (rules.size < StyleLimits.RULES_PER_HEADING_MAX) {
            Row(
                Modifier.heightIn(min = Size.control).clickable(role = Role.Button) { model.addRule(heading) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s2),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = Palette.text, modifier = Modifier.size(18.dp))
                Text("Add rule", style = Type.label, color = Palette.text)
            }
        }
    }
}

/**
 * The Preview step: three sample layouts in the palette. Generated sample images come once reading
 * the pictures is connected, on every version.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StylePreviewView(model: StyleStudioModel) {
    val colours = model.palette.map { it.hex }.ifEmpty { listOf("#efe8dc", "#cdbfa6", "#8c6a4a", "#2e2a25") }
    fun pick(index: Int) = colours[(index + model.sampleSeed) % colours.size]

    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 960.dp).padding(Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                Text("Preview", style = Type.titleLarge, color = Palette.text, modifier = Modifier.semantics { heading() })
                Text("Three samples drawn with ${model.name}. Samples aren’t saved with the style.", style = Type.small, color = Palette.textMuted)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                EmbelButton("Regenerate samples", onClick = model::regenerate, variant = ButtonVariant.Secondary, icon = Icons.Outlined.Refresh, fill = false)
                EmbelButton("Back to rules", onClick = { model.step = StyleStudioModel.Step.Rules }, variant = ButtonVariant.Secondary, fill = false)
            }
            InfoNote("These are layout sketches in your palette. Generated sample images come once reading your images is connected.")
            BoxWithConstraints {
                // As many 220 dp columns as fit, like the web's grid.
                val columns = maxOf(1, ((maxWidth + Space.s4) / (220.dp + Space.s4)).toInt())
                val itemWidth = (maxWidth - Space.s4 * (columns - 1)) / columns
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                    samples.forEachIndexed { index, sample ->
                        val ground = pick(index * 2)
                        val accent = pick(index * 2 + 1)
                        val word = words[(index + model.sampleSeed) % words.size]
                        Column(Modifier.width(itemWidth), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                            Sample(sample, ground, accent, word)
                            Text(sample.caption, style = Type.small, color = Palette.textMuted)
                        }
                    }
                }
            }
        }
    }
}

private enum class Layout { Post, Poster, Billboard }

private data class SampleKind(val caption: String, val ratio: Float, val layout: Layout)

private val samples = listOf(
    SampleKind("Social post", 1f, Layout.Post),
    SampleKind("Poster", 4f / 5f, Layout.Poster),
    SampleKind("Billboard", 16f / 9f, Layout.Billboard),
)
private val words = listOf("Morning", "Open studio", "Made slowly", "New season", "Welcome", "Soft light")

@Composable
private fun Sample(sample: SampleKind, ground: String, accent: String, word: String) {
    val ink = if (SampleStyle.lightness(ground) > 0.55 * 255) Palette.text else Color.White
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(sample.ratio)
            .background(hexColour(ground) ?: Palette.bgSunken)
            .border(Size.border, Palette.border)
            .semantics { contentDescription = "${sample.caption} sample in $ground and $accent" },
    ) {
        val width = maxWidth
        val height = maxHeight
        val fill = hexColour(accent) ?: Palette.bgSunken
        when (sample.layout) {
            Layout.Post -> Box(
                Modifier
                    .offset(width * 0.29f, height * 0.42f - width * 0.21f)
                    .size(width * 0.42f)
                    .background(fill, CircleShape),
            )
            Layout.Poster -> Box(
                Modifier
                    .offset(width * 0.15f, height * 0.11f)
                    .size(width * 0.7f, height * 0.5f)
                    .background(fill),
            )
            Layout.Billboard -> Box(
                Modifier
                    .offset(width * 0.62f, 0.dp)
                    .size(width * 0.38f, height)
                    .background(fill),
            )
        }
        Text(
            word,
            fontSize = maxOf(14f, width.value * 0.08f).sp,
            fontWeight = FontWeight.Light,
            fontFamily = FontFamily.Serif,
            color = ink,
            modifier = Modifier.align(Alignment.BottomStart).padding(width * 0.06f),
        )
    }
}
