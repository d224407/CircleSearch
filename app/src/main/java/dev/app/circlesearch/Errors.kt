package dev.app.circlesearch

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class LensException(val code: Int) : Exception("Lens returned $code")

class Failure(val message: String, val action: String = "Retry", val retry: () -> Unit)

fun httpMessage(code: Int) = if (code == 429) "Too many requests" else "Server error $code"

fun errorMessage(error: Throwable) = when (error) {
    is UnknownHostException, is ConnectException -> "No internet connection"
    is SocketTimeoutException -> "Connection timed out"
    is LensException -> httpMessage(error.code)
    else -> "Image search failed"
}
