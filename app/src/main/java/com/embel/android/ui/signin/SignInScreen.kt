package com.embel.android.ui.signin

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import com.embel.android.data.AccountRules
import com.embel.android.data.accountRequestMessage
import com.embel.android.data.isEmailNotConfirmed
import com.embel.android.data.isWrongCredentials
import com.embel.android.ui.AppModel
import com.embel.android.ui.Embel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.EmbelField
import com.embel.android.ui.components.Haptic
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.components.rememberHaptics
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Sign in with Google (when it is switched on) or with an email and password, as on the website and
 * the iPhone app: create an account, or ask for a password reset link. Email links come back to the
 * app ([AppModel.openEmailLink]).
 */
@Composable
fun SignInScreen(app: AppModel) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var signingUp by rememberSaveable { mutableStateOf(false) }
    /** The address a confirmation email went to: the page then says to check it. */
    var confirmationSentTo by rememberSaveable { mutableStateOf<String?>(null) }
    var forgotOpen by rememberSaveable { mutableStateOf(false) }
    var emailError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var confirmError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    // Signing in or creating the account was refused; the form says why.
    val haptics = rememberHaptics()
    LaunchedEffect(Unit) { snapshotFlow { formError }.collect { if (it != null) haptics.play(Haptic.Failure) } }
    var busy by remember { mutableStateOf(false) }
    var passwordShown by remember { mutableStateOf(false) }
    val passwordFocus = remember { FocusRequester() }
    val confirmFocus = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val links = LocalUriHandler.current

    if (forgotOpen) {
        BackHandler { forgotOpen = false }
        ForgotPasswordScreen(app, initialEmail = email.trim(), onBack = { forgotOpen = false })
        return
    }
    confirmationSentTo?.let { address ->
        BackHandler { confirmationSentTo = null }
        CheckEmailScreen(app, address, onBack = {
            confirmationSentTo = null
            signingUp = false
        })
        return
    }

    fun switchMode() {
        signingUp = !signingUp
        password = ""
        confirmPassword = ""
        emailError = null
        passwordError = null
        confirmError = null
        formError = null
        app.clearNotice()
    }

    fun submit() {
        if (busy) return
        val address = email.trim()
        emailError = AccountRules.emailProblem(address)
        passwordError = when {
            signingUp -> AccountRules.newPasswordProblem(password)
            password.isEmpty() -> "Enter your password."
            password.length > 1024 -> "Use a password of 1,024 characters or fewer."
            else -> null
        }
        confirmError = when {
            !signingUp || passwordError != null -> null
            confirmPassword.isEmpty() -> "Enter the same password again."
            confirmPassword != password -> "The two passwords don’t match. Enter the same password again."
            else -> null
        }
        formError = null
        app.clearNotice()
        if (emailError != null || passwordError != null || confirmError != null) return
        focus.clearFocus()
        busy = true
        scope.launch {
            try {
                if (signingUp) {
                    val confirming = app.signUp(address, password)
                    password = ""
                    confirmPassword = ""
                    if (confirming) confirmationSentTo = address
                } else {
                    app.signIn(address, password)
                    password = ""
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                formError = when {
                    signingUp -> {
                        password = ""
                        confirmPassword = ""
                        accountRequestMessage(error)
                            ?: "Account creation couldn’t be confirmed. Check your connection and email before trying again."
                    }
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
                        Text(
                            if (signingUp) "Create your Embel account" else "Sign in to Embel",
                            style = Type.titleLarge,
                            color = Palette.text,
                            modifier = Modifier.semantics { heading() },
                        )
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
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = if (signingUp) ImeAction.Next else ImeAction.Go,
                            autoCorrectEnabled = false,
                        ),
                        keyboardActions = KeyboardActions(onNext = { confirmFocus.requestFocus() }, onGo = { submit() }),
                        visualTransformation = if (passwordShown) VisualTransformation.None else PasswordVisualTransformation(),
                        focusRequester = passwordFocus,
                        trailing = {
                            IconAction(
                                icon = if (passwordShown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                description = when {
                                    passwordShown && signingUp -> "Hide passwords"
                                    passwordShown -> "Hide password"
                                    signingUp -> "Show passwords"
                                    else -> "Show password"
                                },
                                tint = Palette.textMuted,
                                onClick = { passwordShown = !passwordShown },
                            )
                        },
                    )
                    if (signingUp) {
                        if (passwordError == null) Text("Use at least 12 characters.", style = Type.small, color = Palette.textMuted)
                        EmbelField(
                            label = "Confirm password",
                            value = confirmPassword,
                            onValueChange = { confirmPassword = it },
                            error = confirmError,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                            keyboardActions = KeyboardActions(onGo = { submit() }),
                            visualTransformation = if (passwordShown) VisualTransformation.None else PasswordVisualTransformation(),
                            focusRequester = confirmFocus,
                        )
                    } else {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                            TextLink("Forgot password?", enabled = !busy) { forgotOpen = true }
                        }
                    }
                    (formError ?: app.signInNotice)?.let { EmbelErrorMessage(it) }
                    EmbelButton(if (signingUp) "Create account" else "Sign in", onClick = ::submit, busy = busy)
                    if (signingUp) {
                        Embel.configuration?.webUrl?.let { web ->
                            Consent(web)
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
                    Text(if (signingUp) "Already have an account?" else "New to Embel?", style = Type.small, color = Palette.textMuted)
                    TextLink(if (signingUp) "Sign in" else "Create account", enabled = !busy, onClick = ::switchMode)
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
