package com.embel.android.ui.conversation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.ViewSidebar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.embel.android.data.AttachedPicture
import com.embel.android.data.AttachmentLimits
import com.embel.android.data.BrandConversation
import com.embel.android.data.ConversationItem
import com.embel.android.data.GuidedOption
import com.embel.android.data.GuidedReply
import com.embel.android.data.JourneyStep
import com.embel.android.data.OpenTurn
import com.embel.android.data.StepLabel
import com.embel.android.data.Turn
import com.embel.android.ui.Embel
import com.embel.android.ui.components.AttachmentChips
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelComposer
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.Haptic
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.components.Note
import com.embel.android.ui.components.card
import com.embel.android.ui.components.rememberHaptics
import com.embel.android.ui.library.LibraryPicker
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * A brand's conversation with Embel: the person's messages, Embel's replies, and the open question
 * with its options right above the reply box. Single-choice questions answer in one tap;
 * multiple-choice questions tick, then Send, as on the web. On a wide screen the brand so far
 * sits beside the conversation; elsewhere a bar button opens it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
    model: BrandConversationModel,
    /** The brand so far beside the conversation (a tablet, or an unfolded foldable in landscape). */
    panelBeside: Boolean,
    /** Names of the workspace's brands, so Library pictures read as in the Library. */
    brandNames: Map<String, String>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    // One tap as Embel's reply lands, with its first words; a firmer one when Embel could not
    // finish or something the person asked for could not be done (the message is by the reply box).
    val haptics = rememberHaptics()
    LaunchedEffect(model) { model.aiModels.load(Embel.backend?.webApi) }
    LaunchedEffect(model) {
        launch { snapshotFlow { model.arrived.size }.drop(1).collect { haptics.play(Haptic.Arrived) } }
        launch { snapshotFlow { model.failures }.drop(1).collect { haptics.play(Haptic.Failure) } }
        launch { snapshotFlow { model.actionError }.drop(1).collect { if (it != null) haptics.play(Haptic.Failure) } }
    }
    Column(modifier.fillMaxSize().background(Palette.bgCanvas)) {
        BrandBar(model, showsPanelButton = !panelBeside, onBack = onBack, onPanel = { panelOpen = true })
        HorizontalDivider(color = Palette.border)
        Row(Modifier.fillMaxSize()) {
            Chat(model, brandNames, Modifier.weight(1f))
            if (panelBeside) {
                VerticalDivider(color = Palette.border)
                BrandSoFar(model.conversation, Modifier.width(340.dp).fillMaxHeight())
            }
        }
    }
    if (panelOpen && !panelBeside) {
        ModalBottomSheet(
            onDismissRequest = { panelOpen = false },
            containerColor = Palette.bgCanvas,
            shape = EmbelShapes.card,
        ) {
            BrandSoFar(model.conversation, Modifier.fillMaxWidth().heightIn(min = 240.dp))
        }
    }
}

/** Back, the brand's name with its step under it, the step menu and, where needed, the panel button. */
@Composable
private fun BrandBar(model: BrandConversationModel, showsPanelButton: Boolean, onBack: () -> Unit, onPanel: () -> Unit) {
    val stage = model.conversation?.stage
    val step = JourneyStep.of(stage)
    var stepsOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.s1, vertical = Space.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onClick = onBack)
        Column(Modifier.weight(1f).padding(horizontal = Space.s2).semantics(mergeDescendants = true) { heading() }) {
            Text(model.title, style = Type.titleSmall, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(JourneyStep.label(stage), style = Type.small, color = Palette.textMuted, maxLines = 1)
        }
        Box {
            Row(
                Modifier
                    .heightIn(min = Size.control)
                    .clickable { stepsOpen = true }
                    .padding(horizontal = Space.s3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Step ${step.number} of ${JourneyStep.entries.size}", style = Type.label, color = Palette.text)
            }
            DropdownMenu(expanded = stepsOpen, onDismissRequest = { stepsOpen = false }, containerColor = Palette.bgPaper) {
                JourneyStep.entries.forEach { item ->
                    DropdownMenuItem(
                        text = { Text("${item.number}. ${item.title}", style = Type.body) },
                        leadingIcon = if (item.number < step.number) {
                            { Icon(Icons.Outlined.Check, contentDescription = "Done") }
                        } else null,
                        onClick = { stepsOpen = false },
                    )
                }
            }
        }
        if (showsPanelButton) IconAction(Icons.Outlined.ViewSidebar, "The brand so far", onClick = onPanel)
    }
}

