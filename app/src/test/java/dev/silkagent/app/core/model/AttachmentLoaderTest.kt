package dev.silkagent.app.core.model

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentLoaderTest {
    @Test fun shortReadsAreNotTreatedAsEof() {
        val text = "你好！\nexample".repeat(100)
        val stream = object : ByteArrayInputStream(text.toByteArray()) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(len, 2))
        }
        assertEquals(text, AttachmentLoader.readTextExcerpt(stream))
    }

    @Test fun exactLimitIsRetainedButTruncationDoesNotSplitUtf8() {
        val prefix = "x".repeat(AttachmentLoader.MAX_TEXT_BYTES - 1)
        assertEquals(prefix + "!", AttachmentLoader.readTextExcerpt((prefix + "!").byteInputStream()))
        val stream = (prefix + "语" + "x".repeat(80_000)).byteInputStream()
        val result = AttachmentLoader.readTextExcerpt(stream)
        assertTrue(result.startsWith(prefix))
        assertFalse(result.contains('\uFFFD'))
        assertTrue(result.contains("仅附加"))
        assertTrue(stream.available() >= 80_000)
    }

    @Test fun panoramaAndPortraitUseTheLongEdgeForSampling() {
        assertEquals(1, AttachmentLoader.sampleSize(1280, 720))
        assertEquals(4, AttachmentLoader.sampleSize(6000, 200))
        assertEquals(8, AttachmentLoader.sampleSize(100, 12000))
        assertEquals(2, AttachmentLoader.sampleSize(2560, 2560))
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidImageBoundsAbortBeforeAllocation() {
        AttachmentLoader.sampleSize(0, -1)
    }
}
