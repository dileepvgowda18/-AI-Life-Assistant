package com.ailifeassistant.app.network

import com.ailifeassistant.app.BuildConfig
import com.google.gson.Gson
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object BackendConfig {
    const val EMULATOR_BASE_URL = "http://10.0.2.2:5000/"

    fun baseUrl(): String {
        val physicalUrl = BuildConfig.PHYSICAL_BACKEND_URL.trim()
        return if (physicalUrl.isNotBlank()) {
            if (physicalUrl.endsWith("/")) physicalUrl else "$physicalUrl/"
        } else {
            EMULATOR_BASE_URL
        }
    }
}

object NetworkModule {
    fun createApi(): BackendApi {
        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(BackendConfig.baseUrl())
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(BackendApi::class.java)
    }
}
