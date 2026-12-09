package com.embel.android.data

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StylesTest {
    @Test
    fun sampleStyleNamesFromLabelsAndFillsThePalette() {
        val built = SampleStyle.build(
            labels = listOf("The linen shirt on a chair", "Oak table in daylight"),
            colours = listOf("#112233", "#FFFFFF"),
            hasBranding = false,
        )
        assertEquals("Linen and oak", built.name)
        assertEquals(5, built.palette.size)
        // Lightest first.
        assertEquals("#ffffff", built.palette.first().hex)
        assertEquals("Ground", built.palette.first().name)
        // Without a Library picture, Logo and Type are guesses.
        assertTrue(built.rules.filter { it.heading == StyleRuleHeading.Logo }.all { it.inferred })
        assertFalse(built.rules.filter { it.heading == StyleRuleHeading.Colour }.any { it.inferred })
        assertEquals(15, built.rules.size)
    }

    @Test
    fun promptFollowsTheLibraryOrder() {
        val rules = listOf(
            StyleRule("1", StyleRuleHeading.Logo, StyleRuleLevel.Must, "A light serif wordmark"),
            StyleRule("2", StyleRuleHeading.Colour, StyleRuleLevel.Must, "Warm off-white"),
            StyleRule("3", StyleRuleHeading.Layout, StyleRuleLevel.Should, "Centred"),
            StyleRule("4", StyleRuleHeading.Imagery, StyleRuleLevel.Never, "Studio flash"),
            StyleRule("5", StyleRuleHeading.Type, StyleRuleLevel.Must, "  "),
        )
        assertEquals(
            "A quiet linen look. The logo: a light serif wordmark. It has warm off-white. Often centred. No studio flash.",
            SampleStyle.prompt("Quiet linen", rules),
        )
    }

    @Test
    fun changesAlwaysCarryTheRevisionAndPaletteNames() {
        val json = StyleChanges(
            expectedRevision = null,
            style = StyleChanges.Fields(name = "Calm", palette = listOf(StylePaletteColour("#ffffff", null))),
        ).toJson()
        assertEquals(JsonNull, json["expectedRevision"])
        val style = json["style"]!!.jsonObject
        assertEquals(JsonPrimitive("Calm"), style["name"])
        assertEquals(JsonNull, style["palette"]!!.jsonArray.first().jsonObject["name"])
        assertFalse("upsertItems" in json)
        assertFalse("removeItemIds" in json)
    }

    @Test
    fun boardItemsDecodeFromTheServer() {
        val text = """
            {"style":{"id":"a","workspaceId":"w","createdBy":null,"name":"Calm","description":null,"status":"draft",
             "palette":[],"rules":[{"id":"r","heading":"colour","level":"never","text":"Neon","inferred":false}],
             "stylePrompt":null,"boardNote":null,"coverItemId":null,"revision":3,"createdAt":"x","updatedAt":"y"},
             "board":[{"id":"i","source":{"kind":"file","origin":"upload","fileId":"f","name":"Poster","mimeType":"image/png","width":200,"height":100},
             "x":1,"y":2,"w":200,"z":1,"note":null,"addedAt":"t","previewUrl":"/api/styles/a/items/i/image"}]}
        """.trimIndent()
        val detail = Http.json.decodeFromString(CustomStyleDetail.serializer(), text)
        assertEquals(3, detail.style.revision)
        assertEquals(StyleRuleLevel.Never, detail.style.rules.single().level)
        assertEquals(0.5f, detail.board.single().aspect)
        assertEquals("Poster", detail.board.single().label)
    }

    @Test
    fun namedConflictsKeepTheirCode() {
        assertEquals("style_changed", WebApiError.from(409, "style_changed").serverCode)
        assertEquals("workspace_full", WebApiError.from(409, "workspace_full").serverCode)
        assertEquals(WebApiError.Busy, WebApiError.from(409, "generation_active"))
    }

    @Test
    fun unsplashLinksCarryTheReferral() {
        assertEquals(
            "https://unsplash.com/@kim?utm_source=embel&utm_medium=referral",
            StockPhoto.withUtm("https://unsplash.com/@kim?utm_source=other"),
        )
    }
}
