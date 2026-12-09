package com.embel.android.ui.plans

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.embel.android.data.BillingSummary
import com.embel.android.data.GooglePurchaseFailure
import com.embel.android.data.PlayProducts
import com.embel.android.data.Purchases
import com.embel.android.data.Wording
import com.embel.android.data.WorkspaceSummary
import com.embel.android.ui.AppModel
import com.embel.android.ui.Embel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelErrorMessage
import com.embel.android.ui.components.Haptic
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.components.PageTitle
import com.embel.android.ui.components.Working
import com.embel.android.ui.components.rememberHaptics
import com.embel.android.ui.settings.SettingsDates
import com.embel.android.ui.settings.SettingsNote
import com.embel.android.ui.shell.ShellModel
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Size
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val planOrder = listOf("free", "pro", "studio")
private val descriptions = mapOf(
    "free" to "Try the full branding journey.",
    "pro" to "For building a brand from idea to assets.",
    "studio" to "For people working on several brands.",
)
private val fallbackCredits = mapOf("free" to 30, "pro" to 150, "studio" to 500)
private val fallbackPeople = mapOf("free" to 1, "pro" to 3, "studio" to 10)

/**
 * Plans, as on the website's /plans page and the iPhone app: Free, Pro and Studio with their
 * credits and people, the workspace's plan and credits, and buying through Google Play. Only the
 * workspace's owner buys; a workspace that pays on the website changes its plan there, one that
 * pays through Apple changes it on the iPhone or iPad, and one that pays through Google Play
 * manages it in Google Play. Covers the whole window, as Embel's dialogs do.
 */
@Composable
fun PlansScreen(app: AppModel, shell: ShellModel, onClose: () -> Unit) {
    val api = Embel.backend?.webApi
    val purchases = app.purchases
    val activity = LocalActivity.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var billing by remember { mutableStateOf<BillingSummary?>(null) }
    var workspace by remember { mutableStateOf<WorkspaceSummary?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var buying by remember { mutableStateOf<String?>(null) }
    var restoring by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var managing by remember { mutableStateOf(false) }

    val isOwner = workspace?.isOwner == true
    val store = billing?.store
    val current = billing?.currentPlanId ?: "free"

    suspend fun load() {
        api ?: return
        coroutineScope {
            val products = async { purchases.loadProducts() }
            try {
                val list = async { api.workspaces() }
                val summary = async { api.billing() }
                workspace = list.await().current
                billing = summary.await()
                loadFailed = false
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                loadFailed = true
            }
            products.await()
        }
    }

    suspend fun refresh() {
        val updated = runCatching { api?.billing() }.getOrNull() ?: return
        billing = updated
        shell.reload()
    }

    val haptics = rememberHaptics()

    fun buy(plan: String, name: String) {
        val owner = workspace ?: return
        val host = activity ?: return
        if (buying != null || restoring) return
        buying = plan
        problem = null
        notice = null
        scope.launch {
            try {
                when (val outcome = purchases.buy(host, plan, owner.id, switching = store == "google")) {
                    is Purchases.Outcome.Recorded -> {
                        billing = outcome.billing
                        haptics.play(Haptic.Success)
                        notice = if (outcome.billing.subscription?.pendingPlanId == plan) {
                            "Done. This workspace moves to $name when the current month ends."
                        } else {
                            "Thank you. This workspace’s ${outcome.billing.planName} plan is active."
                        }
                        shell.reload()
                    }
                    Purchases.Outcome.Pending -> notice = "Waiting for your payment to clear. Your plan starts once Google Play confirms it."
                    Purchases.Outcome.Cancelled -> Unit
                }
            } catch (error: CancellationException) {
                throw error
            } catch (failure: GooglePurchaseFailure) {
                problem = failure.text
                haptics.play(Haptic.Failure)
            } catch (_: Exception) {
                problem = "The purchase didn’t go through. Nothing was charged. Try again."
                haptics.play(Haptic.Failure)
            } finally {
                buying = null
            }
        }
    }

    fun restore() {
        val owner = workspace ?: return
        if (buying != null || restoring) return
        restoring = true
        problem = null
        notice = null
        scope.launch {
            try {
                val updated = purchases.restore(owner.id)
                if (updated == null) {
                    notice = "This Google account has no Embel plan to restore."
                } else {
                    refresh()
                    notice = "Your purchases are restored."
                }
            } catch (error: CancellationException) {
                throw error
            } catch (failure: GooglePurchaseFailure) {
                problem = failure.text
            } catch (_: Exception) {
                problem = "Purchases couldn’t be restored. Check your connection and try again."
            } finally {
                restoring = false
            }
        }
    }

    fun manage() {
        val url = PlayProducts.manageUrl(billing?.subscription?.googleProductId, context.packageName)
        managing = true
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    LaunchedEffect(Unit) { load() }
    // A payment that cleared, or a purchase sent again, while Plans is open.
    LaunchedEffect(purchases.lastRecorded) { purchases.lastRecorded?.let { billing = it } }
    // Back from Google Play's subscription page: read the plan again.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (managing) {
            managing = false
            scope.launch { refresh() }
        }
    }

    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(Palette.bgCanvas).safeDrawingPadding()) {
        Row(Modifier.padding(horizontal = Space.s1)) { IconAction(Icons.Outlined.Close, "Close", onClick = onClose) }
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 960.dp).fillMaxWidth().padding(Space.s4),
                verticalArrangement = Arrangement.spacedBy(Space.s6),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    PageTitle("Plans")
                    workspace?.let {
                        Text(
                            buildAnnotatedString {
                                append("For ")
                                withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = Palette.text)) { append(it.name) }
                            },
                            style = Type.body,
                            color = Palette.textMuted,
                        )
                    }
                }
                problem?.let { EmbelErrorMessage(it) }
                notice?.let { Notice(it) }
                val summary = billing
                when {
                    summary != null -> {
                        CurrentPlan(summary)
                        StatusNotes(summary, isOwner, store, purchases.productsFailed)
                        PlanCards { plan ->
                            PlanCard(
                                plan = plan,
                                billing = summary,
                                price = price(plan, purchases),
                                isCurrent = plan == current,
                            ) { name ->
                                PlanAction(
                                    plan = plan,
                                    name = name,
                                    billing = summary,
                                    isOwner = isOwner,
                                    store = store,
                                    current = current,
                                    available = purchases.products[plan] != null,
                                    buying = buying,
                                    busy = buying != null || restoring,
                                    onBuy = { buy(plan, name) },
                                    onManage = { manage() },
                                )
                            }
                        }
                        Footer(
                            showRestore = isOwner && store != "stripe" && store != "apple",
                            restoring = restoring,
                            enabled = buying == null && !restoring,
                            onRestore = { restore() },
                            onOpen = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                        )
                    }
                    loadFailed -> {
                        EmbelErrorMessage("This workspace’s plan can’t be shown right now. Check your connection and try again.")
                        EmbelButton(
                            "Try again",
                            onClick = { scope.launch { load() } },
                            variant = ButtonVariant.Secondary,
                            fill = false,
                        )
                    }
                    else -> Working("Loading plans")
                }
            }
        }
    }
}

