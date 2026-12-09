package com.embel.android.ui.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import com.embel.android.data.Brand
import com.embel.android.data.DeletionState
import com.embel.android.data.EmbelWebApi
import com.embel.android.data.ProjectChangeFailure
import com.embel.android.data.ProjectLifecycle
import com.embel.android.data.WebApiError
import com.embel.android.data.Wording
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.EmbelField
import com.embel.android.ui.components.Haptic
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.components.rememberHaptics
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

// Rename, Delete and Restore for brands, as on the web app's Projects page and in the iPhone app: a
// card's options menu (also a long press) renames or deletes; Deleted projects restores.

/**
 * Runs one delete or restore at a time and keeps what the page shows about it: which card is busy,
 * the failure with its way out, and the notice once it is done.
 */
class ProjectLifecycleModel(private val scope: CoroutineScope) {
    data class Notice(val name: String, val deleted: Boolean, val brand: Brand?)

    class Failure(val name: String, val deleting: Boolean, val failure: ProjectChangeFailure, val again: (() -> Unit)?)

    /** The brand whose change is running. */
    var workingId: String? by mutableStateOf(null)
        private set
    /** True while a lost answer is being checked. */
    var checking by mutableStateOf(false)
        private set
    var failure: Failure? by mutableStateOf(null)
    var notice: Notice? by mutableStateOf(null)

    /**
     * Moves a brand to Deleted projects ([delete]) or back. [done] runs with the saved state once the
     * server confirmed it.
     *
     * The change is tied to the lifecycle version the list showed, so a brand deleted or restored
     * elsewhere meanwhile is never changed by mistake. Its saved revision is read just before, since
     * the brand's conversation adds revisions all the time. [checkRevision] is set only to settle an
     * earlier request whose answer was lost: nothing is sent then, the brand is only read.
     */
    fun change(
        id: String,
        name: String,
        lifecycleVersion: Int,
        delete: Boolean,
        api: EmbelWebApi?,
        checkRevision: Int? = null,
        done: (ProjectLifecycle) -> Unit,
    ) {
        if (workingId != null) return
        workingId = id
        checking = checkRevision != null
        failure = null
        notice = null
        scope.launch {
            var sent: Int? = null
            try {
                if (api == null) {
                    // Nothing to save without an account.
                    done(ProjectLifecycle(id, "", name, 1, lifecycleVersion + 1, if (delete) DeletionState.Deleted else DeletionState.Active, ""))
                    return@launch
                }
                if (checkRevision != null) {
                    sent = checkRevision
                    done(api.settleDeletion(id, checkRevision, lifecycleVersion, delete))
                    return@launch
                }
                val current = try {
                    api.projectLifecycle(id)
                } catch (error: WebApiError.SignedOut) {
                    throw ProjectChangeFailure(error.text, ProjectChangeFailure.Recovery.None)
                } catch (error: WebApiError.Refused) {
                    if (error.code == "not_found") throw ProjectChangeFailure(
                        "This project is no longer available here. Refresh projects to check its current state.",
                        ProjectChangeFailure.Recovery.Refresh,
                    )
                    throw ProjectChangeFailure(error.text, ProjectChangeFailure.Recovery.Retry)
                } catch (error: WebApiError) {
                    throw ProjectChangeFailure(error.text, ProjectChangeFailure.Recovery.Retry)
                }
                if (current.lifecycleVersion != lifecycleVersion || (current.deletionState == DeletionState.Active) != delete) {
                    throw ProjectChangeFailure(
                        "This project changed since it was loaded. Refresh projects before trying again.",
                        ProjectChangeFailure.Recovery.Refresh,
                    )
                }
                sent = current.currentRevision
                done(api.changeDeletion(id, current.currentRevision, lifecycleVersion, delete))
            } catch (error: CancellationException) {
                throw error
            } catch (problem: ProjectChangeFailure) {
                val sentRevision = sent
                val again: (() -> Unit)? = when (problem.recovery) {
                    ProjectChangeFailure.Recovery.Retry -> { -> change(id, name, lifecycleVersion, delete, api, null, done) }
                    ProjectChangeFailure.Recovery.CheckStatus -> { -> change(id, name, lifecycleVersion, delete, api, sentRevision, done) }
                    else -> null
                }
                failure = Failure(name, delete, problem, again)
            } catch (_: Exception) {
                failure = Failure(
                    name,
                    delete,
                    ProjectChangeFailure(
                        "This change could not be confirmed. Refresh projects to check its status.",
                        ProjectChangeFailure.Recovery.Refresh,
                    ),
                    null,
                )
            } finally {
                workingId = null
                checking = false
            }
        }
    }
}

