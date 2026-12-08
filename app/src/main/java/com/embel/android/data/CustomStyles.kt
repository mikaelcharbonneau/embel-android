package com.embel.android.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.net.URI

/**
 * Custom styles: a moodboard of pictures that Embel reads into a rule sheet (Logo, Type, Colour,
 * Layout, Imagery, each rule MUST, SHOULD or NEVER), a palette and one style prompt. The shapes
 * match `src/domain/custom-styles.ts` in the web app and the iPhone app's CustomStyles.swift, and
 * the requests are the routes the website's Styles page uses, so a style made here shows on the
 * website and on iPhone, and the other way round.
 */
object StyleLimits {
    const val MIN_IMAGES_TO_BUILD = 3
    const val MAX_IMAGES = 30
    const val NAME_MAX_LENGTH = 60
    const val NOTE_MAX_LENGTH = 500
    const val RULE_MAX_LENGTH = 200
    const val RULES_PER_HEADING_MAX = 8
    const val UPLOAD_MAX_BYTES = 10_485_760
}

@Serializable
enum class StyleRuleHeading(val title: String) {
    @SerialName("logo") Logo("Logo"),
    @SerialName("type") Type("Type"),
    @SerialName("colour") Colour("Colour"),
    @SerialName("layout") Layout("Layout"),
    @SerialName("imagery") Imagery("Imagery");

    val wire: String get() = name.lowercase()
}

/** MUST = what makes the style; SHOULD = typical, can be dropped; NEVER = what breaks it. */
@Serializable
enum class StyleRuleLevel {
    @SerialName("must") Must,
    @SerialName("should") Should,
    @SerialName("never") Never;

    val label: String get() = name.uppercase()
    val wire: String get() = name.lowercase()

    /** The next level when the label is pressed. */
    val next: StyleRuleLevel
        get() = when (this) {
            Must -> Should
            Should -> Never
            Never -> Must
        }
}

@Serializable
data class StyleRule(
    val id: String,
    val heading: StyleRuleHeading,
    val level: StyleRuleLevel,
    val text: String,
    /** True when the rule was guessed, such as a Logo rule read from photos with no logo in them. */
    val inferred: Boolean = false,
)

@Serializable
data class StylePaletteColour(val hex: String, val name: String? = null)

@Serializable
enum class StyleStatus {
    @SerialName("draft") Draft,
    @SerialName("saved") Saved;

    val wire: String get() = name.lowercase()
}

/** One card on the Styles page. */
@Serializable
data class CustomStyleSummary(
    val id: String,
    val name: String,
    val description: String? = null,
    val status: StyleStatus,
    val palette: List<StylePaletteColour> = emptyList(),
    /** An Unsplash address, or the private same-origin route of a stored picture. */
    val coverUrl: String? = null,
    val updatedAt: String = "",
)

@Serializable
data class CustomStyle(
    val id: String,
    val name: String,
    val description: String? = null,
    val status: StyleStatus,
    val palette: List<StylePaletteColour> = emptyList(),
    val rules: List<StyleRule> = emptyList(),
    val stylePrompt: String? = null,
    val boardNote: String? = null,
    val coverItemId: String? = null,
    val revision: Int,
)

/**
 * One Unsplash photo from a search. The token is signed by Embel's server; adding a photo to a
 * board needs it, so a board can't be given an arbitrary address.
 */
@Serializable
data class StockPhoto(
    val id: String,
    val imageUrl: String,
    val thumbUrl: String,
    val width: Int,
    val height: Int,
    val colour: String? = null,
    val alt: String? = null,
    val photographerName: String,
    val photographerUrl: String,
    val photoUrl: String,
    val token: String? = null,
) {
    /** What the photo shows, or who took it when Unsplash has no description. */
    val label: String
        get() {
            val text = alt?.trim().orEmpty()
            return if (text.isEmpty()) "Photo by $photographerName" else text.replaceFirstChar { it.uppercase() }
        }

    companion object {
        /** Unsplash asks for its referral parameters on every link back to it. */
        fun withUtm(url: String): String = try {
            val uri = URI(url)
            val kept = uri.rawQuery.orEmpty().split("&")
                .filter { it.isNotEmpty() && !it.startsWith("utm_source=") && !it.startsWith("utm_medium=") }
            val query = (kept + listOf("utm_source=embel", "utm_medium=referral")).joinToString("&")
            URI(uri.scheme, uri.rawAuthority, uri.rawPath, null, null).toString() + "?" + query
        } catch (_: Exception) {
            url
        }

        val unsplashHome: String get() = withUtm("https://unsplash.com/")
    }
}

