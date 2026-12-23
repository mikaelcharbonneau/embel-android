package com.embel.android.ui.conversation

import android.content.SharedPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.embel.android.data.AiModelOption
import com.embel.android.data.AiModelSelection
import com.embel.android.data.EmbelWebApi
import com.embel.android.ui.components.Haptic
import com.embel.android.ui.components.rememberHaptics
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException

/**
 * The AI model the person picked for the brand conversation. It is remembered on this device and
 * holds for every brand until it is changed. Each request reads it when it is sent, so work that
 * already started keeps its model.
 */
class AiModelChoice(private val memory: SharedPreferences) {
    var selection by mutableStateOf(AiModelSelection(saved = memory.getString(KEY, null)))
        private set

    fun choose(id: String) {
        val saved = id.takeIf { it != AiModelOption.DEFAULT_ID }
        memory.edit().putString(KEY, saved).apply()
        selection = selection.copy(saved = saved)
    }

    /** Reads what the server offers. Without an answer the list stays as it was. */
    suspend fun load(api: EmbelWebApi?) {
        api ?: return
        try {
            selection = selection.copy(options = api.aiModels())
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Requests still carry the saved choice, and the server checks it.
        }
    }

    /**
     * The server refused the model (it was switched off): back to Embel's default, so trying again
     * works, and the list is read again.
     */
    suspend fun drop(api: EmbelWebApi) {
        choose(AiModelOption.DEFAULT_ID)
        load(api)
    }

    private companion object {
        const val KEY = "ai-model"
    }
}

/** Which AI model answers next, in Home's prompt box and a brand's reply box, as on the web. */
@Composable
fun AiModelMenu(models: AiModelChoice, modifier: Modifier = Modifier) {
    val selection = models.selection
    val chosen = selection.chosen ?: return
    val haptics = rememberHaptics()
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier
                .heightIn(min = Size.control)
                .clickable(role = Role.DropdownList) { open = true }
                .semantics { contentDescription = "AI model: ${chosen.name}" }
                .padding(horizontal = Space.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s1),
        ) {
            Text(
                chosen.name,
                style = Type.small,
                color = Palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics {},
            )
            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = Palette.textMuted, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Palette.bgPaper) {
            selection.options.forEachIndexed { index, option ->
                // Embel's default stands alone at the top; the other providers are named.
                if (index > 0 && selection.options[index - 1].provider != option.provider) {
                    HorizontalDivider(color = Palette.border)
                    Text(
                        option.provider,
                        style = Type.small,
                        color = Palette.textMuted,
                        // The same side padding as the menu's own rows.
                        modifier = Modifier.padding(horizontal = Space.s3, vertical = Space.s2),
                    )
                }
                val isChosen = option.id == chosen.id
                DropdownMenuItem(
                    text = {
                        Column(Modifier.padding(vertical = Space.s1)) {
                            Text(option.name, style = Type.body, color = Palette.text)
                            Text(option.detail, style = Type.small, color = Palette.textMuted)
                        }
                    },
                    trailingIcon = if (isChosen) {
                        { Icon(Icons.Outlined.Check, contentDescription = null) }
                    } else null,
                    onClick = {
                        haptics.play(Haptic.Selection)
                        models.choose(option.id)
                        open = false
                    },
                    modifier = Modifier.widthIn(min = 240.dp).semantics { selected = isChosen },
                )
            }
        }
    }
}
