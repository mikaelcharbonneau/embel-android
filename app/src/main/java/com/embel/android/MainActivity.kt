package com.embel.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.viewmodel.compose.viewModel
import com.embel.android.ui.AppModel
import com.embel.android.ui.Embel
import com.embel.android.ui.signin.NewPasswordScreen
import com.embel.android.ui.signin.SignInScreen
import com.embel.android.ui.components.EmbelEmptyState
import com.embel.android.ui.components.PageLoading
import com.embel.android.ui.shell.AppShell
import com.embel.android.ui.theme.EmbelTheme
import com.embel.android.ui.theme.Palette

class MainActivity : ComponentActivity() {
    /** The same model the screens use (this activity's). */
    private val app: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light bars over the canvas: the app is light only, as the web app is.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Palette.bgCanvas.toArgb(), Palette.bgCanvas.toArgb()),
            navigationBarStyle = SystemBarStyle.light(Palette.bgCanvas.toArgb(), Palette.bgCanvas.toArgb()),
        )
        handleSignInReturn(intent)
        setContent {
            EmbelTheme {
                Box(Modifier.fillMaxSize().background(Palette.bgCanvas)) { Root() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleSignInReturn(intent)
    }

    /**
     * Google, and the confirmation and password reset emails, send the person back through
     * embel://auth-callback; Supabase finishes the session. The app reads the link first, so a reset
     * link leads to New password and a refused link says why.
     */
    private fun handleSignInReturn(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "embel") return
        app.openEmailLink(data)
        Embel.backend?.handleDeeplink(intent)
    }
}

/** Chooses the screen for the account's state. */
@Composable
private fun Root(app: AppModel = viewModel()) {
    when (val phase = app.phase) {
        AppModel.Phase.Starting -> PageLoading("Opening Embel")
        AppModel.Phase.NotConfigured -> EmbelEmptyState(
            icon = Icons.Outlined.Build,
            title = "Embel is not connected yet",
            message = "This build has no Supabase address or key. Add them to embel.properties and build again; the steps are in README.md.",
        )
        AppModel.Phase.SignedOut -> SignInScreen(app)
        // A different account starts with fresh lists.
        is AppModel.Phase.SignedIn -> key(phase.account.email) { AppShell(app, phase.account) }
        is AppModel.Phase.ChoosingPassword -> NewPasswordScreen(app, phase.account)
    }
}
