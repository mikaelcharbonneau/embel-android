package com.embel.android.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.net.URI

/** A run the server accepted (`/api/projects/{id}/generations`). Its progress comes with the conversation. */
@Serializable
data class GenerationRun(val id: String, val status: String? = null)

/**
 * A brand's conversation as the server assembles it for the apps (`/api/app/brands/{id}/conversation`;
 * docs/iphone-app-access.md in the web app's repository).
 */
data class BrandConversation(
    val projectId: String,
    val title: String,
    val revision: Int,
    /** The interview's open step, "complete" after the last one, or null before it has started. */
    val stage: String?,
    val items: List<ConversationItem>,
    /** The turn whose options the person can still answer, if any. */
    val choiceTurnId: String?,
    val open: OpenTurn?,
) {
    val openTurn: Turn? get() = turn(open?.turnId)
    val choiceTurn: Turn? get() = turn(choiceTurnId)

    private fun turn(id: String?): Turn? =
        if (id == null) null else items.filterIsInstance<ConversationItem.TurnItem>().firstOrNull { it.turn.id == id }?.turn

    companion object {
        /** Reads the server's answer; throws [WebApiError.UnexpectedAnswer] when a field the app needs is missing. */
        fun from(element: JsonElement): BrandConversation {
            val root = element.obj()
            val items = root.array("items").map { item ->
                val obj = item.obj()
                if (obj.string("kind") == "user") {
                    ConversationItem.User(id = obj.required("id"), text = obj.required("text"))
                } else {
                    ConversationItem.TurnItem(Turn.from(obj))
                }
            }
            return BrandConversation(
                projectId = root.required("projectId"),
                title = root.required("title"),
                revision = root.int("revision") ?: throw WebApiError.UnexpectedAnswer,
                stage = root.string("stage"),
                items = items,
                choiceTurnId = root.string("choiceTurnId"),
                open = (root["open"] as? JsonObject)?.let(OpenTurn::from),
            )
        }
    }
}

/** The turn that waits for Embel or for the person, with what to send to ask Embel for it. */
data class OpenTurn(
    val turnId: String,
    val kind: String,
    val inputRevision: Int,
    val idempotencyKey: String,
    /** What the open turn needs now, as the server works it out. */
    val next: Next,
) {
    enum class Next {
        /** Start its run. One the person asked for, never by itself on opening a brand. */
        Ask,
        /** Embel is working on it. */
        Wait,
        /** Embel's reply settles something by itself; apply it. */
        Advance,
        /** It is the person's turn. */
        Reply,
        /** Its run did not finish. */
        Failed,
    }

    /** What asks Embel for this turn. [model] is the AI model the person picked, or null for Embel's default. */
    fun request(model: String?): JsonObject = buildJsonObject {
        put("kind", kind)
        put("idempotencyKey", idempotencyKey)
        putJsonObject("input") {
            put("expectedRevision", inputRevision)
            if (model != null) put("model", model)
        }
    }

    companion object {
        fun from(obj: JsonObject) = OpenTurn(
            turnId = obj.required("turnId"),
            kind = obj.required("kind"),
            inputRevision = obj.int("inputRevision") ?: throw WebApiError.UnexpectedAnswer,
            idempotencyKey = obj.required("idempotencyKey"),
            next = when (obj.string("next")) {
                "ask" -> Next.Ask
                "wait" -> Next.Wait
                "advance" -> Next.Advance
                "reply" -> Next.Reply
                "failed" -> Next.Failed
                else -> throw WebApiError.UnexpectedAnswer
            },
        )
    }
}

sealed interface ConversationItem {
    val key: String

    data class User(val id: String, val text: String) : ConversationItem {
        override val key get() = "user-$id"
    }

    data class TurnItem(val turn: Turn) : ConversationItem {
        override val key get() = "turn-${turn.id}"
    }
}

