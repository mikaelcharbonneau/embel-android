package com.embel.android.ui.signin

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.embel.android.R
import com.embel.android.data.isEmailNotConfirmed
import com.embel.android.data.isWrongCredentials
import com.embel.android.ui.AppModel
import com.embel.android.ui.Embel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.EmbelField
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Sign in with Google (when it is switched on) or with the email and password of an existing
 * Embel account. Creating an account and resetting a password stay on the web for now, as on iPhone.
 */
@Composable
fun SignInScreen(app: AppModel) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var emailError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var passwordShown by remember { mutableStateOf(false) }
    val passwordFocus = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val links = LocalUriHandler.current

    fun submit() {
        if (busy) return
        val address = email.trim()
        emailError = if (address.isEmpty()) "Enter your email address." else null
        passwordError = if (password.isEmpty()) "Enter your password." else null
        formError = null
        app.clearNotice()
        if (emailError != null || passwordError != null) return
        focus.clearFocus()
        busy = true
        scope.launch {
            try {
                app.signIn(address, password)
                password = ""
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                formError = when {
                    isWrongCredentials(error) -> "That email and password don’t match an account. Check both and try again."
                    isEmailNotConfirmed(error) -> "This email address isn’t confirmed yet. Open the confirmation link we emailed you, then sign in."
                    else -> "We couldn’t sign you in just now. Check your connection and try again."
                }
            } finally {
                busy = false
            }
        }
    }

    fun continueWithGoogle() {
        if (busy) return
        emailError = null
        passwordError = null
        formError = null
        focus.clearFocus()
        scope.launch {
            try {
                // Opens Google's page in a browser tab; the app signs in when it comes back.
                app.signInWithGoogle()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                formError = "We couldn’t sign you in with Google just now. Try again, or use your email and password."
            }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Palette.bgCanvas)
            .safeDrawingPadding()
            .imePadding(),
    ) {
        // On a phone the form starts at the top; on a tablet or an open foldable it sits in the
        // middle of the screen rather than leaving the lower half empty.
        val large = maxWidth >= 600.dp && maxHeight >= 600.dp
        Box(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight),
            contentAlignment = if (large) Alignment.Center else Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = Size.fieldMax).fillMaxWidth().padding(Space.s6),
                verticalArrangement = Arrangement.spacedBy(Space.s6),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                    Image(painterResource(R.drawable.embel_mark), contentDescription = null, modifier = Modifier.size(32.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                        Text("Sign in to Embel", style = Type.titleLarge, color = Palette.text, modifier = Modifier.semantics { heading() })
                        Text(
                            if (app.googleEnabled) "Continue with Google, or use your email and password."
                            else "Use the email and password of your Embel account.",
                            style = Type.small,
                            color = Palette.textMuted,
                        )
                    }
                }

                if (app.googleEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s5)) {
                        GoogleButton(enabled = !busy, onClick = ::continueWithGoogle)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                            HorizontalDivider(Modifier.weight(1f), color = Palette.border)
                            Text("or", style = Type.small, color = Palette.textMuted)
                            HorizontalDivider(Modifier.weight(1f), color = Palette.border)
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(Space.s5)) {
                    EmbelField(
                        label = "Email",
                        value = email,
                        onValueChange = { email = it },
                        placeholder = "you@example.com",
                        error = emailError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
                    )
                    EmbelField(
                        label = "Password",
                        value = password,
                        onValueChange = { password = it },
                        error = passwordError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onGo = { submit() }),
                        visualTransformation = if (passwordShown) VisualTransformation.None else PasswordVisualTransformation(),
                        focusRequester = passwordFocus,
                        trailing = {
                            IconAction(
                                icon = if (passwordShown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                description = if (passwordShown) "Hide password" else "Show password",
                                tint = Palette.textMuted,
                                onClick = { passwordShown = !passwordShown },
                            )
                        },
                    )
                    (formError ?: app.signInNotice)?.let { EmbelErrorMessage(it) }
                    EmbelButton("Sign in", onClick = ::submit, busy = busy)
                }

                Embel.configuration?.webUrl?.let { web ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                        listOf("Terms" to "terms", "Privacy" to "privacy", "Help" to "help").forEach { (title, path) ->
                            Text(
                                title,
                                style = Type.small,
                                color = Palette.textMuted,
                                modifier = Modifier
                                    .clickable { links.openUri("$web/$path") }
                                    .heightIn(min = Size.control)
                                    .padding(vertical = Space.s3),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Continue with Google, with Google's "G" as its branding guidelines ask. */
@Composable
private fun GoogleButton(enabled: Boolean, onClick: () -> Unit) {
    Box {
        EmbelButton(
            text = "Continue with Google",
            onClick = onClick,
            variant = ButtonVariant.Secondary,
            enabled = enabled,
        )
        Image(
            painterResource(R.drawable.google_mark),
            contentDescription = null,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = Space.s4).size(18.dp),
        )
    }
}
