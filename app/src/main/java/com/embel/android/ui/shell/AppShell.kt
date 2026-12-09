package com.embel.android.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.embel.android.ui.Account
import com.embel.android.ui.AppModel
import com.embel.android.ui.account.DeleteAccountScreen
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.conversation.ConversationScreen
import com.embel.android.ui.home.HomeScreen
import com.embel.android.ui.library.LibraryScreen
import com.embel.android.ui.plans.PlansScreen
import com.embel.android.ui.projects.ProjectsScreen
import com.embel.android.ui.settings.SettingsBack
import com.embel.android.ui.settings.SettingsScreen
import com.embel.android.ui.styles.StyleStudioScreen
import com.embel.android.ui.styles.StylesScreen
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.launch

/** How the signed-in app is laid out for the window's width (Android's window size classes). */
enum class ShellLayout {
    /** A phone, or a folded foldable: bottom tabs and the Menu page, as the regular iPhone app. */
    Compact,
    /** A tablet in portrait, or an open foldable held upright: an icon rail; the full sidebar opens as a drawer. */
    Medium,
    /** A tablet in landscape, or an open foldable held sideways: the website's sidebar, as on iPad. */
    Expanded;

    companion object {
        fun forWidth(width: androidx.compose.ui.unit.Dp): ShellLayout = when {
            width < 600.dp -> Compact
            width < 840.dp -> Medium
            else -> Expanded
        }
    }
}

fun ShellModel.Tab.icon(): ImageVector = when (this) {
    ShellModel.Tab.Home -> Icons.Outlined.Home
    ShellModel.Tab.Projects -> Icons.Outlined.Folder
    ShellModel.Tab.Library -> Icons.AutoMirrored.Outlined.LibraryBooks
    ShellModel.Tab.Styles -> Icons.Outlined.Palette
    ShellModel.Tab.Settings -> Icons.Outlined.Settings
}

/**
 * The signed-in app. Phones get bottom tabs with a Menu page; tablets and open foldables get the
 * website's sidebar, which narrows to icons while a brand is open, with the brand so far beside
 * the conversation. A foldable changes layout as it opens and closes, keeping what is on screen.
 */
@Composable
fun AppShell(app: AppModel, account: Account, shell: ShellModel = viewModel()) {
    var deletingAccount by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.bgCanvas)) {
        val layout = ShellLayout.forWidth(maxWidth)
        when (layout) {
            ShellLayout.Compact -> PhoneShell(app, account, shell, onDeleteAccount = { deletingAccount = true })
            ShellLayout.Medium, ShellLayout.Expanded -> WideShell(app, account, shell, layout, onDeleteAccount = { deletingAccount = true })
        }
        // Create a custom style covers the whole window, whatever the layout; it is kept in the
        // shell, so turning or unfolding the device keeps the board.
        shell.studio?.let { studio ->
            StyleStudioScreen(studio, onDone = shell::closeStudio)
        }
        if (shell.plansOpen) {
            PlansScreen(app, shell, onClose = { shell.plansOpen = false })
        }
        if (deletingAccount) {
            DeleteAccountScreen(app, account, onClose = { deletingAccount = false })
        }
    }
}

/** What every section draws inside: clear of the status bar and any cutout at the sides. */
private val contentInsets: Modifier
    @Composable get() = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))

