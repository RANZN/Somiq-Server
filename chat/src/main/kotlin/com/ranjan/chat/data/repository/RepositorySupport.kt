package com.ranjan.chat.data.repository

import kotlinx.coroutines.CancellationException

internal inline fun <T> runSafely(block: () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
