package com.embel.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.embel.android.data.BillingSummary
import com.embel.android.data.EmbelWebApi
import com.embel.android.data.InviteLink
import com.embel.android.data.TransferCandidate
import com.embel.android.data.WebApiError
import com.embel.android.data.Wording
import com.embel.android.data.WorkspaceList
import com.embel.android.data.WorkspaceMember
import com.embel.android.data.WorkspaceMembers
import com.embel.android.data.WorkspaceSummary
import com.embel.android.ui.Account
import com.embel.android.ui.Embel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.ConfirmDialog
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.EmbelField
import com.embel.android.ui.components.EmbelGroupDivider
import com.embel.android.ui.components.EmbelGroupRow
import com.embel.android.ui.components.EmbelLoadingRows
import com.embel.android.ui.components.TextDialog
import com.embel.android.ui.components.Working
import com.embel.android.ui.shell.ShellModel
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private sealed interface Confirm {
    data class Remove(val member: WorkspaceMember) : Confirm
    data object Leave : Confirm
    data object NewLink : Confirm
    data class TurnOffLink(val link: InviteLink) : Confirm
    data class Transfer(val candidate: TransferCandidate) : Confirm
    data object Delete : Confirm
}

/**
 * Settings, Workspace: switch or create a workspace, its name, plan and credits, members and
 * invitations, transfer and delete, with the web app's words and confirmations.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkspaceSettings(account: Account, shell: ShellModel) {
    val api = Embel.backend?.webApi
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<WorkspaceList?>(null) }
    var members by remember { mutableStateOf<WorkspaceMembers?>(null) }
    var billing by remember { mutableStateOf<BillingSummary?>(null) }
    var candidates by remember { mutableStateOf<List<TransferCandidate>>(emptyList()) }
    var loadFailed by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var nameNote by remember { mutableStateOf<String?>(null) }
    var inviteEmail by remember { mutableStateOf("") }
    var inviteNote by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var transferTo by remember { mutableStateOf<String?>(null) }

    val current = list?.current
    val isOwner = current?.isOwner == true

    suspend fun load() {
        api ?: return
        try {
            val loaded = api.workspaces()
            list = loaded
            loadFailed = false
            val workspace = loaded.current ?: return
            name = workspace.name
            coroutineScope {
                val loadedMembers = async { runCatching { api.members(workspace.id) }.getOrNull() }
                val loadedBilling = async { runCatching { api.billing() }.getOrNull() }
                val loadedCandidates = async {
                    if (workspace.isOwner) runCatching { api.transferCandidates(workspace.id) }.getOrDefault(emptyList()) else emptyList()
                }
                members = loadedMembers.await()
                billing = loadedBilling.await()
                candidates = loadedCandidates.await()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            loadFailed = true
        }
    }

    fun perform(fallback: String, work: suspend (EmbelWebApi) -> Unit) {
        val connection = api ?: return
        if (busy) return
        busy = true
        problem = null
        scope.launch {
            try {
                work(connection)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                problem = message(error, fallback)
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    fun switchTo(workspace: WorkspaceSummary) = perform("The workspace couldn’t be switched. Check your connection and try again.") { api ->
        list = api.switchWorkspace(workspace.id)
        members = null
        billing = null
        candidates = emptyList()
        load()
        shell.reloadWorkspace()
    }

    fun create() {
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed.length > 80 || trimmed.contains('\n')) {
            problem = "Use a name of 1 to 80 characters, without line breaks."
            return
        }
        perform("The workspace couldn’t be created. Check your connection and try again.") { api ->
            // The new workspace becomes the current one straight away, as on the website.
            list = api.createWorkspace(trimmed)
            load()
            shell.reloadWorkspace()
        }
    }

    fun rename(workspace: WorkspaceSummary) {
        val trimmed = name.trim()
        if (trimmed == workspace.name) return
        if (trimmed.isEmpty() || trimmed.length > 80) {
            nameNote = if (trimmed.isEmpty()) "Enter a name." else "Use up to 80 characters, without line breaks."
            return
        }
        nameNote = null
        perform("The name couldn’t be saved. Check your connection and try again.") { api ->
            list = api.renameWorkspace(workspace.id, trimmed)
            shell.reload()
        }
    }

    fun invite(workspace: WorkspaceSummary) {
        val email = inviteEmail.trim()
        if (email.isEmpty()) return
        if (!email.contains('@') || !email.substringAfterLast('@').contains('.') || email.contains(' ')) {
            inviteNote = "Enter a valid email address, like name@example.com."
            return
        }
        inviteNote = null
        perform("The invitation couldn’t be created. Try again.") { api ->
            val answer = api.invite(email, workspace.id)
            inviteEmail = ""
            if (answer.delivery != "sent") {
                // No email went out: share the invitation's own link instead.
                inviteNote = if (answer.delivery == "unavailable") {
                    "Embel can’t send email here. Copy this invitation link and send it to $email yourself."
                } else {
                    "The email couldn’t be sent. Copy this invitation link and send it to $email yourself, or send the invitation again."
                }
                answer.url?.let { shareText(context, it, "Share the invitation") }
            }
            members = runCatching { api.members(workspace.id) }.getOrNull() ?: members
        }
    }

    fun makeLink(workspace: WorkspaceSummary) = perform("The invite link couldn’t be changed. Try again.") { api ->
        val answer = api.inviteLink(workspace.id)
        shareText(context, answer.url, "Share the invite link")
        members = runCatching { api.members(workspace.id) }.getOrNull() ?: members
    }

    fun revoke(invitationId: String, workspace: WorkspaceSummary) = perform("The invitation couldn’t be cancelled. Try again.") { api ->
        api.revokeInvitation(invitationId, workspace.id)
        members = runCatching { api.members(workspace.id) }.getOrNull() ?: members
    }

    fun run(item: Confirm) {
        val workspace = current ?: return
        when (item) {
            is Confirm.Remove -> perform("This person couldn’t be removed. Try again.") { api ->
                api.removeMember(workspace.id, item.member.userId)
                load()
            }
            Confirm.Leave -> {
                val me = members?.members?.firstOrNull { it.email.equals(account.email, ignoreCase = true) }
                if (me == null) {
                    problem = "You couldn’t leave the workspace. Try again."
                    return
                }
                perform("You couldn’t leave the workspace. Try again.") { api ->
                    api.removeMember(workspace.id, me.userId)
                    load()
                    shell.reloadWorkspace()
                }
            }
            Confirm.NewLink -> makeLink(workspace)
            is Confirm.TurnOffLink -> revoke(item.link.id, workspace)
            is Confirm.Transfer -> perform("The workspace couldn’t be transferred right now. Nothing was changed. Try again in a moment.") { api ->
                api.transfer(workspace.id, item.candidate.userId)
                transferTo = null
                load()
            }
            Confirm.Delete -> perform("The workspace couldn’t be deleted. Check your connection and try again.") { api ->
                list = api.deleteWorkspace(workspace.id)
                load()
                shell.reloadWorkspace()
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(Space.s6)) {
        problem?.let { EmbelErrorMessage(it) }
        val loaded = list
        when {
            loadFailed && loaded == null -> {
                EmbelErrorMessage("Your workspaces couldn’t be loaded. Check your connection and try again.")
                EmbelButton("Try again", onClick = { scope.launch { load() } }, variant = ButtonVariant.Secondary, fill = false)
            }
            loaded != null && current != null -> {
                // Your workspaces
                SettingsSection(
                    "Your workspaces",
                    hint = "Brands, credits and the plan belong to a workspace. Switching changes it on the website too.",
                ) {
                    Column {
                        loaded.workspaces.forEachIndexed { index, workspace ->
                            if (index > 0) EmbelGroupDivider()
                            val chosen = workspace.id.equals(loaded.workspaceId, ignoreCase = true)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    EmbelGroupRow(
                                        workspace.name,
                                        subtitle = "${if (workspace.isOwner) "Owner" else "Member"} · ${if (workspace.memberCount == 1) "1 person" else "${workspace.memberCount} people"}",
                                        onClick = if (chosen || busy) null else ({ switchTo(workspace) }),
                                    )
                                }
                                if (chosen) {
                                    Icon(
                                        Icons.Outlined.Check,
                                        contentDescription = "Current workspace",
                                        tint = Palette.text,
                                        modifier = Modifier.padding(end = Space.s4),
                                    )
                                }
                            }
                        }
                    }
                    EmbelButton(
                        "New workspace",
                        onClick = {
                            newName = ""
                            creating = true
                        },
                        variant = ButtonVariant.Secondary,
                        icon = Icons.Outlined.Add,
                        enabled = !busy,
                        fill = false,
                    )
                }
                // Name
                SettingsSection(
                    "Workspace name",
                    hint = if (current.first) "Your first workspace. It receives the Free plan’s monthly credits." else "Everyone in the workspace sees this name.",
                ) {
                    if (current.isOwner) {
                        EmbelField(
                            label = "Name",
                            value = name,
                            onValueChange = { name = it },
                            placeholder = "Workspace name",
                            error = nameNote,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { rename(current) }),
                        )
                        EmbelButton(
                            "Save name",
                            onClick = { rename(current) },
                            variant = ButtonVariant.Secondary,
                            enabled = !busy && name.trim() != current.name,
                            fill = false,
                        )
                    } else {
                        Text(current.name, style = Type.body, color = Palette.text)
                        SettingsNote("Only the workspace’s owner can rename it.")
                    }
                }
                // Plan and credits
                SettingsSection("Plan and credits") {
                    val plan = billing
                    if (plan != null) {
                        Column {
                            EmbelGroupRow("Plan", value = plan.planName)
                            EmbelGroupDivider()
                            EmbelGroupRow("Credits left this month", value = credits(plan))
                            plan.workspace?.let { seats ->
                                EmbelGroupDivider()
                                EmbelGroupRow("People", value = "${seats.memberCount} of ${seats.maxMembers}")
                            }
                        }
                        renewal(plan)?.let { SettingsNote(it) }
                    } else {
                        // The three rows hold their place while the plan is read, so Members and the owner's
                        // buttons under this section do not move when it arrives.
                        EmbelLoadingRows("Loading the plan")
                    }
                    // Neither depends on what is being read, so both are in place from the start.
                    if (!isOwner) SettingsNote("Only the workspace owner can change the plan.")
                    EmbelButton("See plans", onClick = shell::openPlans, variant = ButtonVariant.Secondary, fill = false)
                }
                // Members
                val team = members
                SettingsSection(
                    "Members",
                    hint = team?.let {
                        "${it.seats.members + it.seats.pending} of ${it.seats.limit} places used on the ${it.plan.name} plan, counting the owner and open invitations."
                    },
                ) {
                    if (team == null) {
                        // One row for each person the workspace is already known to have.
                        EmbelLoadingRows("Loading members", count = current.memberCount, subtitles = true)
                    } else {
                        Column {
                            team.members.forEachIndexed { index, member ->
                                if (index > 0) EmbelGroupDivider()
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) {
                                        EmbelGroupRow(
                                            member.label,
                                            subtitle = member.email?.takeIf { it != member.label },
                                            value = if (member.role == "owner") "Owner" else null,
                                        )
                                    }
                                    if (current.isOwner && member.role != "owner") {
                                        Box(Modifier.padding(end = Space.s2)) {
                                            DangerTextButton("Remove", onClick = { confirm = Confirm.Remove(member) }, enabled = !busy)
                                        }
                                    }
                                }
                            }
                        }
                        if (current.isOwner) {
                            // Pending invitations
                            val pending = team.invitations.orEmpty()
                            if (pending.isNotEmpty()) {
                                Text("Pending invitations", style = Type.label, color = Palette.text)
                                Column {
                                    pending.forEachIndexed { index, invitation ->
                                        if (index > 0) EmbelGroupDivider()
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.weight(1f)) {
                                                EmbelGroupRow(
                                                    invitation.email,
                                                    subtitle = if (invitation.expired) "Expired" else "Expires ${SettingsDates.day(invitation.expiresAt)}",
                                                )
                                            }
                                            EmbelButton(
                                                "Cancel invitation",
                                                onClick = { revoke(invitation.id, current) },
                                                variant = ButtonVariant.Secondary,
                                                enabled = !busy,
                                                fill = false,
                                                modifier = Modifier.padding(end = Space.s2),
                                            )
                                        }
                                    }
                                }
                            }
                            // Invite by email
                            Text("Invite by email", style = Type.label, color = Palette.text, modifier = Modifier.padding(top = Space.s2))
                            EmbelField(
                                label = "Email address",
                                value = inviteEmail,
                                onValueChange = { inviteEmail = it },
                                placeholder = "name@example.com",
                                error = inviteNote,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Send,
                                ),
                                keyboardActions = KeyboardActions(onSend = { invite(current) }),
                            )
                            EmbelButton(
                                "Send invitation",
                                onClick = { invite(current) },
                                enabled = !busy && inviteEmail.isNotBlank(),
                                fill = false,
                            )
                            // Invite link
                            Text("Invite link", style = Type.label, color = Palette.text, modifier = Modifier.padding(top = Space.s2))
                            val link = team.link
                            SettingsNote(
                                when {
                                    link == null -> "Anyone with the link can join until it expires, 7 days after it’s made."
                                    link.expired -> "The last invite link expired on ${SettingsDates.day(link.expiresAt)}."
                                    else -> "Anyone with the link can join until ${SettingsDates.day(link.expiresAt)}."
                                },
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                                EmbelButton(
                                    if (link == null) "Make an invite link" else "Make a new link",
                                    onClick = { if (link == null) makeLink(current) else { confirm = Confirm.NewLink } },
                                    variant = ButtonVariant.Secondary,
                                    enabled = !busy,
                                    fill = false,
                                )
                                if (link != null && !link.expired) {
                                    EmbelButton(
                                        "Turn off link",
                                        onClick = { confirm = Confirm.TurnOffLink(link) },
                                        variant = ButtonVariant.Secondary,
                                        enabled = !busy,
                                        fill = false,
                                    )
                                }
                            }
                        } else {
                            DangerTextButton("Leave workspace", onClick = { confirm = Confirm.Leave }, enabled = !busy)
                        }
                    }
                }
                if (current.isOwner) {
                    SettingsSection("Transfer ownership", hint = "The new owner takes over billing, members and deleting. You stay a member.") {
                        if (candidates.isEmpty()) {
                            SettingsNote("Invite someone to this workspace first. You can then hand it over to them.")
                        } else {
                            ChoiceField(
                                "New owner",
                                transferTo,
                                listOf<Pair<String?, String>>(null to "Choose a member") + candidates.map { it.id to it.label },
                            ) { transferTo = it }
                            EmbelButton(
                                "Transfer workspace",
                                onClick = { candidates.firstOrNull { it.id == transferTo }?.let { confirm = Confirm.Transfer(it) } },
                                variant = ButtonVariant.Secondary,
                                enabled = !busy && transferTo != null,
                                fill = false,
                            )
                        }
                    }
                    SettingsSection("Delete workspace", hint = "Deletes this workspace with its brands, files, credits and plan.") {
                        if (current.first) {
                            SettingsNote("Your first workspace can only be deleted together with your account.")
                        } else {
                            DangerTextButton("Delete workspace", onClick = { confirm = Confirm.Delete }, enabled = !busy)
                        }
                    }
                }
            }
            else -> Working("Loading your workspace…")
        }
    }

    if (creating) {
        TextDialog(
            title = "New workspace",
            label = "Workspace name",
            value = newName,
            onValueChange = { newName = it.take(80) },
            action = "Create",
            message = "Brands, credits and a plan of their own. You can rename it later.",
            onConfirm = ::create,
            onDismiss = { creating = false },
        )
    }
    confirm?.let { item ->
        ConfirmDialog(
            title = when (item) {
                is Confirm.Remove -> "Remove ${Wording.shortened(item.member.label)}?"
                Confirm.Leave -> "Leave this workspace?"
                Confirm.NewLink -> "Make a new invite link?"
                is Confirm.TurnOffLink -> "Turn off the invite link?"
                is Confirm.Transfer -> "Make ${Wording.shortened(item.candidate.label)} the owner?"
                Confirm.Delete -> "Delete ${current?.name?.let { Wording.shortened(it) } ?: "this workspace"}?"
            },
            message = when (item) {
                is Confirm.Remove -> "They lose access to this workspace’s brands and credits right away. Brands and files they made stay in the workspace."
                Confirm.Leave -> "You lose access to its brands and credits right away. Brands and files you made stay in the workspace. To come back, you’ll need a new invitation."
                Confirm.NewLink -> "The current link stops working. People who already joined stay."
                is Confirm.TurnOffLink -> "Nobody can join with it anymore. People who already joined stay."
                is Confirm.Transfer -> "They take over billing, members and deleting the workspace. You stay a member."
                Confirm.Delete -> "Its brands, files, credits and plan are deleted for everyone. This can’t be undone."
            },
            action = when (item) {
                is Confirm.Remove -> "Remove"
                Confirm.Leave -> "Leave workspace"
                Confirm.NewLink -> "Make a new link"
                is Confirm.TurnOffLink -> "Turn off link"
                is Confirm.Transfer -> "Transfer workspace"
                Confirm.Delete -> "Delete workspace"
            },
            onConfirm = { run(item) },
            onDismiss = { confirm = null },
        )
    }
}

private fun credits(billing: BillingSummary): String {
    val left = maxOf(0, billing.balance)
    val monthly = billing.workspace?.monthlyCredits ?: 0
    return if (monthly > 0) "$left of $monthly" else "$left"
}

private fun renewal(billing: BillingSummary): String? {
    val subscription = billing.subscription
    val date = SettingsDates.day(subscription?.currentPeriodEnd ?: billing.periodEnd)
    if (subscription != null) {
        return if (subscription.cancelAtPeriodEnd) "The plan ends on $date. The workspace returns to Free after that." else "The plan renews on $date."
    }
    if (billing.workspace?.monthlyCredits == 0) return "Free monthly credits go to each person’s first workspace only."
    return "New credits arrive on $date."
}

private fun message(error: Exception, fallback: String): String = when ((error as? WebApiError)?.serverCode) {
    "workspace_limit" -> "You already own 5 workspaces, the most one person can have."
    "first_workspace" -> "Your first workspace can only be deleted together with your account."
    "workspace_unavailable" -> "This workspace isn’t available to you anymore."
    "workspace_full" -> "Every place on this workspace’s plan is taken, counting pending invitations. Remove someone or cancel an invitation first."
    "already_member" -> "This person is already in the workspace."
    "owner_cannot_leave" -> "The owner can’t leave the workspace. Transfer it to someone else first."
    "last_workspace" -> "You can’t leave your only workspace. Create another workspace first, or ask the owner to remove you."
    "transfer_owner_limit" -> "That person already owns 5 workspaces, the most anyone can own. Choose someone else."
    "invitation_limit" -> "This workspace has sent as many invitations as it can today. Try again tomorrow."
    "bot_detected", "app_attest_required" -> "Invitations can’t be sent from the app yet. Use the website for now."
    else -> if (error is WebApiError.SignedOut) "Your session has ended. Sign in again to continue." else fallback
}
