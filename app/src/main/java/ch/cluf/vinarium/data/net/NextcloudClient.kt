package ch.cluf.vinarium.data.net

import ch.cluf.vinarium.data.sync.LoginCredentials
import ch.cluf.vinarium.data.sync.LoginFlowPendingException
import ch.cluf.vinarium.data.sync.LoginFlowSession
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID

/** HTTP error returned by Nextcloud (non-2xx response). */
class NextcloudHttpException(
    val statusCode: Int,
    val serverMessage: String?,
) : IOException("HTTP $statusCode: ${serverMessage ?: "request failed"}")

/** Raw JSON response with its HTTP status (200, 201, 204 are all successes). */
class ApiResponse(val status: Int, val body: String) {
    fun jsonObjectOrNull(): JSONObject? = try {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) null else JSONObject(trimmed)
    } catch (_: Exception) {
        null
    }

    fun jsonObject(): JSONObject = JSONObject(body)

    fun jsonArray(): JSONArray = JSONArray(body)
}

/**
 * Minimal Nextcloud client built on [HttpURLConnection] (no third-party HTTP
 * library). Every API request carries Basic auth (login + app password),
 * `OCS-APIRequest: true` (otherwise Nextcloud answers 412 CSRF), and
 * `Accept: application/json`. No secret is ever logged.
 *
 * Base URL is `{nextcloudUrl}` (e.g. `https://host`); API calls target
 * `{nextcloudUrl}/index.php/apps/vinarium_app/api/v1`.
 */
