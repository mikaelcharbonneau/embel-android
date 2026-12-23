package com.embel.android.data

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.plugins.timeout
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.security.MessageDigest
import java.util.UUID

/**
 * The web app's API (`/api/...`), called as the signed-in person. Each request carries their
 * Supabase access token (`Authorization: Bearer`) and their user id (`X-Embel-Account`), the way
 * the website's requests carry its session cookie, exactly as the iPhone app does. See
 * docs/iphone-app-access.md in the web app's repository.
 */
class EmbelWebApi(
    private val baseUrl: String,
    private val credentials: suspend () -> Pair<String, String>,
    private val refresh: suspend () -> Boolean,
) {
    // Brands

    /**
     * Saves a new brand from the person's first message. Retrying with the same [requestKey]
     * returns the same brand, so a lost answer never creates two.
     */
    suspend fun startBrand(prompt: String, requestKey: UUID): StartedBrand {
        val answer = send(HttpMethod.Post, "/api/app/brands", buildJsonObject {
            put("prompt", prompt)
            put("requestKey", requestKey.toString().lowercase())
        }).obj()
        val project = (answer["project"] as? JsonObject) ?: throw WebApiError.UnexpectedAnswer
        return StartedBrand(
            id = project.required("id"),
            title = project.string("title") ?: "",
            currentRevision = project.int("current_revision") ?: 1,
        )
    }

    /** The brand's conversation: the person's messages, Embel's replies and the turn that is open. */
    suspend fun conversation(projectId: String): BrandConversation =
        conversationFrom(send(HttpMethod.Get, "/api/app/brands/$projectId/conversation"))

    /** Saves the person's choice among the open turn's options and opens the next step. */
    suspend fun answer(projectId: String, turnId: String, optionIds: List<String>, revision: Int): BrandConversation =
        conversationFrom(send(HttpMethod.Post, "/api/app/brands/$projectId/answers", buildJsonObject {
            put("turnId", turnId)
            putJsonArray("optionIds") { optionIds.forEach { add(it) } }
            put("expectedRevision", revision)
        }))

    /** Saves a reply the person typed as the next turn. It starts no AI work. */
    suspend fun message(projectId: String, text: String, revision: Int): BrandConversation =
        conversationFrom(send(HttpMethod.Post, "/api/app/brands/$projectId/messages", buildJsonObject {
            put("text", text)
            put("expectedRevision", revision)
        }))

    /** Applies Embel's reply to the open turn when it settles something by itself. It starts no AI work. */
    suspend fun advance(projectId: String, turnId: String, revision: Int): BrandConversation =
        conversationFrom(send(HttpMethod.Post, "/api/app/brands/$projectId/advance", buildJsonObject {
            put("turnId", turnId)
            put("expectedRevision", revision)
        }))

    /** Try again: asks Embel again for the open turn, as a new turn. It starts no AI work itself. */
    suspend fun retry(projectId: String, turnId: String, revision: Int): BrandConversation =
        conversationFrom(send(HttpMethod.Post, "/api/app/brands/$projectId/retry", buildJsonObject {
            put("turnId", turnId)
            put("expectedRevision", revision)
        }))

    /** Rates one of Embel's replies "up" or "down", or clears the rating with null. */
    suspend fun rateReply(projectId: String, turnId: String, rating: String?) {
        send(HttpMethod.Put, "/api/projects/$projectId/reply-feedback", buildJsonObject {
            put("turnId", turnId)
            put("rating", rating)
        })
    }

    /**
     * Asks Embel for the open turn, as the website's project page does. The server gives the key,
     * so a repeated tap, a retry or the website asking for the same step all reuse one run. [model]
     * is the AI model the person picked, or null for Embel's default.
     */
    suspend fun ask(projectId: String, turn: OpenTurn, model: String?) {
        send(HttpMethod.Post, "/api/projects/$projectId/generations", turn.request(model))
    }

    /** The AI models the person can pick for the brand conversation, Embel's default first. */
    suspend fun aiModels(): List<AiModelOption> = decode<AiModelsAnswer>(send(HttpMethod.Get, "/api/models")).models

    private fun conversationFrom(answer: JsonElement): BrandConversation {
        val conversation = answer.obj()["conversation"] ?: throw WebApiError.UnexpectedAnswer
        return BrandConversation.from(conversation)
    }

    // Library

    /** One page of the Library: the files of the person's workspace, newest first. */
    suspend fun library(tab: LibraryTab, projectId: String?, format: String?, after: LibraryCursor?): LibraryPage {
        val query = buildList {
            add("tab" to tab.wire)
            if (projectId != null) add("projectId" to projectId.lowercase())
            if (format != null) add("format" to format)
            if (after != null) add("cursor" to after.toJson())
        }
        // Encoded by hand so a "+" in a time zone is sent as %2B, not read as a space.
        val encoded = query.joinToString("&") { (name, value) -> "$name=${value.encodeURLParameter()}" }
        return LibraryPage.from(send(HttpMethod.Get, "/api/assets?$encoded"))
    }

    /**
     * The bytes of a stored file, checked against the hash its record carries, so what is shown or
     * shared is exactly the file Embel saved. Pictures come through the private preview route;
     * other files through a signed address that lasts a minute.
     */
    suspend fun file(version: AssetVersion): ByteArray {
        val data: ByteArray = if (version.canPreview) {
            bytes("/api/assets/${version.versionId}/preview", accept = version.previewMime)
        } else {
            val download = send(HttpMethod.Get, "/api/assets/${version.versionId}/download").obj()
            val url = download.required("url")
            if (!download.required("versionId").equals(version.versionId, ignoreCase = true) ||
                download.required("contentHash") != version.contentHash || !url.startsWith("https://")
            ) throw WebApiError.UnexpectedAnswer
            val response = guarded { Http.client.get(url) { timeout { requestTimeoutMillis = 120_000 } } }
            if (response.status.value != 200) throw WebApiError.UnexpectedAnswer
            response.bodyAsBytes()
        }
        if (sha256(data) != version.contentHash) throw WebApiError.UnexpectedAnswer
        return data
    }

    // Attached files

    /**
     * Uploads one picture as an attached file and returns its id. The server checks the bytes
     * against the hash and reads the picture before accepting it; a retry with the same request
     * key returns the first upload.
     */
    suspend fun upload(picture: AttachedPicture): String {
        val response = authorized { token, userId ->
            Http.client.request("$baseUrl/api/home/attachments") {
                method = HttpMethod.Post
                timeout { requestTimeoutMillis = 60_000 }
                header("Authorization", "Bearer $token")
                header("X-Embel-Account", userId)
                header("Accept", "application/json")
                header("X-Fluid-Attachment-Name", picture.name.encodeURLParameter())
                header("X-Fluid-Request-Key", picture.requestKey.toString().lowercase())
                header("X-Fluid-Content-Hash", picture.contentHash)
                contentType(ContentType.parse(picture.mimeType))
                setBody(picture.data)
            }
        }
        val answer = readJson(response).obj()
        return (answer["attachment"] as? JsonObject)?.required("id") ?: throw WebApiError.UnexpectedAnswer
    }

    /** Adds uploaded files to a brand. Repeating the call with the same files is harmless. */
    suspend fun attach(projectId: String, attachmentIds: List<String>) {
        send(HttpMethod.Post, "/api/projects/$projectId/brief-files", buildJsonObject {
            putJsonArray("attachmentIds") { attachmentIds.forEach { add(it) } }
        })
    }

    /** How many files the brand already holds. */
    suspend fun attachedFileCount(projectId: String): Int =
        send(HttpMethod.Get, "/api/projects/$projectId/brief-files").obj().array("files").size

    /** Asks Embel to read the brand's files (no credits) and returns the run to follow. */
    suspend fun readAttachedFiles(projectId: String): String {
        val answer = send(HttpMethod.Post, "/api/projects/$projectId/generations", buildJsonObject {
            put("kind", "brief.read_files")
            put("idempotencyKey", "brief-files-${UUID.randomUUID().toString().lowercase()}")
        }).obj()
        return (answer["run"] as? JsonObject)?.required("id") ?: throw WebApiError.UnexpectedAnswer
    }

    /** Whether a reading is still under way. */
    suspend fun isReadingAttachedFiles(projectId: String, runId: String): Boolean {
        val runs = send(HttpMethod.Get, "/api/projects/$projectId/generations?kind=brief.read_files").obj().array("runs")
        val run = runs.map { it.obj() }.firstOrNull { it.string("id") == runId } ?: return false
        return run.string("status") in setOf("queued", "running")
    }

    // Account

    /**
     * Permanently deletes the signed-in account: its brands, files and workspaces, any paid plan
     * and the login itself (`POST /api/account/deletion`, the route the website's Settings uses).
     * The server refuses unless the person signed in within the last 15 minutes.
     */
    suspend fun deleteAccount(confirmEmail: String) {
        // Rows, files and the login are deleted inside this one request; a large account takes a while.
        send(HttpMethod.Post, "/api/account/deletion", buildJsonObject { put("confirmEmail", confirmEmail) }, timeoutMillis = 300_000)
    }

    // Projects: rename, delete, restore (the routes the website's Projects page uses)

    /** The brand's latest saved state (`GET /api/projects/{id}`): its revision and saved context. */
    private suspend fun savedProject(id: String): Pair<Int, JsonObject> {
        val project = send(HttpMethod.Get, "/api/projects/$id").obj()["project"]?.obj() ?: throw WebApiError.UnexpectedAnswer
        if (!project.required("id").equals(id, ignoreCase = true)) throw WebApiError.UnexpectedAnswer
        val revision = project.int("current_revision") ?: throw WebApiError.UnexpectedAnswer
        val context = project["context"] as? JsonObject ?: throw WebApiError.UnexpectedAnswer
        return revision to context
    }

    /**
     * Renames a brand: the name its card shows from then on, even after a brand name is chosen. The
     * chosen brand name, logo and brand kit are not touched. The name is saved as a new revision of
     * the latest saved brand, with the rest of its saved context unchanged, as the website's Rename
     * does. Returns the revision that holds it. When the answer is lost or the brand changed
     * meanwhile, the brand is read again first, so a saved name is never reported as a failure.
     * Throws [ProjectChangeFailure].
     */
    suspend fun renameProject(id: String, name: String): Int {
        val (revision, context) = try {
            savedProject(id)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw renameFailure(error)
        }
        // Already saved under this name (an earlier attempt whose answer was lost, or no change).
        if (context.string("displayName") == name) return revision
        val body = buildJsonObject {
            put("expectedRevision", revision)
            put("context", JsonObject(context + ("displayName" to JsonPrimitive(name))))
        }
        try {
            val saved = send(HttpMethod.Patch, "/api/projects/$id", body).obj()["revision"]?.obj()
                ?: throw WebApiError.UnexpectedAnswer
            if (!saved.required("project_id").equals(id, ignoreCase = true) ||
                saved.int("revision") != revision + 1 ||
                (saved["context"] as? JsonObject)?.string("displayName") != name
            ) throw WebApiError.UnexpectedAnswer
            return revision + 1
        } catch (error: CancellationException) {
            throw error
        } catch (error: WebApiError) {
            if (error is WebApiError.SignedOut || (error is WebApiError.Refused && error.code != null)) throw renameFailure(error)
            // A conflict, a lost answer or a server failure may hide a saved name.
            val reloaded = runCatching { savedProject(id) }.getOrNull()
            if (reloaded != null && reloaded.first > revision && reloaded.second.string("displayName") == name) return reloaded.first
            if (error is WebApiError.Busy) throw ProjectChangeFailure(
                "This project changed while you were renaming it. Try again to save the new name.",
                ProjectChangeFailure.Recovery.Retry,
            )
            throw renameFailure(error)
        }
    }

    private fun renameFailure(error: Exception) = when {
        error is WebApiError.SignedOut -> ProjectChangeFailure(error.text, ProjectChangeFailure.Recovery.None)
        error is WebApiError.Refused && error.code == "not_found" ->
            ProjectChangeFailure("This project is no longer available to this account.", ProjectChangeFailure.Recovery.Refresh)
        else -> ProjectChangeFailure("The name couldn’t be saved. Check your connection and try again.", ProjectChangeFailure.Recovery.Retry)
    }

    /**
     * Moves a brand to Deleted projects ([delete]) or brings it back. Deleting also asks the server
     * to stop the brand's AI work; restoring never restarts it. The change is tied to the revision
     * and lifecycle version given, so a brand that changed elsewhere is never changed by mistake. A
     * lost answer is settled by reading the brand, never by sending again. Throws [ProjectChangeFailure].
     */
    suspend fun changeDeletion(id: String, revision: Int, lifecycleVersion: Int, delete: Boolean): ProjectLifecycle {
        val body = buildJsonObject {
            put("expectedRevision", revision)
            put("expectedLifecycleVersion", lifecycleVersion)
            if (delete) put("stopActiveWork", true)
        }
        try {
            val saved = lifecycleFrom(send(if (delete) HttpMethod.Post else HttpMethod.Delete, "/api/projects/$id/deletion", body), id)
            if (saved.currentRevision != revision || saved.lifecycleVersion != lifecycleVersion + 1 ||
                (saved.deletionState != DeletionState.Active) != delete
            ) throw WebApiError.UnexpectedAnswer
            return saved
        } catch (error: CancellationException) {
            throw error
        } catch (error: WebApiError.SignedOut) {
            throw ProjectChangeFailure(error.text, ProjectChangeFailure.Recovery.None)
        } catch (error: WebApiError.Refused) {
            throw ProjectChangeFailure(
                if (error.code == "not_found") "This project is no longer available here. Refresh projects to check its current state."
                else "This change could not be made. Refresh projects before trying again.",
                ProjectChangeFailure.Recovery.Refresh,
            )
        } catch (_: WebApiError) {
            return settleDeletion(id, revision, lifecycleVersion, delete)
        }
    }

    /** Reads where a brand's deletion stands after an answer was lost, and says what happened. */
    suspend fun settleDeletion(id: String, revision: Int, lifecycleVersion: Int, delete: Boolean): ProjectLifecycle {
        val saved = try {
            projectLifecycle(id)
        } catch (error: CancellationException) {
            throw error
        } catch (error: WebApiError.SignedOut) {
            throw ProjectChangeFailure(error.text, ProjectChangeFailure.Recovery.None)
        } catch (_: Exception) {
            throw ProjectChangeFailure(
                if (delete) "Moving this project to Deleted projects could not be confirmed. Check its status before trying again."
                else "Restoring this project could not be confirmed. Check its status before trying again.",
                ProjectChangeFailure.Recovery.CheckStatus,
            )
        }
        val isDeleted = saved.deletionState != DeletionState.Active
        if (saved.currentRevision == revision && saved.lifecycleVersion == lifecycleVersion + 1 && isDeleted == delete) return saved
        if (saved.currentRevision == revision && saved.lifecycleVersion == lifecycleVersion && isDeleted != delete) {
            throw ProjectChangeFailure(
                if (delete) "The deletion has not been confirmed. You can try again safely."
                else "The restoration has not been confirmed. You can try again safely.",
                ProjectChangeFailure.Recovery.Retry,
            )
        }
        throw ProjectChangeFailure(
            "This project changed since it was loaded. Refresh projects before trying again.",
            ProjectChangeFailure.Recovery.Refresh,
        )
    }

    /** Where a brand's deletion stands (`GET /api/projects/{id}/deletion`). */
    suspend fun projectLifecycle(id: String): ProjectLifecycle =
        lifecycleFrom(send(HttpMethod.Get, "/api/projects/$id/deletion"), id)

    private fun lifecycleFrom(answer: JsonElement, id: String): ProjectLifecycle {
        val project = answer.obj()["project"]?.obj() ?: throw WebApiError.UnexpectedAnswer
        val lifecycle = ProjectLifecycle.from(project)
        if (!lifecycle.id.equals(id, ignoreCase = true)) throw WebApiError.UnexpectedAnswer
        return lifecycle
    }

    /**
     * One page of Deleted projects, newest first (`GET /api/projects/page?state=deleted`, the read
     * the website's Deleted projects page uses). Names follow the same rule as the active list.
     */
    suspend fun deletedProjects(after: BrandCursor?, limit: Int = 50): DeletedProjectPage {
        var path = "/api/projects/page?state=deleted&limit=$limit"
        if (after != null) {
            path += "&cursorCreatedAt=${after.createdAt.encodeURLParameter()}&cursorId=${after.id.encodeURLParameter()}"
        }
        val answer = send(HttpMethod.Get, path).obj()
        val ownerId = answer.required("ownerId")
        val projects = answer.array("items").map { item ->
            val lifecycle = ProjectLifecycle.from(item.obj())
            if (!lifecycle.ownerId.equals(ownerId, ignoreCase = true) || lifecycle.deletionState == DeletionState.Active) {
                throw WebApiError.UnexpectedAnswer
            }
            DeletedProject(
                id = lifecycle.id,
                name = lifecycle.title,
                revision = lifecycle.currentRevision,
                lifecycleVersion = lifecycle.lifecycleVersion,
                state = lifecycle.deletionState,
                createdAt = Timestamps.parse(lifecycle.createdAt),
                cursor = BrandCursor(lifecycle.createdAt, lifecycle.id),
            )
        }
        val next = (answer["nextCursor"] as? JsonObject)?.let { BrandCursor(it.required("createdAt"), it.required("id")) }
        return DeletedProjectPage(projects, next)
    }

    // Custom styles (the routes the website's Styles page uses; docs/custom-styles.md there)

    /** The workspace's styles, most recently changed first. */
    suspend fun styles(): List<CustomStyleSummary> =
        decode<StylesAnswer>(send(HttpMethod.Get, "/api/styles")).styles

    suspend fun style(id: String): CustomStyleDetail =
        decode(send(HttpMethod.Get, "/api/styles/${id.lowercase()}"))

    /** Starts a draft with an id made here; the same id again returns the same style. */
    suspend fun createStyle(id: String): CustomStyleDetail =
        decode(send(HttpMethod.Post, "/api/styles", buildJsonObject { put("id", id) }))

    /** One autosave. 409 `style_changed` when the style changed since the revision it names. */
    suspend fun saveStyle(id: String, changes: StyleChanges): CustomStyleDetail =
        decode(send(HttpMethod.Patch, "/api/styles/${id.lowercase()}", changes.toJson()))

    suspend fun deleteStyle(id: String) {
        send(HttpMethod.Delete, "/api/styles/${id.lowercase()}")
    }

    suspend fun duplicateStyle(id: String, copyId: String): CustomStyleDetail =
        decode(send(HttpMethod.Post, "/api/styles/${id.lowercase()}/duplicate", buildJsonObject { put("id", copyId) }))

    suspend fun addStockItem(styleId: String, itemId: String, place: StylePlacement, token: String): CustomStyleDetail =
        decode(send(HttpMethod.Post, "/api/styles/${styleId.lowercase()}/items/stock", buildJsonObject {
            put("id", itemId)
            placement(place)
            put("token", token)
        }))

    suspend fun addLibraryItem(styleId: String, itemId: String, place: StylePlacement, assetVersionId: String): CustomStyleDetail =
        decode(send(HttpMethod.Post, "/api/styles/${styleId.lowercase()}/items/library", buildJsonObject {
            put("id", itemId)
            placement(place)
            put("assetVersionId", assetVersionId.lowercase())
        }))

    /** Adds a picture from the device: PNG, JPEG or WebP, at most 10 MB. */
    suspend fun addUploadItem(
        styleId: String, itemId: String, place: StylePlacement, data: ByteArray, mimeType: String, name: String,
    ): CustomStyleDetail {
        val query = "id=$itemId&x=${place.x}&y=${place.y}&w=${place.w}&z=${place.z}"
        val response = authorized { token, userId ->
            Http.client.request("$baseUrl/api/styles/${styleId.lowercase()}/items/upload?$query") {
                method = HttpMethod.Post
                timeout { requestTimeoutMillis = 60_000 }
                header("Authorization", "Bearer $token")
                header("X-Embel-Account", userId)
                header("Accept", "application/json")
                header("X-Embel-File-Name", name.encodeURLParameter())
                contentType(ContentType.parse(mimeType))
                setBody(data)
            }
        }
        return decode(readJson(response))
    }

    /** Unsplash search through Embel's route, which keeps the access key on the server. */
    suspend fun searchStock(query: String, orientation: String?, color: String?): StockSearchResult {
        val parts = buildList {
            add("query" to query)
            add("perPage" to "30")
            if (orientation != null) add("orientation" to orientation)
            if (color != null) add("color" to color)
        }
        val encoded = parts.joinToString("&") { (name, value) -> "$name=${value.encodeURLParameter()}" }
        return decode(send(HttpMethod.Get, "/api/stock/unsplash?$encoded"))
    }

    /** A stored board picture, from its private route (`/api/styles/{id}/items/{item}/image`). */
    suspend fun styleImage(path: String): ByteArray = bytes(path, accept = "image/webp")

    // Settings

    suspend fun profile(): AccountProfile = decode<ProfileAnswer>(send(HttpMethod.Get, "/api/account/profile")).profile

    /** Saves the profile; 409 when it changed elsewhere since [expectedRevision]. */
    suspend fun saveProfile(values: AccountProfile.Values, expectedRevision: Int): AccountProfile =
        decode<ProfileAnswer>(send(HttpMethod.Patch, "/api/account/profile", buildJsonObject {
            put("expectedRevision", expectedRevision)
            putJsonObject("values") {
                put("fullName", values.fullName)
                put("timeZone", values.timeZone)
                put("dateFormat", values.dateFormat)
            }
        })).profile

    /** A zip of everything the account holds, as the website's Download my data gives it. */
    suspend fun exportData(): ByteArray {
        val response = authorized { token, userId ->
            Http.client.request("$baseUrl/api/account/export") {
                method = HttpMethod.Post
                timeout { requestTimeoutMillis = 120_000 }
                header("Authorization", "Bearer $token")
                header("X-Embel-Account", userId)
                header("Accept", "application/zip")
                contentType(ContentType.Application.Json)
                setBody("{}")
            }
        }
        if (!response.status.isSuccess()) readJson(response)
        return response.bodyAsBytes()
    }

    suspend fun workspaces(): WorkspaceList = decode(send(HttpMethod.Get, "/api/workspaces"))

    suspend fun createWorkspace(name: String): WorkspaceList =
        decode(send(HttpMethod.Post, "/api/workspaces", buildJsonObject { put("name", name) }))

    suspend fun renameWorkspace(id: String, name: String): WorkspaceList =
        decode(send(HttpMethod.Patch, "/api/workspaces/${id.lowercase()}", buildJsonObject { put("name", name) }))

    suspend fun deleteWorkspace(id: String): WorkspaceList =
        decode(send(HttpMethod.Delete, "/api/workspaces/${id.lowercase()}", JsonObject(emptyMap()), timeoutMillis = 120_000))

    /** Remembers the workspace the person switched to, for the app and the website alike. */
    suspend fun switchWorkspace(id: String): WorkspaceList =
        decode(send(HttpMethod.Put, "/api/workspaces/current", buildJsonObject { put("workspaceId", id.lowercase()) }))

    suspend fun members(workspaceId: String): WorkspaceMembers =
        decode(send(HttpMethod.Get, "/api/workspaces/${workspaceId.lowercase()}/members"))

    /** Removes a member, or leaves the workspace when [userId] is the person's own. */
    suspend fun removeMember(workspaceId: String, userId: String) {
        send(HttpMethod.Delete, "/api/workspaces/${workspaceId.lowercase()}/members/${userId.lowercase()}")
    }

    suspend fun invite(email: String, workspaceId: String): InviteByEmailAnswer =
        decode(send(HttpMethod.Post, "/api/workspaces/${workspaceId.lowercase()}/invitations", buildJsonObject { put("email", email) }))

    /** Makes a new invite link (the old one stops working). */
    suspend fun inviteLink(workspaceId: String): InviteLinkAnswer =
        decode(send(HttpMethod.Post, "/api/workspaces/${workspaceId.lowercase()}/invitations/link", JsonObject(emptyMap())))

    suspend fun revokeInvitation(invitationId: String, workspaceId: String) {
        send(HttpMethod.Delete, "/api/workspaces/${workspaceId.lowercase()}/invitations/${invitationId.lowercase()}")
    }

    suspend fun transferCandidates(workspaceId: String): List<TransferCandidate> =
        decode<CandidatesAnswer>(send(HttpMethod.Get, "/api/workspaces/${workspaceId.lowercase()}/transfer")).members

    suspend fun transfer(workspaceId: String, newOwnerId: String) {
        send(HttpMethod.Post, "/api/workspaces/${workspaceId.lowercase()}/transfer", buildJsonObject {
            put("newOwnerId", newOwnerId.lowercase())
        })
    }

    suspend fun billing(): BillingSummary = decode<BillingAnswer>(send(HttpMethod.Get, "/api/billing")).billing

    suspend fun usage(): RecordedUsage = decode(send(HttpMethod.Get, "/api/usage"))

    // Google Play Billing

    /**
     * Sends a Google Play subscription purchase to the server, which checks it with Google and gives
     * the workspace its plan. Throws [GooglePurchaseFailure], whose `definite` says whether the
     * server answered for good or the purchase should be sent again later.
     */
    suspend fun recordGooglePurchase(productId: String, purchaseToken: String, workspaceId: String): BillingSummary {
        val response = try {
            authorized { token, userId ->
                Http.client.request("$baseUrl/api/billing/google/purchases") {
                    method = HttpMethod.Post
                    timeout { requestTimeoutMillis = 30_000 }
                    header("Authorization", "Bearer $token")
                    header("X-Embel-Account", userId)
                    header("X-Embel-Workspace", workspaceId.lowercase())
                    header("Accept", "application/json")
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject {
                        put("productId", productId)
                        put("purchaseToken", purchaseToken)
                    }.toString())
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: WebApiError.SignedOut) {
            throw GooglePurchaseFailure(401, null)
        } catch (_: Exception) {
            throw GooglePurchaseFailure(null, null)
        }
        val text = runCatching { response.bodyAsText() }.getOrDefault("")
        if (!response.status.isSuccess()) {
            val code = runCatching {
                ((Http.json.parseToJsonElement(text) as? JsonObject)?.get("error") as? JsonObject)?.string("code")
            }.getOrNull()
            throw GooglePurchaseFailure(response.status.value, code)
        }
        return try {
            Http.json.decodeFromJsonElement<BillingAnswer>(Http.json.parseToJsonElement(text)).billing
        } catch (_: Exception) {
            throw GooglePurchaseFailure(null, null)
        }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.placement(place: StylePlacement) {
        put("x", place.x)
        put("y", place.y)
        put("w", place.w)
        put("z", place.z)
    }

    private inline fun <reified T> decode(element: JsonElement): T = try {
        Http.json.decodeFromJsonElement<T>(element)
    } catch (_: Exception) {
        throw WebApiError.UnexpectedAnswer
    }

    // Transport

    /** Sends a JSON request and returns its parsed answer. */
    private suspend fun send(
        method: HttpMethod,
        path: String,
        body: JsonObject? = null,
        timeoutMillis: Long = 30_000,
    ): JsonElement {
        val response = authorized { token, userId ->
            Http.client.request("$baseUrl$path") {
                this.method = method
                timeout { requestTimeoutMillis = timeoutMillis }
                header("Authorization", "Bearer $token")
                header("X-Embel-Account", userId)
                header("Accept", "application/json")
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body.toString())
                }
            }
        }
        return readJson(response)
    }

    private suspend fun bytes(path: String, accept: String): ByteArray {
        val response = authorized { token, userId ->
            Http.client.request("$baseUrl$path") {
                method = HttpMethod.Get
                header("Authorization", "Bearer $token")
                header("X-Embel-Account", userId)
                header("Accept", accept)
            }
        }
        if (!response.status.isSuccess()) throw WebApiError.from(response.status.value, null)
        return response.bodyAsBytes()
    }

    /**
     * Sends with the current access token. If the web app says the session ended, the token is
     * refreshed once and the request sent again; a request the server refused for another reason
     * is never repeated.
     */
    private suspend fun authorized(build: suspend (token: String, userId: String) -> HttpResponse): HttpResponse {
        val (token, userId) = credentials()
        val first = guarded { build(token, userId) }
        if (first.status.value != 401 || !refresh()) return first
        val (fresh, freshUser) = credentials()
        return guarded { build(fresh, freshUser) }
    }

    private suspend fun readJson(response: HttpResponse): JsonElement {
        val text = runCatching { response.bodyAsText() }.getOrDefault("")
        if (!response.status.isSuccess()) {
            val code = runCatching {
                ((Http.json.parseToJsonElement(text) as? JsonObject)?.get("error") as? JsonObject)?.string("code")
            }.getOrNull()
            throw WebApiError.from(response.status.value, code)
        }
        return try {
            if (text.isBlank()) JsonNull else Http.json.parseToJsonElement(text)
        } catch (_: Exception) {
            throw WebApiError.UnexpectedAnswer
        }
    }

    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: WebApiError) {
        throw error
    } catch (_: Exception) {
        throw WebApiError.Offline
    }
}