@Serializable
data class StockSearchResult(val photos: List<StockPhoto>, val page: Int = 1, val totalPages: Int = 0)

/** A picture on a board, as the server sends it. */
@Serializable
data class StyleBoardItem(
    val id: String,
    val source: Source,
    val x: Int,
    val y: Int,
    val w: Int,
    val z: Int,
    val note: String? = null,
    val addedAt: String = "",
    /** The Unsplash address, or the private route of a stored picture (read with the person's login). */
    val previewUrl: String? = null,
) {
    @Serializable
    data class Source(
        /** "stock" (an Unsplash photo, not copied) or "file" (a stored Library picture or upload). */
        val kind: String,
        val photo: StockPhoto? = null,
        val origin: String? = null,
        val name: String? = null,
        val width: Int? = null,
        val height: Int? = null,
    )

    val pictureWidth: Int get() = source.photo?.width ?: source.width ?: 1
    val pictureHeight: Int get() = source.photo?.height ?: source.height ?: 1
    /** Height over width. */
    val aspect: Float get() = maxOf(1, pictureHeight).toFloat() / maxOf(1, pictureWidth).toFloat()
    val label: String get() = source.photo?.label ?: source.name ?: "Picture"
}

/** A style with its board, as the Create a custom style screen opens it. */
@Serializable
data class CustomStyleDetail(val style: CustomStyle, val board: List<StyleBoardItem> = emptyList())

/** What one autosave changes. Fields left null are not sent and stay as they are. */
data class StyleChanges(
    /** The revision the screen last saw; null saves over whatever is there (a rename from the card). */
    val expectedRevision: Int?,
    val style: Fields? = null,
    val upsertItems: List<Item> = emptyList(),
    val removeItemIds: List<String> = emptyList(),
) {
    data class Fields(
        val name: String? = null,
        val status: StyleStatus? = null,
        val palette: List<StylePaletteColour>? = null,
        val rules: List<StyleRule>? = null,
        /** Empty text clears it, as null does. */
        val stylePrompt: String? = null,
        val boardNote: String? = null,
    )

    data class Item(val id: String, val x: Int, val y: Int, val w: Int, val z: Int, /** Empty text clears the note. */ val note: String)

    val isEmpty: Boolean get() = style == null && upsertItems.isEmpty() && removeItemIds.isEmpty()

    fun toJson(): JsonObject = buildJsonObject {
        // Always present: null means "no check".
        put("expectedRevision", expectedRevision?.let(::JsonPrimitive) ?: JsonNull)
        style?.let { fields ->
            putJsonObject("style") {
                fields.name?.let { put("name", it) }
                fields.status?.let { put("status", it.wire) }
                fields.palette?.let { palette ->
                    putJsonArray("palette") {
                        palette.forEach { colour ->
                            addJsonObject {
                                put("hex", colour.hex)
                                // The server wants the key even when there is no name.
                                put("name", colour.name?.let(::JsonPrimitive) ?: JsonNull)
                            }
                        }
                    }
                }
                fields.rules?.let { rules ->
                    putJsonArray("rules") {
                        rules.forEach { rule ->
                            addJsonObject {
                                put("id", rule.id)
                                put("heading", rule.heading.wire)
                                put("level", rule.level.wire)
                                put("text", rule.text)
                                put("inferred", rule.inferred)
                            }
                        }
                    }
                }
                fields.stylePrompt?.let { put("stylePrompt", it) }
                fields.boardNote?.let { put("boardNote", it) }
            }
        }
        if (upsertItems.isNotEmpty()) {
            putJsonArray("upsertItems") {
                upsertItems.forEach { item ->
                    addJsonObject {
                        put("id", item.id)
                        put("x", item.x)
                        put("y", item.y)
                        put("w", item.w)
                        put("z", item.z)
                        put("note", item.note)
                    }
                }
            }
        }
        if (removeItemIds.isNotEmpty()) putJsonArray("removeItemIds") { removeItemIds.forEach { add(it) } }
    }
}

/** Where a new picture lands on the board, in board points. */
data class StylePlacement(val x: Int, val y: Int, val w: Int, val z: Int)