class NextcloudClient(
    serverUrl: String,
    private val login: String? = null,
    private val appPassword: String? = null,
) {
    private val baseUrl: String = normalizeBaseUrl(serverUrl)
    private val apiBase: String = baseUrl + API_PREFIX

    fun apiUrl(path: String): String {
        require(path.startsWith("/")) { "API path must be relative to the Nextcloud base URL" }
        return apiBase + path
    }

    /**
     * Executes an API call. 2xx statuses (including 200, 201 and 204) return
     * normally; any other status raises [NextcloudHttpException] with the
     * server's `error` message when the JSON body carries one.
     */
    fun requestJson(method: String, path: String, body: JSONObject? = null): ApiResponse {
        val payload = body?.toString()?.toByteArray(StandardCharsets.UTF_8)
        val contentType = if (payload != null) "application/json; charset=utf-8" else null
        return executeRequest(method, apiUrl(path), payload, contentType, login, appPassword, ACCEPT_JSON)
    }

    fun getJsonObject(path: String): JSONObject = requestJson("GET", path, null).jsonObject()

    fun getJsonArray(path: String): JSONArray = requestJson("GET", path, null).jsonArray()

    /** Downloads a binary resource (photo endpoint). */
    fun downloadBytes(path: String): ByteArray =
        executeBinary("GET", apiUrl(path), login, appPassword)

    /**
     * Uploads a JPEG in a multipart/form-data request under field `photo`.
     * Returns the raw response (`{fileId, side}` for label photos,
     * `{photo_file_ids: [...]}` for tasting photos).
     */
    fun uploadPhoto(path: String, bytes: ByteArray, filename: String = "photo.jpg"): ApiResponse {
        val boundary = "----Vinarium" + UUID.randomUUID().toString().replace("-", "")
        val safeName = filename.replace(Regex("[\"\\r\\n]"), "_").ifBlank { "photo.jpg" }
        val head = (
            "--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"photo\"; filename=\"$safeName\"\r\n" +
                "Content-Type: image/jpeg\r\n\r\n"
            ).toByteArray(StandardCharsets.UTF_8)
        val tail = "\r\n--$boundary--\r\n".toByteArray(StandardCharsets.UTF_8)
        val body = ByteArray(head.size + bytes.size + tail.size)
        System.arraycopy(head, 0, body, 0, head.size)
        System.arraycopy(bytes, 0, body, head.size, bytes.size)
        System.arraycopy(tail, 0, body, head.size + bytes.size, tail.size)
        return executeRequest(
            method = "POST",
            url = apiUrl(path),
            body = body,
            contentType = "multipart/form-data; boundary=$boundary",
            authLogin = login,
            authPassword = appPassword,
            accept = ACCEPT_JSON,
        )
    }

    /**
     * Probes whether the linked server account is empty of user data: no
     * producer, no tasting and no bottle. A 404 on `/cellar` (no cellar yet)
     * also counts as empty.
     */
    fun probeServerEmpty(): Boolean {
        if (listCount("/producers") > 0) return false
        if (listCount("/tastings") > 0) return false
        if (listCount("/bottles") > 0) return false
        try {
            getJsonObject("/cellar")
        } catch (e: NextcloudHttpException) {
            if (e.statusCode != 404) throw e
        }
        return true
    }

    private fun listCount(path: String): Int {
        val body = requestJson("GET", path, null).body.trim()
        if (body.isEmpty()) return 0
        return when (body.first()) {
            '[' -> JSONArray(body).length()
            '{' -> 1
            else -> 1
        }
    }

    companion object {
        const val API_PREFIX = "/index.php/apps/vinarium_app/api/v1"
        const val LOGIN_FLOW_PATH = "/index.php/login/v2"
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 30_000
        private const val ACCEPT_JSON = "application/json"
        internal const val MAX_JSON_RESPONSE_BYTES = 16 * 1024 * 1024
        internal const val MAX_BINARY_RESPONSE_BYTES = 12 * 1024 * 1024
        internal const val MAX_ERROR_BODY_BYTES = 256 * 1024

        fun normalizeBaseUrl(url: String): String {
            val trimmed = url.trim().trimEnd('/')
            require(trimmed.isNotEmpty()) { "Nextcloud URL is empty" }
            require(trimmed.startsWith("https://", ignoreCase = true)) {
                "Nextcloud URL must start with https://"
            }
            val uri = try {
                URI(trimmed)
            } catch (e: Exception) {
                throw IllegalArgumentException("Invalid Nextcloud URL")
            }
            require(uri.host != null && uri.host.isNotBlank()) { "Invalid Nextcloud URL" }
            return trimmed
        }

        /** Rejects Login Flow URLs that leave the requested HTTPS origin. */
        private fun requireSameHttpsOrigin(baseUrl: String, candidate: String, label: String) {
            val base = URI(baseUrl)
            val uri = try {
                URI(candidate)
            } catch (e: Exception) {
                throw IOException("Invalid Login Flow $label")
            }
            val sameScheme = uri.scheme.equals("https", ignoreCase = true)
            val sameHost = !uri.host.isNullOrBlank() && uri.host.equals(base.host, ignoreCase = true)
            if (!sameScheme || !sameHost || effectivePort(uri) != effectivePort(base)) {
                throw IOException("Login Flow $label points to an unexpected host")
            }
        }

        private fun effectivePort(uri: URI): Int =
            if (uri.port != -1) uri.port else if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80

        /** Starts a Login Flow v2 session: POST `{base}/index.php/login/v2`. */
        fun startLoginFlow(serverUrl: String): LoginFlowSession {
            val base = normalizeBaseUrl(serverUrl)
            val body = "{}".toByteArray(StandardCharsets.UTF_8)
            val resp = executeRequest(
                method = "POST",
                url = "$base$LOGIN_FLOW_PATH",
                body = body,
                contentType = "application/json; charset=utf-8",
                authLogin = null,
                authPassword = null,
                accept = ACCEPT_JSON,
            )
            val json = resp.jsonObject()
            val poll = json.optJSONObject("poll")
                ?: throw IOException("Invalid Login Flow response: missing poll")
            val token = poll.optString("token", "").takeIf { it.isNotBlank() }
                ?: throw IOException("Invalid Login Flow response: missing poll.token")
            val endpoint = poll.optString("endpoint", "").takeIf { it.isNotBlank() }
                ?: throw IOException("Invalid Login Flow response: missing poll.endpoint")
            val loginUrl = json.optString("login", "").takeIf { it.isNotBlank() }
                ?: throw IOException("Invalid Login Flow response: missing login URL")
            requireSameHttpsOrigin(base, loginUrl, "login URL")
            requireSameHttpsOrigin(base, endpoint, "poll endpoint")
            return LoginFlowSession(
                serverUrl = base,
                loginUrl = loginUrl,
                pollEndpoint = endpoint,
                token = token,
            )
        }

        /**
         * Polls the Login Flow v2 endpoint (form-encoded `token=...`, no auth).
         * A 404 means the user has not finished the browser login yet and is
         * surfaced as [LoginFlowPendingException].
         */
        fun pollLoginFlow(session: LoginFlowSession): LoginCredentials {
            requireSameHttpsOrigin(session.serverUrl, session.pollEndpoint, "poll endpoint")
            val form = "token=" + URLEncoder.encode(session.token, StandardCharsets.UTF_8.name())
            val resp = try {
                executeRequest(
                    method = "POST",
                    url = session.pollEndpoint,
                    body = form.toByteArray(StandardCharsets.UTF_8),
                    contentType = "application/x-www-form-urlencoded",
                    authLogin = null,
                    authPassword = null,
                    accept = ACCEPT_JSON,
                )
            } catch (e: NextcloudHttpException) {
                if (e.statusCode == 404) throw LoginFlowPendingException()
                throw e
            }
            val json = resp.jsonObject()
            val loginName = json.optString("loginName", "").takeIf { it.isNotBlank() }
                ?: throw IOException("Invalid Login Flow poll response: missing loginName")
            val password = json.optString("appPassword", "").takeIf { it.isNotEmpty() }
                ?: throw IOException("Invalid Login Flow poll response: missing appPassword")
            val server = json.optString("server", "").takeIf { it.isNotBlank() }
            if (server != null) {
                requireSameHttpsOrigin(session.serverUrl, server, "server")
            }
            // Never let a server response rewrite the user-chosen base origin.
            return LoginCredentials(
                serverUrl = normalizeBaseUrl(session.serverUrl),
                loginName = loginName,
                appPassword = password,
            )
        }
    }
}

