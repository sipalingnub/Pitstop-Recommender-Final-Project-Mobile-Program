package com.example.pitstoprecommender.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException

/** Typed failures shown to the user with actionable messages. */
sealed class AppError(val userMessage: String) {
    data object NoInternet : AppError("No Internet connection. Check your network and try again.")
    data object ServerUnreachable : AppError("Couldn't connect to the server. If you use the local backend, make sure it is running.")
    data object Timeout : AppError("The server took too long to respond. Please try again.")
    data object RateLimited : AppError("The public service is busy (rate limit). Wait a moment and retry.")
    data object NoRoute : AppError("No route could be found between these locations for the selected travel mode.")
    data object InvalidCoordinates : AppError("One of the locations has invalid coordinates.")
    data object InvalidResponse : AppError("The service returned an unexpected response.")
    data object SecureConnection : AppError("Secure connection to the service failed. Check the device date/time, or update Android's certificates.")
    data object NotConfigured : AppError("This service is not configured.")
    data class Http(val code: Int) : AppError("Service error (HTTP $code). Please try again later.")
    data class Other(val detail: String) : AppError(detail)
}

class AppException(val error: AppError) : Exception(error.userMessage)

sealed interface AppResult<out T> {
    data class Ok<T>(val value: T) : AppResult<T>
    data class Err(val error: AppError) : AppResult<Nothing>
}

inline fun <T, R> AppResult<T>.map(f: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Ok -> AppResult.Ok(f(value))
    is AppResult.Err -> this
}

fun <T> AppResult<T>.getOrNull(): T? = (this as? AppResult.Ok)?.value

fun Throwable.toAppError(): AppError = when (this) {
    is AppException -> error
    is UnknownHostException -> AppError.NoInternet
    is java.net.ConnectException -> AppError.ServerUnreachable // e.g. backend not started: connection refused
    is InterruptedIOException -> AppError.Timeout // includes SocketTimeoutException
    is HttpException -> when (code()) {
        429 -> AppError.RateLimited
        504 -> AppError.Timeout
        else -> AppError.Http(code())
    }
    is javax.net.ssl.SSLException -> AppError.SecureConnection
    is SerializationException, is IllegalArgumentException -> AppError.InvalidResponse
    is IOException -> AppError.NoInternet
    else -> AppError.Other(message ?: "Unexpected error")
}

/** Runs [block], converting exceptions to [AppResult.Err]. Cancellation is rethrown. */
suspend fun <T> safeCall(block: suspend () -> T): AppResult<T> = try {
    AppResult.Ok(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    AppResult.Err(e.toAppError())
}