/** A brand as the start route returns it. */
data class StartedBrand(val id: String, val title: String, val currentRevision: Int)

/** Why a request to the web app failed, in words the person can act on. */
sealed class WebApiError(val text: String) : Exception(text) {
    data object SignedOut : WebApiError("Your session ended. Sign in again to continue.")
    data object OutOfCredits : WebApiError("You’re out of credits for this month. Your brand is saved; you can continue when your credits renew.")
    data object Busy : WebApiError("Embel is already working on this step. Wait for it to finish, then try again.")
    data object Unavailable : WebApiError("AI is unavailable right now. Your brand is saved; try again in a few minutes.")
    data object TooManyRequests : WebApiError("Too many requests at once. Wait a minute, then try again.")
    data object DailyLimit : WebApiError("You’ve reached today’s limit for this step. Your brand is saved; try again tomorrow.")
    /** The AI model asked for is switched off. No credits were used. */
    data object ModelUnavailable : WebApiError("That AI model isn’t available right now, so Embel is back on its default. No credits were used. Your conversation is saved. Try again.")
    data class Refused(val code: String?) : WebApiError("Embel couldn’t accept this request. Your brand is saved; try again.")
    data object Offline : WebApiError("Embel can’t be reached. Check your connection and try again.")
    data object UnexpectedAnswer : WebApiError("Embel sent an answer this app doesn’t understand yet. Update the app, or try again.")