/** The failure of a delete or restore, with its way out: Try again, Check status or Refresh projects. */
@Composable
fun ProjectFailureDialog(model: ProjectLifecycleModel, refresh: () -> Unit) {
    // The page says what happened; the hand feels whether it worked.
    val haptics = rememberHaptics()
    LaunchedEffect(model) {
        launch { snapshotFlow { model.failure }.drop(1).collect { if (it != null) haptics.play(Haptic.Failure) } }
        launch { snapshotFlow { model.notice }.drop(1).collect { if (it != null) haptics.play(Haptic.Success) } }
    }
    val failure = model.failure ?: return
    val action = when (failure.failure.recovery) {
        ProjectChangeFailure.Recovery.Retry -> "Try again"
        ProjectChangeFailure.Recovery.CheckStatus -> "Check status"
        ProjectChangeFailure.Recovery.Refresh -> "Refresh projects"
        ProjectChangeFailure.Recovery.None -> null
    }
    AlertDialog(
        onDismissRequest = { model.failure = null },
        containerColor = Palette.bgPaper,
        shape = EmbelShapes.card,
        title = {
            Text(
                Wording.shortened(failure.name).let { if (failure.deleting) "“$it” wasn’t deleted" else "“$it” wasn’t restored" },
                style = Type.titleSmall,
                color = Palette.text,
            )
        },
        text = { Text(failure.failure.text, style = Type.body, color = Palette.text) },
        confirmButton = {
            if (action != null) {
                TextButton(onClick = {
                    model.failure = null
                    if (failure.failure.recovery == ProjectChangeFailure.Recovery.Refresh) refresh() else failure.again?.invoke()
                }) { Text(action, style = Type.label, color = Palette.text) }
            }
        },
        dismissButton = {
            TextButton(onClick = { model.failure = null }) { Text("Close", style = Type.label, color = Palette.text) }
        },
    )
}

/**
 * What happened, at the top of the list, with the way to the brand: "moved to Deleted projects"
 * with View deleted projects, or "restored" with Open project.
 */
@Composable
fun ProjectNoticeBar(text: String, action: String, onAction: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(Palette.bgPaper, EmbelShapes.card)
            .border(Size.border, Palette.border, EmbelShapes.card)
            .padding(start = Space.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = Palette.text)
        Text(text, style = Type.small, color = Palette.text, modifier = Modifier.weight(1f).padding(vertical = Space.s3))
        TextButton(onClick = onAction) {
            Text(action, style = Type.label, color = Palette.text, textDecoration = TextDecoration.Underline)
        }
        IconAction(Icons.Outlined.Close, "Dismiss", onClick = onClose, tint = Palette.textMuted)
    }
}

/** The web app's limit for `displayName`. */
private const val NAME_MAX_LENGTH = 160

/**
 * Rename project: the name the brand's card and bar show from then on, even after a brand name is
 * chosen. The chosen brand name, logo and brand kit are not touched. It stays open while the name
 * is saved and shows any failure inside it.
 */
@Composable
fun RenameProjectDialog(
    brand: Brand,
    api: EmbelWebApi?,
    onRenamed: (name: String, revision: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var value by remember { mutableStateOf(brand.name) }
    var fieldError by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun submit() {
        if (saving) return
        val next = value.trim()
        if (next.isEmpty()) {
            fieldError = "Enter a name."
            return
        }
        if (next == brand.name) {
            onDismiss()
            return
        }
        saving = true
        problem = null
        scope.launch {
            try {
                // Without an account nothing is saved.
                val revision = api?.renameProject(brand.id, next) ?: (brand.revision + 1)
                onRenamed(next, revision)
                onDismiss()
            } catch (error: CancellationException) {
                throw error
            } catch (failure: ProjectChangeFailure) {
                problem = failure.text
            } catch (_: Exception) {
                problem = "The name couldn’t be saved. Check your connection and try again."
            } finally {
                saving = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = Palette.bgPaper,
        shape = EmbelShapes.card,
        title = { Text("Rename project", style = Type.titleSmall, color = Palette.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                EmbelField(
                    label = "Project name",
                    value = value,
                    onValueChange = {
                        value = it.take(NAME_MAX_LENGTH)
                        fieldError = null
                    },
                    error = fieldError,
                    focusRequester = focus,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
                problem?.let { EmbelErrorMessage(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = !saving) {
                Text(
                    when {
                        saving -> "Saving…"
                        problem != null -> "Try again"
                        else -> "Save name"
                    },
                    style = Type.label,
                    color = if (saving) Palette.textDisabled else Palette.text,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel", style = Type.label, color = Palette.text) }
        },
    )
}
