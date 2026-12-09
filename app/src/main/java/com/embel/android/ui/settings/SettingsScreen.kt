package com.embel.android.ui.settings

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.embel.android.data.AccountProfile
import com.embel.android.data.RecordedUsage
import com.embel.android.data.Timestamps
import com.embel.android.data.WebApiError
import com.embel.android.ui.Account
import com.embel.android.ui.AppModel
import com.embel.android.ui.Embel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.EmbelField
import com.embel.android.ui.components.EmbelGroupDivider
import com.embel.android.ui.components.EmbelGroupRow
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.components.PageTitle
import com.embel.android.ui.components.PlaceholderText
import com.embel.android.ui.components.Working
import com.embel.android.ui.shell.ShellModel
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

enum class SettingsCategory(val title: String) { Account("Account"), Workspace("Workspace"), Usage("Usage") }

/**
 * Settings, as on the web app and the iPhone app: Account (profile, sign out, your data), Workspace
 * (switch, name, plan and credits, members and invitations, transfer, delete) and Usage. On a phone
 * it opens from the Menu as its own page; on a tablet or an open foldable it is a section of the
 * sidebar.
 */
@Composable
fun SettingsScreen(
    app: AppModel,
    account: Account,
    shell: ShellModel,
    onDeleteAccount: () -> Unit,
    /** The button at the top left: Back on a phone, the sidebar's Menu otherwise. */
    leading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(Palette.bgCanvas).imePadding()) {
        Box(Modifier.padding(horizontal = Space.s1)) { leading() }
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).padding(Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s6)) {
                PageTitle("Settings")
                Segmented(shell.settingsCategory) { shell.settingsCategory = it }
                when (shell.settingsCategory) {
                    SettingsCategory.Account -> AccountSettings(app, account, onDeleteAccount)
                    SettingsCategory.Workspace -> WorkspaceSettings(account, shell)
                    SettingsCategory.Usage -> UsageSettings()
                }
            }
        }
    }
}

/** The Back button of Settings on a phone. */
@Composable
fun SettingsBack(onBack: () -> Unit) {
    IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onClick = onBack)
}

@Composable
private fun Segmented(chosen: SettingsCategory, onChoose: (SettingsCategory) -> Unit) {
    Row(Modifier.fillMaxWidth().border(Size.border, Palette.border, EmbelShapes.control).clip(EmbelShapes.control)) {
        SettingsCategory.entries.forEach { option ->
            val on = option == chosen
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .background(if (on) Palette.accent else Palette.bgPaper)
                    .clickable(role = Role.Tab) { onChoose(option) }
                    .semantics { selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Text(option.title, style = Type.label, color = if (on) Palette.onAccent else Palette.text)
            }
        }
    }
}

// Shared parts

/** A settings section: a title, an optional line under it, and its content on one paper panel. */
@Composable
fun SettingsSection(title: String, hint: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Palette.bgPaper, EmbelShapes.card)
            .border(Size.border, Palette.border, EmbelShapes.card)
            .padding(Space.s4),
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
            Text(title, style = Type.titleSmall, color = Palette.text, modifier = Modifier.semantics { heading() })
            if (hint != null) Text(hint, style = Type.small, color = Palette.textMuted)
        }
        content()
    }
}

/**
 * The profile form's shape while the profile is read: the four fields at their real heights, drawn as grey bars, so
 * Sign out and Your data under it stay where they are when the profile arrives.
 */
@Composable
private fun ProfileLoading() {
    Column(
        Modifier.clearAndSetSemantics { contentDescription = "Loading your profile" },
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        // Name, then Email (a line of text, not a control), then Time zone and Dates.
        listOf(true, false, true, true).forEach { control ->
            Column(verticalArrangement = Arrangement.spacedBy(if (control) Space.s2 else Space.s1)) {
                PlaceholderText("Time zone", Type.label)
                if (control) {
                    Box(Modifier.fillMaxWidth().heightIn(min = Size.control).background(Palette.bgSunken, EmbelShapes.control))
                } else {
                    PlaceholderText("name@example.com", Type.body)
                }
            }
        }
    }
}

/** A short muted line under a control. */
@Composable
fun SettingsNote(text: String, danger: Boolean = false) {
    Text(text, style = Type.small, color = if (danger) Palette.textDanger else Palette.textMuted)
}

