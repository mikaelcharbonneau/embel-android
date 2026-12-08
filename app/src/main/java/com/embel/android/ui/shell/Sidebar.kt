package com.embel.android.ui.shell

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ViewSidebar
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.embel.android.R
import com.embel.android.ui.Account
import com.embel.android.ui.AppModel
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type

private val fullWidth = 248.dp
private val railWidth = 68.dp

/**
 * The sidebar of a tablet or an open foldable, as on the website and iPad: the Embel mark, the
 * workspace, New brand, the three sections and recent brands, with the credits left and the
 * account at the bottom. Collapsed, it is a rail of icons.
 */
@Composable
fun Sidebar(
    app: AppModel,
    account: Account,
    shell: ShellModel,
    collapsed: Boolean,
    onDeleteAccount: () -> Unit,
    /** The button beside the mark: collapse or expand, or open the full sidebar over the page. */
    onToggle: (() -> Unit)? = null,
    /** In the drawer, choosing where to go puts the drawer away. */
    onWent: () -> Unit = {},
) {
    Row(Modifier.fillMaxHeight()) {
        Column(
            Modifier
                .width(if (collapsed) railWidth else fullWidth)
                .fillMaxHeight()
                .background(Palette.bgPaper)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(Space.s3),
            verticalArrangement = Arrangement.spacedBy(Space.s3),
            horizontalAlignment = if (collapsed) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            // Header: the mark, and the button that opens or closes the sidebar.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                if (!collapsed) {
                    Image(painterResource(R.drawable.embel_mark), contentDescription = "Embel", modifier = Modifier.padding(start = Space.s2).size(22.dp))
                    Text("Embel", style = Type.titleSmall, color = Palette.text, modifier = Modifier.padding(start = Space.s2).weight(1f))
                }
                if (onToggle != null) {
                    IconAction(Icons.Outlined.ViewSidebar, if (collapsed) "Open sidebar" else "Close sidebar", onClick = onToggle)
                }
            }
            if (!collapsed) {
                shell.brands.workspace?.let { workspace ->
                    Text(
                        workspace.name,
                        style = Type.label,
                        color = Palette.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = Space.s3),
                    )
                }
            }
            SidebarRow("New brand", Icons.Outlined.Add, collapsed, selected = false, primary = true) {
                shell.newBrand()
                onWent()
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.s1),
                horizontalAlignment = if (collapsed) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                ShellModel.Tab.entries.forEach { tab ->
                    SidebarRow(tab.title, tab.icon(), collapsed, selected = shell.conversation == null && shell.tab == tab) {
                        if (shell.conversation != null) shell.closeBrand()
                        shell.tab = tab
                        onWent()
                    }
                }
                if (!collapsed) {
                    val recent = shell.brands.brands.take(4)
                    if (recent.isNotEmpty()) {
                        Text("Recent", style = Type.small, color = Palette.textMuted, modifier = Modifier.padding(start = Space.s3, top = Space.s4, bottom = Space.s1))
                        recent.forEach { brand ->
                            val open = shell.conversation?.projectIdOrNull == brand.id
                            Text(
                                brand.name,
                                style = Type.small,
                                color = Palette.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (open) Palette.bgSelected else Palette.bgPaper, EmbelShapes.control)
                                    .clickable {
                                        shell.open(brand)
                                        onWent()
                                    }
                                    .padding(horizontal = Space.s3, vertical = Space.s2),
                            )
                        }
                    }
                }
            }
            if (!collapsed) {
                shell.credits?.let { credits ->
                    Text(
                        "${if (credits.balance == 1) "1 credit left" else "${credits.balance} credits left"} · ${credits.planName} plan",
                        style = Type.small,
                        color = Palette.textMuted,
                        modifier = Modifier.padding(horizontal = Space.s3),
                    )
                }
            }
            AccountMenu(app, account, collapsed, onDeleteAccount)
        }
        VerticalDivider(color = Palette.border)
    }
}

@Composable
private fun SidebarRow(
    title: String,
    icon: ImageVector,
    collapsed: Boolean,
    selected: Boolean,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val background = when {
        primary -> Palette.accent
        selected -> Palette.bgSelected
        else -> Palette.bgPaper
    }
    val foreground = if (primary) Palette.onAccent else Palette.text
    Row(
        Modifier
            .then(if (collapsed) Modifier.size(Size.control) else Modifier.fillMaxWidth().heightIn(min = Size.control))
            .background(background, EmbelShapes.control)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                this.selected = selected
                if (collapsed) contentDescription = title
            }
            .padding(horizontal = if (collapsed) 0.dp else Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.spacedBy(Space.s3),
    ) {
        Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(20.dp))
        if (!collapsed) Text(title, style = Type.label, color = foreground)
    }
}

/** The account at the bottom: the email, Sign out and Delete account. */
@Composable
private fun AccountMenu(app: AppModel, account: Account, collapsed: Boolean, onDeleteAccount: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .then(if (collapsed) Modifier.size(Size.control) else Modifier.fillMaxWidth().heightIn(min = Size.control))
                .clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = "Account, ${account.email}" }
                .padding(horizontal = if (collapsed) 0.dp else Space.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.spacedBy(Space.s3),
        ) {
            Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = Palette.text, modifier = Modifier.size(22.dp))
            if (!collapsed) {
                Text(account.email, style = Type.small, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Palette.bgPaper) {
            Text(account.email, style = Type.small, color = Palette.textMuted, modifier = Modifier.padding(horizontal = Space.s4, vertical = Space.s2))
            DropdownMenuItem(text = { Text("Sign out", color = Palette.textDanger) }, onClick = { open = false; app.signOut() })
            DropdownMenuItem(text = { Text("Delete account", color = Palette.textDanger) }, onClick = { open = false; onDeleteAccount() })
        }
    }
}
