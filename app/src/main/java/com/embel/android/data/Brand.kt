package com.embel.android.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/** A brand (a "project" in the database and on the web app's Projects page). */
data class Brand(
    val id: String,
    /**
     * The name people see: the name given with Rename, else the chosen brand name, else the saved
     * project title. The same rule as the web app's project list.
     */
    val name: String,
    /** What the person said they are building (the saved brief), so unnamed brands can be told apart. */
    val idea: String?,
    val createdAt: Instant?,
    /** Where this brand sits in the list, for reading the page after it. */
    val cursor: BrandCursor,
    /** The saved revision and lifecycle version the list read, which tie a delete to exactly this brand. */
    val revision: Int = 1,
    val lifecycleVersion: Int = 0,
)

/** The position of a brand in the newest-first list: the stored `created_at` text and the id. */
data class BrandCursor(val createdAt: String, val id: String)

data class BrandPage(
    val brands: List<Brand>,
    /** `null` when there are no more brands to read. */
    val next: BrandCursor?,
)

/** A workspace the signed-in person belongs to (`public.list_my_workspaces`). */
@Serializable
data class Workspace(
    val id: String,
    val name: String,
    val role: String,
)

/** What a workspace has left to spend this month (`public.get_credit_summary`). */
@Serializable
data class CreditSummary(
    @SerialName("planId") val planId: String,
    val balance: Int,
) {
    /** The plan's name as the web app shows it. */
    val planName: String get() = planId.replaceFirstChar { it.uppercase() }

    /** "120 credits left this month". */
    val creditsLine: String get() = if (balance == 1) "1 credit left this month" else "$balance credits left this month"
}

object Timestamps {
    /** Reads a Postgres `timestamptz` as PostgREST writes it, with or without fractional seconds. */
    fun parse(text: String?): Instant? {
        if (text.isNullOrBlank()) return null
        return try {
            OffsetDateTime.parse(text).toInstant()
        } catch (_: DateTimeParseException) {
            try {
                Instant.parse(text)
            } catch (_: DateTimeParseException) {
                null
            }
        }
    }

    /**
     * The same instant written so it is safe inside a request address: a "+" there is read as a
     * space, so "+00:00" becomes "Z". PostgREST answers in UTC.
     */
    fun filterValue(text: String): String =
        if (text.endsWith("+00:00")) text.dropLast(6) + "Z" else text
}