private fun executeRequest(
    method: String,
    url: String,
    body: ByteArray?,
    contentType: String?,
    authLogin: String?,
    authPassword: String?,
    accept: String,
): ApiResponse {
    val conn = openConnection(method, url, contentType, authLogin, authPassword, accept)
    try {
        if (body != null) {
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
        }
        val code = conn.responseCode
        val success = code in 200..299
        val raw = if (success) {
            if (code == 204 || code == 205) {
                ByteArray(0)
            } else {
                conn.inputStream.use {
                    readLimited(it, NextcloudClient.MAX_JSON_RESPONSE_BYTES, "Response")
                }
            }
        } else {
            conn.errorStream?.use { readLimited(it, NextcloudClient.MAX_ERROR_BODY_BYTES, "Error body") } ?: ByteArray(0)
        }
        if (!success) {
            val text = String(raw, StandardCharsets.UTF_8)
            throw NextcloudHttpException(code, extractErrorMessage(text))
        }
        return ApiResponse(code, String(raw, StandardCharsets.UTF_8))
    } finally {
        conn.disconnect()
    }
}

private fun executeBinary(
    method: String,
    url: String,
    authLogin: String?,
    authPassword: String?,
): ByteArray {
    val conn = openConnection(method, url, null, authLogin, authPassword, "*/*")
    try {
        val code = conn.responseCode
        if (code in 200..299) {
            return conn.inputStream.use {
                readLimited(it, NextcloudClient.MAX_BINARY_RESPONSE_BYTES, "Photo")
            }
        }
        val raw = conn.errorStream?.use { readLimited(it, NextcloudClient.MAX_ERROR_BODY_BYTES, "Error body") } ?: ByteArray(0)
        val text = String(raw, StandardCharsets.UTF_8)
        throw NextcloudHttpException(code, extractErrorMessage(text))
    } finally {
        conn.disconnect()
    }
}

/** Reads a stream but refuses bodies larger than [maxBytes] (OOM guard). */
private fun readLimited(input: InputStream, maxBytes: Int, what: String): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) throw IOException("$what too large")
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

private fun openConnection(
    method: String,
    url: String,
    contentType: String?,
    authLogin: String?,
    authPassword: String?,
    accept: String,
): HttpURLConnection {
    val conn = URL(url).openConnection() as HttpURLConnection
    setRequestMethodCompat(conn, method)
    conn.connectTimeout = NextcloudClient.CONNECT_TIMEOUT_MS
    conn.readTimeout = NextcloudClient.READ_TIMEOUT_MS
    conn.useCaches = false
    conn.instanceFollowRedirects = true
    conn.setRequestProperty("Accept", accept)
    if (!authLogin.isNullOrEmpty() && !authPassword.isNullOrEmpty()) {
        val credentials = "$authLogin:$authPassword".toByteArray(StandardCharsets.UTF_8)
        val encoded = Base64.getEncoder().encodeToString(credentials)
        conn.setRequestProperty("Authorization", "Basic $encoded")
        conn.setRequestProperty("OCS-APIRequest", "true")
    }
    if (contentType != null) conn.setRequestProperty("Content-Type", contentType)
    return conn
}

/**
 * Sets the HTTP method. Android's HttpURLConnection accepts PATCH; the plain
 * JDK implementation rejects it, so a best-effort reflection fallback keeps
 * JVM tests working without affecting Android.
 */
private fun setRequestMethodCompat(conn: HttpURLConnection, method: String) {
    try {
        conn.requestMethod = method
    } catch (e: java.net.ProtocolException) {
        try {
            // JDK HTTPS wraps the real connection in a `delegate` field.
            val delegate = try {
                val delegateField = conn.javaClass.getDeclaredField("delegate")
                delegateField.isAccessible = true
                delegateField.get(conn) as? HttpURLConnection
            } catch (_: Exception) {
                null
            }
            val target = delegate ?: conn
            val field = HttpURLConnection::class.java.getDeclaredField("method")
            field.isAccessible = true
            field.set(target, method)
        } catch (_: Exception) {
            throw e
        }
    }
}

private fun extractErrorMessage(body: String): String? {
    val trimmed = body.trim()
    if (trimmed.isEmpty()) return null
    try {
        val obj = JSONObject(trimmed)
        val error = obj.optString("error", "").trim()
        if (error.isNotEmpty()) return error
        val message = obj.optString("message", "").trim()
        if (message.isNotEmpty()) return message
    } catch (_: Exception) {
        // fall through to the textual fallback
    }
    if (trimmed.startsWith("<")) return null
    return trimmed.take(200)
}
