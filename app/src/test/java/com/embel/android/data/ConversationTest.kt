package com.embel.android.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Reading Embel's thoughts and the person's ratings from the conversation, as the web app sends them. */
class ConversationTest {
    private fun conversation(turn: String) = BrandConversation.from(
        Json.parseToJsonElement(
            """{"projectId":"p","title":"T","revision":2,"stage":"competitors","choiceTurnId":null,"open":null,
            "items":[$turn]}""",
        ),
    )

    @Test
    fun readsThoughtsTimeAndRating() {
        val turn = (conversation(
            """{"kind":"turn","id":"t1","stage":"competitors","status":"working","reply":null,"chosenOptionIds":null,
            "thoughts":[{"title":"Comparing","text":"Three rivals."},{"title":null,"text":"More."}],
            "thoughtSeconds":12,"feedback":"down"}""",
        ).items.single() as ConversationItem.TurnItem).turn
        assertEquals(listOf(ThoughtPart("Comparing", "Three rivals."), ThoughtPart(null, "More.")), turn.thoughts)
        assertEquals(12, turn.thoughtSeconds)
        assertEquals("down", turn.feedback)
    }

    @Test
    fun readsOlderServersWithoutThem() {
        val turn = (conversation(
            """{"kind":"turn","id":"t1","stage":"competitors","status":"not_started","reply":null,"chosenOptionIds":null}""",
        ).items.single() as ConversationItem.TurnItem).turn
        assertEquals(emptyList<ThoughtPart>(), turn.thoughts)
        assertNull(turn.thoughtSeconds)
        assertNull(turn.feedback)
    }

    @Test
    fun labelsHowLongEmbelThought() {
        assertEquals("Thought for 1 second", thoughtDurationLabel(1))
        assertEquals("Thought for 12 seconds", thoughtDurationLabel(12))
        assertEquals("Thought for 2 minutes", thoughtDurationLabel(125))
        assertEquals("Thought", thoughtDurationLabel(null))
    }
}
