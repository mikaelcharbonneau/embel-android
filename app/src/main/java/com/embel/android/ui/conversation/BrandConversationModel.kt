package com.embel.android.ui.conversation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.embel.android.data.AttachedPicture
import com.embel.android.data.AttachmentLimits
import com.embel.android.data.BrandConversation
import com.embel.android.data.EmbelWebApi
import com.embel.android.data.OpenTurn
import com.embel.android.data.Turn
import com.embel.android.data.WebApiError
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A brand's conversation with Embel: the Strategy and Voice interview (competitors, audience,
 * positioning, personality). The server assembles the conversation; this model starts brands,
 * asks Embel for the open step, saves the person's answers and follows the work. The same steps
 * as the iPhone app's BrandConversationModel.
 */
class BrandConversationModel private constructor(
    /** The person's first message, shown while a brand started here is being saved. */
    val prompt: String?,
    private var projectId: String?,
    /** The name to show until the conversation has loaded. */
    val initialTitle: String,
    private var startFiles: List<AttachedPicture>,
    private val api: EmbelWebApi?,
    /** Which AI model answers, read each time Embel is asked. */
    val aiModels: AiModelChoice,
    parent: CoroutineScope,
    /** A brand started here asks for its competitor research by itself, as the website's Home does. */
    private var askWhenLoaded: Boolean,
) {
    sealed interface Phase {
        /** Saving the new brand. */
        data object Saving : Phase
        /** Reading the conversation for the first time. */
        data object Loading : Phase
        data object Ready : Phase
        /** Nothing could be shown at all. */
        data class Failed(val message: String) : Phase
    }

    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job)

    var phase: Phase by mutableStateOf(if (projectId == null) Phase.Saving else Phase.Loading)
        private set
    var conversation: BrandConversation? by mutableStateOf(null)
        private set
    /** A request is on its way (asking Embel, or saving an answer). */
    var sending by mutableStateOf(false)
        private set
    /** The last action failed; the conversation itself is still shown. */
    var actionError: String? by mutableStateOf(null)
        private set
    /** What is happening to attached pictures, for the line above the reply box. */
    var filesStatus: String? by mutableStateOf(null)
        private set
    /** The options ticked in a multiple-choice question, before Send. */
    val ticked = mutableStateListOf<String>()
    /** Ratings changed here, by turn, until a reading of the conversation confirms them ("" = cleared). */
    private val ratings = mutableStateMapOf<String, String>()
    /** A rating could not be saved. */
    var feedbackError: String? by mutableStateOf(null)
        private set
    /** Turns whose reply arrived while the conversation was open: shown word by word, once. */
    val arrived = mutableStateListOf<String>()

    /** Counts the turns Embel could not finish while the conversation was open. */
    var failures by mutableIntStateOf(0)
        private set

    /** Kept for retries: the same key makes the server return the same brand, never a second one. */
    private val requestKey = UUID.randomUUID()
    /** Ids of pictures already uploaded, by picture, so a retry uploads nothing twice. */
    private val uploaded = mutableMapOf<UUID, String>()
    /** Turns whose reply was already applied here: at most one advance each, so nothing can loop. */
    private val advanced = mutableSetOf<String>()

    val projectIdOrNull: String? get() = projectId

    /** A request is on its way or Embel is working on the open turn: nothing can be sent. */
    val working: Boolean get() = sending || conversation?.open?.next == OpenTurn.Next.Wait

    val title: String get() = conversation?.title ?: initialTitle

    init {
        load()
    }

    /** Loads the conversation and follows it while Embel works. Call again to retry after a failure. */
    fun load() {
        val api = api ?: return
        scope.launch {
            try {
                if (projectId == null) {
                    phase = Phase.Saving
                    projectId = api.startBrand(prompt ?: "", requestKey).id
                }
                val projectId = projectId ?: return@launch
                // The pictures join the brand before research is asked for, so the first reading
                // covers them, as on the website's Home.
                if (startFiles.isNotEmpty()) {
                    addToBrand(startFiles, api, projectId)
                    startFiles = emptyList()
                }
                if (conversation == null) phase = Phase.Loading
                conversation = api.conversation(projectId)
                phase = Phase.Ready
                // A brand started here asks for its research; a brand opened from a list never
                // starts AI work by itself.
                val ask = askWhenLoaded
                askWhenLoaded = false
                settle(api, projectId, mayAsk = ask)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val message = WebApiError.messageFor(error)
                if (conversation == null) phase = Phase.Failed(message) else actionError = message
            }
        }
    }

    /** Asks Embel for the open turn. One deliberate tap; the server's key keeps it to one run. */
    fun ask() = act { _, _ -> }

    /** Saves the person's choice, then asks Embel for the next step, as the website's Send does. */
    fun answer(turn: Turn, optionIds: List<String>) {
        if (optionIds.isEmpty()) return
        act { api, projectId ->
            val revision = conversation?.revision ?: return@act
            conversation = api.answer(projectId, turn.id, optionIds, revision)
            ticked.clear()
        }
    }

    /** This person's rating of a reply, with any change made here. */
    fun rating(turn: Turn): String? = ratings[turn.id]?.ifEmpty { null } ?: if (turn.id in ratings) null else turn.feedback

    /**
     * Thumbs up or down on one of Embel's replies; the same thumb again clears it. Shown at once,
     * and put back as it was when it could not be saved.
     */
    fun rate(turn: Turn, thumb: String) {
        val api = api ?: return
        val projectId = projectId ?: return
        val previous = rating(turn)
        val next = if (previous == thumb) null else thumb
        ratings[turn.id] = next ?: ""
        feedbackError = null
        scope.launch {
            try {
                api.rateReply(projectId, turn.id, next)
            } catch (error: CancellationException) {
                ratings[turn.id] = previous ?: ""
                throw error
            } catch (_: Exception) {
                ratings[turn.id] = previous ?: ""
                feedbackError = "Your feedback couldn’t be saved. Try again."
            }
        }
    }

    /**
     * Try again: asks Embel the open question again, as a new turn, for its credits like the first
     * ask. The earlier reply stays in the conversation.
     */
    fun retry(turn: Turn) = act { api, projectId ->
        val revision = conversation?.revision ?: return@act
        conversation = api.retry(projectId, turn.id, revision)
    }

    /** Whether Try again is offered under a turn: the open turn, once Embel finished it, before the interview is complete. */
    fun canRetry(turn: Turn): Boolean {
        val conversation = conversation ?: return false
        if (conversation.stage == "complete" || conversation.open?.turnId != turn.id) return false
        return turn.status == Turn.Status.Answered || turn.status == Turn.Status.Failed
    }

    /** A newer reading of the conversation: notes which replies arrived in it. */
    private fun received(next: BrandConversation) {
        val before = conversation?.items.orEmpty()
            .filterIsInstance<com.embel.android.data.ConversationItem.TurnItem>()
            .filter { it.turn.status != Turn.Status.Answered }
        val waiting = before.map { it.turn.id }.toSet()
        val unfailed = before.filter { it.turn.status != Turn.Status.Failed }.map { it.turn.id }.toSet()
        for (item in next.items.filterIsInstance<com.embel.android.data.ConversationItem.TurnItem>()) {
            if (item.turn.status == Turn.Status.Answered && item.turn.id in waiting && item.turn.id !in arrived) arrived.add(item.turn.id)
            if (item.turn.status == Turn.Status.Failed && item.turn.id in unfailed) failures += 1
            // A rating read from the server is the truth again.
            if (ratings[item.turn.id] == (item.turn.feedback ?: "")) ratings.remove(item.turn.id)
        }
        conversation = next
    }

    fun toggle(optionId: String) {
        if (optionId in ticked) ticked.remove(optionId) else ticked.add(optionId)
    }

    /**
     * Saves a reply the person typed, then asks Embel to read it, as the website's reply box does.
     * [saved] runs as soon as the reply is saved, so the box can clear then and keeps the text when
     * it could not be saved. Pictures attached to the reply are added to the brand and read by
     * Embel (no credits) first; [filesAdded] runs once they belong to the brand.
     */
    fun send(text: String, attachments: List<AttachedPicture>, filesAdded: () -> Unit, saved: () -> Unit) {
        act { api, projectId ->
            if (attachments.isNotEmpty()) {
                try {
                    filesStatus = "Adding your files…"
                    addToBrand(attachments, api, projectId)
                    filesAdded()
                    filesStatus = "Embel is reading your files…"
                    readFiles(api, projectId)
                } finally {
                    filesStatus = null
                }
            }
            val revision = conversation?.revision ?: return@act
            conversation = api.message(projectId, text, revision)
            saved()
        }
    }

    /** How many more files this brand can hold, or `null` when that could not be read. */
    suspend fun fileRoom(): Int? {
        val api = api ?: return null
        val projectId = projectId ?: return null
        val held = runCatching { api.attachedFileCount(projectId) }.getOrNull() ?: return null
        return maxOf(0, AttachmentLimits.MAX_FILES - held)
    }

    fun clearError() {
        actionError = null
    }

    /** Stops following the conversation when the brand is closed. Nothing on the server is cancelled. */
    fun stop() {
        job.cancel()
    }

    /** Uploads the pictures (each once, even across retries) and adds them to the brand. */
    private suspend fun addToBrand(pictures: List<AttachedPicture>, api: EmbelWebApi, projectId: String) {
        val ids = pictures.map { picture -> uploaded[picture.id] ?: api.upload(picture).also { uploaded[picture.id] = it } }
        api.attach(projectId, ids)
    }

    /**
     * Asks for the reading and waits for it, at most 200 seconds. A reading that fails or runs
     * long never holds the message back: the files stay with the brand and the next Strategy step
     * reads them.
     */
    private suspend fun readFiles(api: EmbelWebApi, projectId: String) {
        val runId = runCatching { api.readAttachedFiles(projectId) }.getOrNull() ?: return
        val deadline = System.currentTimeMillis() + 200_000
        while (System.currentTimeMillis() < deadline) {
            delay(2_500)
            val reading = runCatching { api.isReadingAttachedFiles(projectId, runId) }.getOrNull()
            if (reading != true) return
        }
    }

    /** One thing the person asked for: the change itself, then whatever follows from it. */
    private fun act(change: suspend (EmbelWebApi, String) -> Unit) {
        val api = api ?: return
        val projectId = projectId ?: return
        if (conversation == null || sending) return
        sending = true
        actionError = null
        scope.launch {
            try {
                change(api, projectId)
                sending = false
                settle(api, projectId, mayAsk = true)
            } catch (error: CancellationException) {
                sending = false
                throw error
            } catch (_: WebApiError.Busy) {
                // The brand changed somewhere else (the website, another device): show where it is now.
                sending = false
                conversation = runCatching { api.conversation(projectId) }.getOrNull() ?: conversation
                actionError = "This brand changed somewhere else. Here is where it is now."
            } catch (error: Exception) {
                sending = false
                actionError = WebApiError.messageFor(error)
            }
        }
    }

    /**
     * Carries the open turn as far as it goes without the person: waits while Embel works, applies
     * a reply that settles something by itself, and, only when the person's own action led here
     * ([mayAsk]), asks Embel for the turn that opens.
     */
    private suspend fun settle(api: EmbelWebApi, projectId: String, mayAsk: Boolean) {
        val asked = mutableSetOf<String>()
        while (true) {
            val open = conversation?.open ?: return
            when (open.next) {
                OpenTurn.Next.Wait -> {
                    // Read every few seconds while Embel works, as the website does.
                    delay(3_000)
                    received(api.conversation(projectId))
                }
                OpenTurn.Next.Advance -> {
                    val revision = conversation?.revision ?: return
                    if (!advanced.add(open.turnId)) return
                    received(api.advance(projectId, open.turnId, revision))
                }
                OpenTurn.Next.Ask -> {
                    if (!mayAsk || !asked.add(open.turnId)) return
                    sending = true
                    try {
                        api.ask(projectId, open, aiModels.selection.requested)
                        conversation = api.conversation(projectId)
                    } catch (error: WebApiError.ModelUnavailable) {
                        // Never answered by another model without a word: the message says so, and the
                        // next try uses Embel's default.
                        aiModels.drop(api)
                        throw error
                    } finally {
                        sending = false
                    }
                }
                OpenTurn.Next.Reply, OpenTurn.Next.Failed -> return
            }
        }
    }

    companion object {
        /** A brand started from the person's first message. */
        fun started(
            prompt: String, attachments: List<AttachedPicture>, api: EmbelWebApi?, aiModels: AiModelChoice, scope: CoroutineScope,
        ) = BrandConversationModel(prompt, null, "New brand", attachments, api, aiModels, scope, askWhenLoaded = true)

        /** An existing brand, opened from a list. */
        fun existing(projectId: String, title: String, api: EmbelWebApi?, aiModels: AiModelChoice, scope: CoroutineScope) =
            BrandConversationModel(null, projectId, title, emptyList(), api, aiModels, scope, askWhenLoaded = false)
    }
}
