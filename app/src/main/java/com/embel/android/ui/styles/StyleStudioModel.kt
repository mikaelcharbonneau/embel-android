package com.embel.android.ui.styles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.embel.android.data.CustomStyleDetail
import com.embel.android.data.CustomStyleSummary
import com.embel.android.data.EmbelWebApi
import com.embel.android.data.SampleStyle
import com.embel.android.data.StockPhoto
import com.embel.android.data.StyleChanges
import com.embel.android.data.StyleLimits
import com.embel.android.data.StylePaletteColour
import com.embel.android.data.StylePlacement
import com.embel.android.data.StyleRule
import com.embel.android.data.StyleRuleHeading
import com.embel.android.data.StyleRuleLevel
import com.embel.android.data.StyleStatus
import com.embel.android.data.WebApiError
import com.embel.android.data.Wording
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.roundToInt

/**
 * A picture on the moodboard, as the screen holds it: where it is, its note, how to show it, and
 * what is needed to send it again if adding it failed.
 */
data class BoardPicture(
    val id: String,
    /** Stops one picture being added twice: "stock:<id>", "library:<version>", "upload:<uuid>". */
    val key: String,
    val x: Int,
    val y: Int,
    val w: Int,
    val z: Int,
    val note: String?,
    val label: String,
    /** Height over width. */
    val aspect: Float,
    val preview: BoardPreview,
    val origin: Origin,
    /** The picture's average colour, used by the sample palette (stock photos only). */
    val colour: String?,
    /** On the server already. */
    val sent: Boolean,
) {
    sealed interface Origin {
        /** From Stock: the search result, whose signed token adds it to the board. */
        data class Stock(val photo: StockPhoto) : Origin
        /** From the Library: the file version to copy. */
        data class Library(val versionId: String) : Origin
        /** From the device: the bytes to upload. */
        class Upload(val data: ByteArray, val mimeType: String, val name: String) : Origin
        /** Already on the board on the server (an opened style). */
        data class Stored(val kind: String) : Origin

        val fromLibrary: Boolean get() = this is Library || (this is Stored && kind == "library")
    }

    val credit: StockPhoto? get() = (origin as? Origin.Stock)?.photo
    val height: Int get() = (w * aspect).roundToInt()
}

/**
 * Create a custom style: the moodboard, then Rules and Preview, saved to the workspace as the
 * person works, the way the web app's screen and the iPhone app save (one request at a time, a
 * short pause before a save). It runs in the shell's scope, so turning or unfolding the device
 * keeps it.
 */
