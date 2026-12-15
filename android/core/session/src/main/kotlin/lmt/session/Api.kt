package lmt.session

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import lmt.protocol.Protocol
import lmt.protocol.Session
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLDecoder
import java.net.URI
import java.util.concurrent.TimeUnit

/** What a QR code (or an `lmt://pair?...` link) tells the phone about the computer. */
data class PairLink(val host: String, val code: String, val serverId: String?, val fingerprint: String? = null) {
    companion object {
        fun parse(text: String): PairLink? {
            val uri = try { URI(text.trim()) } catch (_: Exception) { return null }
            if (uri.scheme != "lmt" || uri.authority != "pair") return null
            val q = (uri.rawQuery ?: return null).split('&').mapNotNull {
                val i = it.indexOf('='); if (i < 0) null else it.substring(0, i) to URLDecoder.decode(it.substring(i + 1), "UTF-8")
            }.toMap()
            val host = normalizeHost(q["host"] ?: return null).ifEmpty { return null }
            val code = normalizeCode(q["code"] ?: return null).ifEmpty { return null }
            val rawFp = q["fp"]?.takeIf { it.isNotBlank() }
            val fp = if (rawFp != null) normalizeFingerprint(rawFp) ?: return null else null
            return PairLink(host, code, q["id"]?.takeIf { it.isNotBlank() }, fp)
        }
    }
}

/** `http://192.168.1.5:8700/` and `192.168.1.5:8700` mean the same thing. */
fun normalizeHost(value: String): String =
    value.trim().removePrefix("wss://").removePrefix("ws://").removePrefix("https://").removePrefix("http://").trimEnd('/')

/** Codes are shown as XXXX-XXXX; people type them in any case, with or without the dash or spaces. */
fun normalizeCode(value: String): String {
    val c = value.filter { it.isLetterOrDigit() }.uppercase()
    return if (c.length > 4) c.substring(0, 4) + "-" + c.substring(4) else c
}

sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    /** 401: the token was revoked (or never valid). The app must go back to pairing. */
    data object Unauthorized : ApiResult<Nothing>
    /** The server's TLS certificate did not match the pinned fingerprint. Fail closed and re-pair. */
    data class CertMismatch(val expected: String, val actual: String) : ApiResult<Nothing>
    data class Failed(val message: String, val code: Int? = null) : ApiResult<Nothing>
}

data class Paired(val token: String, val serverId: String, val name: String)

@Serializable data class Ping(val ok: Boolean = false, val server_id: String = "", val name: String = "", val protocol: Int = 1, val fingerprint: String = "")
@Serializable data class SessionSummary(
    val id: String, val title: String = "", val started_at: Double = 0.0, val duration: Double = 0.0,
    val segments: Int = 0, val words: Int = 0, val live: Boolean = false,
)

/** The backend's HTTP side (docs/protocol.md). Every call except pairing carries the bearer token when there is one. */
class Api(private val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    @Volatile private var cachedPin: Pair<String, OkHttpClient>? = null

    private fun clientFor(fingerprint: String?): OkHttpClient {
        if (fingerprint == null) return http
        val cached = cachedPin
        if (cached != null && cached.first == fingerprint) return cached.second
        return pinnedOkHttpClient(http, fingerprint).also { cachedPin = fingerprint to it }
    }

    private fun req(host: String, path: String, token: String?, fingerprint: String?) =
        Request.Builder()
            .url("${if (fingerprint != null) "https" else "http"}://${normalizeHost(host)}$path")
            .apply { if (token != null) header("Authorization", "Bearer $token") }

    private suspend fun <T> call(request: Request, fingerprint: String?, parse: (String) -> T): ApiResult<T> = withContext(Dispatchers.IO) {
        try {
            clientFor(fingerprint).newCall(request).execute().use { r ->
                val body = r.body?.string().orEmpty()
                when {
                    r.code == 401 -> ApiResult.Unauthorized
                    r.isSuccessful -> try { ApiResult.Ok(parse(body)) } catch (e: Exception) { ApiResult.Failed("Unexpected answer from the computer", r.code) }
                    else -> ApiResult.Failed(errorText(body) ?: "Request failed (${r.code})", r.code)
                }
            }
        } catch (e: IllegalArgumentException) { ApiResult.Failed("That address is not valid")
        } catch (e: IOException) {
            e.findCertMismatch()?.let { return@withContext ApiResult.CertMismatch(it.expected, it.actual) }
            ApiResult.Failed(e.message ?: "Cannot reach the computer")
        }
    }

    private fun errorText(body: String): String? = try {
        (json.parseToJsonElement(body) as? JsonObject)?.get("error")?.let { (it as? JsonPrimitive)?.content }
    } catch (_: Exception) { null }

    suspend fun ping(host: String, token: String?, fingerprint: String? = null): ApiResult<Ping> =
        call(req(host, "/api/ping", token, fingerprint).build(), fingerprint) { json.decodeFromString<Ping>(it) }

    /** Trades the one-time code for a per-device token. A wrong or expired code is a [ApiResult.Failed] with the server's text. */
    suspend fun pair(host: String, code: String, device: String, fingerprint: String? = null): ApiResult<Paired> {
        val body = JsonObject(mapOf("code" to JsonPrimitive(normalizeCode(code)), "device" to JsonPrimitive(device))).toString()
            .toRequestBody("application/json".toMediaType())
        return when (val r = call(req(host, "/api/pair", null, fingerprint).post(body).build(), fingerprint) { json.parseToJsonElement(it) as JsonObject }) {
            is ApiResult.Ok -> {
                fun s(k: String) = (r.value[k] as? JsonPrimitive)?.content.orEmpty()
                if (s("token").isEmpty()) ApiResult.Failed("The computer did not give a token") else ApiResult.Ok(Paired(s("token"), s("server_id"), s("name")))
            }
            is ApiResult.Unauthorized -> ApiResult.Failed("The computer refused the code")
            is ApiResult.CertMismatch -> r
            is ApiResult.Failed -> r
        }
    }

    suspend fun sessions(host: String, token: String?, limit: Int = 1, fingerprint: String? = null): ApiResult<List<SessionSummary>> =
        call(req(host, "/api/sessions?limit=$limit", token, fingerprint).build(), fingerprint) {
            json.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(SessionSummary.serializer()),
                (json.parseToJsonElement(it) as JsonObject)["sessions"]!!)
        }

    suspend fun session(host: String, token: String?, id: String, fingerprint: String? = null): ApiResult<Session> =
        call(req(host, "/api/sessions/$id", token, fingerprint).build(), fingerprint) { Protocol.json.decodeFromString<Session>(it) }

    /** A saved meeting rendered by the computer: `fmt` is md, txt, srt or json. */
    suspend fun export(host: String, token: String?, id: String, fmt: String, fingerprint: String? = null): ApiResult<String> =
        call(req(host, "/api/sessions/$id/export?fmt=$fmt", token, fingerprint).build(), fingerprint) { it }

    suspend fun control(host: String, token: String?, start: Boolean, fingerprint: String? = null): ApiResult<Unit> =
        call(req(host, "/api/${if (start) "start" else "stop"}", token, fingerprint).post(ByteArray(0).toRequestBody(null)).build(), fingerprint) { }
}
