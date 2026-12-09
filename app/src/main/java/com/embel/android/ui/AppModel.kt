package com.embel.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.embel.android.data.AccountState
import com.embel.android.data.AppConfiguration
import com.embel.android.data.EmailLinkKind
import com.embel.android.data.EmbelBackend
import com.embel.android.data.SignUpOutcome
import com.embel.android.data.Purchases
import com.embel.android.data.WebApiError
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** The one connection to Embel's backend for the whole process. */
object Embel {
    val configuration: AppConfiguration? by lazy { AppConfiguration.load() }
    val backend: EmbelBackend? by lazy { configuration?.let(::EmbelBackend) }
}

data class Account(val email: String)

/** Who is signed in, and what the sign-in screen may offer. */
class AppModel(application: Application) : AndroidViewModel(application) {
    sealed interface Phase {
        data object Starting : Phase
        data object NotConfigured : Phase
        data object SignedOut : Phase
        data class SignedIn(val account: Account) : Phase
        /** Signed in from a password reset link: the person chooses a new password first. */
        data class ChoosingPassword(val account: Account) : Phase
    }

    var phase: Phase by mutableStateOf(Phase.Starting)
        private set

    /**
     * Plans bought through Google Play. It works while someone is signed in, so a purchase that
     * didn't reach Embel last time is sent again even when Plans is closed.
     */
    val purchases = Purchases(application)

    /** Whether to offer Continue with Google: only when it is switched on in Supabase. */
    var googleEnabled by mutableStateOf(false)
        private set

    /** Set when Google signed someone in whose email it hasn't confirmed; shown on Sign in. */
    var signInNotice: String? by mutableStateOf(null)
        private set

    val backend: EmbelBackend? get() = Embel.backend

    /** The person opened a password reset link: the session it brings opens New password, not the app. */
    private var recovering = false

    /**
     * Which email the app asked for last, kept across launches because the person leaves the app
     * to open it: it tells a refused reset link from a refused confirmation link.
     */
    private var pendingLink: String?
        get() = prefs.getString(PENDING_LINK, null)
        set(value) = prefs.edit().apply { if (value == null) remove(PENDING_LINK) else putString(PENDING_LINK, value) }.apply()
    private val prefs = application.getSharedPreferences("embel-account", Context.MODE_PRIVATE)

    init {
        start()
    }

    private fun start() {
        val backend = Embel.backend
        if (backend == null) {
            phase = Phase.NotConfigured
            return
        }
        viewModelScope.launch {
            val providers = async { backend.enabledProviders() }
            backend.awaitStart()
            launch { googleEnabled = "google" in providers.await() }
            // A session that ends elsewhere (revoked, or the account deleted) returns to Sign in.
            backend.accountChanges().collect { state ->
                phase = when (state) {
                    is AccountState.SignedIn ->
                        if (recovering || phase is Phase.ChoosingPassword) Phase.ChoosingPassword(Account(state.email))
                        else Phase.SignedIn(Account(state.email))
                    AccountState.SignedOut -> {
                        recovering = false
                        Phase.SignedOut
                    }
                    AccountState.EmailNotConfirmed -> {
                        signInNotice = "Google hasn’t confirmed this email address, so we couldn’t sign you in."
                        Phase.SignedOut
                    }
                    // Keep the screen there is while the session is being read or refreshed.
                    AccountState.Starting -> phase
                }
                if (phase is Phase.SignedIn) purchases.start(backend.webApi) else purchases.stop()
            }
        }
    }

    fun clearNotice() {
        signInNotice = null
    }

    suspend fun signIn(email: String, password: String) {
        Embel.backend?.signIn(email, password)
    }

    suspend fun signInWithGoogle() {
        signInNotice = null
        Embel.backend?.signInWithGoogle()
    }

    // Email accounts

    /** Creates an account. Returns `true` when a confirmation email is on its way. */
    suspend fun signUp(email: String, password: String): Boolean {
        val backend = Embel.backend ?: throw IllegalStateException("not configured")
        pendingLink = LINK_SIGN_UP
        return when (backend.signUp(email, password)) {
            SignUpOutcome.ConfirmationRequired -> true
            SignUpOutcome.SignedIn -> {
                pendingLink = null
                false
            }
        }
    }

    suspend fun resendConfirmation(email: String) {
        val backend = Embel.backend ?: return
        pendingLink = LINK_SIGN_UP
        backend.resendConfirmation(email)
    }

    suspend fun requestPasswordReset(email: String) {
        val backend = Embel.backend ?: return
        pendingLink = LINK_RECOVERY
        backend.requestPasswordReset(email)
    }

    /**
     * Reads an embel://auth-callback link before Supabase signs the person in with it: a reset link
     * leads to New password, and a refused link says why on Sign in.
     */
    fun openEmailLink(uri: Uri) {
        val kind = EmailLinkKind.of(uri.encodedFragment, uri.encodedQuery)
        if (kind == EmailLinkKind.None) return
        val flow = pendingLink
        pendingLink = null
        when (kind) {
            EmailLinkKind.Recovery -> {
                recovering = true
                signInNotice = null
            }
            EmailLinkKind.Confirmation -> signInNotice = null
            else -> signInNotice = if (flow == LINK_RECOVERY) {
                "This reset link has expired or was already used. Ask for a new one."
            } else {
                "This confirmation link has expired or was already used. Sign in, or create your account again to get a new link."
            }
        }
    }

    /** Saves the new password chosen after a reset link, then opens the app. */
    suspend fun saveNewPassword(password: String) {
        val backend = Embel.backend ?: return
        val account = (phase as? Phase.ChoosingPassword)?.account ?: return
        backend.updatePassword(password)
        recovering = false
        phase = Phase.SignedIn(account)
        purchases.start(backend.webApi)
    }

    /** Leaves New password signed in, keeping the old password, as leaving the website's page does. */
    fun skipNewPassword() {
        val account = (phase as? Phase.ChoosingPassword)?.account ?: return
        recovering = false
        phase = Phase.SignedIn(account)
        Embel.backend?.let { purchases.start(it.webApi) }
    }

    fun signOut() {
        viewModelScope.launch { Embel.backend?.signOut() }
    }

    /**
     * Permanently deletes the account, then returns to Sign in. Throws when the server refuses or
     * can't be reached; the person then stays signed in.
     */
    suspend fun deleteAccount(account: Account) {
        val backend = Embel.backend ?: return
        try {
            backend.deleteAccount(account.email)
        } catch (_: WebApiError.SignedOut) {
            // The login no longer exists: an earlier try already deleted it.
            backend.signOut()
        }
    }

    private companion object {
        const val PENDING_LINK = "EmbelPendingEmailLink"
        const val LINK_SIGN_UP = "signUp"
        const val LINK_RECOVERY = "recovery"
    }

    override fun onCleared() {
        purchases.close()
    }
}
