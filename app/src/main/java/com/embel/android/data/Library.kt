package com.embel.android.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * One page of the Library as the web app's `GET /api/assets` returns it (`assetLibraryPageSchema`).
 * Only what the app shows is read; the rest of each record is left alone.
 */
data class LibraryPage(val items: List<LibraryItem>, val nextCursor: LibraryCursor?) {
    companion object {
        fun from(element: JsonElement): LibraryPage {
            val root = element.obj()
            return LibraryPage(
                items = root.array("items").map { LibraryItem.from(it.obj()) },
                nextCursor = (root["nextCursor"] as? JsonObject)?.let(LibraryCursor::from),
            )
        }
    }
}

/** The Library's two views, as the web app names them. */
enum class LibraryTab(val wire: String, val title: String) {
    /** Files chosen, liked or saved. */
    InYourBrands("my_selection", "In your brands"),
    /** Every file Embel has made. */
    EverythingMade("all_generations", "Everything made");

    companion object {
        fun fromWire(value: String?): LibraryTab? = entries.firstOrNull { it.wire == value }
    }
}

/** Where the next page starts. It is sent back exactly as it came, nulls included. */
data class LibraryCursor(
    val createdAt: String,
    val assetId: String,
    val tab: LibraryTab,
    val projectId: String?,
    val format: String?,
) {
    companion object {
        fun from(obj: JsonObject) = LibraryCursor(
            createdAt = obj.required("createdAt"),
            assetId = obj.required("assetId"),
            tab = LibraryTab.fromWire(obj.string("tab")) ?: throw WebApiError.UnexpectedAnswer,
            projectId = obj.string("projectId"),
            format = obj.string("format"),
        )
    }
}

/** A file in the Library with the brand it belongs to and the version to show. */
data class LibraryItem(
    val assetId: String,
    val kind: String,
    val createdAt: String,
    /** In use in its brand, as the web app's "Chosen" mark. */
    val chosen: Boolean,
    val projectId: String,
    val projectTitle: String,
    /** The chosen version, or the newest one; `null` when the file has no version to show. */
    val displayedVersion: AssetVersion?,
) {
    val id: String get() = assetId

    companion object {
        fun from(obj: JsonObject): LibraryItem {
            val asset = (obj["asset"] as? JsonObject) ?: throw WebApiError.UnexpectedAnswer
            val project = (obj["project"] as? JsonObject) ?: throw WebApiError.UnexpectedAnswer
            val usage = asset["usage"] as? JsonObject
            fun flag(name: String) = (usage?.get(name) as? JsonPrimitive)?.booleanOrNull == true
            return LibraryItem(
                assetId = asset.required("id"),
                kind = asset.required("kind"),
                createdAt = asset.required("createdAt"),
                chosen = flag("active") || flag("legacy"),
                projectId = project.required("id"),
                projectTitle = project.string("title") ?: "",
                displayedVersion = (obj["displayedVersion"] as? JsonObject)?.let(AssetVersion::from),
            )
        }
    }
}

/** One stored version of a file. The hash is the file's SHA-256, checked after every read. */
data class AssetVersion(
    val versionId: String,
    val contentHash: String,
    val createdAt: String,
    val mimeType: String,
    val format: String,
    val fileState: String,
) {
    private val mimeBase: String get() = mimeType.substringBefore(";").trim().lowercase()

    /** The file exists to be read (`canReadAssetFile` in the web app). */
    val canRead: Boolean get() = fileState == "unverified" || fileState == "verified"

    /** The file is a picture the app can draw (`canPreviewAsset`). */
    val canPreview: Boolean get() = canRead && mimeBase in raster

    /** What to ask the server for when reading the picture. */
    val previewMime: String get() = mimeBase

    val fileExtension: String
        get() = when (format) {
            "jpeg" -> "jpg"
            "other" -> "bin"
            else -> format
        }

    val formatName: String get() = if (format == "other") "Other file" else format.uppercase()

    companion object {
        private val raster = setOf("image/png", "image/jpeg", "image/webp")

        fun from(obj: JsonObject) = AssetVersion(
            versionId = obj.required("versionId"),
            contentHash = obj.required("contentHash"),
            createdAt = obj.required("createdAt"),
            mimeType = obj.required("mimeType"),
            format = obj.required("format"),
            fileState = obj.required("fileState"),
        )
    }
}