@Composable
private fun Notice(text: String) {
    Text(
        text,
        style = Type.body,
        color = Palette.text,
        modifier = Modifier
            .fillMaxWidth()
            .border(Size.border, Palette.border, EmbelShapes.control)
            .padding(Space.s4),
    )
}

@Composable
private fun CurrentPlan(billing: BillingSummary) {
    val monthly = billing.workspace?.monthlyCredits
    val left = maxOf(0, billing.balance)
    Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
        Text("${billing.planName} plan", style = Type.titleMedium, color = Palette.text, modifier = Modifier.semantics { heading() })
        Text(if (monthly != null) "$left of ${Wording.counted(monthly, "credit", "credits")} left" else "${Wording.counted(left, "credit", "credits")} left", style = Type.body, color = Palette.text)
        Text(renewal(billing), style = Type.small, color = Palette.textMuted)
    }
}

@Composable
private fun StatusNotes(billing: BillingSummary, isOwner: Boolean, store: String?, productsFailed: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        when {
            !isOwner -> SettingsNote("Only the workspace owner can change the plan.")
            store == "stripe" -> SettingsNote("This workspace pays for its plan on the Embel website. Change or cancel it there.")
            store == "apple" -> SettingsNote("This workspace pays for its plan through Apple. Change or cancel it on the iPhone or iPad that bought it.")
        }
        if (billing.subscription?.status == "past_due") {
            SettingsNote(
                when (store) {
                    "google" -> "The last payment through Google Play didn’t go through. Google is trying again; updating the payment method in Google Play keeps the plan."
                    "apple" -> "The last payment through Apple didn’t go through. Apple is trying again; updating the payment method in the Apple account that pays keeps the plan."
                    else -> "The last payment for this workspace didn’t go through. The workspace owner can update the payment method on the Embel website to keep the plan."
                },
                danger = true,
            )
        }
        if (productsFailed && isOwner && store != "stripe" && store != "apple") {
            SettingsNote("Plans can’t be bought from Google Play right now. Try again later.", danger = true)
        }
    }
}

/** The three plans side by side when there is room, otherwise one under another. */
@Composable
private fun PlanCards(card: @Composable (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= 760.dp -> 3
            else -> 1
        }
        if (columns == 1) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                planOrder.forEach { Box(Modifier.fillMaxWidth()) { card(it) } }
            }
        } else {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                planOrder.forEach { Box(Modifier.weight(1f).fillMaxHeight()) { card(it) } }
            }
        }
    }
}