@Composable
private fun Chat(model: BrandConversationModel, brandNames: Map<String, String>, modifier: Modifier) {
    val list = rememberLazyListState()
    val conversation = model.conversation
    val scope = rememberCoroutineScope()
    val still = animationsOff()
    // The person scrolled up from the end: Jump to latest shows.
    val away by remember { derivedStateOf { list.canScrollForward && list.layoutInfo.totalItemsCount > 0 } }
    // Whenever the conversation changes (a message sent, Embel's reply arriving), bring the start of
    // the newest part into view, so a long reply is read from its top.
    LaunchedEffect(conversation?.items?.lastOrNull()?.key, conversation?.revision, model.phase) {
        val count = list.layoutInfo.totalItemsCount
        if (count > 0) list.animateScrollToItem(count - 1)
    }
    Column(modifier.fillMaxHeight()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val itemModifier = Modifier.widthIn(max = Size.conversationMax).fillMaxWidth().padding(horizontal = Space.s6, vertical = Space.s2)
            when (val phase = model.phase) {
                BrandConversationModel.Phase.Saving, BrandConversationModel.Phase.Loading -> {
                    model.prompt?.let { prompt -> item { UserBubble(prompt, itemModifier) } }
                    item {
                        ShimmerText(
                            if (phase == BrandConversationModel.Phase.Saving) "Saving your brand…" else "Loading…",
                            itemModifier,
                        )
                    }
                }
                is BrandConversationModel.Phase.Failed -> {
                    model.prompt?.let { prompt -> item { UserBubble(prompt, itemModifier) } }
                    item {
                        Column(itemModifier, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                            EmbelErrorMessage(phase.message)
                            EmbelButton("Try again", onClick = model::load, variant = ButtonVariant.Secondary, fill = false)
                        }
                    }
                }
                BrandConversationModel.Phase.Ready -> if (conversation != null) {
                    val earlier = StepLabel.previousStages(conversation.items)
                    items(conversation.items, key = { it.key }) { item ->
                        // New parts fade in and the list moves smoothly as they arrive.
                        val moving = if (still) itemModifier else Modifier.animateItem().then(itemModifier)
                        when (item) {
                            is ConversationItem.User -> UserBubble(item.text, moving)
                            is ConversationItem.TurnItem -> TurnView(
                                turn = item.turn,
                                open = conversation.open?.takeIf { it.turnId == item.turn.id },
                                showsStep = StepLabel.isShown(item.turn.stage, earlier[item.turn.id], conversation.stage),
                                model = model,
                                modifier = moving,
                            )
                        }
                    }
                    item { Footer(model, conversation, itemModifier) }
                }
            }
            item { Spacer(Modifier.size(Space.s3)) }
        }
        // Qualified so the outer Column's ColumnScope overload isn't picked inside this Box.
        androidx.compose.animation.AnimatedVisibility(
            visible = away && model.phase == BrandConversationModel.Phase.Ready,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = Space.s3),
        ) {
            JumpToLatest(onClick = {
                scope.launch {
                    val count = list.layoutInfo.totalItemsCount
                    if (count > 0) list.animateScrollToItem(count - 1)
                }
            })
        }
        }
        if (model.phase == BrandConversationModel.Phase.Ready && conversation?.stage != null) {
            AnswerBar(model, conversation, brandNames)
        }
    }
}

@Composable
private fun Footer(model: BrandConversationModel, conversation: BrandConversation, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        model.actionError?.let { EmbelErrorMessage(it) }
        model.feedbackError?.let { Note(it) }
        if (conversation.open == null) {
            Note(
                if (conversation.stage == null) "This brand’s conversation hasn’t started yet. Continue it in Embel on the web."
                else "Strategy and personality are set. Next comes your brand’s name; naming in the app is coming, so continue in Embel on the web for now. You can still ask Embel a question here.",
            )
        }
    }
}

