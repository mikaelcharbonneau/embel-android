package com.embel.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.embel.android.data.AccountState
import com.embel.android.data.AppConfiguration
import com.embel.android.data.EmbelBackend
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
                    is AccountState.SignedIn -> Phase.SignedIn(Account(state.email))
                    AccountState.SignedOut -> Phase.SignedOut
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

    override fun onCleared() {
        purchases.close()
    }
}
