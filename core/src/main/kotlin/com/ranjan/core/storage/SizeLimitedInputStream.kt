package com.ranjan.core.storage

import com.ranjan.core.exception.PayloadTooLargeException
import java.io.FilterInputStream
import java.io.InputStream

/** Wraps an [InputStream] and aborts with [PayloadTooLargeException] if [maxBytes] is exceeded. */
class SizeLimitedInputStream(
    delegate: InputStream,
    private val maxBytes: Long,
    private val errorMessage: String
) : FilterInputStream(delegate) {

    private var bytesRead = 0L

    override fun read(): Int {
        val value = super.read()
        if (value != -1) {
            recordRead(1)
        }
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = super.read(b, off, len)
        if (count > 0) {
            recordRead(count.toLong())
        }
        return count
    }

    private fun recordRead(delta: Long) {
        bytesRead += delta
        if (bytesRead > maxBytes) {
            throw PayloadTooLargeException(errorMessage)
        }
    }
}