@Composable
private fun PhoneShell(app: AppModel, account: Account, shell: ShellModel, onDeleteAccount: () -> Unit) {
    val conversation = shell.conversation
    val names = shell.brands.brands.associate { it.id.lowercase() to it.name }
    // A window that narrows while Settings is the section on screen shows it as the phone's page.
    LaunchedEffect(shell.tab) {
        if (shell.tab == ShellModel.Tab.Settings) {
            shell.tab = ShellModel.Tab.Home
            shell.openSettings(shell.settingsCategory)
        }
    }
    when {
        shell.settingsOpen -> {
            BackHandler { shell.settingsOpen = false }
            SettingsScreen(app, account, shell, onDeleteAccount, leading = { SettingsBack { shell.settingsOpen = false } }, modifier = contentInsets.navigationBarsPadding())
        }
        shell.menuOpen -> {
            BackHandler { shell.menuOpen = false }
            MenuScreen(app, account, shell, onDeleteAccount, Modifier.then(contentInsets))
        }
        conversation != null -> {
            BackHandler { shell.closeBrand() }
            ConversationScreen(conversation, panelBeside = false, brandNames = names, onBack = shell::closeBrand, modifier = contentInsets)
        }
        else -> Column(Modifier.fillMaxSize()) {
            val menuButton: @Composable () -> Unit = { IconAction(Icons.Outlined.Menu, "Menu", onClick = { shell.menuOpen = true }) }
            Box(Modifier.weight(1f).then(contentInsets)) {
                Section(app, account, shell, onDeleteAccount, menuButton, showsNewBrand = true)
            }
            HorizontalDivider(color = Palette.border)
            NavigationBar(containerColor = Palette.bgCanvas, tonalElevation = 0.dp) {
                ShellModel.Tab.phoneTabs.forEach { tab ->
                    NavigationBarItem(
                        selected = shell.tab == tab,
                        onClick = { shell.tab = tab },
                        icon = { Icon(tab.icon(), contentDescription = null) },
                        label = { Text(tab.title, style = Type.caption) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Palette.text,
                            selectedTextColor = Palette.text,
                            indicatorColor = Palette.bgSelected,
                            unselectedIconColor = Palette.textMuted,
                            unselectedTextColor = Palette.textMuted,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun WideShell(app: AppModel, account: Account, shell: ShellModel, layout: ShellLayout, onDeleteAccount: () -> Unit) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var collapsedByChoice by rememberSaveable { mutableStateOf(false) }
    val conversation = shell.conversation
    // The sidebar narrows to icons by itself while a brand is open, as on the web; in a medium
    // window it is always the rail, and the full sidebar opens over the page.
    val collapsed = layout == ShellLayout.Medium || collapsedByChoice || conversation != null
    val names = shell.brands.brands.associate { it.id.lowercase() to it.name }

    // The Menu page belongs to phones; a window that grows while it is open shows the sidebar instead.
    LaunchedEffect(Unit) { shell.menuOpen = false }
    // Settings is a section of the sidebar here.
    LaunchedEffect(shell.settingsOpen) {
        if (shell.settingsOpen) {
            shell.settingsOpen = false
            if (shell.conversation != null) shell.closeBrand()
            shell.tab = ShellModel.Tab.Settings
            drawer.close()
        }
    }
    if (conversation != null) BackHandler { shell.closeBrand() }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            Sidebar(app, account, shell, collapsed = false, onDeleteAccount = onDeleteAccount, onWent = { scope.launch { drawer.close() } })
        },
    ) {
        Row(Modifier.fillMaxSize()) {
            Sidebar(
                app, account, shell,
                collapsed = collapsed,
                onDeleteAccount = onDeleteAccount,
                onToggle = {
                    if (layout == ShellLayout.Medium || conversation != null) scope.launch { drawer.open() }
                    else collapsedByChoice = !collapsedByChoice
                },
            )
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().then(contentInsets)) {
                if (conversation != null) {
                    ConversationScreen(
                        conversation,
                        // Beside the conversation when both fit, as on iPad and the website.
                        panelBeside = maxWidth >= 760.dp,
                        brandNames = names,
                        onBack = shell::closeBrand,
                    )
                } else {
                    Section(app, account, shell, onDeleteAccount, menuButton = {}, showsNewBrand = false)
                }
            }
        }
    }
}

/** The section on screen. */
@Composable
private fun Section(
    app: AppModel,
    account: Account,
    shell: ShellModel,
    onDeleteAccount: () -> Unit,
    menuButton: @Composable () -> Unit,
    showsNewBrand: Boolean,
) {
    when (shell.tab) {
        ShellModel.Tab.Home -> HomeScreen(shell, menuButton)
        ShellModel.Tab.Projects -> ProjectsScreen(shell, menuButton, showsNewBrand)
        ShellModel.Tab.Library -> LibraryScreen(shell, menuButton)
        ShellModel.Tab.Styles -> StylesScreen(shell, menuButton)
        ShellModel.Tab.Settings -> SettingsScreen(app, account, shell, onDeleteAccount, leading = menuButton)
    }
}
