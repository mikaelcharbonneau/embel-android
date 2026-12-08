package com.embel.android.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The naming and reading rules the app shares with the web app and the iPhone app. */
class RulesTest {
    @Test
    fun libraryNamesKinds() {
        assertEquals("Direction board", LibraryLabels.title("logo_identity_system"))
        assertEquals("Logo mockup", LibraryLabels.title("logo_mockup"))
        assertEquals("Primary mark", LibraryLabels.title("Primary mark"))
        assertEquals("Saved file", LibraryLabels.title("  "))
        assertEquals(LibraryLabels.Section.BrandImages, LibraryLabels.section("social_profile"))
    }

    @Test
    fun libraryNumbersFilesOldestFirst() {
        fun item(id: String, kind: String, at: String) =
            LibraryItem(id, kind, at, chosen = false, projectId = "p1", projectTitle = "Kestrel", displayedVersion = null)
        val items = listOf(
            item("c", "logo_concept", "2026-12-03T00:00:00Z"),
            item("b", "logo_concept", "2026-12-02T00:00:00Z"),
            item("a", "banner", "2026-12-01T00:00:00Z"),
        )
        val brand = LibraryBrand.group(items, numbered = true, names = mapOf("p1" to "Kestrel Coffee")).single()
        assertEquals("Kestrel Coffee", brand.name)
        val concepts = brand.sections.first { it.first == LibraryLabels.Section.LogoConcepts }.second
        assertEquals(listOf("Logo concept 2", "Logo concept 1"), concepts.map { it.name })
        // A single banner keeps its plain name.
        assertEquals("Banner", brand.sections.first { it.first == LibraryLabels.Section.BrandImages }.second.single().name)
    }

    @Test
    fun journeyLabels() {
        assertEquals("Strategy · Competitors", JourneyStep.label("competitors"))
        assertEquals("Voice · Personality", JourneyStep.label("personality"))
        assertEquals("Voice · Name", JourneyStep.label("complete"))
        assertEquals("Strategy", JourneyStep.label(null))
        assertTrue(StepLabel.isShown("competitors", previousStage = null, currentStage = "audience"))
        assertFalse(StepLabel.isShown("audience", previousStage = "competitors", currentStage = "audience"))
        assertFalse(StepLabel.isShown("competitors", previousStage = "competitors", currentStage = "audience"))
    }

    @Test
    fun timestamps() {
        assertEquals("2026-12-08T10:00:00.123Z", Timestamps.filterValue("2026-12-08T10:00:00.123+00:00"))
        assertEquals(1_796_724_000L, Timestamps.parse("2026-12-08T10:00:00+00:00")?.epochSecond)
        assertNull(Timestamps.parse("not a date"))
    }

    @Test
    fun errorsReadAsTheWebAppMeansThem() {
        assertEquals(WebApiError.OutOfCredits, WebApiError.from(402, "insufficient_credits"))
        assertEquals(WebApiError.DailyLimit, WebApiError.from(429, "daily_limit"))
        assertEquals(WebApiError.TooManyRequests, WebApiError.from(429, null))
        assertEquals(WebApiError.Refused("reauthentication_required"), WebApiError.from(403, "reauthentication_required"))
    }

    @Test
    fun conversationReadsTheServerAnswer() {
        val answer = Json.parseToJsonElement(
            """
            {"projectId":"p1","title":"Untitled brand","revision":3,"stage":"audience","choiceTurnId":"t2",
             "items":[
               {"kind":"user","id":"m1","text":"A coffee shop"},
               {"kind":"turn","id":"t2","stage":"audience","status":"answered","chosenOptionIds":null,
                "reply":{"turnId":"t2","stage":"audience","kind":"proposal","message":"Here are audiences.",
                  "question":"Who is it for?","selectionMode":"multiple",
                  "options":[{"id":"o1","label":"Commuters","description":"People on the way to work","recommended":true,
                    "payload":{"url":"https://www.example.com/x"}}]}}],
             "open":{"turnId":"t2","kind":"strategy.audience","inputRevision":3,"idempotencyKey":"k","next":"reply"}}
            """.trimIndent(),
        )
        val conversation = BrandConversation.from(answer)
        assertEquals(3, conversation.revision)
        assertEquals("t2", conversation.choiceTurn?.id)
        assertEquals(OpenTurn.Next.Reply, conversation.open?.next)
        val option = conversation.choiceTurn!!.reply!!.options.single()
        assertEquals("example.com", option.displayUrl)
        assertFalse(conversation.choiceTurn!!.reply!!.single)
    }
}
