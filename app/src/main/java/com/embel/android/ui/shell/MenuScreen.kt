package com.embel.android.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.embel.android.ui.Account
import com.embel.android.ui.AppModel
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelGroup
import com.embel.android.ui.components.EmbelGroupDivider
import com.embel.android.ui.components.EmbelGroupRow
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.components.RowRole
import com.embel.android.ui.settings.SettingsCategory
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type

/**
 * The Menu, on a phone: a full page with the workspace and its credits, recent projects and the
 * account, and New brand. The same page as the iPhone app's Menu.
 */
@Composable
fun MenuScreen(app: AppModel, account: Account, shell: ShellModel, onDeleteAccount: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(Palette.bgCanvas)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.s1), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Outlined.Close, "Close", onClick = { shell.menuOpen = false })
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.s4, vertical = Space.s3),
            verticalArrangement = Arrangement.spacedBy(Space.s6),
        ) {
            Text("Embel", style = Type.display, color = Palette.text, modifier = Modifier.padding(horizontal = Space.s4).semantics { heading() })
            shell.brands.workspace?.let { workspace ->
                EmbelGroup("Workspace") {
                    EmbelGroupRow(
                        workspace.name,
                        subtitle = "Switch or manage workspaces",
                        showsChevron = true,
                        onClick = { shell.openSettings(SettingsCategory.Workspace) },
                    )
                    shell.credits?.let { credits ->
                        EmbelGroupDivider()
                        EmbelGroupRow(
                            credits.creditsLine,
                            value = "${credits.planName} plan",
                            // As on the website, the credits open Plans.
                            onClick = shell::openPlans,
                        )
                    }
                }
            }
            val recent = shell.brands.brands.take(5)
            if (recent.isNotEmpty()) {
                EmbelGroup("Recent projects") {
                    recent.forEachIndexed { index, brand ->
                        if (index > 0) EmbelGroupDivider()
                        EmbelGroupRow(brand.name, subtitle = brand.idea, showsChevron = true, onClick = { shell.open(brand) })
                    }
                }
            }
            EmbelGroup("Account") {
                EmbelGroupRow(account.email)
                EmbelGroupDivider()
                EmbelGroupRow("Settings", showsChevron = true, onClick = { shell.openSettings(SettingsCategory.Account) })
                EmbelGroupDivider()
                EmbelGroupRow("Sign out", role = RowRole.Destructive, onClick = app::signOut)
                EmbelGroupDivider()
                EmbelGroupRow("Delete account", role = RowRole.Destructive, onClick = onDeleteAccount)
            }
        }
        EmbelButton(
            "New brand",
            onClick = shell::newBrand,
            icon = Icons.Outlined.Add,
            modifier = Modifier.navigationBarsPadding().padding(horizontal = Space.s4, vertical = Space.s3),
        )
    }
}
