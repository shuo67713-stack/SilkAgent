package dev.silkagent.app.core.model

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Memory-safe loader for Android image and text/code file attachments.
 * Downscales images to <= 1280px JPEG before Base64 encoding to stay fast and low-RAM.
 */
object AttachmentLoader {
    private const val MAX_IMAGE_DIM = 1280
    private const val MAX_TEXT_BYTES = 48_000

    suspend fun loadFromUri(context: Context, uri: Uri, forceImage: Boolean = false): Result<ChatAttachment> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val mime = resolver.getType(uri) ?: if (forceImage) "image/jpeg" else "text/plain"
                val name = queryDisplayName(context, uri) ?: if (forceImage) "图片.jpg" else "附件.txt"
                val isImage = forceImage || mime.startsWith("image/")

                if (isImage) {
                    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("无法读取图片内容")
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: error("不支持的图片格式")
                    val scaled = downscaleIfNeeded(bitmap)
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    if (scaled !== bitmap) scaled.recycle()
                    bitmap.recycle()
                    val jpegBytes = out.toByteArray()
                    val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                    ChatAttachment(
                        id = "att_${UUID.randomUUID().toString().take(8)}",
                        name = name,
                        mimeType = "image/jpeg",
                        kind = AttachmentKind.IMAGE,
                        data = b64,
                        sizeBytes = jpegBytes.size.toLong(),
                    )
                } else {
                    val rawBytes = resolver.openInputStream(uri)?.use { stream ->
                        val buf = ByteArray(MAX_TEXT_BYTES)
                        val read = stream.read(buf)
                        if (read <= 0) ByteArray(0) else buf.copyOf(read)
                    } ?: error("无法读取文件内容")
                    val text = rawBytes.toString(Charsets.UTF_8)
                    ChatAttachment(
                        id = "att_${UUID.randomUUID().toString().take(8)}",
                        name = name,
                        mimeType = mime,
                        kind = AttachmentKind.TEXT_FILE,
                        data = text,
                        sizeBytes = rawBytes.size.toLong(),
                    )
                }
            }
        }

    private fun downscaleIfNeeded(src: Bitmap): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= MAX_IMAGE_DIM) return src
        val ratio = MAX_IMAGE_DIM.toFloat() / longest.toFloat()
        val w = (src.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (src.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }
}
