package com.embel.android.data

import android.content.Intent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.ExternalAuthAction
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Everything the app asks of Embel's backend. Reads go to Supabase directly with the signed-in
 * person's own login, so the database's row security decides what they can read, exactly as it
 * does for the web app and the iPhone app. Anything that writes or starts AI work goes through the
 * web app's API ([webApi]), signed in with the same login.
 */
class EmbelBackend(private val configuration: AppConfiguration) {

    /** The signed-in session, kept and refreshed by Supabase's Kotlin library. */
    val supabase: SupabaseClient = createSupabaseClient(
        supabaseUrl = configuration.supabaseUrl,
        supabaseKey = configuration.publishableKey,
    ) {
        install(Auth) {
            // Google sends the person back to embel://auth-callback, the same address as the
            // iPhone app. It must be on the Supabase project's list of allowed redirect addresses.
            scheme = "embel"
            host = "auth-callback"
            defaultExternalAuthAction = ExternalAuthAction.CustomTabs()
        }
    }

    /** The web app's API, for creating brands and AI steps. */
    val webApi = EmbelWebApi(baseUrl = configuration.webUrl, credentials = ::credentials, refresh = ::refresh)

    val webUrl: String get() = configuration.webUrl

    // Session

    /** The access token and user id for a request to the web app. */
    private suspend fun credentials(): Pair<String, String> {
        val session = supabase.auth.currentSessionOrNull() ?: throw WebApiError.SignedOut
        val userId = session.user?.id ?: supabase.auth.currentUserOrNull()?.id ?: throw WebApiError.SignedOut
        return session.accessToken to userId.lowercase()
    }

    /** Asks Supabase for a new access token, after the web app refused the current one. */
    private suspend fun refresh(): Boolean = runCatching { supabase.auth.refreshCurrentSession() }.isSuccess

    /** Waits until the saved session (if any) has been read from the device. */
    suspend fun awaitStart() {
        supabase.auth.awaitInitialization()
    }

    /**
     * Who is signed in, as it changes: an email address, `""` for an account without one, or
     * `null` when nobody is. A session whose email is not confirmed counts as signed out (the web
     * app's rule) and is ended here.
     */
    fun accountChanges(): Flow<AccountState> = supabase.auth.sessionStatus.map { status ->
        when (status) {
            is SessionStatus.Authenticated -> {
                val user = status.session.user
                if (user != null && user.emailConfirmedAt == null) {
                    runCatching { supabase.auth.signOut(SignOutScope.LOCAL) }
                    AccountState.EmailNotConfirmed
                } else {
                    AccountState.SignedIn(user?.email ?: "")
                }
            }
            is SessionStatus.NotAuthenticated -> AccountState.SignedOut
            is SessionStatus.RefreshFailure -> {
                // Offline with an expired token: the session is kept and refreshed when the
                // connection returns, so the person stays where they were.
                val email = supabase.auth.currentUserOrNull()?.email
                if (email != null) AccountState.SignedIn(email) else AccountState.Starting
            }
            else -> AccountState.Starting
        }
    }

