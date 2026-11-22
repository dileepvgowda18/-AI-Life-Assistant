package com.ailifeassistant.app.network

import com.google.gson.annotations.SerializedName

data class ChatRequest(
    @SerializedName("message")
    val message: String
)

data class ChatResponse(
    @SerializedName("response")
    val response: String?
)

data class ChatErrorResponse(
    @SerializedName("error")
    val error: String?
)
