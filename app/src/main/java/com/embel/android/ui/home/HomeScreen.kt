package com.embel.android.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.embel.android.data.AttachedPicture
import com.embel.android.data.AttachmentLimits
import com.embel.android.ui.Embel
import com.embel.android.ui.components.AttachmentChips
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelComposer
import com.embel.android.ui.library.LibraryPicker
import com.embel.android.ui.shell.ShellModel
import com.embel.android.ui.styles.WhiteGrid
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type

/** The web app's examples (`homeExamples`): the button shows the title and fills the description. */
private val examples = listOf(
    "A neighborhood coffee shop" to
        "A neighborhood coffee shop serving carefully sourced coffee and simple seasonal food. A welcoming everyday place for people who live and work nearby.",
    "A skincare studio" to
        "An independent skincare studio offering thoughtful personal treatments and a small range of gentle products. The brand should feel calm, knowledgeable, and approachable.",
    "An independent magazine" to
        "An independent magazine about the people shaping everyday culture, with original photography and long-form stories. It should feel curious, thoughtful, and distinctive.",
)

/**
 * Home: the person describes their idea in the prompt box at the bottom. Sending it saves the brand
 * and starts competitor research, with no extra click, as the web app's Home does.
 */
@Composable
fun HomeScreen(shell: ShellModel, menuButton: @Composable () -> Unit) {
    var prompt by rememberSaveable { mutableStateOf("") }
    val attached = remember { mutableStateListOf<AttachedPicture>() }
    var choosing by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { shell.aiModels.load(Embel.backend?.webApi) }

    fun send() {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty() || trimmed.length > 12_000) return
        focus.clearFocus()
        shell.start(trimmed, attached.toList())
        prompt = ""
        attached.clear()
    }

    // Home alone has the tight white grid, as on the web app; it stays still while Home scrolls.
    Box(Modifier.fillMaxSize()) {
        WhiteGrid(Modifier.matchParentSize())
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(Modifier.padding(horizontal = Space.s1)) { menuButton() }
            Box(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier.widthIn(max = 640.dp).padding(Space.s6),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Space.s5),
                ) {
                    Text(
                        "Your next brand starts here.",
                        style = Type.display,
                        color = Palette.text,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                    // One even column: the examples read as a set, not three sizes of button.
                    Column(Modifier.widthIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                        examples.forEach { (title, description) ->
                            EmbelButton(title, onClick = { prompt = description }, variant = ButtonVariant.Secondary)
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = Space.s4).padding(bottom = Space.s3), contentAlignment = Alignment.Center) {
                EmbelComposer(
                    text = prompt,
                    onTextChange = { prompt = it },
                    placeholder = "An idea you can’t stop thinking about…",
                    label = "Describe your idea",
                    onSend = ::send,
                    onAttach = { choosing = true },
                    attachEnabled = AttachmentLimits.room(attached) > 0,
                    models = shell.aiModels,
                    modifier = Modifier.widthIn(max = 640.dp),
                ) {
                    AttachmentChips(attached) { picture -> attached.removeAll { it.id == picture.id } }
                }
            }
        }
    }

    if (choosing) {
        LibraryPicker(
            room = AttachmentLimits.room(attached),
            held = attached.map { it.assetId }.toSet(),
            heldNames = attached.map { it.name }.toSet(),
            names = shell.brands.brands.associate { it.id.lowercase() to it.name },
            onAdd = { pictures -> attached.addAll(pictures.take(AttachmentLimits.room(attached))) },
            onDismiss = { choosing = false },
        )
    }
}