/** Rows inside a section reach its edges, as the web's lists do. */
@Composable
fun SettingsRows(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 0.dp), content = content)
}

/** A labelled choice that opens a short list, as a select does on the web. */
@Composable
fun <T> ChoiceField(label: String, value: T, options: List<Pair<T, String>>, onChoose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Text(label, style = Type.label, color = Palette.text)
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Size.control)
                    .background(Palette.bgPaper, EmbelShapes.control)
                    .border(Size.border, Palette.borderControl, EmbelShapes.control)
                    .clickable(role = Role.DropdownList) { open = true }
                    .semantics { contentDescription = "$label: ${options.firstOrNull { it.first == value }?.second.orEmpty()}" }
                    .padding(horizontal = Space.s3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    options.firstOrNull { it.first == value }?.second.orEmpty(),
                    style = Type.body,
                    color = Palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Outlined.ExpandMore, contentDescription = null, tint = Palette.textMuted)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Palette.bgPaper) {
                options.forEach { (option, title) ->
                    DropdownMenuItem(
                        text = { Text(title, style = Type.body) },
                        onClick = {
                            open = false
                            onChoose(option)
                        },
                        trailingIcon = if (option == value) ({ Icon(Icons.Outlined.Check, contentDescription = "Chosen", tint = Palette.text) }) else null,
                    )
                }
            }
        }
    }
}

object SettingsDates {
    private val day = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    private val moment = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

    /** "Dec 8, 2026", in the person's own time zone. */
    fun day(text: String): String = Timestamps.parse(text)?.let { day.format(it.atZone(ZoneId.systemDefault())) } ?: text

    fun moment(text: String): String = Timestamps.parse(text)?.let { moment.format(it.atZone(ZoneId.systemDefault())) } ?: text
}

/** Hands a file or a link to the system share sheet, to save it or send it. */
fun shareText(context: Context, text: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, title))
}

private fun shareFile(context: Context, file: File, mimeType: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Save or share"))
}

// Account

private sealed interface SaveState {
    data object Idle : SaveState
    data object Saving : SaveState
    data object Saved : SaveState
    data class Failed(val message: String) : SaveState
}

