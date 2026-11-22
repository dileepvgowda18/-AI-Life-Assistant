package com.ailifeassistant.app.network

import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

sealed interface ChatResult {
    data class Success(val response: String) : ChatResult
    data class Failure(val message: String) : ChatResult
}

class BackendRepository(
    private val api: BackendApi = NetworkModule.createApi()
) {
    suspend fun sendMessage(message: String): ChatResult = withContext(Dispatchers.IO) {
        val trimmedMessage = message.trim()
        if (trimmedMessage.isBlank()) {
            return@withContext ChatResult.Failure("Please enter a message.")
        }

        try {
            val response = api.chat(ChatRequest(trimmedMessage))
            if (response.isSuccessful) {
                val answer = response.body()?.response?.trim()
                if (answer.isNullOrBlank()) {
                    ChatResult.Failure("The server returned an empty response.")
                } else {
                    ChatResult.Success(answer)
                }
            } else {
                val errorBody = response.errorBody()?.string()
                val backendMessage = errorBody
                    ?.takeIf { it.isNotBlank() }
                    ?.let {
                        runCatching {
                            Gson().fromJson(it, ChatErrorResponse::class.java)?.error
                        }.getOrNull()
                    }
                    ?.takeIf { it.isNotBlank() }

                val friendlyMessage = when (response.code()) {
                    429 -> "The AI service is busy or has reached a usage limit."
                    in 500..599 -> "The AI service is temporarily unavailable."
                    404 -> "The chat backend was not found. Check the backend URL."
                    else -> backendMessage ?: "The server could not complete the request."
                }
                ChatResult.Failure(friendlyMessage)
            }
        } catch (_: SocketTimeoutException) {
            ChatResult.Failure("The request timed out. Please try again.")
        } catch (_: UnknownHostException) {
            ChatResult.Failure("Cannot reach the backend. Check its URL and Wi-Fi connection.")
        } catch (_: HttpException) {
            ChatResult.Failure("The backend returned an invalid response.")
        } catch (_: IOException) {
            ChatResult.Failure("Network error. Check that the backend is running.")
        } catch (_: Exception) {
            ChatResult.Failure("Unable to connect to the AI service.")
        }
    }
}