    suspend fun signIn(email: String, password: String) {
        supabase.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    // Email accounts, as on the website and the iPhone app. Email links come back through
    // embel://auth-callback ([handleDeeplink]).

    /** Creates an account; a confirmation email is on its way unless the project signs people in at once. */
    suspend fun signUp(email: String, password: String): SignUpOutcome {
        try {
            supabase.auth.signUpWith(Email, redirectUrl = REDIRECT) {
                this.email = email
                this.password = password
            }
        } catch (error: RestException) {
            // An address that already has an account gets the same answer, so it is never revealed.
            if (authErrorCode(error) == "user_already_exists" || authErrorCode(error) == "email_exists") {
                return SignUpOutcome.ConfirmationRequired
            }
            throw error
        }
        val user = supabase.auth.currentSessionOrNull()?.user ?: return SignUpOutcome.ConfirmationRequired
        // The same rule as signing in: no session without a confirmed email address.
        if (user.emailConfirmedAt == null) {
            runCatching { supabase.auth.signOut(SignOutScope.LOCAL) }
            return SignUpOutcome.ConfirmationRequired
        }
        return SignUpOutcome.SignedIn
    }

    /** Sends the sign-up confirmation email again. Succeeds whether or not the address has an account. */
    suspend fun resendConfirmation(email: String) {
        supabase.auth.resendEmail(OtpType.Email.SIGNUP, email, redirectUrl = REDIRECT)
    }

    /** Emails a link for choosing a new password. Succeeds whether or not the address has an account. */
    suspend fun requestPasswordReset(email: String) {
        supabase.auth.resetPasswordForEmail(email, redirectUrl = REDIRECT)
    }

    /** Sets a new password for the signed-in account (after a password reset link). */
    suspend fun updatePassword(password: String) {
        supabase.auth.updateUser { this.password = password }
    }

    /**
     * Opens Google's sign-in page in a browser tab. The session arrives later, when Google sends
     * the person back to the app ([handleDeeplink]); Supabase runs the exchange with Google and
     * the app never sees the Google password.
     */
    suspend fun signInWithGoogle() {
        supabase.auth.signInWith(Google)
    }

    /** Finishes a sign-in that came back through embel://auth-callback. */
    fun handleDeeplink(intent: Intent) {
        supabase.handleDeeplinks(intent)
    }

    /** Signing out on this device must always work, even offline. */
    suspend fun signOut() {
        runCatching { supabase.auth.signOut(SignOutScope.LOCAL) }
    }

    /**
     * Permanently deletes the signed-in account on the server (the web app's own deletion), then
     * forgets the session on this device.
     */
    suspend fun deleteAccount(email: String) {
        webApi.deleteAccount(confirmEmail = email)
        signOut()
    }

    /**
     * The sign-in services switched on in the Supabase project ("google", "apple"), read from its
     * public settings as the web app does. Uncertain means none: their buttons are then not shown.
     */
    suspend fun enabledProviders(): Set<String> = runCatching {
        val response = Http.client.get("${configuration.supabaseUrl}/auth/v1/settings") {
            header("apikey", configuration.publishableKey)
        }
        if (!response.status.isSuccess()) return emptySet()
        val settings = Http.json.decodeFromString(AuthSettings.serializer(), response.bodyAsText())
        settings.external.filterValues { it }.keys
    }.getOrDefault(emptySet())

    // Workspaces and brands (PostgREST, as the signed-in person)

    /**
     * The workspace the person works in: the one they chose last on the web, else their first
     * (`public.current_workspace`).
     */
    suspend fun currentWorkspace(): Workspace {
        val id = rpc("current_workspace", buildJsonObject { })
            .let { (it as? JsonPrimitive)?.contentOrNull }
            ?: throw BackendError.NoWorkspace
        val all = Http.json.decodeFromJsonElement(
            ListSerializer(Workspace.serializer()), rpc("list_my_workspaces", buildJsonObject { }),
        )
        return all.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: throw BackendError.NoWorkspace
    }

    /** The workspace's plan and the credits left this month (`public.get_credit_summary`), or `null`. */
    suspend fun creditSummary(workspace: Workspace): CreditSummary? = runCatching {
        val answer = rpc("get_credit_summary", buildJsonObject { put("p_workspace_id", workspace.id) })
        if (answer is JsonNull) null else Http.json.decodeFromJsonElement(CreditSummary.serializer(), answer)
    }.getOrNull()

    /**
     * One page of a workspace's brands, newest first, leaving out brands in the trash. The same
     * read as the web app's Projects page (`src/server/data/project-pages.ts`).
     */
    suspend fun brands(workspace: Workspace, after: BrandCursor?, limit: Int = 50): BrandPage {
        val params = mutableListOf(
            "select" to "id,owner_id,title,current_revision,lifecycle_version,created_at",
            "owner_id" to "eq.${workspace.id}",
            "deleted_at" to "is.null",
            "deletion_requested_at" to "is.null",
            "order" to "created_at.desc,id.desc",
            "limit" to "${limit + 1}",
        )
        if (after != null) {
            val at = Timestamps.filterValue(after.createdAt)
            params += "or" to "(created_at.lt.$at,and(created_at.eq.$at,id.lt.${after.id}))"
        }
        val rows = Http.json.decodeFromJsonElement(ListSerializer(ProjectRow.serializer()), select("projects", params))
        // Row security already limits the rows; a row from another workspace means something is
        // wrong, so show nothing rather than someone else's brand.
        if (!rows.all { it.ownerId.equals(workspace.id, ignoreCase = true) }) throw BackendError.UnexpectedAnswer
        val page = rows.take(limit)
        val details = revisionDetails(page, workspace)
        val brands = page.map { row ->
            val detail = details[row.id.lowercase()]
            Brand(
                id = row.id,
                name = detail?.name ?: row.title,
                idea = detail?.idea,
                createdAt = Timestamps.parse(row.createdAt),
                cursor = BrandCursor(row.createdAt, row.id),
                revision = row.currentRevision,
                lifecycleVersion = row.lifecycleVersion,
            )
        }
        return BrandPage(brands, if (rows.size > limit) brands.lastOrNull()?.cursor else null)
    }

    /**
     * Each brand's visible name and idea from its current saved revision. Names are display
     * details only: if they cannot be read, the saved titles are shown instead.
     */
    private suspend fun revisionDetails(rows: List<ProjectRow>, workspace: Workspace): Map<String, RevisionDetail> {
        val details = mutableMapOf<String, RevisionDetail>()
        for (chunk in rows.chunked(25)) { // Keeps each request address short.
            val filter = chunk.joinToString(",") { "and(project_id.eq.${it.id},revision.eq.${it.currentRevision})" }
            val found = runCatching {
                Http.json.decodeFromJsonElement(
                    ListSerializer(RevisionNameRow.serializer()),
                    select(
                        "project_revisions",
                        listOf(
                            "select" to "project_id,owner_id,revision,selected_name:context->>selectedName," +
                                "display_name:context->>displayName,description:context->>description",
                            "owner_id" to "eq.${workspace.id}",
                            "or" to "($filter)",
                            "limit" to "${chunk.size}",
                        ),
                    ),
                )
            }.getOrDefault(emptyList())
            for (row in found) {
                if (!row.ownerId.equals(workspace.id, ignoreCase = true)) continue
                val name = listOf(row.displayName, row.selectedName).mapNotNull { it?.trim() }.firstOrNull { it.isNotEmpty() }
                val idea = row.description?.trim()?.takeIf { it.isNotEmpty() }
                details[row.projectId.lowercase()] = RevisionDetail(name, idea)
            }
        }
        return details
    }

    private suspend fun authHeaders(): Pair<String, String> {
        val token = supabase.auth.currentSessionOrNull()?.accessToken ?: throw WebApiError.SignedOut
        return configuration.publishableKey to token
    }

    private suspend fun rpc(name: String, params: JsonElement): JsonElement {
        val (key, token) = authHeaders()
        val response = try {
            Http.client.post("${configuration.supabaseUrl}/rest/v1/rpc/$name") {
                header("apikey", key)
                header("Authorization", "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(params.toString())
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            throw WebApiError.Offline
        }
        if (!response.status.isSuccess()) throw WebApiError.from(response.status.value, null)
        val text = response.bodyAsText()
        return if (text.isBlank()) JsonNull else Http.json.parseToJsonElement(text)
    }

    private suspend fun select(table: String, params: List<Pair<String, String>>): JsonElement {
        val (key, token) = authHeaders()
        val response = try {
            Http.client.get("${configuration.supabaseUrl}/rest/v1/$table") {
                header("apikey", key)
                header("Authorization", "Bearer $token")
                header("Accept", "application/json")
                params.forEach { (name, value) -> parameter(name, value) }
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            throw WebApiError.Offline
        }
        if (!response.status.isSuccess()) throw WebApiError.from(response.status.value, null)
        return Http.json.parseToJsonElement(response.bodyAsText())
    }
}

/** Who is signed in. */
sealed interface AccountState {
    data object Starting : AccountState
    data object SignedOut : AccountState
    /** Google signed someone in whose email it hasn't confirmed; they were signed out again. */
    data object EmailNotConfirmed : AccountState
    data class SignedIn(val email: String) : AccountState
}

/** Where the email links come back to: the app, as on iPhone. On the Supabase project's list of redirect addresses. */
private const val REDIRECT = "embel://auth-callback"

enum class SignUpOutcome {
    /** Signed in straight away (a project that doesn't ask for confirmation). */
    SignedIn,
    /** A confirmation email is on its way (or the address already has an account). */
    ConfirmationRequired,
}

/** What an embel://auth-callback link from an email says, read before Supabase signs the person in with it. */
enum class EmailLinkKind {
    /** A password reset link: the person chooses a new password next. */
    Recovery,
    /** A sign-up confirmation (or another sign-in link). */
    Confirmation,
    /** Supabase refused it: expired, or already used. */
    Refused,
    /** Not an email link (Google's return). */
    None;

    companion object {
        /** Reads the link's fragment and query, as `key=value` pairs joined by `&`. */
        fun of(fragment: String?, query: String?): EmailLinkKind {
            val names = listOfNotNull(fragment, query).joinToString("&").split("&").associate {
                val parts = it.split("=", limit = 2)
                parts[0] to parts.getOrElse(1) { "" }
            }
            return when {
                names.containsKey("error") || names.containsKey("error_code") || names.containsKey("error_description") -> Refused
                names["type"] == "recovery" -> Recovery
                names["type"] == "signup" || names["type"] == "email" || names["type"] == "magiclink" -> Confirmation
                else -> None
            }
        }
    }
}

/** True when Supabase refused an account request because too many were made. */
fun isRateLimited(error: Throwable): Boolean =
    authErrorCode(error).let { it == "over_request_rate_limit" || it == "over_email_send_rate_limit" }

/**
 * The words for a refused account request (create account, reset password, new password), as the
 * website and the iPhone app say them; `null` when the cause isn't one of these.
 */
fun accountRequestMessage(error: Throwable): String? = when (authErrorCode(error)) {
    "over_request_rate_limit", "over_email_send_rate_limit" -> "Too many account attempts. Wait a little before trying again."
    "weak_password" -> "Choose a stronger password. Avoid common passwords and ones exposed in data breaches."
    "same_password" -> "Choose a password you haven’t used for this account."
    "captcha_failed" -> "The security check didn’t pass. Please try again."
    "signup_disabled" -> "Account creation is unavailable right now. Please try again shortly."
    else -> null
}

/** The account form's checks, as on iPhone. */
object AccountRules {
    fun emailProblem(address: String): String? {
        if (address.isEmpty()) return "Enter your email address."
        val parts = address.split("@")
        val valid = address.length <= 320 && parts.size == 2 && parts[0].isNotEmpty() && "." in parts[1] && " " !in address
        return if (valid) null else "Enter a valid email address, like name@example.com."
    }

    /** For a new password (creating an account, or after a reset link). */
    fun newPasswordProblem(password: String): String? = when {
        password.isEmpty() -> "Create a password of at least 12 characters."
        password.length > 1024 -> "Use a password of 1,024 characters or fewer."
        password.length < 12 -> "This password has ${password.length} character${if (password.length == 1) "" else "s"}. Use at least 12."
        else -> null
    }
}

sealed class BackendError : Exception() {
    data object NoWorkspace : BackendError()
    data object UnexpectedAnswer : BackendError()
}

/** True when Supabase refused the email and password together. */
fun isWrongCredentials(error: Throwable): Boolean = authErrorCode(error) == "invalid_credentials" ||
    error.message?.contains("invalid login credentials", ignoreCase = true) == true

/** True when the account exists but its email address has not been confirmed yet. */
fun isEmailNotConfirmed(error: Throwable): Boolean = authErrorCode(error) == "email_not_confirmed" ||
    error.message?.contains("email not confirmed", ignoreCase = true) == true

private fun authErrorCode(error: Throwable): String? = (error as? RestException)?.error?.lowercase()

/** The part of Supabase's public Auth settings the app reads. */
@Serializable
private data class AuthSettings(val external: Map<String, Boolean> = emptyMap())

// Column names as the database writes them.
@Serializable
private data class ProjectRow(
    val id: String,
    @SerialName("owner_id") val ownerId: String,
    val title: String,
    @SerialName("current_revision") val currentRevision: Int,
    @SerialName("lifecycle_version") val lifecycleVersion: Int = 0,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
private data class RevisionNameRow(
    @SerialName("project_id") val projectId: String,
    @SerialName("owner_id") val ownerId: String,
    val revision: Int,
    @SerialName("selected_name") val selectedName: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val description: String? = null,
)

/** What a brand's current revision adds to its row: the name people see, and the idea. */
private data class RevisionDetail(val name: String?, val idea: String?)
