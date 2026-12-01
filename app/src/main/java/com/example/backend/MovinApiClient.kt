package com.example.backend

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * HTTP client for Movin-main's Flask `server.py` running on `http://127.0.0.1:<httpPort>` (default 8080).
 */
class MovinApiClient(
    private val portProvider: () -> Int,
    private val tokenProvider: () -> String,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun baseUrl(): String = "http://127.0.0.1:${portProvider()}"

    private fun normalizeServiceId(serviceId: String): String = when (serviceId.lowercase()) {
        "openssh", "sshd", "ssh" -> "ssh"
        "jellyfin" -> "jellyfin"
        "copyparty" -> "copyparty"
        else -> serviceId.lowercase()
    }

    private fun Request.Builder.withAuth(): Request.Builder {
        val token = tokenProvider()
        if (token.isNotEmpty()) {
            header("X-Movin-Token", token)
        }
        return this
    }

    suspend fun getStatus(): Result<StatusResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl()}/api/status")
                .withAuth()
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty()
                json.decodeFromString<StatusResponse>(body)
            }
        }
    }

    /**
     * Calls `POST /api/service/<id>/toggle` (`jellyfin`, `copyparty`, or `ssh`)
     * with JSON body `{"enabled": true}` or `{"enabled": false}`.
     */
    suspend fun toggleService(serviceId: String, enabled: Boolean): Result<ActionResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val targetId = normalizeServiceId(serviceId)
                val payload = json.encodeToString(
                    ToggleServiceRequest.serializer(),
                    ToggleServiceRequest(enabled = enabled),
                )
                val req = Request.Builder()
                    .url("${baseUrl()}/api/service/$targetId/toggle")
                    .withAuth()
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (body.isNotEmpty()) {
                        runCatching { json.decodeFromString<ActionResponse>(body) }.getOrElse {
                            ActionResponse(
                                ok = resp.isSuccessful,
                                service = targetId,
                                enabled = enabled,
                                status = if (enabled) "running" else "stopped",
                                error = if (resp.isSuccessful) null else "HTTP ${resp.code}",
                            )
                        }
                    } else {
                        ActionResponse(
                            ok = resp.isSuccessful,
                            service = targetId,
                            enabled = enabled,
                            status = if (enabled) "running" else "stopped",
                            error = if (resp.isSuccessful) null else "HTTP ${resp.code}",
                        )
                    }
                }
            }
        }

    /**
     * Maps start/stop/restart actions to Movin-main's `POST /api/service/<id>/toggle` endpoint.
     */
    suspend fun controlService(serviceId: String, action: String): Result<ActionResponse> {
        val targetId = normalizeServiceId(serviceId)
        return when (action.lowercase()) {
            "start" -> toggleService(targetId, enabled = true)
            "stop" -> toggleService(targetId, enabled = false)
            "restart" -> {
                val stopRes = toggleService(targetId, enabled = false)
                if (stopRes.isFailure) return stopRes
                delay(600L)
                toggleService(targetId, enabled = true)
            }
            else -> Result.failure(IllegalArgumentException("Unsupported action: $action"))
        }
    }

    suspend fun getLogs(scope: String): Result<LogsResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl()}/api/logs/$scope")
                .withAuth()
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty()
                json.decodeFromString<LogsResponse>(body)
            }
        }
    }

    suspend fun getConfig(): Result<ConfigDto> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl()}/api/config")
                .withAuth()
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty()
                json.decodeFromString<ConfigDto>(body)
            }
        }
    }

    suspend fun updateConfig(config: ConfigDto): Result<ConfigDto> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(ConfigDto.serializer(), config)
            val req = Request.Builder()
                .url("${baseUrl()}/api/config")
                .withAuth()
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty()
                json.decodeFromString<ConfigDto>(body)
            }
        }
    }
}
