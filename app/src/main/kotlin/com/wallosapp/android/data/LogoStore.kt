package com.wallosapp.android.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.wallosapp.core.BACKUP_MAX_IMAGE_BYTES
import com.wallosapp.core.BackupException
import com.wallosapp.core.LogoImage
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_SIDE = 512
private const val MAX_PIXELS = 4_000_000L
private const val MAX_INPUT_BYTES = 15 * 1024 * 1024

/** Logo images in the app's private storage, re-encoded so nothing arrives on disk as it was sent. */
class LogoStore(context: Context) {
    private val directory = File(context.filesDir, "logos")

    fun file(name: String) = File(directory, File(name).name)

    /**
     * Returns the new file's name, or null when the bytes are not a usable picture.
     * [keepAs] is the name a server knows the picture by. [trim] cuts off empty
     * edges, and [removeBackground] first clears the background.
     */
    fun save(bytes: ByteArray, keepAs: String? = null, trim: Boolean = false, removeBackground: Boolean = false): String? {
        if (bytes.size > MAX_INPUT_BYTES) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // Large photos are sampled down while decoding.
        var sample = 1
        while (bounds.outWidth.toLong() * bounds.outHeight / (sample * sample) > MAX_PIXELS) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scale = minOf(1f, MAX_SIDE.toFloat() / max(decoded.width, decoded.height))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded, max(1, (decoded.width * scale).roundToInt()), max(1, (decoded.height * scale).roundToInt()), true,
            )
        } else {
            decoded
        }
        var picture = scaled
        if (trim || removeBackground) {
            var image = scaled.toLogoImage()
            if (removeBackground) image = image.withoutBackground()
            picture = image.cropped().toBitmap()
        }
        return write(picture, keepAs ?: "${UUID.randomUUID()}.png")
    }

    /**
     * For a logo with black or white ink, a copy that reads in the other theme: the
     * ink's colour and the copy's file name. Null for other logos, and with
     * [cutOutOnly] for pictures that have a background of their own.
     */
    fun themedVariant(name: String, cutOutOnly: Boolean = false): Pair<String, String>? {
        val image = BitmapFactory.decodeFile(file(name).path)?.toLogoImage() ?: return null
        // A background would be taken for ink, and recoloured with it.
        if (cutOutOnly && image.pixels.first() ushr 24 != 0) return null
        val color = image.textColor() ?: return null
        return color to write(image.themedVariant().toBitmap(), "${UUID.randomUUID()}.png")
    }

    /** Whether a logo is still one that gets a second version. */
    fun hasInk(name: String): Boolean = BitmapFactory.decodeFile(file(name).path)?.toLogoImage()?.textColor() != null

    private fun write(bitmap: Bitmap, name: String): String {
        directory.mkdirs()
        file(name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return name
    }

    private fun Bitmap.toLogoImage(): LogoImage {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        return LogoImage(width, height, pixels)
    }

    private fun LogoImage.toBitmap(): Bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)

    /** For importing a backup, with the server's limits. */
    fun saveBase64(data: String): String {
        val bytes = runCatching { Base64.decode(data, Base64.DEFAULT) }.getOrNull()
        return bytes?.takeIf { it.size <= BACKUP_MAX_IMAGE_BYTES }?.let { save(it) }
            ?: throw BackupException("An embedded image is not a supported picture or is too large.")
    }

    fun base64(name: String): String? = file(name)
        .takeIf { it.isFile && it.length() <= BACKUP_MAX_IMAGE_BYTES }
        ?.let { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }

    /** Every stored picture, for starting over. */
    fun clear() {
        directory.deleteRecursively()
    }

    /**
     * Removes files nothing refers to any more. Recent ones stay: one just picked
     * in the form is not referred to until it is saved.
     */
    fun prune(used: Set<String>) {
        val before = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        directory.listFiles()?.filter { it.name !in used && it.lastModified() < before }?.forEach { it.delete() }
    }
}