@Composable
private fun AccountSettings(app: AppModel, account: Account, onDeleteAccount: () -> Unit) {
    val api = Embel.backend?.webApi
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<AccountProfile?>(null) }
    var values by remember { mutableStateOf(AccountProfile.Values()) }
    var loadFailed by remember { mutableStateOf(false) }
    var loads by remember { mutableIntStateOf(0) }
    var saveState by remember { mutableStateOf<SaveState>(SaveState.Idle) }
    var saveAttempt by remember { mutableIntStateOf(0) }
    var exporting by remember { mutableStateOf(false) }
    var exportProblem by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(loads) {
        api ?: return@LaunchedEffect
        loadFailed = false
        try {
            val loaded = api.profile()
            profile = loaded
            values = loaded.values
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            loadFailed = profile == null
        }
    }

    // Profile edits save by themselves after a short pause; "Saved" shows only once the server has them.
    LaunchedEffect(values, saveAttempt) {
        val current = profile ?: return@LaunchedEffect
        if (values == current.values) return@LaunchedEffect
        delay(800)
        val toSave = values.copy(fullName = values.fullName.trim())
        if (toSave.fullName.length > 100) {
            saveState = SaveState.Failed("Use a name of up to 100 characters.")
            return@LaunchedEffect
        }
        saveState = SaveState.Saving
        try {
            profile = api?.saveProfile(toSave, current.revision) ?: return@LaunchedEffect
            saveState = SaveState.Saved
        } catch (error: CancellationException) {
            throw error
        } catch (error: WebApiError.Busy) {
            saveState = SaveState.Failed("Your profile changed somewhere else. Reload Settings to see it.")
        } catch (_: Exception) {
            saveState = SaveState.Failed("Your changes couldn’t be saved.")
        }
    }

    fun export() {
        if (api == null || exporting) return
        exporting = true
        exportProblem = null
        scope.launch {
            try {
                val data = api.exportData()
                val file = withContext(Dispatchers.IO) {
                    val folder = File(context.cacheDir, "shared/export").apply { mkdirs() }
                    File(folder, "embel-data-${LocalDate.now()}.zip").apply { writeBytes(data) }
                }
                shareFile(context, file, "application/zip")
            } catch (error: CancellationException) {
                throw error
            } catch (_: WebApiError.TooManyRequests) {
                exportProblem = "You can download your data 3 times a day. Try again tomorrow."
            } catch (_: Exception) {
                exportProblem = "Your data couldn’t be prepared. Check your connection and try again."
            } finally {
                exporting = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(Space.s6)) {
        SettingsSection("Profile") {
            when {
                loadFailed -> {
                    EmbelErrorMessage("Your profile couldn’t be loaded. Check your connection and try again.")
                    EmbelButton("Try again", onClick = { loads += 1 }, variant = ButtonVariant.Secondary, fill = false)
                }
                profile == null -> ProfileLoading()
                else -> {
                    EmbelField(
                        label = "Name",
                        value = values.fullName,
                        onValueChange = { values = values.copy(fullName = it) },
                        placeholder = "Your name",
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                        Text("Email", style = Type.label, color = Palette.text)
                        Text(profile?.email ?: account.email, style = Type.body, color = Palette.textMuted)
                    }
                    ChoiceField("Time zone", values.timeZone, AccountProfile.timeZones.map { it to it.replace('_', ' ') }) {
                        values = values.copy(timeZone = it)
                    }
                    ChoiceField("Dates", values.dateFormat, listOf("friendly" to "Dec 8, 2026", "iso" to "2026-12-08")) {
                        values = values.copy(dateFormat = it)
                    }
                    when (val state = saveState) {
                        SaveState.Idle -> Unit
                        SaveState.Saving -> SettingsNote("Saving…")
                        SaveState.Saved -> SettingsNote("Saved")
                        is SaveState.Failed -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                            Box(Modifier.weight(1f)) { SettingsNote(state.message, danger = true) }
                            EmbelButton("Try again", onClick = { saveAttempt += 1 }, variant = ButtonVariant.Secondary, fill = false)
                        }
                    }
                }
            }
        }
        SettingsSection("Sign out", hint = "Signs you out on this device.") {
            EmbelButton("Sign out", onClick = app::signOut, variant = ButtonVariant.Secondary, fill = false)
        }
        SettingsSection("Your data", hint = "Download a copy of your brands, files and settings, or delete your account.") {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                EmbelButton("Download my data", onClick = ::export, variant = ButtonVariant.Secondary, busy = exporting, fill = false)
                DangerTextButton("Delete account", onClick = onDeleteAccount)
            }
            exportProblem?.let { SettingsNote(it, danger = true) }
        }
    }
}

/** A secondary button whose words are in the danger colour. */
@Composable
fun DangerTextButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        Modifier
            .heightIn(min = Size.control)
            .background(Palette.bgPaper, EmbelShapes.control)
            .border(Size.border, Palette.border, EmbelShapes.control)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.s4),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.label, color = if (enabled) Palette.textDanger else Palette.textDisabled)
    }
}

// Usage

@Composable
private fun UsageSettings() {
    val api = Embel.backend?.webApi
    var usage by remember { mutableStateOf<RecordedUsage?>(null) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var loads by remember { mutableIntStateOf(0) }
    val numbers = remember { NumberFormat.getIntegerInstance() }

    LaunchedEffect(loads) {
        api ?: return@LaunchedEffect
        loading = true
        try {
            usage = api.usage()
            failed = false
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }

    SettingsSection("Strategy and Voice requests", hint = "Your latest requests, with the tokens each one used.") {
        val shown = usage
        if (failed) {
            EmbelErrorMessage(
                if (shown == null) "Usage couldn’t be loaded. Check your connection, then press Refresh."
                else "Usage couldn’t be refreshed. The list shows the last results. Check your connection, then press Refresh.",
            )
        }
        when {
            shown != null && shown.entries.isEmpty() -> SettingsNote("No requests yet")
            shown != null -> Column {
                shown.entries.forEachIndexed { index, entry ->
                    if (index > 0) EmbelGroupDivider()
                    EmbelGroupRow(
                        entry.title,
                        subtitle = SettingsDates.moment(entry.completedAt),
                        value = entry.tokens?.let { "${numbers.format(it.totalTokens ?: (it.inputTokens + it.outputTokens))} tokens" } ?: "Not recorded",
                    )
                }
            }
            !failed -> Working("Loading usage…")
        }
        EmbelButton("Refresh", onClick = { loads += 1 }, variant = ButtonVariant.Secondary, busy = loading, icon = Icons.Outlined.Refresh, fill = false)
    }
}
