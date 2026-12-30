package com.dinkcam.app.media

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64

data class RtspProbeResult(
    val success: Boolean,
    val workingRtspUrl: String? = null,
    val maskedRtspUrl: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val requiresAuth: Boolean = false,
    val message: String
)

/**
 * Stores unmasked local RTSP credentials on-device so direct Media3 RTSP playback and probing
 * continue working even after the Laravel backend masks passwords as `:****@` in API responses.
 */
class RtspCredentialStore(context: Context) {
    private val prefs = context.getSharedPreferences("dinkcam_rtsp_creds", Context.MODE_PRIVATE)

    fun saveForCourt(courtId: String, ip: String?, rtspUrl: String?, username: String?, password: String?) {
        val editor = prefs.edit()
        if (courtId.isNotBlank()) {
            if (!rtspUrl.isNullOrBlank() && !rtspUrl.contains(":****@")) {
                editor.putString("court_${courtId}_rtsp", rtspUrl.trim())
            }
            if (!username.isNullOrBlank()) editor.putString("court_${courtId}_user", username.trim())
            if (!password.isNullOrEmpty()) editor.putString("court_${courtId}_pass", password)
        }
        val cleanIp = ip?.trim().orEmpty()
        if (cleanIp.isNotBlank()) {
            if (!rtspUrl.isNullOrBlank() && !rtspUrl.contains(":****@")) {
                editor.putString("ip_${cleanIp}_rtsp", rtspUrl.trim())
            }
            if (!username.isNullOrBlank()) editor.putString("ip_${cleanIp}_user", username.trim())
            if (!password.isNullOrEmpty()) editor.putString("ip_${cleanIp}_pass", password)
        }
        editor.apply()
    }

