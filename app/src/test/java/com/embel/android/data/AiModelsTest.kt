package com.embel.android.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Choosing the AI model that answers in the brand conversation. */
class AiModelsTest {
    /** The models as `GET /api/models` lists them. */
    private val listed = Http.json.decodeFromJsonElement<List<AiModelOption>>(
        Json.parseToJsonElement(
            """
            [{"id":"default","name":"Embel default","provider":"OpenAI","description":"OpenAI’s GPT models","creditMultiplier":1},
             {"id":"claude-sonnet-5-6","name":"Claude Sonnet 5.6","provider":"Anthropic","description":"Balanced for most brands","creditMultiplier":1},
             {"id":"claude-opus-5-6","name":"Claude Opus 5.6","provider":"Anthropic","description":"Most thoughtful","creditMultiplier":2}]
            """.trimIndent(),
        ),
    )

    private val open = OpenTurn(
        turnId = "t1", kind = "strategy.competitors", inputRevision = 6, idempotencyKey = "key-t1", next = OpenTurn.Next.Ask,
    )

    @Test
    fun saysWhatAModelCostsAboveTheUsual() {
        assertEquals(
            listOf("OpenAI’s GPT models", "Balanced for most brands", "Most thoughtful · 2×\u00A0the\u00A0credits"),
            listed.map { it.detail },
        )
    }

    @Test
    fun withoutAChoiceEmbelsDefaultAnswers() {
        val selection = AiModelSelection(listed)
        assertTrue(selection.hasChoice)
        assertEquals(AiModelOption.DEFAULT_ID, selection.chosen?.id)
        assertNull(selection.requested)
    }

    @Test
    fun aSavedChoiceIsSentEvenBeforeTheListIsKnown() {
        val selection = AiModelSelection(saved = "claude-opus-5-6")
        assertFalse(selection.hasChoice)
        assertEquals("claude-opus-5-6", selection.requested)
        assertEquals("Claude Opus 5.6", selection.copy(options = listed).chosen?.name)
        assertEquals("claude-opus-5-6", selection.copy(options = listed).requested)
    }

    @Test
    fun aModelNoLongerListedCountsAsTheDefault() {
        val selection = AiModelSelection(listed.take(1), saved = "claude-opus-5-6")
        assertFalse(selection.hasChoice)
        assertEquals(AiModelOption.DEFAULT_ID, selection.chosen?.id)
        assertNull(selection.requested)
    }

    @Test
    fun askingEmbelNamesTheModelOnlyWhenThereIsOne() {
        assertEquals(
            Json.parseToJsonElement("""{"kind":"strategy.competitors","idempotencyKey":"key-t1","input":{"expectedRevision":6}}"""),
            open.request(model = null),
        )
        assertEquals(
            Json.parseToJsonElement(
                """{"kind":"strategy.competitors","idempotencyKey":"key-t1","input":{"expectedRevision":6,"model":"claude-sonnet-5-6"}}""",
            ),
            open.request(model = "claude-sonnet-5-6"),
        )
    }

    @Test
    fun aModelThatWasSwitchedOffIsSaid() {
        assertEquals(WebApiError.ModelUnavailable, WebApiError.from(409, "model_unavailable"))
        assertEquals(WebApiError.Busy, WebApiError.from(409, "conflict"))
    }
}
