package com.embel.android.ui.signin

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.embel.android.R
import com.embel.android.data.AccountRules
import com.embel.android.data.accountRequestMessage
import com.embel.android.data.isRateLimited
import com.embel.android.ui.Account
import com.embel.android.ui.AppModel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.EmbelField
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Creating an account and resetting a password, as on the website and the iPhone app
// (SignInView, ForgotPasswordView and NewPasswordView there).

/** A page of the account screens: the mark, a title and what follows, centred on a large screen. */
@Composable
internal fun AccountPage(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Palette.bgCanvas)
            .safeDrawingPadding()
            .imePadding(),
    ) {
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
                        Text(title, style = Type.titleLarge, color = Palette.text, modifier = Modifier.semantics { heading() })
                        subtitle?.let { Text(it, style = Type.small, color = Palette.textMuted) }
                    }
                }
                content()
            }
        }
    }
}

/** A quiet notice on paper, as the iPhone app's EmbelNotice. */
@Composable
internal fun Notice(text: String) {
    Text(
        text,
        style = Type.small,
        color = Palette.text,
        modifier = Modifier
            .fillMaxWidth()
            .background(Palette.bgPaper, EmbelShapes.card)
            .border(Size.border, Palette.border, EmbelShapes.card)
            .padding(Space.s4),
    )
}

/** An underlined text button, at least as tall as a touch target. */
@Composable
internal fun TextLink(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        style = Type.small.copy(textDecoration = TextDecoration.Underline),
        color = if (enabled) Palette.text else Palette.textDisabled,
        modifier = Modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = Size.control)
            .padding(vertical = Space.s3),
    )
}

/** The sign-up agreement, with its two links. */
@Composable
internal fun Consent(web: String) {
    val link = TextLinkStyles(SpanStyle(color = Palette.text, textDecoration = TextDecoration.Underline))
    Text(
        buildAnnotatedString {
            append("By creating an account, you agree to the ")
            withLink(LinkAnnotation.Url("$web/terms", link)) { append("Terms of Service") }
            append(" and ")
            withLink(LinkAnnotation.Url("$web/privacy", link)) { append("Privacy Policy") }
            append(".")
        },
        style = Type.small,
        color = Palette.textMuted,
    )
}

/** After Create account: the confirmation email is on its way. */
@Composable
internal fun CheckEmailScreen(app: AppModel, address: String, onBack: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var resent by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AccountPage("Check your email") {
        Notice("If $address is eligible, a confirmation email will arrive shortly. Open its link on this device to finish and sign in. Check your spam folder too.")
        if (resent) Notice("If this address is awaiting confirmation, a new email will arrive shortly. Wait a minute before requesting another.")
        error?.let { EmbelErrorMessage(it) }
        Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            EmbelButton(
                "Send a new confirmation email",
                onClick = {
                    if (busy) return@EmbelButton
                    error = null
                    busy = true
                    scope.launch {
                        try {
                            app.resendConfirmation(address)
                            resent = true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = accountRequestMessage(failure)
                                ?: "The email couldn’t be sent just now. Check your connection and try again."
                        } finally {
                            busy = false
                        }
                    }
                },
                variant = ButtonVariant.Secondary,
                enabled = !resent,
                busy = busy,
            )
            EmbelButton("Back to sign in", onClick = onBack, variant = ButtonVariant.Secondary, enabled = !busy)
        }
    }
}

/**
 * Reset your password, as on the website's /forgot-password: the email gets a link that opens this
 * app, where the person chooses a new password ([NewPasswordScreen]). Whether the address has an
 * account is never said.
 */
@Composable
internal fun ForgotPasswordScreen(app: AppModel, initialEmail: String, onBack: () -> Unit) {
    var email by rememberSaveable { mutableStateOf(initialEmail) }
    var emailError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var sent by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    fun send() {
        if (busy) return
        val address = email.trim()
        formError = null
        emailError = if (address.isEmpty()) "Enter the email address you use for Embel." else AccountRules.emailProblem(address)
        if (emailError != null) return
        focus.clearFocus()
        busy = true
        scope.launch {
            try {
                app.requestPasswordReset(address)
                sent = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                formError = if (isRateLimited(failure)) {
                    "Too many reset requests. Wait a few minutes before asking for another link."
                } else {
                    accountRequestMessage(failure) ?: "The reset link couldn’t be requested. Check your connection and try again."
                }
            } finally {
                busy = false
            }
        }
    }

    AccountPage(if (sent) "Check your email" else "Reset your password") {
        if (sent) {
            Notice("If an account uses this address, a reset link will arrive shortly. Open it on this device. The link works once and expires after a short time. Check your spam folder too.")
            EmbelButton("Send another link", onClick = { sent = false }, variant = ButtonVariant.Secondary)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s5)) {
                EmbelField(
                    label = "Email",
                    value = email,
                    onValueChange = { email = it },
                    placeholder = "you@example.com",
                    error = emailError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Send, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                )
                formError?.let { EmbelErrorMessage(it) }
                EmbelButton("Send reset link", onClick = ::send, busy = busy)
            }
        }
        TextLink("Sign in", enabled = !busy, onClick = onBack)
    }
}

/**
 * Choose a new password, as on the website's /reset-password: shown after a password reset link
 * opened the app. The person is signed in already; saving opens the app, and so does Not now (the
 * old password then stays).
 */
@Composable
fun NewPasswordScreen(app: AppModel, account: Account) {
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var confirmError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val passwordFocus = remember { FocusRequester() }
    val confirmFocus = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { runCatching { passwordFocus.requestFocus() } }

    fun save() {
        if (busy) return
        formError = null
        passwordError = AccountRules.newPasswordProblem(password)?.let {
            if (password.isEmpty()) "Use a password of at least 12 characters." else it
        }
        if (passwordError != null) {
            confirmError = null
            return
        }
        if (confirmPassword != password) {
            confirmError = "The two passwords don’t match. Enter them again."
            confirmPassword = ""
            return
        }
        confirmError = null
        focus.clearFocus()
        busy = true
        scope.launch {
            try {
                app.saveNewPassword(password)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                password = ""
                confirmPassword = ""
                val message = accountRequestMessage(failure)
                when {
                    isRateLimited(failure) -> formError = "Too many attempts. Wait a few minutes before trying again."
                    message != null -> passwordError = message
                    else -> formError = "Your password couldn’t be saved. Check your connection and try again."
                }
            } finally {
                busy = false
            }
        }
    }

    AccountPage("Choose a new password", subtitle = account.email) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s5)) {
            EmbelField(
                label = "New password",
                value = password,
                onValueChange = { password = it },
                error = passwordError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onNext = { confirmFocus.requestFocus() }),
                visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
                focusRequester = passwordFocus,
                trailing = {
                    IconAction(
                        icon = if (shown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        description = if (shown) "Hide passwords" else "Show passwords",
                        tint = Palette.textMuted,
                        onClick = { shown = !shown },
                    )
                },
            )
            if (passwordError == null) Text("Use at least 12 characters.", style = Type.small, color = Palette.textMuted)
            EmbelField(
                label = "Confirm new password",
                value = confirmPassword,
                onValueChange = { confirmPassword = it },
                error = confirmError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onDone = { save() }),
                visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
                focusRequester = confirmFocus,
            )
            formError?.let { EmbelErrorMessage(it) }
            EmbelButton("Save new password", onClick = ::save, busy = busy)
            EmbelButton("Not now", onClick = app::skipNewPassword, variant = ButtonVariant.Secondary, enabled = !busy)
        }
    }
}
