package com.warmuptime.app.net

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Ошибка от сервера: [code] — HTTP-статус, 0 — сеть недоступна. */
class ApiException(val code: Int, message: String) : IOException(message)

/**
 * Минимальный REST-клиент поверх HttpURLConnection и org.json (без внешних библиотек).
 * Все методы блокирующие: вызывать только из фонового потока (Dispatchers.IO).
 */
class ApiClient(baseUrl: String, private val token: String?) {
    private val base = baseUrl.trimEnd('/') + "/api/v1"

    fun get(path: String): Any = request("GET", path, null)
    fun post(path: String, body: Any?): Any = request("POST", path, body)
    fun put(path: String, body: Any?): Any = request("PUT", path, body)
    fun patch(path: String, body: Any?): Any = request("PATCH", path, body)
    fun delete(path: String): Any = request("DELETE", path, null)

    fun getObject(path: String) = get(path) as JSONObject
    fun getArray(path: String) = get(path) as JSONArray

    private fun request(method: String, path: String, body: Any?): Any {
        val conn = try {
            (URL(base + path).openConnection() as HttpURLConnection).apply {
                // PATCH не поддерживается HttpURLConnection на JVM; сервер понимает X-HTTP-Method-Override.
                if (method == "PATCH") {
                    requestMethod = "POST"
                    setRequestProperty("X-HTTP-Method-Override", "PATCH")
                } else {
                    requestMethod = method
                }
                connectTimeout = 8_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                token?.let { setRequestProperty("Authorization", "Bearer $it") }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    outputStream.use { it.write(body.toString().toByteArray()) }
                }
            }
        } catch (e: IOException) {
            throw ApiException(0, "Сервер недоступен: ${e.message}")
        }
        try {
            val code = try {
                conn.responseCode
            } catch (e: IOException) {
                throw ApiException(0, "Сервер недоступен: ${e.message}")
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw ApiException(code, errorMessage(code, text))
            if (text.isBlank()) return JSONObject()
            return if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun errorMessage(code: Int, text: String): String {
        val detail = runCatching { JSONObject(text).opt("detail") }.getOrNull()
        return when (detail) {
            is String -> detail
            is JSONArray -> (0 until detail.length()).joinToString("; ") {
                detail.optJSONObject(it)?.optString("msg").orEmpty()
            }
            else -> "Ошибка сервера ($code)"
        }
    }
}

fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

/** null из JSON превращается в Kotlin null, а не в строку "null". */
fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else optString(key)
fun JSONObject.optIntOrNull(key: String): Int? = if (isNull(key) || !has(key)) null else optInt(key)
fun JSONObject.optDoubleOrNull(key: String): Double? = if (isNull(key) || !has(key)) null else optDouble(key)
