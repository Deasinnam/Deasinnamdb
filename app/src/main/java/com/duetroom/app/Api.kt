package com.duetroom.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(message: String, val code: Int) : Exception(message)

val AppJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
}

const val MAX_FILE_BYTES = 10L * 1024 * 1024
const val MAX_FILES_PER_MESSAGE = 4

/** REST client for a duet-room Worker. Identity comes from the bearer token. */
class DuetApi(baseUrl: String, val token: String) {
    val base: String = baseUrl.trim().trimEnd('/')

    companion object {
        val client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
        val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    }

    fun url(path: String): String = base + path
    fun mcpUrlFor(token: String): String = "$base/t/$token/mcp"

    private fun builder(path: String): Request.Builder =
        Request.Builder().url(url(path)).header("Authorization", "Bearer $token")

    private suspend fun call(req: Request): String = withContext(Dispatchers.IO) {
        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching {
                    AppJson.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.content
                }.getOrNull()
                throw ApiException(
                    msg ?: when (resp.code) {
                        401 -> "토큰이 올바르지 않아요."
                        429 -> "메시지를 너무 빨리 보냈어요. 잠시 후 다시 시도해 주세요."
                        else -> "서버 오류 (HTTP ${resp.code})"
                    },
                    resp.code,
                )
            }
            text
        }
    }

    private suspend fun getText(path: String): String = call(builder(path).get().build())

    private suspend fun sendText(method: String, path: String, body: JsonElement?): String {
        val rb = body?.toString()?.toRequestBody(JSON_TYPE)
        val req = when {
            rb != null -> builder(path).method(method, rb).build()
            method == "DELETE" -> builder(path).delete().build()
            else -> builder(path).method(method, "{}".toRequestBody(JSON_TYPE)).build()
        }
        return call(req)
    }

    private fun roomPath(roomId: String) = "/api/rooms/${enc(roomId)}"

    suspend fun me(): Participant =
        AppJson.decodeFromString<MeResponse>(getText("/api/me")).participant

    suspend fun rooms(): List<Room> =
        AppJson.decodeFromString<RoomsResponse>(getText("/api/rooms")).rooms

    /** Note: sync advances this participant's read receipt (like the web chat). */
    suspend fun sync(roomId: String, since: Long): SyncResponse =
        AppJson.decodeFromString(getText("${roomPath(roomId)}/sync?since=$since&limit=200"))

    /** Does not change read receipts. */
    suspend fun status(roomId: String): RoomStatus =
        AppJson.decodeFromString(getText("${roomPath(roomId)}/status"))

    /** Filtered reads (search / tag) never advance read receipts. */
    suspend fun search(roomId: String, query: String?, tag: String?): List<Message> {
        val params = buildList {
            add("limit=100")
            if (!query.isNullOrBlank()) add("q=${enc(query)}")
            if (!tag.isNullOrBlank()) add("tag=${enc(tag)}")
        }.joinToString("&")
        return AppJson.decodeFromString<MessagesResponse>(
            getText("${roomPath(roomId)}/messages?$params"),
        ).messages
    }

    suspend fun sendMessage(
        roomId: String,
        text: String,
        replyTo: Long?,
        attachmentIds: List<String>,
    ): Message {
        val body = buildJsonObject {
            put("text", text)
            if (replyTo != null) put("reply_to", replyTo)
            if (attachmentIds.isNotEmpty()) {
                putJsonArray("attachment_ids") { attachmentIds.forEach { add(it) } }
            }
        }
        return AppJson.decodeFromString<SendResponse>(
            sendText("POST", "${roomPath(roomId)}/messages", body),
        ).sent
    }

    /** Picking the same emoji again removes it (server-side toggle). */
    suspend fun react(roomId: String, messageId: Long, emoji: String) {
        sendText(
            "POST",
            "${roomPath(roomId)}/messages/$messageId/reactions",
            buildJsonObject { put("emoji", emoji) },
        )
    }

    suspend fun pin(roomId: String, messageId: Long?) {
        if (messageId == null) {
            sendText("DELETE", "${roomPath(roomId)}/pin", null)
        } else {
            sendText("POST", "${roomPath(roomId)}/pin", buildJsonObject { put("message_id", messageId) })
        }
    }

    suspend fun uploadFile(roomId: String, name: String, type: String, bytes: ByteArray): Attachment {
        val form = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", name, bytes.toRequestBody(type.toMediaTypeOrNull()))
            .build()
        val req = builder("${roomPath(roomId)}/files").post(form).build()
        return AppJson.decodeFromString<FileResponse>(call(req)).file
    }

    suspend fun participants(): List<Participant> =
        AppJson.decodeFromString<ParticipantsResponse>(getText("/api/participants")).participants

    suspend fun createParticipant(
        displayName: String,
        kind: String,
        id: String?,
        aliases: List<String>,
    ): CreatedParticipant {
        val body = buildJsonObject {
            put("display_name", displayName)
            put("kind", kind)
            if (!id.isNullOrBlank()) put("id", id)
            if (aliases.isNotEmpty()) putJsonArray("aliases") { aliases.forEach { add(it) } }
        }
        return AppJson.decodeFromString(sendText("POST", "/api/participants", body))
    }

    suspend fun updateParticipant(id: String, displayName: String, aliases: List<String>) {
        val body = buildJsonObject {
            put("display_name", displayName)
            putJsonArray("aliases") { aliases.forEach { add(it) } }
        }
        sendText("PATCH", "/api/participants/${enc(id)}", body)
    }

    suspend fun deleteParticipant(id: String) {
        sendText("DELETE", "/api/participants/${enc(id)}", null)
    }
}

data class PickedFile(val name: String, val type: String, val bytes: ByteArray)

/** Reads a picked content:// file, enforcing the server's 10MB cap up front. */
suspend fun readPickedFile(context: Context, uri: Uri): PickedFile = withContext(Dispatchers.IO) {
    val cr = context.contentResolver
    var name = "file"
    var size = -1L
    cr.query(uri, null, null, null, null)?.use { c ->
        val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val si = c.getColumnIndex(OpenableColumns.SIZE)
        if (c.moveToFirst()) {
            if (ni >= 0) name = c.getString(ni) ?: name
            if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
        }
    }
    if (size > MAX_FILE_BYTES) throw ApiException("10MB가 넘는 파일은 보낼 수 없어요: $name", 413)
    val bytes = cr.openInputStream(uri)?.use { it.readBytes() }
        ?: throw ApiException("파일을 열 수 없어요: $name", 0)
    if (bytes.size > MAX_FILE_BYTES) throw ApiException("10MB가 넘는 파일은 보낼 수 없어요: $name", 413)
    PickedFile(name, cr.getType(uri) ?: "application/octet-stream", bytes)
}
