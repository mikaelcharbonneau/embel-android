package com.embel.android.data

import kotlinx.serialization.Serializable

/**
 * Settings and workspaces: the shapes the web app's Settings page uses (`src/domain/account-profile.ts`,
 * `workspaces.ts`, `workspace-members.ts`, `workspace-transfer.ts`, `billing.ts`, `recorded-usage.ts`)
 * and the iPhone app's Settings.swift, so all three show the same thing.
 */

// Profile

@Serializable
data class AccountProfile(
    val email: String? = null,
    val revision: Int,
    val values: Values,
) {
    @Serializable
    data class Values(val fullName: String = "", val timeZone: String = "America/Toronto", val dateFormat: String = "friendly")

    companion object {
        /** The time zones the profile offers, as on the web. */
        val timeZones = listOf(
            "America/Toronto", "America/Vancouver", "America/New_York", "America/Chicago", "America/Denver",
            "America/Los_Angeles", "America/Sao_Paulo", "Europe/London", "Europe/Paris", "Europe/Berlin",
            "Africa/Johannesburg", "Asia/Dubai", "Asia/Kolkata", "Asia/Singapore", "Asia/Tokyo", "Australia/Sydney",
            "Pacific/Auckland", "UTC",
        )
    }
}

// Workspaces

@Serializable
data class WorkspaceSummary(
    val id: String,
    val name: String,
    val role: String,
    /**
     * The person's first workspace: it receives the Free plan's monthly credits and can only be
     * deleted together with the account.
     */
    val first: Boolean = false,
    val memberCount: Int = 1,
) {
    val isOwner: Boolean get() = role == "owner"
}

@Serializable
data class WorkspaceList(val workspaceId: String, val workspaces: List<WorkspaceSummary>) {
    val current: WorkspaceSummary? get() = workspaces.firstOrNull { it.id.equals(workspaceId, ignoreCase = true) }
}

@Serializable
data class WorkspaceMember(
    val userId: String,
    val name: String? = null,
    val email: String? = null,
    val role: String,
    val joinedAt: String = "",
) {
    val label: String get() = name?.trim()?.ifEmpty { null } ?: email ?: "A member"
}

@Serializable
data class EmailInvitation(
    val id: String,
    val email: String,
    val createdAt: String = "",
    val expiresAt: String,
    val expired: Boolean = false,
)

@Serializable
data class InviteLink(val id: String, val createdAt: String = "", val expiresAt: String, val expired: Boolean = false)

@Serializable
data class WorkspaceMembers(
    val workspace: Info,
    val plan: Plan,
    val seats: Seats,
    val members: List<WorkspaceMember>,
    /** Only the owner sees pending invitations and the link. */
    val invitations: List<EmailInvitation>? = null,
    val link: InviteLink? = null,
) {
    @Serializable data class Info(val id: String, val name: String, val role: String)
    @Serializable data class Plan(val id: String, val name: String)
    @Serializable data class Seats(val members: Int, val pending: Int, val limit: Int)
}

@Serializable
data class InviteByEmailAnswer(
    val invitation: EmailInvitation,
    /** "sent", "unavailable" (no email service: share [url] by hand) or "failed". */
    val delivery: String,
    val url: String? = null,
)

@Serializable
data class InviteLinkAnswer(val link: InviteLink, val url: String)

@Serializable
data class TransferCandidate(val userId: String, val email: String? = null, val name: String? = null) {
    val id: String get() = userId
    val label: String get() = name?.trim()?.ifEmpty { null } ?: email?.trim()?.ifEmpty { null } ?: "A member"
}

// Plan and usage

@Serializable
data class BillingSummary(
    val planId: String,
    val balance: Int,
    val periodEnd: String,
    val subscription: Subscription? = null,
    val workspace: BillingWorkspace? = null,
    /** The plans on sale, with this workspace's numbers. */
    val plans: List<PlanInfo>? = null,
    /** Who takes the payment: "stripe" (the website), "apple", "google", or null without a paid plan. */
    val store: String? = null,
) {
    @Serializable
    data class Subscription(
        val planId: String,
        val status: String,
        val cancelAtPeriodEnd: Boolean,
        val currentPeriodEnd: String,
        /** The plan this subscription changes to at its next renewal, when a switch is scheduled. */
        val pendingPlanId: String? = null,
        /** For a plan paid through Google Play: the product it was bought as. */
        val googleProductId: String? = null,
    )

    @Serializable
    data class PlanInfo(val id: String, val name: String, val monthlyCredits: Int, val maxMembers: Int? = null)

    @Serializable
    data class BillingWorkspace(val memberCount: Int, val maxMembers: Int, val freeAllowance: Boolean = false, val monthlyCredits: Int)

    val currentPlanId: String get() = subscription?.planId ?: planId
    val planName: String
        get() = when (currentPlanId) {
            "free" -> "Free"
            "pro" -> "Pro"
            "studio" -> "Studio"
            else -> currentPlanId.replaceFirstChar { it.uppercase() }
        }
}

@Serializable
data class RecordedUsage(val entries: List<Entry>) {
    @Serializable
    data class Entry(val id: String, val operation: String, val completedAt: String, val tokens: Tokens? = null) {
        @Serializable
        data class Tokens(val inputTokens: Int, val outputTokens: Int, val totalTokens: Int? = null)

        /** The step, as the web app's Usage tab names it. */
        val title: String
            get() = when (operation) {
                "strategy.reformulate" -> "Strategy · Brief"
                "strategy.competitors" -> "Strategy · Competitors"
                "strategy.audience" -> "Strategy · Audience"
                "strategy.positioning" -> "Strategy · Positioning"
                "strategy.personality" -> "Voice · Personality"
                "naming.generate" -> "Voice · Name"
                "strategy.slogan" -> "Voice · Slogan"
                else -> operation
            }
    }
}