@Composable
private fun PlanCard(
    plan: String,
    billing: BillingSummary,
    price: String,
    isCurrent: Boolean,
    action: @Composable (name: String) -> Unit,
) {
    val info = billing.plans?.firstOrNull { it.id == plan }
    val name = info?.name ?: plan.replaceFirstChar { it.uppercase() }
    val credits = info?.monthlyCredits ?: fallbackCredits[plan] ?: 0
    val people = info?.maxMembers ?: fallbackPeople[plan] ?: 1
    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.bgPaper, EmbelShapes.card)
            .border(Size.border, if (isCurrent) Palette.borderSelected else Palette.border, EmbelShapes.card)
            .padding(Space.s4),
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = Type.titleSmall, color = Palette.text, modifier = Modifier.weight(1f))
            if (isCurrent) {
                Text(
                    "Current plan",
                    style = Type.caption,
                    color = Palette.text,
                    modifier = Modifier
                        .background(Palette.bgSelected, EmbelShapes.inset)
                        .padding(horizontal = Space.s2, vertical = 2.dp),
                )
            }
        }
        Text(price, style = Type.titleLarge, color = Palette.text)
        Text(descriptions[plan].orEmpty(), style = Type.small, color = Palette.textMuted)
        Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
            Point("$credits credits each month")
            Point(if (people == 1) "1 person" else "Up to $people people")
        }
        Spacer(Modifier.weight(1f))
        action(name)
    }
}

@Composable
private fun Point(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        Icon(Icons.Outlined.Check, contentDescription = null, tint = Palette.text, modifier = Modifier.size(16.dp))
        Text(text, style = Type.small, color = Palette.text)
    }
}

@Composable
private fun PlanAction(
    plan: String,
    name: String,
    billing: BillingSummary,
    isOwner: Boolean,
    store: String?,
    current: String,
    available: Boolean,
    buying: String?,
    busy: Boolean,
    onBuy: () -> Unit,
    onManage: () -> Unit,
) {
    val subscription = billing.subscription
    when {
        plan == "free" -> if (subscription != null) {
            SettingsNote(
                if (subscription.cancelAtPeriodEnd) "This workspace returns to Free when the month paid for ends."
                else "If ${billing.planName} is cancelled, this workspace returns to Free when the month paid for ends.",
            )
        }
        subscription?.pendingPlanId == plan ->
            SettingsNote("Starts on ${SettingsDates.day(subscription?.currentPeriodEnd ?: billing.periodEnd)}.")
        !isOwner || store == "stripe" || store == "apple" -> Unit
        store == "google" && plan == current ->
            EmbelButton("Manage subscription", onClick = onManage, variant = ButtonVariant.Secondary)
        available -> EmbelButton(
            if (store == "google") "Switch to $name" else "Upgrade to $name",
            onClick = onBuy,
            variant = if (plan == "pro" && store == null) ButtonVariant.Primary else ButtonVariant.Secondary,
            enabled = !busy,
            busy = buying == plan,
        )
    }
}

@Composable
private fun Footer(showRestore: Boolean, restoring: Boolean, enabled: Boolean, onRestore: () -> Unit, onOpen: (String) -> Unit) {
    Column(Modifier.padding(top = Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        if (showRestore) {
            EmbelButton("Restore purchases", onClick = onRestore, variant = ButtonVariant.Secondary, enabled = enabled, busy = restoring, fill = false)
        }
        SettingsNote(
            "Payment is charged to your Google Play account. The subscription renews each month until you cancel it in Google Play. Credits don’t carry over to the next month.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
            FooterLink("Embel terms") { onOpen("https://www.embel.xyz/terms") }
            FooterLink("Privacy") { onOpen("https://www.embel.xyz/privacy") }
        }
    }
}

@Composable
private fun FooterLink(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = Type.small.copy(textDecoration = TextDecoration.Underline),
        color = Palette.text,
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

private fun price(plan: String, purchases: Purchases): String = when (plan) {
    "free" -> "Free"
    else -> purchases.products[plan]?.let { "${it.price} a month" } ?: if (plan == "pro") "$7.99 a month" else "$27.99 a month"
}

private fun renewal(billing: BillingSummary): String {
    val subscription = billing.subscription
    val date = SettingsDates.day(subscription?.currentPeriodEnd ?: billing.periodEnd)
    if (subscription == null) return "New credits arrive on $date."
    if (subscription.cancelAtPeriodEnd) return "The plan ends on $date. The workspace returns to Free after that."
    val pending = subscription.pendingPlanId
    if (pending != null) {
        val next = billing.plans?.firstOrNull { it.id == pending }
        val name = next?.name ?: pending.replaceFirstChar { it.uppercase() }
        val credits = next?.monthlyCredits ?: fallbackCredits[pending] ?: 0
        return "Your plan changes to $name on $date, with $credits new credits."
    }
    return "The plan renews on $date."
}