    fun getSavedRtspUrl(courtId: String?, ip: String?): String? {
        if (!courtId.isNullOrBlank()) {
            prefs.getString("court_${courtId}_rtsp", null)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        if (!ip.isNullOrBlank()) {
            prefs.getString("ip_${ip.trim()}_rtsp", null)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    fun getSavedPassword(courtId: String?, ip: String?): String? {
        if (!courtId.isNullOrBlank()) {
            prefs.getString("court_${courtId}_pass", null)?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        if (!ip.isNullOrBlank()) {
            prefs.getString("ip_${ip.trim()}_pass", null)?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return null
    }

    fun getSavedUsername(courtId: String?, ip: String?): String? {
        if (!courtId.isNullOrBlank()) {
            prefs.getString("court_${courtId}_user", null)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        if (!ip.isNullOrBlank()) {
            prefs.getString("ip_${ip.trim()}_user", null)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }
}

/**
 * Pure-Kotlin native RTSP & ONVIF stream prober that runs directly on the Android device's local network.
 * Supports:
 *  - Direct RTSP `DESCRIBE` with RFC 2617 Digest & Basic authentication
 *  - SDP parsing (`m=video`, `a=rtpmap` -> H264/H265, `m=audio` -> AAC/PCMA/PCMU)
 *  - ONVIF `GetProfiles` + `GetStreamUri` discovery
 *  - Automatic probing of common CCTV vendor paths (Dahua/Imou, Hikvision, Tapo/TP-Link, Reolink, V380, generic)
 */
object RtspDirectProber {

    private const val CONNECT_TIMEOUT_MS = 2200
    private const val READ_TIMEOUT_MS = 2500

    private val COMMON_RTSP_PATHS = listOf(
        "/cam/realmonitor?channel=1&subtype=0",   // Dahua / Imou / Amcrest Main
        "/cam/realmonitor?channel=1&subtype=1",   // Dahua / Imou Sub
        "/live/ch0",                              // Generic / V380 / YooSee
        "/Streaming/Channels/101",                // Hikvision / Ezviz Main
        "/Streaming/Channels/102",                // Hikvision Sub
        "/stream1",                               // TP-Link Tapo / Kasa Main
        "/stream2",                               // TP-Link Tapo Sub
        "/h264Preview_01_main",                   // Reolink Main
        "/h264Preview_01_sub",                    // Reolink Sub
        "/live/ch00_1",                           // V380 HD
        "/live/ch00_0",                           // V380 SD
        "/onvif1",                                // ONVIF Generic
        "/h264/ch1/main/av_stream",               // Hikvision Legacy
        "/live/main",                             // Generic Main
        "/stream0",                               // Generic 0
        "/"                                       // Root stream
    )

    /**
     * Builds a full `rtsp://` URL from form/court inputs, injecting credentials if provided separately.
     */
    fun buildFullRtspUrl(
        rawRtsp: String?,
        ip: String?,
        port: Int = 554,
        username: String? = null,
        password: String? = null
    ): String? {
        val trimmedRtsp = rawRtsp?.trim().orEmpty()
        val trimmedIp = ip?.trim().orEmpty()
        val effectivePort = if (port > 0) port else 554
        val user = username?.trim().orEmpty()
        val pass = password.orEmpty()

        if (trimmedRtsp.startsWith("rtsp://", ignoreCase = true) ||
            trimmedRtsp.startsWith("rtsps://", ignoreCase = true)
        ) {
            var url = trimmedRtsp
            // Replace masked :****@ if real password is supplied
            if (url.contains(":****@") && pass.isNotEmpty()) {
                url = url.replace(
                    Regex("""^(rtsps?://[^:/@]+):\*{4}@""", RegexOption.IGNORE_CASE),
                    "$1:${encodeUserInfo(pass)}@"
                )
            }
            if (user.isNotBlank() && !url.substringAfter("://").substringBefore("/").contains("@")) {
                val auth = buildAuthSegment(user, pass)
                url = url.replaceFirst(Regex("""^(rtsps?://)""", RegexOption.IGNORE_CASE), "$1$auth")
            }
            if (trimmedIp.isNotBlank()) {
                url = RtspUrlHelper.syncRtspFromIpPort(url, trimmedIp, effectivePort.toString())
            }
            return url
        }

        if (trimmedIp.isBlank()) return null
        val path = if (trimmedRtsp.isBlank()) "/live/ch0" else if (trimmedRtsp.startsWith("/")) trimmedRtsp else "/$trimmedRtsp"
        val auth = buildAuthSegment(user, pass)
        return "rtsp://$auth$trimmedIp:$effectivePort$path"
    }

    /**
     * Probes the specified RTSP URL first, and if it fails (or if `autoDiscoverPaths` is true),
     * queries ONVIF `GetStreamUri` and probes common CCTV RTSP paths to find a live stream automatically.
     */
    suspend fun probeAndDiscoverRtsp(
        ip: String?,
        port: Int = 554,
        rawRtsp: String? = null,
        username: String? = null,
        password: String? = null,
        autoDiscoverPaths: Boolean = true
    ): RtspProbeResult = withContext(Dispatchers.IO) {
        val parsed = rawRtsp?.let { RtspUrlHelper.parseIpAndPortFromRtsp(it) }
        val host = ip?.trim()?.takeIf { it.isNotBlank() }
            ?: parsed?.first
            ?: return@withContext RtspProbeResult(
                success = false,
                message = "Enter a camera IP address or RTSP URL first."
            )
        val effectivePort = if (port > 0) port else (parsed?.second?.toIntOrNull() ?: 554)

        // Extract embedded user/pass from rawRtsp if not supplied separately
        var effectiveUser = username?.trim().orEmpty()
        var effectivePass = password.orEmpty()
        if (effectiveUser.isBlank() && !rawRtsp.isNullOrBlank()) {
            extractUserPassFromRtsp(rawRtsp)?.let { (u, p) ->
                effectiveUser = u
                if (effectivePass.isEmpty() && p != "****") effectivePass = p
            }
        }

        // Quick TCP reachability check on host:port
        val tcpOpen = runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, effectivePort), CONNECT_TIMEOUT_MS)
                true
            }
        }.getOrDefault(false)

        if (!tcpOpen) {
            return@withContext RtspProbeResult(
                success = false,
                message = "Cannot reach camera on $host:$effectivePort. Verify the camera is powered on and on the same Wi-Fi network."
            )
        }

        val candidateUrls = LinkedHashSet<String>()

        // 1. User's explicit URL/path first
        buildFullRtspUrl(rawRtsp, host, effectivePort, effectiveUser, effectivePass)?.let {
            candidateUrls.add(it)
        }

        // 2. Try ONVIF GetStreamUri if autoDiscoverPaths is enabled
        if (autoDiscoverPaths) {
            discoverOnvifStreamUri(host, effectiveUser, effectivePass)?.let { onvifUri ->
                val withAuth = buildFullRtspUrl(onvifUri, host, effectivePort, effectiveUser, effectivePass)
                if (withAuth != null) candidateUrls.add(withAuth)
            }
            // 3. Common vendor paths
            val auth = buildAuthSegment(effectiveUser, effectivePass)
            for (path in COMMON_RTSP_PATHS) {
                candidateUrls.add("rtsp://$auth$host:$effectivePort$path")
            }
        }

        var sawAuthChallenge = false
        var lastError = "Camera responded on $host:$effectivePort, but no valid RTSP video path matched."

        for (candidate in candidateUrls) {
            val res = describeSingleRtspUrl(candidate, host, effectivePort, effectiveUser, effectivePass)
            if (res.success) {
                return@withContext res
            }
            if (res.requiresAuth) {
                sawAuthChallenge = true
                lastError = res.message
                // If credentials were already supplied and rejected with 401, stop hammering the camera
                if (effectiveUser.isNotBlank() && effectivePass.isNotEmpty()) {
                    return@withContext res
                }
            } else {
                lastError = res.message
            }
        }

        if (sawAuthChallenge) {
            return@withContext RtspProbeResult(
                success = false,
                requiresAuth = true,
                message = "Camera at $host:$effectivePort requires authentication (HTTP 401). Enter the camera Username & Password and probe again."
            )
        }

        RtspProbeResult(success = false, message = lastError)
    }

    /**
     * Performs a direct RTSP `DESCRIBE` handshake (handling 401 Basic & Digest auth challenges)
     * and parses the returned SDP for video/audio codecs.
     */
    private fun describeSingleRtspUrl(
        fullUrl: String,
        host: String,
        port: Int,
        username: String,
        password: String
    ): RtspProbeResult {
        val cleanRequestUrl = stripUserInfoFromRtsp(fullUrl)
        return runCatching {
            Socket().use { socket ->
                socket.soTimeout = READ_TIMEOUT_MS
                socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                val out = socket.getOutputStream()
                val input = BufferedInputStream(socket.getInputStream())

                // Request 1: DESCRIBE without auth
                val req1 = buildString {
                    append("DESCRIBE $cleanRequestUrl RTSP/1.0\r\n")
                    append("CSeq: 1\r\n")
                    append("User-Agent: DinkCam-Android\r\n")
                    append("Accept: application/sdp\r\n\r\n")
                }
                out.write(req1.toByteArray(StandardCharsets.UTF_8))
                out.flush()

                var resp = readRtspResponse(input)

                // Handle 401 Unauthorized with Basic or Digest Authentication
                if (resp.statusCode == 401) {
                    if (username.isBlank()) {
                        return@runCatching RtspProbeResult(
                            success = false,
                            requiresAuth = true,
                            message = "Camera requires Username & Password (RTSP 401)."
                        )
                    }
                    val authHeader = buildAuthorizationHeader(
                        challenges = resp.wwwAuthenticateHeaders,
                        method = "DESCRIBE",
                        uri = cleanRequestUrl,
                        username = username,
                        password = password
                    ) ?: return@runCatching RtspProbeResult(
                        success = false,
                        requiresAuth = true,
                        message = "Unsupported RTSP authentication challenge from camera."
                    )

                    val req2 = buildString {
                        append("DESCRIBE $cleanRequestUrl RTSP/1.0\r\n")
                        append("CSeq: 2\r\n")
                        append("User-Agent: DinkCam-Android\r\n")
                        append("Accept: application/sdp\r\n")
                        append("Authorization: $authHeader\r\n\r\n")
                    }
                    out.write(req2.toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                    resp = readRtspResponse(input)
                }

                when (resp.statusCode) {
                    200 -> {
                        val (vCodec, aCodec) = parseSdpCodecs(resp.body)
                        val masked = RtspUrlHelper.maskRtspUrl(fullUrl)
                        val codecLabel = buildString {
                            append(vCodec?.uppercase() ?: "VIDEO")
                            if (!aCodec.isNullOrBlank()) append(" + ${aCodec.uppercase()}")
                        }
                        RtspProbeResult(
                            success = true,
                            workingRtspUrl = fullUrl,
                            maskedRtspUrl = masked,
                            videoCodec = vCodec ?: "h264",
                            audioCodec = aCodec,
                            message = "RTSP stream live ($codecLabel) — ${fullUrl.substringAfter("$host:$port")}"
                        )
                    }
                    401 -> RtspProbeResult(
                        success = false,
                        requiresAuth = true,
                        message = "Invalid camera Username or Password (RTSP 401 Unauthorized)."
                    )
                    else -> RtspProbeResult(
                        success = false,
                        message = "RTSP ${resp.statusCode} ${resp.statusLine} on ${cleanRequestUrl.substringAfter("$host:$port")}"
                    )
                }
            }
        }.getOrElse { err ->
            RtspProbeResult(
                success = false,
                message = "RTSP probe error on $host:$port: ${err.message ?: "connection failed"}"
            )
        }
    }

    private data class RtspRawResponse(
        val statusCode: Int,
        val statusLine: String,
        val wwwAuthenticateHeaders: List<String>,
        val body: String
    )

    private fun readRtspResponse(input: BufferedInputStream): RtspRawResponse {
        val headerBytes = ArrayList<Byte>(512)
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        while (headerBytes.size < 16_384) {
            val b = input.read()
            if (b == -1) break
            headerBytes.add(b.toByte())
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                break
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }

        val headerStr = String(headerBytes.toByteArray(), StandardCharsets.UTF_8)
        val lines = headerStr.split("\r\n")
        val statusLine = lines.firstOrNull().orEmpty()
        val statusCode = Regex("""RTSP/\d\.\d\s+(\d{3})""", RegexOption.IGNORE_CASE)
            .find(statusLine)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

        var contentLength = 0
        val authHeaders = mutableListOf<String>()
        for (line in lines.drop(1)) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val key = line.substring(0, idx).trim()
            val value = line.substring(idx + 1).trim()
            if (key.equals("Content-Length", ignoreCase = true)) {
                contentLength = value.toIntOrNull() ?: 0
            } else if (key.equals("WWW-Authenticate", ignoreCase = true)) {
                authHeaders.add(value)
            }
        }

        val body = if (contentLength > 0 && contentLength < 65_536) {
            val buf = ByteArray(contentLength)
            var total = 0
            while (total < contentLength) {
                val r = input.read(buf, total, contentLength - total)
                if (r <= 0) break
                total += r
            }
            String(buf, 0, total, StandardCharsets.UTF_8)
        } else ""

        return RtspRawResponse(statusCode, statusLine, authHeaders, body)
    }

    private fun buildAuthorizationHeader(
        challenges: List<String>,
        method: String,
        uri: String,
        username: String,
        password: String
    ): String? {
        // Prefer Digest auth over Basic auth (required by Dahua, Imou, Hikvision, Tapo)
        val digest = challenges.firstOrNull { it.startsWith("Digest", ignoreCase = true) }
        if (digest != null) {
            val realm = Regex("""realm="([^"]*)"""").find(digest)?.groupValues?.getOrNull(1).orEmpty()
            val nonce = Regex("""nonce="([^"]*)"""").find(digest)?.groupValues?.getOrNull(1).orEmpty()
            val qop = Regex("""qop="([^"]*)"""").find(digest)?.groupValues?.getOrNull(1)
            val opaque = Regex("""opaque="([^"]*)"""").find(digest)?.groupValues?.getOrNull(1)

            val ha1 = md5Hex("$username:$realm:$password")
            val ha2 = md5Hex("$method:$uri")
            val response = if (!qop.isNullOrBlank() && qop.contains("auth")) {
                val nc = "00000001"
                val cnonce = "dinkcam9f2a"
                val respHash = md5Hex("$ha1:$nonce:$nc:$cnonce:auth:$ha2")
                return buildString {
                    append("""Digest username="$username", realm="$realm", nonce="$nonce", uri="$uri", """)
                    append("""qop=auth, nc=$nc, cnonce="$cnonce", response="$respHash"""")
                    if (!opaque.isNullOrBlank()) append(""", opaque="$opaque"""")
                }
            } else {
                md5Hex("$ha1:$nonce:$ha2")
            }

            return buildString {
                append("""Digest username="$username", realm="$realm", nonce="$nonce", uri="$uri", response="$response"""")
                if (!opaque.isNullOrBlank()) append(""", opaque="$opaque"""")
            }
        }

        val basic = challenges.firstOrNull { it.startsWith("Basic", ignoreCase = true) }
        if (basic != null) {
            val encoded = Base64.getEncoder().encodeToString("$username:$password".toByteArray(StandardCharsets.UTF_8))
            return "Basic $encoded"
        }
        return null
    }

    private fun parseSdpCodecs(sdp: String): Pair<String?, String?> {
        var currentMedia = ""
        var videoCodec: String? = null
        var audioCodec: String? = null

        for (rawLine in sdp.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith("m=video")) {
                currentMedia = "video"
            } else if (line.startsWith("m=audio")) {
                currentMedia = "audio"
            } else if (line.startsWith("a=rtpmap:")) {
                val codec = line.substringAfter(' ', "").substringBefore('/').lowercase().trim()
                if (codec.isNotBlank()) {
                    if (currentMedia == "video" && videoCodec == null) {
                        videoCodec = when {
                            codec.contains("264") -> "h264"
                            codec.contains("265") || codec.contains("hevc") -> "hevc"
                            else -> codec
                        }
                    } else if (currentMedia == "audio" && audioCodec == null) {
                        audioCodec = when {
                            codec.contains("mpeg4-generic") || codec.contains("aac") -> "aac"
                            else -> codec
                        }
                    }
                }
            }
        }
        return videoCodec to audioCodec
    }

    /**
     * Best-effort ONVIF `GetProfiles` + `GetStreamUri` over HTTP to retrieve the camera's exact RTSP URI.
     */
    private fun discoverOnvifStreamUri(host: String, username: String, password: String): String? {
        val onvifEndpoints = listOf(
            "http://$host:80/onvif/media_service",
            "http://$host:8000/onvif/media_service",
            "http://$host:8080/onvif/media_service",
            "http://$host:8899/onvif/media_service",
            "http://$host:2020/onvif/service"
        )

        val getProfilesSoap =
            """<?xml version="1.0" encoding="UTF-8"?>""" +
                """<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope" xmlns:trt="http://www.onvif.org/ver10/media/wsdl">""" +
                """<s:Body><trt:GetProfiles/></s:Body></s:Envelope>"""

        for (endpoint in onvifEndpoints) {
            val profilesXml = postSoap(endpoint, getProfilesSoap, username, password) ?: continue
            val token = Regex("""Profiles[^>]*token="([^"]+)"""")
                .find(profilesXml)?.groupValues?.getOrNull(1) ?: continue

            val getUriSoap =
                """<?xml version="1.0" encoding="UTF-8"?>""" +
                    """<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope" """ +
                    """xmlns:trt="http://www.onvif.org/ver10/media/wsdl" xmlns:tt="http://www.onvif.org/ver10/schema">""" +
                    """<s:Body><trt:GetStreamUri><trt:StreamSetup><tt:Stream>RTP-Unicast</tt:Stream>""" +
                    """<tt:Transport><tt:Protocol>RTSP</tt:Protocol></tt:Transport></trt:StreamSetup>""" +
                    """<trt:ProfileToken>$token</trt:ProfileToken></trt:GetStreamUri></s:Body></s:Envelope>"""

            val uriXml = postSoap(endpoint, getUriSoap, username, password) ?: continue
            val rawUri = Regex("""<[^>]*Uri[^>]*>(rtsp[^<]+)</[^>]*Uri>""", RegexOption.IGNORE_CASE)
                .find(uriXml)?.groupValues?.getOrNull(1)?.replace("&amp;", "&")?.trim()
            if (!rawUri.isNullOrBlank()) return rawUri
        }
        return null
    }

    private fun postSoap(urlStr: String, xml: String, username: String, password: String): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 900
                readTimeout = 1200
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/soap+xml; charset=utf-8")
                if (username.isNotBlank()) {
                    val basic = Base64.getEncoder().encodeToString("$username:$password".toByteArray(StandardCharsets.UTF_8))
                    setRequestProperty("Authorization", "Basic $basic")
                }
            }
            conn.outputStream.use { it.write(xml.toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            val text = if (code in 200..299) conn.inputStream.bufferedReader().readText() else null
            conn.disconnect()
            text
        }.getOrNull()
    }

    private fun stripUserInfoFromRtsp(url: String): String =
        url.replace(Regex("""^(rtsps?://)[^/@]+@""", RegexOption.IGNORE_CASE), "$1")

    private fun extractUserPassFromRtsp(url: String): Pair<String, String>? {
        val m = Regex("""^rtsps?://([^:/@]+)(?::([^@]*))?@""", RegexOption.IGNORE_CASE).find(url.trim())
            ?: return null
        return m.groupValues[1] to m.groupValues[2]
    }

    private fun buildAuthSegment(username: String, password: String): String {
        if (username.isBlank()) return ""
        val u = encodeUserInfo(username)
        val p = if (password.isNotEmpty()) ":${encodeUserInfo(password)}" else ""
        return "$u$p@"
    }

    private fun encodeUserInfo(raw: String): String =
        URLEncoder.encode(raw, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
