package com.relayon.app.relay

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

sealed interface TgResult {
    data object Ok : TgResult
    /** Temporary problem (no internet, Telegram busy): try again later. */
    data class Retry(val reason: String, val afterSeconds: Long = 0) : TgResult
    /** The group was upgraded to a supergroup and has a new id; resend there. */
    data class Migrated(val newChatId: String) : TgResult
    /** Will never work until the owner changes a setting (wrong token, bot removed from group). */
    data class Fatal(val reason: String) : TgResult
}

data class TgChat(val id: String, val title: String, val type: String)

/** Minimal Telegram Bot API client. The token is only ever sent to api.telegram.org over HTTPS. */
object TelegramApi {

    private const val BASE = "https://api.telegram.org/bot"

    private data class Response(val code: Int, val json: JSONObject?)

    private suspend fun call(token: String, method: String, params: Map<String, String>, fast: Boolean = false): Response =
        withContext(Dispatchers.IO) {
            val body = params.entries.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
            val conn = (URL("$BASE$token/$method").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = if (fast) 4_000 else 10_000
                readTimeout = if (fast) 4_000 else 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray()) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }
                Response(code, text?.let { runCatching { JSONObject(it) }.getOrNull() })
            } finally {
                conn.disconnect()
            }
        }

    /** Checks the token and returns the bot's @username. */
    suspend fun getMe(token: String): Result<String> = try {
        val r = call(token, "getMe", emptyMap())
        if (r.json?.optBoolean("ok") == true) {
            Result.success(r.json.getJSONObject("result").optString("username"))
        } else {
            Result.failure(IllegalStateException(if (r.code == 401 || r.code == 404) "This bot token is not valid." else describe(r)))
        }
    } catch (e: IOException) {
        Result.failure(IllegalStateException("No internet connection."))
    }

    /** Groups the bot has seen recently. The owner adds the bot to the group and sends /relayon there first. */
    suspend fun findGroups(token: String): Result<List<TgChat>> = try {
        val r = call(token, "getUpdates", mapOf("allowed_updates" to "[\"message\",\"my_chat_member\"]"))
        if (r.json?.optBoolean("ok") != true) {
            Result.failure(IllegalStateException(describe(r)))
        } else {
            val found = LinkedHashMap<String, TgChat>()
            val updates = r.json.getJSONArray("result")
            for (i in 0 until updates.length()) {
                val u = updates.getJSONObject(i)
                val chat = (u.optJSONObject("message") ?: u.optJSONObject("my_chat_member"))?.optJSONObject("chat") ?: continue
                val type = chat.optString("type")
                if (type == "group" || type == "supergroup") {
                    val id = chat.get("id").toString()
                    found[id] = TgChat(id, chat.optString("title", "Group"), type)
                }
            }
            Result.success(found.values.reversed())
        }
    } catch (e: IOException) {
        Result.failure(IllegalStateException("No internet connection."))
    }

    /** [fast] uses short timeouts so it fits inside the SMS broadcast window; WorkManager retries otherwise. */
    suspend fun send(token: String, chatId: String, html: String, fast: Boolean = false): TgResult = try {
        val r = call(
            token,
            "sendMessage",
            mapOf("chat_id" to chatId, "text" to html, "parse_mode" to "HTML", "disable_web_page_preview" to "true"),
            fast,
        )
        val json = r.json
        when {
            json?.optBoolean("ok") == true -> TgResult.Ok
            json?.optJSONObject("parameters")?.has("migrate_to_chat_id") == true ->
                TgResult.Migrated(json.getJSONObject("parameters").get("migrate_to_chat_id").toString())
            r.code == 429 -> TgResult.Retry("Telegram asked to slow down", json?.optJSONObject("parameters")?.optLong("retry_after") ?: 30)
            r.code == 401 || r.code == 404 -> TgResult.Fatal("Bot token is no longer valid")
            r.code == 403 -> TgResult.Fatal("Bot was removed from the group")
            r.code == 400 && json?.optString("description")?.contains("chat not found", true) == true ->
                TgResult.Fatal("Telegram group not found")
            r.code >= 500 -> TgResult.Retry("Telegram is temporarily unavailable")
            else -> TgResult.Retry(describe(r))
        }
    } catch (e: IOException) {
        TgResult.Retry("No internet connection")
    }

    private fun describe(r: Response): String =
        r.json?.optString("description")?.takeIf { it.isNotBlank() } ?: "Telegram error ${r.code}"

    fun escape(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