class StyleStudioModel private constructor(
    private val api: EmbelWebApi?,
    private val scope: CoroutineScope,
    val styleId: String,
    /** Opening an existing style: its name, for the title ("Edit <name>"). */
    val openedName: String?,
    private var created: Boolean,
) {
    enum class Step { Board, Rules, Preview }
    enum class Status { Ready, Loading, FailedToOpen }

    /** Why saving stopped. */
    enum class SaveProblem(val message: String) {
        Failed("Couldn’t save your latest changes. Try again."),
        ChangedElsewhere("This style changed in another window. Close it and open it again."),
        SignedOut("You’re signed out. Sign in again to keep saving."),
    }

    var status by mutableStateOf(if (created) Status.Loading else Status.Ready)
        private set
    var step by mutableStateOf(Step.Board)
    val board = mutableStateListOf<BoardPicture>()
    var selectedId: String? by mutableStateOf(null)
        private set
    var boardNote: String? by mutableStateOf(null)
        private set
    var draft by mutableStateOf("")
    var name by mutableStateOf("Untitled style")
        private set
    var palette: List<StylePaletteColour> by mutableStateOf(emptyList())
        private set
    val rules = mutableStateListOf<StyleRule>()
    var built by mutableStateOf(false)
        private set
    var building by mutableStateOf(false)
        private set
    var sampleSeed by mutableIntStateOf(0)
        private set
    /** A message about the board (a picture that couldn't be added, the board is full). */
    var notice: String? by mutableStateOf(null)
    var saveProblem: SaveProblem? by mutableStateOf(null)
        private set
    /** A save or an add is under way or waiting for its pause. */
    var saving by mutableStateOf(false)
        private set

    private var revision: Int? = null
    private var builtRules: List<StyleRule> = emptyList()
    private val dirtyItems = LinkedHashMap<String, StyleChanges.Item>()
    private val removedIds = LinkedHashSet<String>()
    private var fieldsDirty = false
    private var pause: Job? = null
    private var last: Job? = null
    private var queued = 0
    private var pausing = false

    val canBuild: Boolean get() = board.size >= StyleLimits.MIN_IMAGES_TO_BUILD
    val keysOnBoard: Set<String> get() = board.map { it.key }.toSet()
    val selected: BoardPicture? get() = board.firstOrNull { it.id == selectedId }
    val prompt: String get() = SampleStyle.prompt(name, rules)
    val rulesEdited: Boolean
        get() = rules.size != builtRules.size ||
            rules.zip(builtRules).any { (now, was) -> now.id != was.id || now.text != was.text || now.level != was.level }

    companion object {
        /** The board's size in board points (dp): pictures stay inside it. */
        const val CANVAS_WIDTH = 1400
        const val CANVAS_HEIGHT = 1000
        const val NEW_PICTURE_WIDTH = 200

        /** A new style: nothing is saved until the first picture lands. */
        fun creating(api: EmbelWebApi?, scope: CoroutineScope) =
            StyleStudioModel(api, scope, UUID.randomUUID().toString().lowercase(), openedName = null, created = false)

        /** An existing style, read from the server by [open]. */
        fun opening(summary: CustomStyleSummary, api: EmbelWebApi?, scope: CoroutineScope) =
            StyleStudioModel(api, scope, summary.id.lowercase(), openedName = summary.name, created = true)

        private val slots = listOf(48 to 88, 296 to 64, 544 to 104, 120 to 336, 392 to 312, 640 to 352)

        private fun cascade(count: Int): Pair<Int, Int> {
            val slot = slots[count % slots.size]
            val round = count / slots.size
            return (slot.first + round * 24) to (slot.second + round * 24)
        }
    }

    // Opening

    suspend fun open() {
        val api = api ?: return
        if (status == Status.Ready) return
        status = Status.Loading
        try {
            apply(api.style(styleId))
            status = Status.Ready
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            status = Status.FailedToOpen
        }
    }

    private fun apply(detail: CustomStyleDetail) {
        val style = detail.style
        revision = style.revision
        name = style.name
        palette = style.palette
        rules.clear()
        rules.addAll(style.rules)
        builtRules = style.rules
        boardNote = style.boardNote
        built = style.rules.isNotEmpty()
        step = if (built) Step.Rules else Step.Board
        board.clear()
        board.addAll(detail.board.map { item ->
            val photo = item.source.photo
            BoardPicture(
                id = item.id, key = photo?.let { "stock:${it.id}" } ?: "stored:${item.id}",
                x = item.x, y = item.y, w = item.w, z = item.z, note = item.note,
                label = item.label, aspect = item.aspect,
                preview = BoardPreview.of(item.previewUrl ?: "/api/styles/$styleId/items/${item.id}/image"),
                origin = photo?.let { BoardPicture.Origin.Stock(it) } ?: BoardPicture.Origin.Stored(item.source.origin ?: "upload"),
                colour = photo?.colour, sent = true,
            )
        })
    }

    // The board

    /** Adds a picture where it lands best: a loose cascade that stays in view. */
    private fun add(key: String, label: String, aspect: Float, preview: BoardPreview, origin: BoardPicture.Origin, colour: String?) {
        board.firstOrNull { it.key == key }?.let {
            selectedId = it.id
            return
        }
        if (board.size >= StyleLimits.MAX_IMAGES) {
            notice = "The board holds up to ${StyleLimits.MAX_IMAGES} images. Remove one to add another."
            return
        }
        val (x, y) = cascade(board.size)
        val picture = BoardPicture(
            id = UUID.randomUUID().toString().lowercase(), key = key, x = x, y = y, w = NEW_PICTURE_WIDTH,
            z = topZ + 1, note = null, label = label, aspect = aspect.coerceIn(0.2f, 5f), preview = preview,
            origin = origin, colour = colour, sent = false,
        )
        board += picture
        selectedId = picture.id
        send(picture)
    }

    fun addStock(photo: StockPhoto) = add(
        key = "stock:${photo.id}", label = photo.label,
        aspect = photo.height.toFloat() / maxOf(1, photo.width),
        preview = BoardPreview.Remote(photo.imageUrl), origin = BoardPicture.Origin.Stock(photo), colour = photo.colour,
    )

    /** [data] may be empty when the picture is on the board already (it is then only selected). */
    fun addLibrary(versionId: String, label: String, data: ByteArray) {
        val (width, height) = StyleImages.size(data) ?: (1 to 1)
        val key = "library:${versionId.lowercase()}"
        add(
            key = key, label = label, aspect = height.toFloat() / maxOf(1, width),
            preview = BoardPreview.Local(key, data), origin = BoardPicture.Origin.Library(versionId), colour = null,
        )
    }

    /** [key] names this upload, so adding it again after removing it uses the same one. */
    fun addUpload(key: String, data: ByteArray, mimeType: String, name: String, width: Int, height: Int) = add(
        key = key, label = name, aspect = height.toFloat() / maxOf(1, width),
        preview = BoardPreview.Local(key, data), origin = BoardPicture.Origin.Upload(data, mimeType, name), colour = null,
    )

    fun moveBy(id: String, dx: Float, dy: Float) {
        val index = board.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: return
        val picture = board[index]
        val x = (picture.x + dx).roundToInt().coerceIn(0, CANVAS_WIDTH - picture.w)
        val y = (picture.y + dy).roundToInt().coerceIn(0, maxOf(0, CANVAS_HEIGHT - picture.height))
        board[index] = picture.copy(x = x, y = y)
        changed(index)
    }

    /** Brings a picture to the front and selects it. */
    fun select(id: String?) {
        selectedId = id
        val index = board.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: return
        val top = topZ
        if (board[index].z < top || board.count { it.z == top } > 1) {
            board[index] = board[index].copy(z = top + 1)
            changed(index)
        }
    }

    fun remove(id: String) {
        val index = board.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: return
        val picture = board.removeAt(index)
        if (selectedId == id) selectedId = null
        dirtyItems.remove(id)
        // A picture the server never got needs no removal.
        if (picture.sent) {
            removedIds += id
            scheduleSave()
        }
    }

    /** The composer's Send: a note on the selected picture, or on the whole board when none is. */
    fun sendNote() {
        val note = draft.trim().take(StyleLimits.NOTE_MAX_LENGTH)
        if (note.isEmpty()) return
        draft = ""
        val index = board.indexOfFirst { it.id == selectedId }
        if (index >= 0) {
            board[index] = board[index].copy(note = note)
            changed(index)
        } else {
            boardNote = note
            fieldsDirty = true
            scheduleSave()
        }
    }

    // Rules and preview

    fun build() {
        if (!canBuild || building) return
        building = true
        val pictures = board.toList()
        scope.launch {
            // A short pause, as on the web, so the busy state is visible.
            delay(900)
            applyBuild(pictures)
            building = false
            step = Step.Rules
            selectedId = null
        }
    }

    fun rebuild() = applyBuild(board.toList())

    private fun applyBuild(pictures: List<BoardPicture>) {
        val style = SampleStyle.build(
            labels = pictures.map { it.label },
            colours = pictures.mapNotNull { it.colour },
            hasBranding = pictures.any { it.origin.fromLibrary },
        )
        // Rebuilding keeps the name the first build gave.
        if (!built) name = style.name
        palette = style.palette
        rules.clear()
        rules.addAll(style.rules)
        builtRules = style.rules
        built = true
        fieldsDirty = true
        scheduleSave()
    }

    fun cycle(ruleId: String) {
        val index = rules.indexOfFirst { it.id == ruleId }.takeIf { it >= 0 } ?: return
        rules[index] = rules[index].copy(level = rules[index].level.next)
        rulesChanged()
    }

    fun edit(ruleId: String, text: String) {
        val index = rules.indexOfFirst { it.id == ruleId }.takeIf { it >= 0 } ?: return
        // An edited rule is the person's own, so it is no longer marked as guessed.
        rules[index] = rules[index].copy(text = text.take(StyleLimits.RULE_MAX_LENGTH), inferred = false)
        rulesChanged()
    }

    fun removeRule(ruleId: String) {
        rules.removeAll { it.id == ruleId }
        rulesChanged()
    }

    fun addRule(heading: StyleRuleHeading) {
        if (rules.count { it.heading == heading } >= StyleLimits.RULES_PER_HEADING_MAX) return
        val rule = StyleRule(UUID.randomUUID().toString().lowercase(), heading, StyleRuleLevel.Should, "", inferred = false)
        // Added at the end of its heading, so the order under each heading is kept.
        val last = rules.indexOfLast { it.heading == heading }
        if (last >= 0) rules.add(last + 1, rule) else rules.add(rule)
        rulesChanged()
    }

    fun regenerate() {
        sampleSeed += 1
    }

    private fun rulesChanged() {
        fieldsDirty = true
        scheduleSave()
    }

    // Saving

    /** Save style: marks the style saved once everything before it is saved. True when it worked. */
    suspend fun saveStyle(): Boolean {
        flush(StyleStatus.Saved)
        return saveProblem == null
    }

    /** Waits for what is still being saved. True when nothing was lost. */
    suspend fun finish(): Boolean {
        flush(null)
        return saveProblem == null
    }

    fun retry() {
        saveProblem = null
        board.filter { !it.sent }.forEach(::send)
        scheduleSave(0)
    }

    private val topZ: Int get() = board.maxOfOrNull { it.z } ?: 0

    private fun changed(index: Int) {
        val picture = board[index]
        // A picture still on its way is sent with its latest place.
        if (!picture.sent) return
        dirtyItems[picture.id] = StyleChanges.Item(picture.id, picture.x, picture.y, picture.w, picture.z, picture.note ?: "")
        scheduleSave()
    }

    private fun scheduleSave(delayMillis: Long = 600) {
        pause?.cancel()
        saving = true
        pausing = true
        pause = scope.launch {
            delay(delayMillis)
            pausing = false
            enqueueSave(null)
        }
    }

    private suspend fun flush(newStatus: StyleStatus?) {
        pause?.cancel()
        pausing = false
        if (saveProblem == null) {
            if (newStatus != null) fieldsDirty = true
            enqueueSave(newStatus)
        }
        last?.join()
        saving = queued > 0 || pausing
    }

    /** Runs one piece of saving after the ones before it, so revisions follow each other. */
    private fun enqueue(work: suspend () -> Unit) {
        val previous = last
        queued += 1
        saving = true
        last = scope.launch {
            previous?.join()
            try {
                work()
            } finally {
                queued -= 1
                if (queued == 0 && !pausing) saving = false
            }
        }
    }

    private suspend fun ensureCreated(api: EmbelWebApi) {
        if (created) return
        val detail = api.createStyle(styleId)
        created = true
        revision = detail.style.revision
    }

    private fun send(picture: BoardPicture) {
        val api = api ?: return
        enqueue {
            if (saveProblem != null) return@enqueue
            // Removed while waiting: nothing to send.
            val current = board.firstOrNull { it.id == picture.id } ?: return@enqueue
            val place = StylePlacement(current.x, current.y, current.w, current.z)
            try {
                ensureCreated(api)
                val detail = when (val origin = picture.origin) {
                    is BoardPicture.Origin.Stock -> {
                        val token = origin.photo.token ?: throw WebApiError.Refused("invalid_input")
                        api.addStockItem(styleId, picture.id, place, token)
                    }
                    is BoardPicture.Origin.Library -> api.addLibraryItem(styleId, picture.id, place, origin.versionId)
                    is BoardPicture.Origin.Upload -> api.addUploadItem(styleId, picture.id, place, origin.data, origin.mimeType, origin.name)
                    is BoardPicture.Origin.Stored -> return@enqueue
                }
                revision = detail.style.revision
                val index = board.indexOfFirst { it.id == picture.id }
                if (index < 0) {
                    // Removed while it was being added: remove it on the server too.
                    removedIds += picture.id
                    scheduleSave()
                    return@enqueue
                }
                board[index] = board[index].copy(sent = true)
                // Moved or given a note while it was on its way.
                val now = board[index]
                if (now.x != place.x || now.y != place.y || now.z != place.z || now.note != null) changed(index)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failed(picture, error)
            }
        }
    }

    private fun failed(picture: BoardPicture, error: Exception) {
        val code = (error as? WebApiError)?.serverCode
        if (error is WebApiError.Refused && code != "style_changed" && code != "internal_error") {
            // The server refused this picture: it comes off the board.
            board.removeAll { it.id == picture.id }
            if (selectedId == picture.id) selectedId = null
            notice = if (code == "style_full") {
                "A moodboard holds up to ${StyleLimits.MAX_IMAGES} images. Remove one to add another."
            } else {
                "“${Wording.shortened(picture.label)}” couldn’t be added. Try another picture."
            }
        } else {
            stop(error)
        }
    }

    private fun stop(error: Exception) {
        saveProblem = when {
            error is WebApiError.SignedOut -> SaveProblem.SignedOut
            (error as? WebApiError)?.serverCode == "style_changed" -> SaveProblem.ChangedElsewhere
            else -> SaveProblem.Failed
        }
    }

    private fun enqueueSave(newStatus: StyleStatus?) {
        val api = api ?: return
        enqueue {
            if (saveProblem != null) return@enqueue
            var fields: StyleChanges.Fields? = null
            if (fieldsDirty || newStatus != null) {
                val trimmed = name.trim()
                fields = StyleChanges.Fields(
                    name = trimmed.ifEmpty { "Untitled style" }.take(StyleLimits.NAME_MAX_LENGTH),
                    status = newStatus,
                    boardNote = boardNote ?: "",
                )
                if (built) {
                    fields = fields.copy(
                        palette = palette,
                        // Rules with no words yet are left out until they have some.
                        rules = rules.filter { it.text.isNotBlank() }.map { it.copy(text = it.text.trim()) },
                        stylePrompt = prompt,
                    )
                }
            }
            val changes = StyleChanges(
                expectedRevision = revision,
                style = fields,
                upsertItems = dirtyItems.values.toList(),
                removeItemIds = removedIds.toList(),
            )
            if (changes.isEmpty) return@enqueue
            // Nothing on the server yet and nothing to keep: no draft is made.
            if (!created && board.isEmpty() && newStatus == null) return@enqueue
            val sentItems = LinkedHashMap(dirtyItems)
            val sentRemovals = removedIds.toList()
            val sentFields = fieldsDirty
            fieldsDirty = false
            dirtyItems.clear()
            removedIds.clear()
            try {
                ensureCreated(api)
                val detail = api.saveStyle(styleId, changes.copy(expectedRevision = revision))
                revision = detail.style.revision
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Kept, so Try again sends them.
                fieldsDirty = fieldsDirty || sentFields
                sentItems.forEach { (id, item) -> dirtyItems.putIfAbsent(id, item) }
                removedIds += sentRemovals
                stop(error)
            }
        }
    }
}
