package com.jondude.lifeos.brain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class HttpError(val code: Int, msg: String) : Exception(msg)

object Http {
    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    suspend fun request(
        method: String,
        url: String,
        body: JSONObject? = null,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = 15_000,
    ): String = withContext(Dispatchers.IO) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = if (method == "PATCH") "POST" else method
            if (method == "PATCH") conn.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            conn.connectTimeout = minOf(timeoutMs, 8_000)
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw HttpError(code, "HTTP $code ${text.take(200)}")
            text
        } finally {
            conn.disconnect()
        }
    }

    suspend fun getJson(url: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 15_000) =
        JSONObject(request("GET", url, null, headers, timeoutMs).ifBlank { "{}" })

    suspend fun postJson(url: String, body: JSONObject, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 15_000) =
        JSONObject(request("POST", url, body, headers, timeoutMs).ifBlank { "{}" })
}