/** How the Library names and groups files, the same rules as the web app's `asset-labels.ts`. */
object LibraryLabels {
    private val labels = mapOf(
        "logo" to "Logo", "logo_concept" to "Logo concept", "logo_variant" to "Logo variation",
        "logo_vector" to "Vector logo", "logo_export" to "Logo files", "logo_direction" to "Direction board",
        "logo_identity_system" to "Direction board", "identity" to "Brand board", "identity_system" to "Brand board",
        "brand_board" to "Brand board", "palette" to "Color palette", "typography" to "Typography",
        "graphics" to "Brand graphics", "social" to "Social image", "social_image" to "Social image",
        "social_profile" to "Social profile image", "post_template" to "Post template", "banner" to "Banner",
    )

    /** A plain name for a stored kind: "logo_identity_system" reads "Direction board". */
    fun title(kind: String): String {
        val value = kind.trim()
        val key = value.lowercase()
        labels[key]?.let { return it }
        // Older records may already hold a written title, such as "Primary mark".
        val identifier = value.isNotEmpty() && value.all { it.isLowerCase() && it.code < 128 || it.isDigit() || it == '_' || it == '-' }
        if (!identifier) return value.ifEmpty { "Saved file" }
        // Unknown identifiers still read as words: "logo_mockup" becomes "Logo mockup".
        val words = key.split('_', '-').filter { it.isNotEmpty() }.joinToString(" ")
        return if (words.isEmpty()) "Saved file" else words.replaceFirstChar { it.uppercase() }
    }

    /** The Library's sections inside a brand, in the order of the journey. */
    enum class Section(val title: String, val step: String?) {
        LogoConcepts("Logo concepts", "Identity · Logo"),
        DirectionBoards("Direction boards", "Identity · Creative direction"),
        BrandImages("Brand images", "Assets · Brand images"),
        LogoFiles("Logo files", "Identity · Logo"),
        Other("Other files", null),
    }

    fun section(kind: String): Section = when (title(kind)) {
        "Logo concept", "Logo" -> Section.LogoConcepts
        "Direction board" -> Section.DirectionBoards
        "Brand board", "Social image", "Social profile image", "Post template", "Banner" -> Section.BrandImages
        "Logo variation", "Vector logo", "Logo files" -> Section.LogoFiles
        else -> Section.Other
    }
}

/** A file as the Library shows it: its record, its name and where it sits. */
data class LibraryEntry(
    val item: LibraryItem,
    val name: String,
    val brandName: String,
    val section: LibraryLabels.Section,
) {
    val id: String get() = item.id
}

/** A brand's files, in the journey's sections. */
data class LibraryBrand(
    val id: String,
    val name: String,
    val sections: List<Pair<LibraryLabels.Section, List<LibraryEntry>>>,
) {
    companion object {
        /**
         * Groups loaded rows by brand, keeping the list's own order (newest first). [numbered]
         * names each file by its place among that brand's files of the same kind, oldest first
         * ("Logo concept 3"); pass it only when every file is loaded, so the number is the real one.
         */
        fun group(items: List<LibraryItem>, numbered: Boolean, names: Map<String, String>): List<LibraryBrand> {
            val byBrand = LinkedHashMap<String, MutableList<LibraryEntry>>()
            for (item in items) {
                byBrand.getOrPut(item.projectId) { mutableListOf() } += LibraryEntry(
                    item = item,
                    name = LibraryLabels.title(item.kind),
                    brandName = names[item.projectId.lowercase()] ?: item.projectTitle,
                    section = LibraryLabels.section(item.kind),
                )
            }
            return byBrand.map { (key, list) ->
                val entries = list.toMutableList()
                if (numbered) {
                    entries.indices.groupBy { entries[it].name }.forEach { (name, indices) ->
                        if (indices.size > 1 || name == "Logo concept" || name == "Direction board") {
                            indices.sortedBy { entries[it].item.createdAt }.forEachIndexed { place, index ->
                                entries[index] = entries[index].copy(name = "$name ${place + 1}")
                            }
                        }
                    }
                }
                val sections = LibraryLabels.Section.entries
                    .map { section -> section to entries.filter { it.section == section } }
                    .filter { it.second.isNotEmpty() }
                LibraryBrand(id = key, name = entries.firstOrNull()?.brandName ?: "", sections = sections)
            }
        }
    }
}
