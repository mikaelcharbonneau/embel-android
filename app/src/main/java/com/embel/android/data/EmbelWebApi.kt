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
import kotlinx.serialization.json.JsonElement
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

    /**
     * Asks Embel for the open turn, as the website's project page does. The server gives the key,
     * so a repeated tap, a retry or the website asking for the same step all reuse one run.
     */
    suspend fun ask(projectId: String, turn: OpenTurn) {
        send(HttpMethod.Post, "/api/projects/$projectId/generations", buildJsonObject {
            put("kind", turn.kind)
            put("idempotencyKey", turn.idempotencyKey)
            putJsonObject("input") { put("expectedRevision", turn.inputRevision) }
        })
    }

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
    data class Refused(val code: String?) : WebApiError("Embel couldn’t accept this request. Your brand is saved; try again.")
    data object Offline : WebApiError("Embel can’t be reached. Check your connection and try again.")
    data object UnexpectedAnswer : WebApiError("Embel sent an answer this app doesn’t understand yet. Update the app, or try again.")

    companion object {
        fun from(status: Int, code: String?): WebApiError = when (status) {
            401 -> SignedOut
            402 -> OutOfCredits
            409 -> Busy
            429 -> if (code == "daily_limit") DailyLimit else TooManyRequests
            503 -> Unavailable
            else -> Refused(code)
        }

        /** The message for any failure, for showing on screen. */
        fun messageFor(error: Throwable): String = (error as? WebApiError ?: Offline).text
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