/**
 * The reply box, at the bottom for as long as the conversation has started, with the open
 * question's options pinned right above it. The choices ticked in a multiple-choice question are
 * sent from the same surface, above the field.
 */
@Composable
private fun AnswerBar(model: BrandConversationModel, conversation: BrandConversation, brandNames: Map<String, String>) {
    var reply by rememberSaveable { mutableStateOf("") }
    val attached = remember { mutableStateListOf<AttachedPicture>() }
    var choosing by remember { mutableStateOf(false) }
    var brandRoom by remember { mutableIntStateOf(AttachmentLimits.MAX_FILES) }
    var attachNote by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    fun sendReply() {
        val text = reply.trim()
        if (text.isEmpty() || model.working) return
        focus.clearFocus()
        val pictures = attached.toList()
        model.send(
            text = text,
            attachments = pictures,
            // They belong to the brand now; only what was sent leaves the box.
            filesAdded = { attached.removeAll { picture -> pictures.any { it.id == picture.id } } },
            // Only what was sent is cleared; anything typed since stays.
            saved = { if (reply.trim() == text) reply = "" },
        )
    }

    fun choosePictures() {
        attachNote = null
        scope.launch {
            // A brand holds 5 files in all, counting those added before.
            brandRoom = model.fileRoom() ?: AttachmentLimits.MAX_FILES
            if (brandRoom - attached.size > 0) choosing = true
            else attachNote = "This brand already has ${AttachmentLimits.MAX_FILES} files, the most it can hold."
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val optionsLimit = maxOf(Size.control * 2, maxHeight.takeIf { it.value.isFinite() }?.times(0.4f) ?: 280.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .background(Palette.bgCanvas)
                .navigationBarsPadding()
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // A hairline where the conversation scrolls under the reply box.
            HorizontalDivider(color = Palette.border)
            Column(
                Modifier
                    .widthIn(max = Size.conversationMax)
                    .fillMaxWidth()
                    .padding(horizontal = Space.s6, vertical = Space.s3),
                verticalArrangement = Arrangement.spacedBy(Space.s2),
            ) {
                PinnedOptions(model, conversation, Modifier.heightIn(max = optionsLimit))
                if (model.sending) ShimmerText(model.filesStatus ?: "Sending…")
                EmbelComposer(
                    text = reply,
                    onTextChange = { reply = it },
                    placeholder = "Reply in your own words, or ask a question…",
                    label = "Reply to Embel",
                    onSend = ::sendReply,
                    enabled = !model.working,
                    onAttach = ::choosePictures,
                    attachEnabled = AttachmentLimits.room(attached) > 0,
                    models = model.aiModels,
                ) {
                    ChoicesToSend(model, conversation)
                    AttachmentChips(attached, enabled = !model.working) { picture -> attached.removeAll { it.id == picture.id } }
                    attachNote?.let {
                        Text(it, style = Type.small, color = Palette.textMuted, modifier = Modifier.padding(start = Space.s2, end = Space.s2, top = Space.s2))
                    }
                }
            }
        }
    }

    if (choosing) {
        LibraryPicker(
            room = minOf(AttachmentLimits.room(attached), maxOf(0, brandRoom - attached.size)),
            held = attached.map { it.assetId }.toSet(),
            heldNames = attached.map { it.name }.toSet(),
            names = brandNames,
            onAdd = { pictures -> attached.addAll(pictures.take(AttachmentLimits.room(attached))) },
            onDismiss = { choosing = false },
        )
    }
}

/**
 * Send for a multiple-choice question: the count, and one button, on top of the reply field. It
 * appears with the first choice ticked; until then the cards' own boxes say what to do.
 */
@Composable
private fun ChoicesToSend(model: BrandConversationModel, conversation: BrandConversation) {
    val turn = conversation.choiceTurn
    val reply = turn?.reply
    val visible = turn != null && reply != null && !reply.single && reply.options.isNotEmpty() && model.ticked.isNotEmpty()
    val haptics = rememberHaptics()
    AnimatedVisibility(visible) {
        if (turn != null && reply != null) {
            val count = model.ticked.size
            EmbelButton(
                text = if (count == 1) "Send 1 choice" else "Send $count choices",
                // Sent in the order Embel listed them.
                onClick = {
                    haptics.play(Haptic.Send)
                    model.answer(turn, reply.options.map { it.id }.filter { it in model.ticked })
                },
                enabled = !model.working,
                modifier = Modifier.padding(start = Space.s2, end = Space.s2, top = Space.s2),
            )
        }
    }
}

/**
 * The open question's options, pinned right above the reply box. A long list scrolls by itself,
 * so the conversation and the reply box both stay on screen.
 */
@Composable
private fun PinnedOptions(model: BrandConversationModel, conversation: BrandConversation, modifier: Modifier) {
    val turn = conversation.choiceTurn ?: return
    if (turn.chosenOptionIds != null) return
    val reply = turn.reply ?: return
    if (reply.options.isEmpty()) return
    val arrival = rememberArrival(turn.id in model.arrived, turn.id)
    Column(
        modifier
            .arriving(arrival)
            .verticalScroll(rememberScrollState())
            .semantics { contentDescription = reply.question ?: "Options" },
        verticalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        OptionButtons(turn, reply, model)
    }
}

/** One tap answers a single-choice question; a multiple-choice question ticks, then sends. */
@Composable
private fun OptionButtons(turn: Turn, reply: GuidedReply, model: BrandConversationModel) {
    val haptics = rememberHaptics()
    reply.options.forEach { option ->
        val ticked = option.id in model.ticked
        OptionCard(
            option = option,
            selected = ticked,
            mode = if (reply.single) OptionMode.SendsOnTap else OptionMode.Tick,
            modifier = Modifier
                .clickable(enabled = !model.working) {
                    if (reply.single) {
                        // One tap answers, so it feels like Send.
                        haptics.play(Haptic.Send)
                        model.answer(turn, listOf(option.id))
                    } else {
                        haptics.play(Haptic.Selection)
                        model.toggle(option.id)
                    }
                }
                .semantics { selected = ticked },
        )
    }
}

/** One of Embel's turns: its progress, its reply, and what was chosen. */
@Composable
private fun TurnView(turn: Turn, open: OpenTurn?, showsStep: Boolean, model: BrandConversationModel, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        if (showsStep) Text(JourneyStep.label(turn.stage), style = Type.small, color = Palette.textMuted)
        when (turn.status) {
            Turn.Status.Working -> ThinkingPanel(live = true, parts = turn.thoughts, label = workingText(turn, open))
            Turn.Status.NotStarted -> if (open != null) {
                if (model.sending) ShimmerText("Asking Embel…")
                else EmbelButton("Ask Embel", onClick = model::ask, fill = false)
            }
            Turn.Status.Failed -> {
                ThinkingPanel(live = false, parts = turn.thoughts, seconds = turn.thoughtSeconds)
                Note("This step didn’t finish, and its credits were returned.")
                if (model.canRetry(turn)) {
                    EmbelButton(
                        "Try again",
                        onClick = { model.retry(turn) },
                        variant = ButtonVariant.Secondary,
                        fill = false,
                        enabled = !model.working,
                    )
                }
            }
            Turn.Status.Answered -> {
                ThinkingPanel(live = false, parts = turn.thoughts, seconds = turn.thoughtSeconds)
                turn.reply?.let { reply ->
                    // A reply that arrived while the conversation was open appears word by word, once.
                    RevealText(reply.message, animate = turn.id in model.arrived)
                    reply.question?.let { Text(it, style = Type.titleSmall, color = Palette.text) }
                    // Answered: show what was chosen. Options still to answer sit above the reply box.
                    turn.chosenOptionIds?.let { chosen ->
                        reply.options.filter { it.id in chosen }.forEach { option ->
                            OptionCard(option, selected = true, mode = OptionMode.Answered)
                        }
                    }
                    ReplyActions(
                        text = listOfNotNull(reply.message, reply.question).joinToString("\n\n"),
                        rating = model.rating(turn),
                        onRate = { thumb -> model.rate(turn, thumb) },
                        onRetry = if (model.canRetry(turn)) ({ model.retry(turn) }) else null,
                        retryEnabled = !model.working,
                        modifier = Modifier.padding(top = 0.dp),
                    )
                }
            }
        }
    }
}

