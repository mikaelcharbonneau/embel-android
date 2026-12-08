package com.embel.android.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * A picture from the Library waiting in a prompt or reply box. Sending uploads it as an ordinary
 * attached file, the same upload the web app uses for a file from the device, so the server's
 * checks and limits apply unchanged (docs/home-prompt-inputs.md in the web app's repository).
 */
class AttachedPicture(
    /** The Library file it came from, so one picture is not added twice. */
    val assetId: String,
    val name: String,
    val mimeType: String,
    val data: ByteArray,
    val contentHash: String,
) {
    val id: UUID = UUID.randomUUID()
    /** Kept for retries: the same key returns the first upload, never a second file. */
    val requestKey: UUID = UUID.randomUUID()

    companion object {
        /**
         * Makes a Library picture into a file the upload accepts. A PNG or JPEG within the size
         * limit is passed on untouched; a WebP is redrawn as PNG, and a picture over the limit as
         * JPEG (on white, since JPEG has no transparency). [taken] holds the names already in the
         * box: a clash gets " 2", " 3"… before the extension.
         */
        fun make(entry: LibraryEntry, data: ByteArray, mimeType: String, taken: Set<String> = emptySet()): AttachedPicture {
            var bytes = data
            var mime = mimeType
            val accepted = mime == "image/png" || mime == "image/jpeg"
            if (!accepted || bytes.size > AttachmentLimits.MAX_FILE_BYTES) {
                val image = BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw AttachmentTooLarge()
                val png = if (!accepted) encode(image, Bitmap.CompressFormat.PNG, 100) else null
                if (png != null && png.size <= AttachmentLimits.MAX_FILE_BYTES) {
                    bytes = png
                    mime = "image/png"
                } else {
                    val jpeg = encode(onWhite(image), Bitmap.CompressFormat.JPEG, 90)
                    if (jpeg.size > AttachmentLimits.MAX_FILE_BYTES) throw AttachmentTooLarge()
                    bytes = jpeg
                    mime = "image/jpeg"
                }
            }
            if (bytes.isEmpty()) throw AttachmentTooLarge()
            return AttachedPicture(
                assetId = entry.item.id,
                name = uniqueName(fileName(entry.brandName, entry.name, mime), taken),
                mimeType = mime,
                data = bytes,
                contentHash = sha256(bytes),
            )
        }

        /** "Kestrel Logo concept 3.png": the brand and the Library's own name for the picture. */
        fun fileName(brand: String, name: String, mimeType: String): String {
            val words = "$brand $name"
                .map { if (it in "\\/:*?\"<>|" || it.isISOControl()) ' ' else it }
                .joinToString("")
                .split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
                .take(240)
            return "${words.ifEmpty { "Library image" }}.${if (mimeType == "image/jpeg") "jpg" else "png"}"
        }

        fun uniqueName(name: String, taken: Set<String>): String {
            val dot = name.lastIndexOf('.')
            if (name !in taken || dot < 0) return name
            val base = name.substring(0, dot)
            val ext = name.substring(dot)
            var number = 2
            while ("$base $number$ext" in taken) number++
            return "$base $number$ext"
        }

        private fun encode(image: Bitmap, format: Bitmap.CompressFormat, quality: Int): ByteArray =
            ByteArrayOutputStream().use { out ->
                image.compress(format, quality, out)
                out.toByteArray()
            }

        private fun onWhite(image: Bitmap): Bitmap {
            val result = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
            Canvas(result).apply {
                drawColor(Color.WHITE)
                drawBitmap(image, 0f, 0f, null)
            }
            return result
        }
    }
}

/** The picture cannot be made into a PNG or JPEG within the size limit. */
class AttachmentTooLarge : Exception()

/** What a brand's files may hold, as the web app's attachment policy states it. */
object AttachmentLimits {
    const val MAX_FILES = 5
    const val MAX_FILE_BYTES = 10_485_760

    /** How many more pictures fit in a box that already holds [held]. */
    fun room(held: List<AttachedPicture>): Int = maxOf(0, MAX_FILES - held.size)
}
