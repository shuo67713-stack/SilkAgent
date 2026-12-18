package dev.silkagent.app.core.model

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Memory-safe loader for Android image and text/code file attachments.
 * Downscales images to <= 1280px JPEG before Base64 encoding to stay fast and low-RAM.
 */
object AttachmentLoader {
    private const val MAX_IMAGE_DIM = 1280
    internal const val MAX_TEXT_BYTES = 48_000
    private val imageDecode = Mutex()

    internal fun sampleSize(width: Int, height: Int): Int {
        require(width > 0 && height > 0) { "不支持的图片格式" }
        var sample = 1
        // Preserve enough pixels for the final high-quality scale, but avoid decoding
        // a full camera frame. Also handle panoramas where one side is very short.
        while (max(width, height) / sample >= MAX_IMAGE_DIM * 2) sample *= 2
        return sample
    }

    internal fun readTextExcerpt(stream: InputStream): String {
        val bytes = ByteArray(MAX_TEXT_BYTES + 1)
        var size = 0
        while (size < bytes.size) {
            val n = stream.read(bytes, size, bytes.size - size)
            if (n == -1) break
            if (n == 0) {
                val byte = stream.read()
                if (byte == -1) break
                bytes[size++] = byte.toByte()
            } else size += n
        }
        if (size <= MAX_TEXT_BYTES) return String(bytes, 0, size, Charsets.UTF_8)
        // endOfInput=false leaves a partial UTF-8 sequence unconsumed at the limit.
        val chars = CharBuffer.allocate(MAX_TEXT_BYTES)
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPLACE)
            .decode(ByteBuffer.wrap(bytes, 0, MAX_TEXT_BYTES), chars, false)
        chars.flip()
        return "$chars\n[文件超过 48 KB，仅附加开头部分]"
    }

    suspend fun loadFromUri(context: Context, uri: Uri, forceImage: Boolean = false): Result<ChatAttachment> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val mime = resolver.getType(uri) ?: if (forceImage) "image/jpeg" else "text/plain"
                val name = queryDisplayName(context, uri) ?: if (forceImage) "图片.jpg" else "附件.txt"
                val isImage = forceImage || mime.startsWith("image/")

                if (isImage) imageDecode.withLock {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                    options.inSampleSize = sampleSize(options.outWidth, options.outHeight)
                    options.inJustDecodeBounds = false
                    ensureActive()
                    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                        ?: error("无法解码图片")
                    val out = ByteArrayOutputStream()
                    try {
                        ensureActive()
                        val scaled = downscaleIfNeeded(bitmap)
                        try {
                            check(scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)) { "图片压缩失败" }
                        } finally {
                            if (scaled !== bitmap) scaled.recycle()
                        }
                    } finally {
                        bitmap.recycle()
                    }
                    ensureActive()
                    val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    ChatAttachment(
                        id = "att_${UUID.randomUUID().toString().take(8)}",
                        name = name,
                        mimeType = "image/jpeg",
                        kind = AttachmentKind.IMAGE,
                        data = b64,
                        sizeBytes = out.size().toLong(),
                    )
                } else {
                    val text = resolver.openInputStream(uri)?.use { readTextExcerpt(it) }
                        ?: error("无法读取文件内容")
                    ChatAttachment(
                        id = "att_${UUID.randomUUID().toString().take(8)}",
                        name = name,
                        mimeType = mime,
                        kind = AttachmentKind.TEXT_FILE,
                        data = text,
                        sizeBytes = text.toByteArray().size.toLong(),
                    )
                }
            }.onFailure { if (it is CancellationException) throw it }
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
