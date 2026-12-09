package com.embel.android.data

import kotlinx.serialization.json.JsonObject
import java.time.Instant

// Renaming, deleting and restoring brands, the way the web app's Projects page does it
// (`project-rename-dialog.tsx`, `project-deletion-client.ts` in the web app's repository), and the
// same as the iPhone app (`Data/Projects.swift` in embel-ios).

/**
 * Where a brand is in its life: in use, or in Deleted projects. A deletion first stops the brand's
 * AI work (`Stopping`, `AwaitingResolution`), but the brand counts as deleted at once.
 */
enum class DeletionState(val wire: String) {
    Active("active"), Stopping("stopping"), AwaitingResolution("awaiting_resolution"), Deleted("deleted");

    companion object {
        fun of(wire: String?): DeletionState = entries.firstOrNull { it.wire == wire } ?: throw WebApiError.UnexpectedAnswer
    }
}

/**
 * What the server says about a brand's deletion (`/api/projects/{id}/deletion`). The revision and
 * the lifecycle version tie a change to exactly the brand the person saw.
 */
data class ProjectLifecycle(
    val id: String,
    val ownerId: String,
    val title: String,
    val currentRevision: Int,
    val lifecycleVersion: Int,
    val deletionState: DeletionState,
    val createdAt: String,
) {
    companion object {
        internal fun from(json: JsonObject) = ProjectLifecycle(
            id = json.required("id"),
            ownerId = json.required("owner_id"),
            title = json.required("title"),
            currentRevision = json.int("current_revision") ?: throw WebApiError.UnexpectedAnswer,
            lifecycleVersion = json.int("lifecycle_version") ?: throw WebApiError.UnexpectedAnswer,
            deletionState = DeletionState.of(json.string("deletion_state")),
            createdAt = json.string("created_at").orEmpty(),
        )
    }
}

/** A brand in Deleted projects. */
data class DeletedProject(
    val id: String,
    /** The name its card showed before it was deleted (the same rule as the active list). */
    val name: String,
    val revision: Int,
    val lifecycleVersion: Int,
    val state: DeletionState,
    val createdAt: Instant?,
    val cursor: BrandCursor,
)

data class DeletedProjectPage(val projects: List<DeletedProject>, val next: BrandCursor?)

/** Why a rename, delete or restore didn't go through, and what the person can do about it. */
class ProjectChangeFailure(val text: String, val recovery: Recovery) : Exception(text) {
    enum class Recovery {
        /** Nothing was changed: the same request can be sent again safely. */
        Retry,
        /** The brand changed elsewhere: the list must be read again first. */
        Refresh,
        /** The answer was lost: the brand must be checked before anything else. */
        CheckStatus,
        /** Nothing to do here (signed out). */
        None,
    }
}
