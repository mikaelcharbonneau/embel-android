package com.embel.android.data

import java.text.BreakIterator
import java.util.Locale

/**
 * Words built from what people typed, so one rule holds everywhere a name or a count is shown.
 * The website has the same in `src/components/ui/text.ts` and the iPhone app in `Wording.swift`;
 * keep them saying the same thing.
 */
object Wording {
    /** "1 credit", "0 credits", "12,840 credits": the count with the word that fits it. */
    fun counted(count: Int, one: String, many: String): String =
        "${String.format(Locale.US, "%,d", count)} ${if (count == 1) one else many}"

    /**
     * A name quoted inside a sentence: a title or a notice. A brand's name can be 160 characters,
     * which would push the question off a dialog, so only its beginning is quoted. The whole name
     * is still on the card or row the sentence is about. Counts whole characters as a person sees
     * them, so an emoji or an accented letter is never cut in half.
     */
    fun shortened(text: String, max: Int = 60): String {
        val trimmed = text.trim()
        val marks = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(trimmed) }
        var characters = 0
        var keep = 0
        var end = marks.next()
        while (end != BreakIterator.DONE) {
            characters += 1
            if (characters == max - 1) keep = end
            end = marks.next()
        }
        return if (characters <= max) trimmed else trimmed.substring(0, keep).trimEnd() + "…"
    }
}