    /** The server's code, when it gave one the app keeps. */
    val serverCode: String? get() = (this as? Refused)?.code

    companion object {
        fun from(status: Int, code: String?): WebApiError = when (status) {
            401 -> SignedOut
            402 -> OutOfCredits
            // Conflicts that say what to do (a style's, a workspace's) keep their code; the rest mean busy.
            409 -> when {
                code == "model_unavailable" -> ModelUnavailable
                code != null && (code in namedConflicts || code.startsWith("style_")) -> Refused(code)
                else -> Busy
            }
            429 -> if (code == "daily_limit") DailyLimit else TooManyRequests
            503 -> Unavailable
            else -> Refused(code)
        }

        private val namedConflicts = setOf(
            "workspace_full", "already_member", "owner_cannot_leave", "last_workspace", "workspace_limit",
            "first_workspace", "workspace_unavailable", "transfer_owner_limit", "invitation_used",
        )

        /** The message for any failure, for showing on screen. */
        fun messageFor(error: Throwable): String = (error as? WebApiError ?: Offline).text
    }
}

/** Why a Google Play purchase didn't reach the workspace. */
class GooglePurchaseFailure(
    /** The server's HTTP status, or null when no answer arrived or Google Play itself failed. */
    val status: Int?,
    val code: String?,
) : Exception(code ?: "google_purchase_failed") {
    /**
     * The server answered for good (a 4xx other than sign-in and rate limits): sending the same
     * purchase again won't change the answer. Otherwise it is sent again later.
     */
    val definite: Boolean
        get() = status != null && status in 400..499 && status !in setOf(401, 408, 429)

    val text: String
        get() = when (code) {
            "workspace_owner_required" -> "Only the workspace owner can change the plan."
            "billing_active_stripe" -> "This workspace already pays for its plan on the Embel website. Manage it there."
            "billing_active_apple" -> "This workspace pays for its plan through Apple. Change or cancel it on the iPhone or iPad that bought it."
            "google_other_workspace" -> "Your Google account already pays for another Embel workspace. Change or cancel that plan in Google Play."
            "google_other_account" -> "This plan was bought with another Google account. Switch to that account in Google Play to change the plan."
            "billing_unavailable" -> "Google Play isn’t available on this device right now, so plans can’t be bought here."
            "product_unavailable" -> "This plan can’t be bought from Google Play right now. Try again later."
            "purchase_failed" -> "The purchase didn’t go through. Nothing was charged. Try again."
            else -> when {
                status == 401 -> "Your session ended. Sign in again; your purchase is added to Embel after that."
                definite -> "Embel couldn’t confirm this purchase with Google Play. You won’t be charged: Google refunds a purchase that isn’t confirmed within 3 days."
                else -> "Google Play took the payment, but Embel couldn’t record it yet. Embel tries again the next time it opens; you can also tap Restore purchases."
            }
        }
}

fun sha256(data: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

private fun LibraryCursor.toJson(): String = buildJsonObject {
    // Sent back exactly as it came, nulls included, because the server checks it against the
    // filters it was made for.
    put("createdAt", createdAt)
    put("assetId", assetId)
    put("tab", tab.wire)
    put("projectId", projectId?.let(::JsonPrimitive) ?: JsonNull)
    put("format", format?.let(::JsonPrimitive) ?: JsonNull)
}.toString()


@Serializable private data class AiModelsAnswer(val models: List<AiModelOption>)
@Serializable private data class StylesAnswer(val styles: List<CustomStyleSummary>)
@Serializable private data class ProfileAnswer(val profile: AccountProfile)
@Serializable private data class CandidatesAnswer(val members: List<TransferCandidate>)
@Serializable private data class BillingAnswer(val billing: BillingSummary)