/** A typed reply is read by Embel, whatever the step: say that, not the step's own work. */
private fun workingText(turn: Turn, open: OpenTurn?): String {
    if (open?.kind?.endsWith("reformulate") == true) return "Reading your reply…"
    return when (turn.stage) {
        "competitors" -> "Researching competitors. This usually takes a minute or two."
        "audience" -> "Working out who this brand is for…"
        "positioning" -> "Writing positioning options…"
        "personality" -> "Shaping personality directions…"
        else -> "Embel is working…"
    }
}

@Composable
private fun UserBubble(text: String, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.CenterEnd) {
        Text(
            text,
            style = Type.body,
            color = Palette.text,
            modifier = Modifier
                .background(Palette.bgSunken, EmbelShapes.card)
                .padding(Space.s3)
                .semantics { contentDescription = "You: $text" },
        )
    }
}

/** How a card answers: ticked then sent, sent with one tap, or already sent. */
private enum class OptionMode { Tick, SendsOnTap, Answered }

@Composable
private fun OptionCard(option: GuidedOption, selected: Boolean, mode: OptionMode, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .card(selected = selected)
            .padding(Space.s4),
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalAlignment = Alignment.CenterVertically) {
                Text(option.label, style = Type.titleSmall, color = Palette.text, modifier = Modifier.weight(1f, fill = false))
                if (option.recommended) RecommendedTag()
            }
            Text(option.description, style = Type.small, color = Palette.textMuted)
            option.displayUrl?.let { Text(it, style = Type.small, color = Palette.text) }
        }
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when (mode) {
                OptionMode.Tick -> Icon(
                    if (selected) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                    contentDescription = null,
                    tint = if (selected) Palette.accent else Palette.borderControl,
                )
                OptionMode.SendsOnTap -> Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Palette.borderStrong)
                OptionMode.Answered -> Icon(Icons.Outlined.Check, contentDescription = null, tint = Palette.text, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** "Recommended", as a small flat tag beside an option's name. */
@Composable
private fun RecommendedTag() {
    Text(
        "Recommended",
        style = Type.caption,
        color = Palette.textMuted,
        modifier = Modifier.background(Palette.bgSunken, EmbelShapes.inset).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * The brand so far: the idea and what the person has chosen at each step, read from the
 * conversation's answered turns.
 */
@Composable
fun BrandSoFar(conversation: BrandConversation?, modifier: Modifier = Modifier) {
    val idea = conversation?.items?.filterIsInstance<ConversationItem.User>()?.firstOrNull()?.text
    val parts = conversation?.items.orEmpty().filterIsInstance<ConversationItem.TurnItem>().mapNotNull { item ->
        val chosen = item.turn.chosenOptionIds ?: return@mapNotNull null
        val labels = item.turn.reply?.options.orEmpty().filter { it.id in chosen }.map { it.label }
        if (labels.isEmpty()) null else JourneyStep.partTitle(item.turn.stage) to labels
    }
    Column(
        modifier
            .background(Palette.bgCanvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.s6, vertical = Space.s3),
        verticalArrangement = Arrangement.spacedBy(Space.s5),
    ) {
        Text("The brand so far", style = Type.titleMedium, color = Palette.text, modifier = Modifier.semantics { heading() })
        idea?.let { PanelCard("Idea", listOf(it)) }
        parts.forEach { (title, lines) -> PanelCard(title, lines) }
        if (conversation != null && parts.isEmpty()) {
            Note("Your choices will collect here as you answer.")
        }
    }
}

@Composable
private fun PanelCard(title: String, lines: List<String>) {
    Column(
        Modifier.fillMaxWidth().card().padding(Space.s4).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Text(title, style = Type.small, color = Palette.textMuted)
        lines.forEach { Text(it, style = Type.body, color = Palette.text) }
    }
}
