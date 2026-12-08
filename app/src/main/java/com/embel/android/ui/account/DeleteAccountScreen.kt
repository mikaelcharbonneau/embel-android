package com.embel.android.ui.account

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.embel.android.data.WebApiError
import com.embel.android.ui.Account
import com.embel.android.ui.AppModel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Problem(val message: String) {
    /** The server only deletes within 15 minutes of signing in. */
    SignInAgain("For your security, deleting needs a recent sign-in. Sign out, sign in again, then delete your account within 15 minutes."),
    SharedWorkspace("You own a workspace that other people use. On embel.xyz, open Settings and transfer it or remove its other members, then delete your account."),
    Offline("The connection dropped before Embel confirmed the deletion. Try again to make sure it finishes."),
    Unfinished("Deletion didn’t finish. Some of your data may already be deleted. Try again to finish it."),
}

/**
 * Deleting the account from inside the app, as Google Play requires. It is the web app's own
 * deletion (`POST /api/account/deletion`): brands, files, workspaces, any paid plan and the login
 * go together, and nothing can be brought back. The same page as on iPhone.
 */
@Composable
fun DeleteAccountScreen(app: AppModel, account: Account, onClose: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Problem?>(null) }
    val scope = rememberCoroutineScope()

    fun delete() {
        if (deleting) return
        deleting = true
        problem = null
        scope.launch {
            try {
                // On success the app returns to Sign in, which closes this page with everything else.
                app.deleteAccount(account)
            } catch (error: CancellationException) {
                throw error
            } catch (error: WebApiError) {
                problem = when {
                    error is WebApiError.Refused && error.code == "reauthentication_required" -> Problem.SignInAgain
                    error is WebApiError.Busy -> Problem.SharedWorkspace
                    error is WebApiError.Offline -> Problem.Offline
                    else -> Problem.Unfinished
                }
            } catch (_: Exception) {
                problem = Problem.Unfinished
            } finally {
                deleting = false
            }
        }
    }

    BackHandler(enabled = !deleting) { onClose() }
    Column(Modifier.fillMaxSize().background(Palette.bgCanvas).safeDrawingPadding()) {
        Row(Modifier.padding(horizontal = Space.s1)) { IconAction(Icons.Outlined.Close, "Close", onClick = onClose, enabled = !deleting) }
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = Size.fieldMax).fillMaxWidth().padding(Space.s6),
                verticalArrangement = Arrangement.spacedBy(Space.s6),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Text("Delete your account", style = Type.titleLarge, color = Palette.text, modifier = Modifier.semantics { heading() })
                    Text(account.email, style = Type.small, color = Palette.textMuted)
                }
                Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Point("Your brands, and every file Embel made for them, are deleted.")
                    Point("Workspaces you own are deleted, and any paid plan is cancelled.")
                    Point("Your login is removed. You can’t sign in or get anything back afterwards.")
                }
                problem?.let { EmbelErrorMessage(it.message) }
                Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                    if (problem == Problem.SignInAgain) {
                        EmbelButton("Sign out", onClick = app::signOut)
                    } else {
                        DangerButton("Delete account", busy = deleting, onClick = { confirming = true })
                    }
                    EmbelButton("Keep my account", onClick = onClose, variant = ButtonVariant.Secondary, enabled = !deleting)
                }
                if (deleting) {
                    Text("Deleting. This can take a few minutes; keep Embel open.", style = Type.small, color = Palette.textMuted)
                }
            }
        }
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            containerColor = Palette.bgPaper,
            shape = EmbelShapes.card,
            title = { Text("Delete your account permanently?", style = Type.titleSmall) },
            text = { Text("This can’t be undone.", style = Type.body) },
            confirmButton = {
                TextButton(onClick = { confirming = false; delete() }) { Text("Delete account", color = Palette.textDanger) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text("Cancel", color = Palette.text) }
            },
        )
    }
}

@Composable
private fun Point(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        Text("•", style = Type.body, color = Palette.text)
        Text(text, style = Type.body, color = Palette.text)
    }
}

/** A destructive action: danger text on the soft danger fill, at the size and corners of `.e-button`. */
@Composable
private fun DangerButton(text: String, busy: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Size.control)
            .background(if (busy) Palette.bgSunken else Palette.bgDangerSoft, EmbelShapes.control)
            .border(Size.border, if (busy) Palette.bgSunken else Palette.textDanger, EmbelShapes.control)
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) CircularProgressIndicator(Modifier.padding(Space.s3).widthIn(max = 18.dp), strokeWidth = 2.dp, color = Palette.textMuted)
        else Text(text, style = Type.label, color = Palette.textDanger)
    }
}