data class Turn(
    val id: String,
    val stage: String,
    val status: Status,
    val reply: GuidedReply?,
    /** The options the person chose under this turn, once they answered it. */
    val chosenOptionIds: List<String>?,
    /** Embel's thoughts on this turn (summaries of its reasoning), live while it works. */
    val thoughts: List<ThoughtPart> = emptyList(),
    /** How long Embel thought, once its work finished. */
    val thoughtSeconds: Int? = null,
    /** This person's rating of the reply: "up", "down" or null. */
    val feedback: String? = null,
) {
    enum class Status { NotStarted, Working, Failed, Answered }

    companion object {
        fun from(obj: JsonObject) = Turn(
            id = obj.required("id"),
            stage = obj.required("stage"),
            status = when (obj.string("status")) {
                "not_started" -> Status.NotStarted
                "working" -> Status.Working
                "failed" -> Status.Failed
                "answered" -> Status.Answered
                else -> throw WebApiError.UnexpectedAnswer
            },
            reply = (obj["reply"] as? JsonObject)?.let(GuidedReply::from),
            chosenOptionIds = (obj["chosenOptionIds"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
            // Absent from older servers.
            thoughts = (obj["thoughts"] as? JsonArray)?.mapNotNull { part ->
                val item = part as? JsonObject ?: return@mapNotNull null
                ThoughtPart(title = item.string("title"), text = item.string("text") ?: "")
            } ?: emptyList(),
            thoughtSeconds = obj.int("thoughtSeconds"),
            feedback = obj.string("feedback")?.takeIf { it == "up" || it == "down" },
        )
    }
}

/** One of Embel's thoughts: an optional heading ("Comparing brands") and its text. Model text, shown as plain text. */
data class ThoughtPart(val title: String?, val text: String)

/** "Thought for 12 seconds", "Thought for 2 minutes", as on the web. */
fun thoughtDurationLabel(seconds: Int?): String {
    if (seconds == null) return "Thought"
    if (seconds < 60) return "Thought for $seconds second${if (seconds == 1) "" else "s"}"
    val minutes = Math.round(seconds / 60.0).toInt()
    return "Thought for $minutes minute${if (minutes == 1) "" else "s"}"
}

/** Embel's reply in the brand conversation (`guidedReplySchema` in the web app). */
data class GuidedReply(
    val turnId: String,
    val stage: String,
    val kind: String,
    val message: String,
    val question: String?,
    val selectionMode: String?,
    val options: List<GuidedOption>,
) {
    val single: Boolean get() = selectionMode == "single"

    companion object {
        fun from(obj: JsonObject) = GuidedReply(
            turnId = obj.required("turnId"),
            stage = obj.required("stage"),
            kind = obj.required("kind"),
            message = obj.required("message"),
            question = obj.string("question"),
            selectionMode = obj.string("selectionMode"),
            options = (obj["options"] as? JsonArray)?.map { GuidedOption.from(it.obj()) } ?: emptyList(),
        )
    }
}

/** One choice Embel offers: a competitor, an audience, a positioning, a personality or a slogan. */
data class GuidedOption(
    val id: String,
    val label: String,
    val description: String,
    val recommended: Boolean,
    val recommendationReason: String?,
    /** The competitor's website, when the option is one. */
    val url: String?,
) {
    /** The competitor's website without "https://" and "www.", for showing. */
    val displayUrl: String?
        get() {
            val host = url?.let { runCatching { URI(it).host }.getOrNull() } ?: return null
            return host.removePrefix("www.")
        }

    companion object {
        fun from(obj: JsonObject): GuidedOption {
            // Each stage has its own payload shape; what a stage does not have is simply absent.
            val payload = obj["payload"] as? JsonObject
            return GuidedOption(
                id = obj.required("id"),
                label = obj.required("label"),
                description = obj.required("description"),
                recommended = (obj["recommended"] as? JsonPrimitive)?.booleanOrNull ?: throw WebApiError.UnexpectedAnswer,
                recommendationReason = obj.string("recommendationReason"),
                url = payload?.string("url"),
            )
        }
    }
}

/** The four steps of the brand journey, and where an interview stage sits in them. */
enum class JourneyStep(val number: Int, val title: String) {
    Strategy(1, "Strategy"), Voice(2, "Voice"), Identity(3, "Identity"), Assets(4, "Assets");

    companion object {
        private val parts = mapOf(
            "competitors" to "Competitors", "audience" to "Audience", "positioning" to "Positioning",
            "personality" to "Personality", "slogan" to "Slogan",
        )

        /** The interview covers Strategy and the start of Voice; once it is complete, Name is next. */
        fun of(stage: String?): JourneyStep = when (stage) {
            "personality", "slogan", "complete" -> Voice
            else -> Strategy
        }

        /** "Strategy · Competitors", as the web app names a step and its part. */
        fun label(stage: String?): String {
            if (stage == null) return "Strategy"
            if (stage == "complete") return "Voice · Name"
            val step = of(stage)
            return parts[stage]?.let { "${step.title} · $it" } ?: step.title
        }

        fun partTitle(stage: String): String = parts[stage] ?: stage.replaceFirstChar { it.uppercase() }
    }
}

/** When a turn names its step ("Strategy · Competitors") above itself. */
object StepLabel {
    /**
     * The step the brand is at now is named by the header; an earlier step is named once, where
     * it begins, and later turns of it stay quiet.
     */
    fun isShown(stage: String, previousStage: String?, currentStage: String?): Boolean {
        if (stage == currentStage) return false
        return stage != previousStage
    }

    /** For each of Embel's turns, the stage of Embel's turn before it (null for the first). */
    fun previousStages(items: List<ConversationItem>): Map<String, String?> {
        val result = mutableMapOf<String, String?>()
        var last: String? = null
        for (item in items) {
            if (item is ConversationItem.TurnItem) {
                result[item.turn.id] = last
                last = item.turn.stage
            }
        }
        return result
    }
}

// Lenient JSON reading helpers for the answers above.

internal fun JsonElement.obj(): JsonObject = this as? JsonObject ?: throw WebApiError.UnexpectedAnswer

internal fun JsonObject.array(name: String): JsonArray = this[name] as? JsonArray ?: throw WebApiError.UnexpectedAnswer

internal fun JsonObject.string(name: String): String? {
    val value = this[name]
    if (value == null || value is JsonNull) return null
    return (value as? JsonPrimitive)?.takeIf { it.isString }?.content
}

internal fun JsonObject.required(name: String): String = string(name) ?: throw WebApiError.UnexpectedAnswer

internal fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull
