package com.ranjan.core.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileFormatDetectorTest {

    @Test
    fun `test small and edge case byte arrays do not throw exceptions`() {
        assertEquals("jpg", FileFormatDetector.detectExtension(byteArrayOf()))
        assertEquals("jpg", FileFormatDetector.detectExtension(byteArrayOf(1, 2, 3)))
        assertEquals("jpg", FileFormatDetector.detectExtension(ByteArray(8)))
        assertEquals("jpg", FileFormatDetector.detectExtension(ByteArray(9)))
        assertEquals("jpg", FileFormatDetector.detectExtension(ByteArray(11)))
        assertNull(FileFormatDetector.detectExtensionOrNull(ByteArray(11)))
    }

    @Test
    fun `test PNG detection`() {
        val pngHeader = byteArrayOf(
            0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte(),
            0x0D.toByte(), 0x0A.toByte(), 0x1A.toByte(), 0x0A.toByte(), 0x00.toByte()
        )
        assertEquals("png", FileFormatDetector.detectExtension(pngHeader))
    }

    @Test
    fun `test JPEG detection`() {
        val jpegHeader = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
            0x00.toByte(), 0x10.toByte(), 0x4A.toByte(), 0x46.toByte(), 0x49.toByte()
        )
        assertEquals("jpg", FileFormatDetector.detectExtension(jpegHeader))
    }

    @Test
    fun `test GIF detection`() {
        val gifHeader = "GIF89a".toByteArray(Charsets.US_ASCII) + ByteArray(5)
        assertEquals("gif", FileFormatDetector.detectExtension(gifHeader))
    }

    @Test
    fun `test WebP detection`() {
        val webpBytes = ByteArray(14)
        webpBytes[0] = 'R'.code.toByte()
        webpBytes[1] = 'I'.code.toByte()
        webpBytes[2] = 'F'.code.toByte()
        webpBytes[3] = 'F'.code.toByte()
        webpBytes[8] = 'W'.code.toByte()
        webpBytes[9] = 'E'.code.toByte()
        webpBytes[10] = 'B'.code.toByte()
        webpBytes[11] = 'P'.code.toByte()
        assertEquals("webp", FileFormatDetector.detectExtension(webpBytes))
    }

    @Test
    fun `test MP4 detection`() {
        val mp4Bytes = ByteArray(16)
        val ftyp = "ftyp".toByteArray(Charsets.US_ASCII)
        System.arraycopy(ftyp, 0, mp4Bytes, 4, 4)
        assertEquals("mp4", FileFormatDetector.detectExtension(mp4Bytes))
    }

    @Test
    fun `test audio and video format detection`() {
        val wavBytes = "RIFF\u0000\u0000\u0000\u0000WAVE".toByteArray(Charsets.US_ASCII)
        assertEquals("wav", FileFormatDetector.detectExtension(wavBytes))

        val mp3Bytes = "ID3\u0003\u0000\u0000\u0000\u0000\u0000\u0000".toByteArray(Charsets.US_ASCII)
        assertEquals("mp3", FileFormatDetector.detectExtension(mp3Bytes))

        val oggBytes = "OggS\u0000\u0002\u0000\u0000\u0000\u0000".toByteArray(Charsets.US_ASCII)
        assertEquals("ogg", FileFormatDetector.detectExtension(oggBytes))

        val movBytes = ByteArray(16)
        System.arraycopy("ftypqt  ".toByteArray(Charsets.US_ASCII), 0, movBytes, 4, 8)
        assertEquals("mov", FileFormatDetector.detectExtension(movBytes))

        val webmBytes = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0, 0, 0, 0, 0, 0)
        assertEquals("webm", FileFormatDetector.detectExtension(webmBytes))

        assertEquals("audio/mpeg", MimeTypeResolver.resolveContentType("mp3"))
        assertEquals("audio/mp4", MimeTypeResolver.resolveContentType("m4a"))
        assertEquals("video/mp4", MimeTypeResolver.resolveContentType("mp4"))
        assertEquals("video/quicktime", MimeTypeResolver.resolveContentType("mov"))
    }
}
