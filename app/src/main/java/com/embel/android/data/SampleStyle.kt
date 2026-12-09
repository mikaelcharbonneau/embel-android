package com.embel.android.data

import java.util.UUID

/**
 * The stand-in for Build style, the same as the web app's (`src/components/styles/sample-style.ts`)
 * and the iPhone app's: a fixed example rule sheet, a palette taken from the board's own colours
 * and a name from the first pictures. Nothing here reads the pictures, and the Rules step says so.
 * Reading them with AI comes later, on every version at once.
 */
object SampleStyle {
    data class Built(val name: String, val palette: List<StylePaletteColour>, val rules: List<StyleRule>)

    private val exampleRules: List<Pair<StyleRuleHeading, List<Pair<StyleRuleLevel, String>>>> = listOf(
        StyleRuleHeading.Logo to listOf(
            StyleRuleLevel.Must to "A simple wordmark in a light, classic serif",
            StyleRuleLevel.Should to "A small rounded symbol that can sit alone",
            StyleRuleLevel.Never to "Heavy outlines, gradients or shine",
        ),
        StyleRuleHeading.Type to listOf(
            StyleRuleLevel.Must to "Classic serif headings at a light weight",
            StyleRuleLevel.Should to "A plain sans serif for small text",
            StyleRuleLevel.Never to "Condensed or decorative display faces",
        ),
        StyleRuleHeading.Colour to listOf(
            StyleRuleLevel.Must to "A warm off-white ground with earthy browns",
            StyleRuleLevel.Should to "One muted olive green as an accent",
            StyleRuleLevel.Never to "Bright, saturated colour or pure black",
        ),
        StyleRuleHeading.Layout to listOf(
            StyleRuleLevel.Must to "Generous empty space around one subject",
            StyleRuleLevel.Should to "Calm, centred compositions",
            StyleRuleLevel.Never to "Crowded grids or many competing elements",
        ),
        StyleRuleHeading.Imagery to listOf(
            StyleRuleLevel.Must to "Soft daylight with gentle shadows",
            StyleRuleLevel.Should to "Natural materials up close: linen, oak, clay",
            StyleRuleLevel.Never to "Studio flash, gloss or heavy retouching",
        ),
    )

    private val fallbackPalette = listOf("#efe8dc", "#cdbfa6", "#8c6a4a", "#6f7559", "#2e2a25")
    private val paletteNames = listOf("Ground", "Sand", "Clay", "Olive", "Ink")

    /** Small words a photo's description starts with, skipped when naming. */
    private val filler = setOf(
        "the", "and", "with", "for", "from", "that", "this", "some", "two", "three", "photo", "close", "view",
    )

    /**
     * [labels] are what the pictures show, [colours] their average colours (stock photos have one),
     * and [hasBranding] whether any came from the person's Library.
     */
    fun build(labels: List<String>, colours: List<String>, hasBranding: Boolean): Built {
        // With no branding picture on the board, Logo and Type can only be guessed from the others.
        val rules = exampleRules.flatMap { (heading, list) ->
            list.map { (level, text) ->
                StyleRule(
                    id = UUID.randomUUID().toString().lowercase(),
                    heading = heading,
                    level = level,
                    text = text,
                    inferred = !hasBranding && (heading == StyleRuleHeading.Logo || heading == StyleRuleHeading.Type),
                )
            }
        }
        return Built(name = name(labels), palette = palette(colours), rules = rules)
    }

    /** Distinct colours from the board, lightest first, filled up to five from a neutral set. */
    private fun palette(boardColours: List<String>): List<StylePaletteColour> {
        val colours = mutableListOf<String>()
        for (hex in boardColours + fallbackPalette) {
            val value = hex.lowercase()
            if (value in colours || !isHex(value)) continue
            colours += value
            if (colours.size == 5) break
        }
        return colours
            .sortedByDescending(::lightness)
            .mapIndexed { index, hex -> StylePaletteColour(hex, paletteNames.getOrNull(index)) }
    }

    private fun name(labels: List<String>): String {
        val words = labels.mapNotNull { label ->
            label.split(Regex("[\\s,.:;-]+")).firstOrNull { it.length > 2 && it.lowercase() !in filler }
        }
        val unique = words.map { it.lowercase() }.distinct()
        val first = unique.firstOrNull() ?: return "Untitled style"
        val name = if (unique.size > 1) "$first and ${unique[1]}" else first
        return name.replaceFirstChar { it.uppercase() }
    }

    /**
     * The style prompt, written from the rules in the style library's order: a mood line, the
     * logo, what the style has (MUST, then SHOULD), then what it never has.
     */
    fun prompt(name: String, rules: List<StyleRule>): String {
        val usable = rules.filter { it.text.isNotBlank() }
        val logo = usable.filter { it.heading == StyleRuleHeading.Logo && it.level != StyleRuleLevel.Never }.map { it.text.trim() }
        val rest = usable.filter { it.heading != StyleRuleHeading.Logo }
        val musts = rest.filter { it.level == StyleRuleLevel.Must }.map { it.text.trim() }
        val shoulds = rest.filter { it.level == StyleRuleLevel.Should }.map { it.text.trim() }
        val nevers = usable.filter { it.level == StyleRuleLevel.Never }.map { it.text.trim() }
        val trimmedName = name.trim()
        fun sentence(list: List<String>) = list.joinToString("; ") { lowerFirst(it) }
        val parts = mutableListOf("A ${lowerFirst(trimmedName.ifEmpty { "custom" })} look.")
        if (logo.isNotEmpty()) parts += "The logo: ${sentence(logo)}."
        if (musts.isNotEmpty()) parts += "It has ${sentence(musts)}."
        if (shoulds.isNotEmpty()) parts += "Often ${sentence(shoulds)}."
        if (nevers.isNotEmpty()) parts += "No ${nevers.joinToString("; no ") { lowerFirst(it) }}."
        return parts.joinToString(" ")
    }

    private fun lowerFirst(text: String): String = text.replaceFirstChar { it.lowercase() }

    fun isHex(value: String): Boolean =
        value.length == 7 && value[0] == '#' && value.drop(1).all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    fun lightness(hex: String): Double {
        val (r, g, b) = channels(hex)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** Red, green and blue from 0 to 255. */
    fun channels(hex: String): Triple<Double, Double, Double> {
        if (!isHex(hex)) return Triple(0.0, 0.0, 0.0)
        val value = hex.drop(1).toLong(16)
        return Triple(((value shr 16) and 0xFF).toDouble(), ((value shr 8) and 0xFF).toDouble(), (value and 0xFF).toDouble())
    }
}
