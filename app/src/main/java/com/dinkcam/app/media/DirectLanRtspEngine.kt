package com.dinkcam.app.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class DirectRtspProbeInfo(
    val rtspUrl: String,
    val videoCodec: String,
    val audioCodec: String?,
    val width: Int?,
    val height: Int?,
    val message: String
)

/**
 * Direct Wi-Fi LAN RTSP Engine for Android (`com.dinkcam.app`).
 *
 * Allows an Android phone on the venue's Wi-Fi to probe, view, and record local LAN CCTV cameras
 * (e.g. Dahua, Imou, Hikvision, Tapo, Reolink on `192.168.x.x` / `10.x.x.x` / `172.16-31.x.x`)
 * directly over TCP port 554/8554 WITHOUT router port forwarding or an on-site PC, while uploading
 * finished MP4 match recordings to Production Laravel Cloud -> FFmpeg Highlight Splicing -> Google Drive -> Email.
 */
object DirectLanRtspEngine {

    private val ANNEX_B_START_CODE = byteArrayOf(0x00, 0x00, 0x00, 0x01)

    fun isPrivateLanHost(hostOrIp: String?): Boolean {
        val host = hostOrIp?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: return false
        if (host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2") return false
        if (host.endsWith(".local") || host.endsWith(".lan")) return true

        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            if (a == 10) return true
            if (a == 192 && b == 168) return true
            if (a == 172 && b in 16..31) return true
            if (a == 169 && b == 254) return true
        }
        return false
    }

    fun isCourtOnPrivateLan(cameraIp: String?, rtspUrl: String?): Boolean {
        if (isPrivateLanHost(cameraIp)) return true
        val (parsedHost, _) = RtspUrlHelper.parseIpAndPortFromRtsp(rtspUrl.orEmpty())
        return isPrivateLanHost(parsedHost)
    }

    fun hasMaskedPassword(rtspUrl: String?): Boolean {
        if (rtspUrl.isNullOrBlank()) return false
        return rtspUrl.contains(":****@")
    }

    /**
     * Builds a complete unmasked RTSP URL from court fields + optional resolved credentials.
     */
    fun buildFullRtspUrl(
        rawRtspUrl: String?,
        ip: String?,
        port: Int,
        username: String?,
        password: String?
    ): String? {
        var rtsp = rawRtspUrl?.trim().orEmpty()
        val cleanIp = ip?.trim().orEmpty()
        val effectivePort = if (port > 0) port else 554
        val user = username?.trim().orEmpty()
        val pass = password.orEmpty()

        if (rtsp.contains(":****@") && pass.isNotEmpty()) {
            val encPass = encodeRtspCredential(pass)
            rtsp = rtsp.replace(
                Regex("""^(rtsps?://[^:/@]+):\*{4}@""", RegexOption.IGNORE_CASE),
                "$1:$encPass@"
            )
        }

        if (rtsp.startsWith("rtsp://", ignoreCase = true) || rtsp.startsWith("rtsps://", ignoreCase = true)) {
            var url = rtsp
            if (user.isNotEmpty() && !url.contains("@")) {
                val auth = encodeRtspCredential(user) +
                    (if (pass.isNotEmpty()) ":${encodeRtspCredential(pass)}" else "") + "@"
                url = url.replaceFirst(Regex("""^(rtsps?://)""", RegexOption.IGNORE_CASE), "$1$auth")
            } else if (pass.isNotEmpty() && url.contains("@")) {
                // If URL had username without password or needs password update
                val m = Regex("""^(rtsps?://)([^:/@]+)@(.*)$""", RegexOption.IGNORE_CASE).find(url)
                if (m != null) {
                    url = "${m.groupValues[1]}${m.groupValues[2]}:${encodeRtspCredential(pass)}@${m.groupValues[3]}"
                }
            }
            if (cleanIp.isNotEmpty()) {
                url = RtspUrlHelper.syncRtspFromIpPort(url, cleanIp, effectivePort.toString())
            }
            return if (hasMaskedPassword(url)) null else url
        }

        if (cleanIp.isEmpty()) return null
        val path = when {
            rtsp.isEmpty() -> "/live/ch0"
            rtsp.startsWith("/") -> rtsp
            else -> "/$rtsp"
        }
        val auth = if (user.isNotEmpty()) {
            encodeRtspCredential(user) + (if (pass.isNotEmpty()) ":${encodeRtspCredential(pass)}" else "") + "@"
        } else ""

        return "rtsp://$auth$cleanIp:$effectivePort$path"
    }

    private fun encodeRtspCredential(raw: String): String {
        // Keep safe unreserved chars intact; percent-encode @, :, /, ?, #, space, etc.
        return URLEncoder.encode(raw, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    internal data class ParsedRtspEndpoint(
        val scheme: String,
        val host: String,
        val port: Int,
        val username: String?,
        val password: String?,
        val cleanUri: String
    )

    internal fun parseRtspEndpoint(rtspUrl: String): ParsedRtspEndpoint {
        val trimmed = rtspUrl.trim()
        val match = Regex("""^(rtsps?)://([^/?#]+)(.*)$""", RegexOption.IGNORE_CASE).find(trimmed)
            ?: throw IllegalArgumentException("Invalid RTSP URL format")

        val scheme = match.groupValues[1].lowercase(Locale.US)
        val authority = match.groupValues[2]
        val pathAndQuery = match.groupValues[3].ifBlank { "/" }

        val atIdx = authority.lastIndexOf('@')
        var user: String? = null
        var pass: String? = null
        val hostPort = if (atIdx != -1) {
            val userInfo = authority.substring(0, atIdx)
            val colonIdx = userInfo.indexOf(':')
            if (colonIdx != -1) {
                user = safeDecode(userInfo.substring(0, colonIdx))
                pass = safeDecode(userInfo.substring(colonIdx + 1))
            } else {
                user = safeDecode(userInfo)
            }
            authority.substring(atIdx + 1)
        } else {
            authority
        }

        val hpMatch = Regex("""^(\[[^\]]+\]|[^:]+)(?::(\d+))?$""").find(hostPort)
            ?: throw IllegalArgumentException("Invalid RTSP host/port in URL")
        val host = hpMatch.groupValues[1].removeSurrounding("[", "]")
        val port = hpMatch.groupValues[2].toIntOrNull()?.takeIf { it > 0 } ?: 554
        val cleanUri = "$scheme://$host:$port$pathAndQuery"

        return ParsedRtspEndpoint(
            scheme = scheme,
            host = host,
            port = port,
            username = user,
            password = pass,
            cleanUri = cleanUri
        )
    }

    private fun safeDecode(s: String): String =
        runCatching { URLDecoder.decode(s, StandardCharsets.UTF_8.name()) }.getOrDefault(s)

    /**
     * Probes an RTSP camera directly over the Android device's active Wi-Fi connection.
     * Supports Basic & RFC 2617 Digest Authentication (Dahua / Imou / Hikvision / ONVIF).
     */
    suspend fun probeStream(rtspUrl: String, timeoutMs: Int = 6000): Result<DirectRtspProbeInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val ep = parseRtspEndpoint(rtspUrl)
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.soTimeout = timeoutMs
                    socket.connect(InetSocketAddress(ep.host, ep.port), timeoutMs)

                    val client = RtspWireClient(socket.getInputStream(), socket.getOutputStream(), ep)
                    // 1. OPTIONS
                    client.executeWithAuth("OPTIONS", ep.cleanUri, emptyMap())

                    // 2. DESCRIBE (Dahua/Imou typically issues 401 Digest challenge here)
                    val descResp = client.executeWithAuth(
                        method = "DESCRIBE",
                        uri = ep.cleanUri,
                        extraHeaders = mapOf("Accept" to "application/sdp")
                    )

                    if (descResp.statusCode == 401) {
                        throw IllegalStateException("RTSP authentication failed (401 Unauthorized). Check camera username & password.")
                    }
                    if (descResp.statusCode == 404) {
                        throw IllegalStateException("RTSP stream path not found (404). Check the camera RTSP path.")
                    }
                    if (descResp.statusCode !in 200..299) {
                        throw IllegalStateException("RTSP camera returned HTTP/RTSP ${descResp.statusCode} ${descResp.statusText}")
                    }

                    val sdp = SdpParser.parse(descResp.body, descResp.contentBase ?: ep.cleanUri)
                    val video = sdp.videoTrack
                        ?: throw IllegalStateException("Connected to RTSP camera, but no video track was advertised in SDP.")

                    val resPart = if (video.width != null && video.height != null) {
                        "${video.width}x${video.height} "
                    } else ""
                    val details = "$resPart${video.codec.uppercase(Locale.US)}"

                    DirectRtspProbeInfo(
                        rtspUrl = rtspUrl,
                        videoCodec = video.codec,
                        audioCodec = sdp.audioTrack?.codec,
                        width = video.width,
                        height = video.height,
                        message = "Direct Wi-Fi RTSP live ($details)"
                    )
                }
            }
        }

    // ================= RTSP WIRE PROTOCOL + DIGEST AUTH + SDP PARSER =================

    internal data class RtspResponse(
        val statusCode: Int,
        val statusText: String,
        val headers: Map<String, List<String>>,
        val body: String
    ) {
        fun header(name: String): String? =
            headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

        fun headersAll(name: String): List<String> =
            headers.entries.filter { it.key.equals(name, ignoreCase = true) }.flatMap { it.value }

        val contentBase: String?
            get() = header("Content-Base")?.trim() ?: header("Content-Location")?.trim()
    }

    internal class RtspAuthChallenge(
        val scheme: String, // "Digest" or "Basic"
        val realm: String,
        val nonce: String,
        val qop: String?,
        val opaque: String?
    ) {
        private var ncCounter = 1

        fun buildAuthorizationHeader(
            method: String,
            uri: String,
            username: String,
            password: String
        ): String {
            if (scheme.equals("Basic", ignoreCase = true)) {
                val token = Base64.encodeToString(
                    "$username:$password".toByteArray(StandardCharsets.UTF_8),
                    Base64.NO_WRAP
                )
                return "Basic $token"
            }

            val ha1 = md5Hex("$username:$realm:$password")
            val ha2 = md5Hex("$method:$uri")
            val useQopAuth = qop?.split(',')?.map { it.trim() }?.any { it.equals("auth", ignoreCase = true) } == true

            val responseHash: String
            val qopFields: String
            if (useQopAuth) {
                val nc = String.format(Locale.US, "%08x", ncCounter++)
                val cnonce = "dinkcam01"
                responseHash = md5Hex("$ha1:$nonce:$nc:$cnonce:auth:$ha2")
                qopFields = ", qop=auth, nc=$nc, cnonce=\"$cnonce\""
            } else {
                responseHash = md5Hex("$ha1:$nonce:$ha2")
                qopFields = ""
            }

            val opaquePart = if (!opaque.isNullOrBlank()) ", opaque=\"$opaque\"" else ""
            return "Digest username=\"$username\", realm=\"$realm\", nonce=\"$nonce\", uri=\"$uri\", response=\"$responseHash\"$qopFields$opaquePart"
        }

        private fun md5Hex(input: String): String {
            val bytes = MessageDigest.getInstance("MD5").digest(input.toByteArray(StandardCharsets.UTF_8))
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
            }
            return sb.toString()
        }

        companion object {
            fun parseFromHeaders(wwwAuthHeaders: List<String>): RtspAuthChallenge? {
                if (wwwAuthHeaders.isEmpty()) return null
                // Prefer Digest over Basic when camera advertises both
                val digestLine = wwwAuthHeaders.firstOrNull { it.trim().startsWith("Digest", ignoreCase = true) }
                if (digestLine != null) {
                    val realm = extractQuotedParam(digestLine, "realm") ?: ""
                    val nonce = extractQuotedParam(digestLine, "nonce") ?: ""
                    val qop = extractQuotedParam(digestLine, "qop")
                    val opaque = extractQuotedParam(digestLine, "opaque")
                    return RtspAuthChallenge("Digest", realm, nonce, qop, opaque)
                }
                val basicLine = wwwAuthHeaders.firstOrNull { it.trim().startsWith("Basic", ignoreCase = true) }
                if (basicLine != null) {
                    val realm = extractQuotedParam(basicLine, "realm") ?: ""
                    return RtspAuthChallenge("Basic", realm, "", null, null)
                }
                return null
            }

            private fun extractQuotedParam(header: String, key: String): String? {
                val quoted = Regex("""\b$key\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE).find(header)
                if (quoted != null) return quoted.groupValues[1]
                val unquoted = Regex("""\b$key\s*=\s*([^\s,]+)""", RegexOption.IGNORE_CASE).find(header)
                return unquoted?.groupValues?.get(1)
            }
        }
    }

    internal class RtspWireClient(
        private val input: InputStream,
        private val output: OutputStream,
        private val endpoint: ParsedRtspEndpoint
    ) {
        private var cseq = 1
        var activeChallenge: RtspAuthChallenge? = null
        var sessionId: String? = null
        var sessionTimeoutSec: Int = 60

        @Synchronized
        fun sendRawRequest(
            method: String,
            uri: String,
            extraHeaders: Map<String, String> = emptyMap()
        ) {
            val seq = cseq++
            val sb = StringBuilder()
            sb.append("$method $uri RTSP/1.0\r\n")
            sb.append("CSeq: $seq\r\n")
            sb.append("User-Agent: DinkCam-Android/1.0\r\n")
            val session = sessionId
            if (!session.isNullOrBlank() && !extraHeaders.keys.any { it.equals("Session", true) }) {
                sb.append("Session: $session\r\n")
            }
            val challenge = activeChallenge
            if (challenge != null && !endpoint.username.isNullOrBlank()) {
                val authVal = challenge.buildAuthorizationHeader(
                    method = method,
                    uri = uri,
                    username = endpoint.username,
                    password = endpoint.password.orEmpty()
                )
                sb.append("Authorization: $authVal\r\n")
            }
            for ((k, v) in extraHeaders) {
                sb.append("$k: $v\r\n")
            }
            sb.append("\r\n")
            output.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
            output.flush()
        }

        fun executeWithAuth(
            method: String,
            uri: String,
            extraHeaders: Map<String, String> = emptyMap()
        ): RtspResponse {
            sendRawRequest(method, uri, extraHeaders)
            var resp = readRtspResponse()
            if (resp.statusCode == 401 && !endpoint.username.isNullOrBlank()) {
                val challenge = RtspAuthChallenge.parseFromHeaders(resp.headersAll("WWW-Authenticate"))
                if (challenge != null) {
                    activeChallenge = challenge
                    sendRawRequest(method, uri, extraHeaders)
                    resp = readRtspResponse()
                }
            }
            resp.header("Session")?.let { rawSess ->
                val parts = rawSess.split(';')
                val cleanId = parts[0].trim()
                if (cleanId.isNotEmpty()) {
                    sessionId = cleanId
                }
                for (p in parts.drop(1)) {
                    val tm = Regex("""timeout\s*=\s*(\d+)""", RegexOption.IGNORE_CASE).find(p)
                    if (tm != null) {
                        sessionTimeoutSec = tm.groupValues[1].toIntOrNull()?.coerceAtLeast(15) ?: 60
                    }
                }
            }
            return resp
        }

        fun readRtspResponse(): RtspResponse {
            // Skip any interleaved '$' RTP packets if a response arrives mid-stream
            var first = input.read()
            while (first == 0x24) {
                val ch = input.read()
                val hi = input.read()
                val lo = input.read()
                if (ch < 0 || hi < 0 || lo < 0) throw EOFException("Unexpected EOF in RTP header")
                val len = ((hi and 0xFF) shl 8) or (lo and 0xFF)
                skipFully(input, len)
                first = input.read()
            }
            if (first < 0) throw EOFException("RTSP connection closed by camera")

            val statusLine = readLineWithFirstByte(first)
            val statusMatch = Regex("""^RTSP/1\.\d\s+(\d{3})\s*(.*)$""", RegexOption.IGNORE_CASE).find(statusLine.trim())
                ?: throw IOException("Invalid RTSP status line: $statusLine")
            val code = statusMatch.groupValues[1].toInt()
            val text = statusMatch.groupValues[2].trim()

            val headers = LinkedHashMap<String, MutableList<String>>()
            while (true) {
                val line = readLineFromStream()
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim()
                    val value = line.substring(colon + 1).trim()
                    headers.getOrPut(key) { mutableListOf() }.add(value)
                }
            }

            val contentLen = headers.entries
                .firstOrNull { it.key.equals("Content-Length", ignoreCase = true) }
                ?.value?.firstOrNull()?.toIntOrNull() ?: 0

            val body = if (contentLen > 0) {
                val buf = ByteArray(contentLen)
                readFully(input, buf, 0, contentLen)
                String(buf, StandardCharsets.UTF_8)
            } else ""

            return RtspResponse(code, text, headers, body)
        }

        private fun readLineWithFirstByte(firstByte: Int): String {
            val baos = ByteArrayOutputStream(128)
            if (firstByte != '\r'.code && firstByte != '\n'.code) {
                baos.write(firstByte)
            }
            while (true) {
                val b = input.read()
                if (b < 0 || b == '\n'.code) break
                if (b != '\r'.code) baos.write(b)
            }
            return String(baos.toByteArray(), StandardCharsets.UTF_8)
        }

        private fun readLineFromStream(): String {
            val baos = ByteArrayOutputStream(128)
            while (true) {
                val b = input.read()
                if (b < 0) {
                    if (baos.size() == 0) throw EOFException("RTSP stream ended")
                    break
                }
                if (b == '\n'.code) break
                if (b != '\r'.code) baos.write(b)
            }
            return String(baos.toByteArray(), StandardCharsets.UTF_8)
        }
    }

    internal data class SdpVideoTrack(
        val controlUri: String,
        val payloadType: Int,
        val codec: String, // "h264" or "hevc"
        val clockRate: Int,
        val sps: ByteArray?,
        val pps: ByteArray?,
        val vps: ByteArray?,
        val width: Int?,
        val height: Int?
    )

    internal data class SdpAudioTrack(
        val controlUri: String,
        val payloadType: Int,
        val codec: String, // "aac", "pcma", "pcmu", etc.
        val sampleRate: Int,
        val channels: Int,
        val aacConfigBytes: ByteArray?,
        val sizeLength: Int = 13,
        val indexLength: Int = 3
    )

    internal data class ParsedSdp(
        val videoTrack: SdpVideoTrack?,
        val audioTrack: SdpAudioTrack?
    )

    internal object SdpParser {
        fun parse(sdpText: String, baseUri: String): ParsedSdp {
            var sessionControl: String? = null
            var currentMedia: String? = null
            var currentDefaultPt = -1
            var mediaControl: String? = null
            var rtpmapCodec = ""
            var rtpmapClock = 90000
            var rtpmapChannels = 1
            var fmtpLine = ""
            var framesizeW: Int? = null
            var framesizeH: Int? = null

            var videoTrack: SdpVideoTrack? = null
            var audioTrack: SdpAudioTrack? = null

            fun finalizeSection() {
                if (currentMedia == "video" && videoTrack == null) {
                    val upper = rtpmapCodec.uppercase(Locale.US)
                    val normCodec = when {
                        upper == "H264" || (upper.isEmpty() && currentDefaultPt == 96) -> "h264"
                        upper == "H265" || upper == "HEVC" -> "hevc"
                        else -> null
                    }
                    if (normCodec != null) {
                        var sps: ByteArray? = null
                        var pps: ByteArray? = null
                        var vps: ByteArray? = null
                        var w = framesizeW
                        var h = framesizeH

                        if (normCodec == "h264") {
                            val sprop = Regex("""sprop-parameter-sets=([^\s;]+)""", RegexOption.IGNORE_CASE)
                                .find(fmtpLine)?.groupValues?.getOrNull(1)
                            if (!sprop.isNullOrBlank()) {
                                val parts = sprop.split(',')
                                parts.getOrNull(0)?.let { b64 ->
                                    runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()?.let { raw ->
                                        sps = prependStartCode(raw)
                                        H264SpsDimensionsParser.parse(raw)?.let { (sw, sh) ->
                                            w = sw
                                            h = sh
                                        }
                                    }
                                }
                                parts.getOrNull(1)?.let { b64 ->
                                    runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()?.let { raw ->
                                        pps = prependStartCode(raw)
                                    }
                                }
                            }
                        } else if (normCodec == "hevc") {
                            Regex("""sprop-vps=([^\s;]+)""", RegexOption.IGNORE_CASE).find(fmtpLine)?.groupValues?.getOrNull(1)?.let {
                                vps = runCatching { prependStartCode(Base64.decode(it, Base64.DEFAULT)) }.getOrNull()
                            }
                            Regex("""sprop-sps=([^\s;]+)""", RegexOption.IGNORE_CASE).find(fmtpLine)?.groupValues?.getOrNull(1)?.let {
                                sps = runCatching { prependStartCode(Base64.decode(it, Base64.DEFAULT)) }.getOrNull()
                            }
                            Regex("""sprop-pps=([^\s;]+)""", RegexOption.IGNORE_CASE).find(fmtpLine)?.groupValues?.getOrNull(1)?.let {
                                pps = runCatching { prependStartCode(Base64.decode(it, Base64.DEFAULT)) }.getOrNull()
                            }
                        }

                        videoTrack = SdpVideoTrack(
                            controlUri = resolveControlUri(baseUri, mediaControl ?: sessionControl),
                            payloadType = currentDefaultPt,
                            codec = normCodec,
                            clockRate = if (rtpmapClock > 0) rtpmapClock else 90000,
                            sps = sps,
                            pps = pps,
                            vps = vps,
                            width = w,
                            height = h
                        )
                    }
                } else if (currentMedia == "audio" && audioTrack == null) {
                    val upper = rtpmapCodec.uppercase(Locale.US)
                    val normCodec = when {
                        upper == "MPEG4-GENERIC" || upper.contains("MP4A") -> "aac"
                        upper == "PCMA" -> "pcma"
                        upper == "PCMU" -> "pcmu"
                        upper.isNotBlank() -> upper.lowercase(Locale.US)
                        else -> null
                    }
                    if (normCodec != null) {
                        val cfgHex = Regex("""\bconfig=([0-9A-Fa-f]+)""", RegexOption.IGNORE_CASE)
                            .find(fmtpLine)?.groupValues?.getOrNull(1)
                        val cfgBytes = cfgHex?.takeIf { it.length >= 4 && it.length % 2 == 0 }?.let { hex ->
                            ByteArray(hex.length / 2) { idx ->
                                hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
                            }
                        }
                        val sizeLen = Regex("""\bsizeLength=(\d+)""", RegexOption.IGNORE_CASE)
                            .find(fmtpLine)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 13
                        val idxLen = Regex("""\bindexLength=(\d+)""", RegexOption.IGNORE_CASE)
                            .find(fmtpLine)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 3

                        audioTrack = SdpAudioTrack(
                            controlUri = resolveControlUri(baseUri, mediaControl ?: sessionControl),
                            payloadType = currentDefaultPt,
                            codec = normCodec,
                            sampleRate = if (rtpmapClock > 0) rtpmapClock else 16000,
                            channels = rtpmapChannels.coerceAtLeast(1),
                            aacConfigBytes = cfgBytes,
                            sizeLength = sizeLen,
                            indexLength = idxLen
                        )
                    }
                }
            }

            sdpText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
                when {
                    line.startsWith("m=") -> {
                        finalizeSection()
                        val tokens = line.substring(2).trim().split(Regex("""\s+"""))
                        currentMedia = tokens.getOrNull(0)?.lowercase(Locale.US)
                        currentDefaultPt = tokens.getOrNull(3)?.toIntOrNull() ?: -1
                        mediaControl = null
                        rtpmapCodec = ""
                        rtpmapClock = if (currentMedia == "video") 90000 else 8000
                        rtpmapChannels = 1
                        fmtpLine = ""
                        framesizeW = null
                        framesizeH = null
                    }
                    line.startsWith("a=control:", ignoreCase = true) -> {
                        val ctrl = line.substringAfter(':').trim()
                        if (currentMedia == null) {
                            if (ctrl != "*") sessionControl = ctrl
                        } else {
                            mediaControl = ctrl
                        }
                    }
                    line.startsWith("a=rtpmap:", ignoreCase = true) -> {
                        val rest = line.substringAfter(':').trim()
                        val sp = rest.split(Regex("""\s+"""), limit = 2)
                        if (sp.size == 2) {
                            val encParts = sp[1].split('/')
                            rtpmapCodec = encParts.getOrNull(0)?.trim().orEmpty()
                            rtpmapClock = encParts.getOrNull(1)?.trim()?.toIntOrNull() ?: rtpmapClock
                            rtpmapChannels = encParts.getOrNull(2)?.trim()?.toIntOrNull() ?: 1
                        }
                    }
                    line.startsWith("a=fmtp:", ignoreCase = true) -> {
                        fmtpLine += " " + line.substringAfter(' ', "")
                    }
                    line.startsWith("a=framesize:", ignoreCase = true) ||
                        line.startsWith("a=x-dimensions:", ignoreCase = true) -> {
                        val nums = Regex("""(\d+)\s*[-,xX]\s*(\d+)""").find(line)
                        if (nums != null) {
                            framesizeW = nums.groupValues[1].toIntOrNull()
                            framesizeH = nums.groupValues[2].toIntOrNull()
                        }
                    }
                }
            }
            finalizeSection()

            return ParsedSdp(videoTrack, audioTrack)
        }

        private fun resolveControlUri(baseUri: String, control: String?): String {
            val cleanBase = baseUri.trim()
            if (control.isNullOrBlank() || control == "*") return cleanBase
            if (control.startsWith("rtsp://", ignoreCase = true) ||
                control.startsWith("rtsps://", ignoreCase = true)
            ) {
                return control
            }
            return if (cleanBase.endsWith("/")) {
                "$cleanBase${control.trimStart('/')}"
            } else {
                "$cleanBase/$control"
            }
        }
    }

    internal fun prependStartCode(rawNal: ByteArray): ByteArray {
        if (rawNal.size >= 4 &&
            rawNal[0] == 0.toByte() &&
            rawNal[1] == 0.toByte() &&
            rawNal[2] == 0.toByte() &&
            rawNal[3] == 1.toByte()
        ) {
            return rawNal
        }
        if (rawNal.size >= 3 &&
            rawNal[0] == 0.toByte() &&
            rawNal[1] == 0.toByte() &&
            rawNal[2] == 1.toByte()
        ) {
            val out = ByteArray(rawNal.size + 1)
            System.arraycopy(ANNEX_B_START_CODE, 0, out, 0, 4)
            System.arraycopy(rawNal, 3, out, 4, rawNal.size - 3)
            return out
        }
        val out = ByteArray(rawNal.size + 4)
        System.arraycopy(ANNEX_B_START_CODE, 0, out, 0, 4)
        System.arraycopy(rawNal, 0, out, 4, rawNal.size)
        return out
    }

    /**
     * Minimal H.264 SPS RBSP Exp-Golomb parser to extract exact pixel width & height.
     */
    internal object H264SpsDimensionsParser {
        fun parse(nalWithoutStartCode: ByteArray): Pair<Int, Int>? = runCatching {
            val startOffset = when {
                nalWithoutStartCode.size >= 5 &&
                    nalWithoutStartCode[0] == 0.toByte() &&
                    nalWithoutStartCode[1] == 0.toByte() &&
                    nalWithoutStartCode[2] == 0.toByte() &&
                    nalWithoutStartCode[3] == 1.toByte() -> 4
                else -> 0
            }
            if (nalWithoutStartCode.size - startOffset < 4) return null
            val nalType = nalWithoutStartCode[startOffset].toInt() and 0x1F
            if (nalType != 7) return null

            // Remove emulation prevention bytes (0x00 0x00 0x03 -> 0x00 0x00)
            val rbsp = ByteArrayOutputStream(nalWithoutStartCode.size)
            var zeroCount = 0
            for (i in (startOffset + 1) until nalWithoutStartCode.size) {
                val b = nalWithoutStartCode[i].toInt() and 0xFF
                if (zeroCount == 2 && b == 0x03) {
                    zeroCount = 0
                    continue
                }
                rbsp.write(b)
                zeroCount = if (b == 0) zeroCount + 1 else 0
            }

            val br = BitReader(rbsp.toByteArray())
            val profileIdc = br.readBits(8)
            br.readBits(8) // constraint flags
            br.readBits(8) // level_idc
            br.readUE() // seq_parameter_set_id

            var chromaFormatIdc = 1
            if (profileIdc in intArrayOf(100, 110, 122, 244, 44, 83, 86, 118, 128, 138, 139, 134, 135)) {
                chromaFormatIdc = br.readUE()
                if (chromaFormatIdc == 3) {
                    br.readBits(1) // separate_colour_plane_flag
                }
                br.readUE() // bit_depth_luma_minus8
                br.readUE() // bit_depth_chroma_minus8
                br.readBits(1) // qpprime_y_zero_transform_bypass_flag
                val seqScalingMatrixPresent = br.readBits(1)
                if (seqScalingMatrixPresent == 1) {
                    val count = if (chromaFormatIdc != 3) 8 else 12
                    for (idx in 0 until count) {
                        if (br.readBits(1) == 1) {
                            skipScalingList(br, if (idx < 6) 16 else 64)
                        }
                    }
                }
            }

            br.readUE() // log2_max_frame_num_minus4
            val picOrderCntType = br.readUE()
            if (picOrderCntType == 0) {
                br.readUE() // log2_max_pic_order_cnt_lsb_minus4
            } else if (picOrderCntType == 1) {
                br.readBits(1)
                br.readSE()
                br.readSE()
                val numRef = br.readUE()
                repeat(numRef) { br.readSE() }
            }

            br.readUE() // max_num_ref_frames
            br.readBits(1) // gaps_in_frame_num_value_allowed_flag
            val picWidthInMbsMinus1 = br.readUE()
            val picHeightInMapUnitsMinus1 = br.readUE()
            val frameMbsOnlyFlag = br.readBits(1)
            if (frameMbsOnlyFlag == 0) {
                br.readBits(1) // mb_adaptive_frame_field_flag
            }
            br.readBits(1) // direct_8x8_inference_flag
            val frameCroppingFlag = br.readBits(1)
            var cropLeft = 0
            var cropRight = 0
            var cropTop = 0
            var cropBottom = 0
            if (frameCroppingFlag == 1) {
                cropLeft = br.readUE()
                cropRight = br.readUE()
                cropTop = br.readUE()
                cropBottom = br.readUE()
            }

            val cropUnitX: Int
            val cropUnitY: Int
            if (chromaFormatIdc == 0) {
                cropUnitX = 1
                cropUnitY = 2 - frameMbsOnlyFlag
            } else {
                val subWidthC = if (chromaFormatIdc == 3) 1 else 2
                val subHeightC = if (chromaFormatIdc == 1) 2 else 1
                cropUnitX = subWidthC
                cropUnitY = subHeightC * (2 - frameMbsOnlyFlag)
            }

            val width = (picWidthInMbsMinus1 + 1) * 16 - cropUnitX * (cropLeft + cropRight)
            val height = (2 - frameMbsOnlyFlag) * (picHeightInMapUnitsMinus1 + 1) * 16 - cropUnitY * (cropTop + cropBottom)
            if (width in 64..7680 && height in 64..4320) width to height else null
        }.getOrNull()

        private fun skipScalingList(br: BitReader, size: Int) {
            var lastScale = 8
            var nextScale = 8
            for (j in 0 until size) {
                if (nextScale != 0) {
                    val deltaScale = br.readSE()
                    nextScale = (lastScale + deltaScale + 256) % 256
                }
                lastScale = if (nextScale == 0) lastScale else nextScale
            }
        }

        private class BitReader(private val data: ByteArray) {
            private var bitPos = 0

            fun readBits(n: Int): Int {
                var res = 0
                repeat(n) {
                    val byteIdx = bitPos ushr 3
                    if (byteIdx >= data.size) throw EOFException()
                    val bitOffset = 7 - (bitPos and 7)
                    res = (res shl 1) or ((data[byteIdx].toInt() ushr bitOffset) and 1)
                    bitPos++
                }
                return res
            }

            fun readUE(): Int {
                var leadingZeros = 0
                while (readBits(1) == 0 && leadingZeros < 31) {
                    leadingZeros++
                }
                if (leadingZeros == 0) return 0
                return ((1 shl leadingZeros) - 1) + readBits(leadingZeros)
            }

            fun readSE(): Int {
                val codeNum = readUE()
                val abs = (codeNum + 1) ushr 1
                return if ((codeNum and 1) == 1) abs else -abs
            }
        }
    }

    internal fun readFully(input: InputStream, buf: ByteArray, offset: Int, length: Int) {
        var readTotal = 0
        while (readTotal < length) {
            val n = input.read(buf, offset + readTotal, length - readTotal)
            if (n < 0) throw EOFException("Stream ended while reading $length bytes")
            readTotal += n
        }
    }

    internal fun skipFully(input: InputStream, length: Int) {
        val scratch = ByteArray(minOf(length, 4096))
        var remaining = length
        while (remaining > 0) {
            val n = input.read(scratch, 0, minOf(remaining, scratch.size))
            if (n < 0) throw EOFException("Stream ended while skipping bytes")
            remaining -= n
        }
    }

    // ================= MULTI-COURT DIRECT WI-FI RTSP -> MP4 RECORDER =================

    class DirectLanRtspRecorder {

        private class ActiveCourtRecorder(
            val courtId: String,
            val rtspUrl: String,
            val outputFile: File,
            val keepRunning: AtomicBoolean = AtomicBoolean(true),
            val startedSignal: CompletableDeferred<Result<Unit>> = CompletableDeferred(),
            val finishedSignal: CompletableDeferred<Result<File>> = CompletableDeferred()
        ) {
            @Volatile
            var activeSocket: Socket? = null
            var job: Job? = null
        }

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val activeJobs = ConcurrentHashMap<String, ActiveCourtRecorder>()
        @Volatile
        private var wifiLock: WifiManager.WifiLock? = null

        @Suppress("DEPRECATION")
        private fun acquireWifiLockIfNeeded(context: Context) {
            runCatching {
                if (wifiLock == null) {
                    val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    wifiLock = wm?.createWifiLock(mode, "DinkCam:DirectLanRtspLock")?.apply {
                        setReferenceCounted(false)
                    }
                }
                if (wifiLock?.isHeld == false) {
                    wifiLock?.acquire()
                }
            }
        }

        private fun releaseWifiLockIfIdle() {
            if (activeJobs.isEmpty()) {
                runCatching {
                    if (wifiLock?.isHeld == true) wifiLock?.release()
                }
            }
        }

        fun isCourtRecording(courtId: String): Boolean = activeJobs.containsKey(courtId)

        suspend fun startRecording(
            context: Context,
            courtId: String,
            rtspUrl: String
        ): Result<Unit> = withContext(Dispatchers.IO) {
            // Stop any stale session for this court first
            if (activeJobs.containsKey(courtId)) {
                stopRecording(courtId)
            }
            acquireWifiLockIfNeeded(context)

            val outDir = File(context.filesDir, "pending_recordings").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val safeCourt = courtId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val outputFile = File(outDir, "rtsp_${safeCourt}_$stamp.mp4")

            val rec = ActiveCourtRecorder(
                courtId = courtId,
                rtspUrl = rtspUrl,
                outputFile = outputFile
            )
            activeJobs[courtId] = rec

            rec.job = scope.launch {
                runRecordingLoop(rec)
            }

            val waitStart = withTimeoutOrNull(14_000L) {
                rec.startedSignal.await()
            }

            if (waitStart == null) {
                rec.keepRunning.set(false)
                runCatching { rec.activeSocket?.close() }
                activeJobs.remove(courtId)
                releaseWifiLockIfIdle()
                runCatching { outputFile.delete() }
                return@withContext Result.failure(
                    IllegalStateException("Timed out waiting for video frames from RTSP camera over Wi-Fi.")
                )
            }

            waitStart.onFailure {
                rec.keepRunning.set(false)
                runCatching { rec.activeSocket?.close() }
                activeJobs.remove(courtId)
                releaseWifiLockIfIdle()
                runCatching { outputFile.delete() }
            }

            waitStart
        }

        suspend fun stopRecording(courtId: String): Result<File> = withContext(Dispatchers.IO) {
            val rec = activeJobs.remove(courtId)
                ?: return@withContext Result.failure(IllegalStateException("No active direct Wi-Fi RTSP recording for court."))

            rec.keepRunning.set(false)
            val result = withTimeoutOrNull(6_000L) {
                rec.finishedSignal.await()
            } ?: run {
                runCatching { rec.activeSocket?.close() }
                withTimeoutOrNull(2_500L) { rec.finishedSignal.await() }
                    ?: if (rec.outputFile.exists() && rec.outputFile.length() > 1024L) {
                        Result.success(rec.outputFile)
                    } else {
                        Result.failure(IllegalStateException("RTSP recorder timed out finalizing MP4."))
                    }
            }
            releaseWifiLockIfIdle()
            result
        }

        fun stopAll() {
            val ids = activeJobs.keys().toList()
            for (id in ids) {
                activeJobs.remove(id)?.let { rec ->
                    rec.keepRunning.set(false)
                    runCatching { rec.activeSocket?.close() }
                }
            }
            releaseWifiLockIfIdle()
        }

        private suspend fun runRecordingLoop(rec: ActiveCourtRecorder) {
            var muxer: MediaMuxer? = null
            var muxerStarted = false
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var videoSamplesWritten = 0L

            var spsNal: ByteArray? = null
            var ppsNal: ByteArray? = null
            var vpsNal: ByteArray? = null
            var videoWidth = 1920
            var videoHeight = 1080
            var videoCodec = "h264"

            var lastVideoPtsUs = 0L
            var lastAudioPtsUs = 0L
            var basePtsOffsetUs = 0L

            try {
                val ep = parseRtspEndpoint(rec.rtspUrl)

                while (rec.keepRunning.get()) {
                    val socket = Socket()
                    rec.activeSocket = socket
                    try {
                        socket.tcpNoDelay = true
                        socket.receiveBufferSize = 512 * 1024
                        socket.soTimeout = 8_000
                        socket.connect(InetSocketAddress(ep.host, ep.port), 6_000)

                        val input = socket.getInputStream()
                        val output = socket.getOutputStream()
                        val client = RtspWireClient(input, output, ep)

                        client.executeWithAuth("OPTIONS", ep.cleanUri)
                        val desc = client.executeWithAuth(
                            "DESCRIBE",
                            ep.cleanUri,
                            mapOf("Accept" to "application/sdp")
                        )
                        if (desc.statusCode !in 200..299) {
                            throw IllegalStateException("RTSP DESCRIBE failed (code ${desc.statusCode} ${desc.statusText})")
                        }

                        val sdp = SdpParser.parse(desc.body, desc.contentBase ?: ep.cleanUri)
                        val vTrack = sdp.videoTrack
                            ?: throw IllegalStateException("RTSP camera did not advertise an H.264/HEVC video stream.")

                        videoCodec = vTrack.codec
                        vTrack.sps?.let { spsNal = it }
                        vTrack.pps?.let { ppsNal = it }
                        vTrack.vps?.let { vpsNal = it }
                        if (vTrack.width != null && vTrack.height != null) {
                            videoWidth = vTrack.width
                            videoHeight = vTrack.height
                        }

                        // SETUP Video on interleaved TCP channels 0-1
                        val setupV = client.executeWithAuth(
                            "SETUP",
                            vTrack.controlUri,
                            mapOf("Transport" to "RTP/AVP/TCP;unicast;interleaved=0-1")
                        )
                        if (setupV.statusCode !in 200..299) {
                            throw IllegalStateException("RTSP video SETUP failed (code ${setupV.statusCode})")
                        }

                        // Optional AAC audio on interleaved TCP channels 2-3 (MediaMuxer MP4 supports AAC natively)
                        val aTrack = sdp.audioTrack?.takeIf { it.codec == "aac" && it.aacConfigBytes != null }
                        var audioEnabled = false
                        if (aTrack != null) {
                            val setupA = runCatching {
                                client.executeWithAuth(
                                    "SETUP",
                                    aTrack.controlUri,
                                    mapOf("Transport" to "RTP/AVP/TCP;unicast;interleaved=2-3")
                                )
                            }.getOrNull()
                            audioEnabled = setupA != null && setupA.statusCode in 200..299
                        }

                        val playResp = client.executeWithAuth(
                            "PLAY",
                            ep.cleanUri,
                            mapOf("Range" to "npt=0.000-")
                        )
                        if (playResp.statusCode !in 200..299) {
                            throw IllegalStateException("RTSP PLAY failed (code ${playResp.statusCode})")
                        }

                        var firstVideoRtpUnwrapped: Long? = null
                        var prevVideoRtp32: Long? = null
                        var videoRtpWrapAdd = 0L

                        var firstAudioRtpUnwrapped: Long? = null
                        var prevAudioRtp32: Long? = null
                        var audioRtpWrapAdd = 0L

                        val fuBuffer = ByteArrayOutputStream(256 * 1024)
                        var fuActive = false

                        val accessUnitBuffer = ByteArrayOutputStream(256 * 1024)
                        var currentAuTimestamp: Long? = null
                        var currentAuIsKeyFrame = false

                        val keepAliveIntervalMs = ((client.sessionTimeoutSec - 15).coerceIn(15, 30)) * 1000L
                        var lastKeepAliveMs = System.currentTimeMillis()
                        val bufInfo = MediaCodec.BufferInfo()

                        fun ensureMuxerStarted(): Boolean {
                            if (muxerStarted) return true
                            val readyParams = if (videoCodec == "hevc") {
                                vpsNal != null && spsNal != null && ppsNal != null
                            } else {
                                spsNal != null && ppsNal != null
                            }
                            if (!readyParams) return false

                            if (muxer == null) {
                                muxer = MediaMuxer(
                                    rec.outputFile.absolutePath,
                                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                                )
                            }
                            val m = muxer!!
                            val vFormat = if (videoCodec == "hevc") {
                                MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC, videoWidth, videoHeight).apply {
                                    val combined = ByteArray(vpsNal!!.size + spsNal!!.size + ppsNal!!.size)
                                    System.arraycopy(vpsNal!!, 0, combined, 0, vpsNal!!.size)
                                    System.arraycopy(spsNal!!, 0, combined, vpsNal!!.size, spsNal!!.size)
                                    System.arraycopy(ppsNal!!, 0, combined, vpsNal!!.size + spsNal!!.size, ppsNal!!.size)
                                    setByteBuffer("csd-0", ByteBuffer.wrap(combined))
                                }
                            } else {
                                MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, videoWidth, videoHeight).apply {
                                    setByteBuffer("csd-0", ByteBuffer.wrap(spsNal!!))
                                    setByteBuffer("csd-1", ByteBuffer.wrap(ppsNal!!))
                                }
                            }
                            videoTrackIndex = m.addTrack(vFormat)

                            if (audioEnabled && aTrack?.aacConfigBytes != null) {
                                runCatching {
                                    val aFormat = MediaFormat.createAudioFormat(
                                        MediaFormat.MIMETYPE_AUDIO_AAC,
                                        aTrack.sampleRate,
                                        aTrack.channels
                                    ).apply {
                                        setByteBuffer("csd-0", ByteBuffer.wrap(aTrack.aacConfigBytes))
                                    }
                                    audioTrackIndex = m.addTrack(aFormat)
                                }
                            }

                            m.start()
                            muxerStarted = true
                            return true
                        }

                        fun flushVideoAccessUnit(unwrappedRtpTs: Long) {
                            if (accessUnitBuffer.size() == 0) return
                            val bytes = accessUnitBuffer.toByteArray()
                            accessUnitBuffer.reset()
                            val isKey = currentAuIsKeyFrame
                            currentAuIsKeyFrame = false

                            if (!muxerStarted) {
                                if (!isKey || !ensureMuxerStarted()) {
                                    return
                                }
                            }

                            if (firstVideoRtpUnwrapped == null) {
                                firstVideoRtpUnwrapped = unwrappedRtpTs
                            }
                            val deltaTicks = (unwrappedRtpTs - firstVideoRtpUnwrapped!!).coerceAtLeast(0L)
                            var ptsUs = basePtsOffsetUs + (deltaTicks * 1_000_000L) / vTrack.clockRate.toLong()
                            if (videoSamplesWritten > 0 && ptsUs <= lastVideoPtsUs) {
                                ptsUs = lastVideoPtsUs + 1_000L
                            }
                            lastVideoPtsUs = ptsUs

                            val byteBuf = ByteBuffer.wrap(bytes)
                            bufInfo.set(
                                0,
                                bytes.size,
                                ptsUs,
                                if (isKey) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                            )
                            muxer?.writeSampleData(videoTrackIndex, byteBuf, bufInfo)
                            videoSamplesWritten++

                            if (!rec.startedSignal.isCompleted) {
                                rec.startedSignal.complete(Result.success(Unit))
                            }
                        }

                        fun onAnnexBNal(nalWithStartCode: ByteArray) {
                            if (nalWithStartCode.size <= 4) return
                            if (videoCodec == "hevc") {
                                val nalType = (nalWithStartCode[4].toInt() ushr 1) and 0x3F
                                when (nalType) {
                                    32 -> vpsNal = nalWithStartCode
                                    33 -> spsNal = nalWithStartCode
                                    34 -> ppsNal = nalWithStartCode
                                    in 16..21 -> {
                                        currentAuIsKeyFrame = true
                                        accessUnitBuffer.write(nalWithStartCode)
                                    }
                                    in 0..9 -> {
                                        accessUnitBuffer.write(nalWithStartCode)
                                    }
                                }
                            } else {
                                val nalType = nalWithStartCode[4].toInt() and 0x1F
                                when (nalType) {
                                    7 -> {
                                        spsNal = nalWithStartCode
                                        if (!muxerStarted) {
                                            H264SpsDimensionsParser.parse(nalWithStartCode)?.let { (w, h) ->
                                                videoWidth = w
                                                videoHeight = h
                                            }
                                        }
                                    }
                                    8 -> ppsNal = nalWithStartCode
                                    5 -> {
                                        currentAuIsKeyFrame = true
                                        accessUnitBuffer.write(nalWithStartCode)
                                    }
                                    1 -> {
                                        accessUnitBuffer.write(nalWithStartCode)
                                    }
                                }
                            }
                        }

                        // Main Interleaved TCP Reader Loop
                        while (rec.keepRunning.get()) {
                            val now = System.currentTimeMillis()
                            if (now - lastKeepAliveMs >= keepAliveIntervalMs) {
                                lastKeepAliveMs = now
                                runCatching { client.sendRawRequest("OPTIONS", ep.cleanUri) }
                            }

                            val b = input.read()
                            if (b < 0) throw EOFException("RTSP TCP stream closed")

                            if (b != 0x24) {
                                // Interleaved RTSP keep-alive text response ("RTSP/1.0 200 OK...")
                                skipRtspTextReply(b, input)
                                continue
                            }

                            val channel = input.read()
                            val hi = input.read()
                            val lo = input.read()
                            if (channel < 0 || hi < 0 || lo < 0) throw EOFException("EOF in interleaved header")
                            val pktLen = ((hi and 0xFF) shl 8) or (lo and 0xFF)
                            val pkt = ByteArray(pktLen)
                            readFully(input, pkt, 0, pktLen)

                            if (pktLen < 12) continue

                            // Channel 0 = Video RTP, Channel 2 = Audio RTP
                            if (channel != 0 && channel != 2) continue

                            val b0 = pkt[0].toInt() and 0xFF
                            val version = (b0 ushr 6) and 0x03
                            if (version != 2) continue
                            val hasPadding = (b0 and 0x20) != 0
                            val hasExtension = (b0 and 0x10) != 0
                            val csrcCount = b0 and 0x0F

                            val b1 = pkt[1].toInt() and 0xFF
                            val marker = (b1 and 0x80) != 0

                            val rtpTs32 = ((pkt[4].toLong() and 0xFF) shl 24) or
                                ((pkt[5].toLong() and 0xFF) shl 16) or
                                ((pkt[6].toLong() and 0xFF) shl 8) or
                                (pkt[7].toLong() and 0xFF)

                            var payloadOffset = 12 + csrcCount * 4
                            if (hasExtension) {
                                if (payloadOffset + 4 > pktLen) continue
                                val extWords = ((pkt[payloadOffset + 2].toInt() and 0xFF) shl 8) or
                                    (pkt[payloadOffset + 3].toInt() and 0xFF)
                                payloadOffset += 4 + extWords * 4
                            }
                            var payloadEnd = pktLen
                            if (hasPadding && payloadEnd > payloadOffset) {
                                val padLen = pkt[pktLen - 1].toInt() and 0xFF
                                payloadEnd = (pktLen - padLen).coerceAtLeast(payloadOffset)
                            }
                            val payloadLen = payloadEnd - payloadOffset
                            if (payloadLen <= 0) continue

                            if (channel == 0) {
                                val prev = prevVideoRtp32
                                if (prev != null && rtpTs32 < prev && (prev - rtpTs32) > 0x8000_0000L) {
                                    videoRtpWrapAdd += 0x1_0000_0000L
                                }
                                prevVideoRtp32 = rtpTs32
                                val unwrappedTs = rtpTs32 + videoRtpWrapAdd

                                if (currentAuTimestamp != null && currentAuTimestamp != unwrappedTs) {
                                    flushVideoAccessUnit(currentAuTimestamp!!)
                                }
                                currentAuTimestamp = unwrappedTs

                                if (videoCodec == "hevc") {
                                    if (payloadLen < 2) continue
                                    val h0 = pkt[payloadOffset].toInt() and 0xFF
                                    val h1 = pkt[payloadOffset + 1].toInt() and 0xFF
                                    val pType = (h0 ushr 1) and 0x3F

                                    when {
                                        pType in 0..47 -> {
                                            val nal = ByteArray(4 + payloadLen)
                                            System.arraycopy(ANNEX_B_START_CODE, 0, nal, 0, 4)
                                            System.arraycopy(pkt, payloadOffset, nal, 4, payloadLen)
                                            onAnnexBNal(nal)
                                        }
                                        pType == 48 -> {
                                            var off = payloadOffset + 2
                                            while (off + 2 <= payloadEnd) {
                                                val sz = ((pkt[off].toInt() and 0xFF) shl 8) or (pkt[off + 1].toInt() and 0xFF)
                                                off += 2
                                                if (sz <= 0 || off + sz > payloadEnd) break
                                                val nal = ByteArray(4 + sz)
                                                System.arraycopy(ANNEX_B_START_CODE, 0, nal, 0, 4)
                                                System.arraycopy(pkt, off, nal, 4, sz)
                                                onAnnexBNal(nal)
                                                off += sz
                                            }
                                        }
                                        pType == 49 && payloadLen >= 3 -> {
                                            val fuHdr = pkt[payloadOffset + 2].toInt() and 0xFF
                                            val start = (fuHdr and 0x80) != 0
                                            val end = (fuHdr and 0x40) != 0
                                            val fuType = fuHdr and 0x3F
                                            if (start) {
                                                fuBuffer.reset()
                                                fuBuffer.write(ANNEX_B_START_CODE)
                                                fuBuffer.write((h0 and 0x81) or (fuType shl 1))
                                                fuBuffer.write(h1)
                                                fuBuffer.write(pkt, payloadOffset + 3, payloadLen - 3)
                                                fuActive = true
                                            } else if (fuActive) {
                                                fuBuffer.write(pkt, payloadOffset + 3, payloadLen - 3)
                                                if (end) {
                                                    fuActive = false
                                                    onAnnexBNal(fuBuffer.toByteArray())
                                                    fuBuffer.reset()
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    // H.264 RFC 6184
                                    val nalHdr = pkt[payloadOffset].toInt() and 0xFF
                                    val nalType = nalHdr and 0x1F
                                    when {
                                        nalType in 1..23 -> {
                                            val nal = ByteArray(4 + payloadLen)
                                            System.arraycopy(ANNEX_B_START_CODE, 0, nal, 0, 4)
                                            System.arraycopy(pkt, payloadOffset, nal, 4, payloadLen)
                                            onAnnexBNal(nal)
                                        }
                                        nalType == 24 -> {
                                            var off = payloadOffset + 1
                                            while (off + 2 <= payloadEnd) {
                                                val sz = ((pkt[off].toInt() and 0xFF) shl 8) or (pkt[off + 1].toInt() and 0xFF)
                                                off += 2
                                                if (sz <= 0 || off + sz > payloadEnd) break
                                                val nal = ByteArray(4 + sz)
                                                System.arraycopy(ANNEX_B_START_CODE, 0, nal, 0, 4)
                                                System.arraycopy(pkt, off, nal, 4, sz)
                                                onAnnexBNal(nal)
                                                off += sz
                                            }
                                        }
                                        nalType == 28 && payloadLen >= 2 -> {
                                            val fuHdr = pkt[payloadOffset + 1].toInt() and 0xFF
                                            val start = (fuHdr and 0x80) != 0
                                            val end = (fuHdr and 0x40) != 0
                                            val origType = fuHdr and 0x1F
                                            if (start) {
                                                fuBuffer.reset()
                                                fuBuffer.write(ANNEX_B_START_CODE)
                                                fuBuffer.write((nalHdr and 0xE0) or origType)
                                                fuBuffer.write(pkt, payloadOffset + 2, payloadLen - 2)
                                                fuActive = true
                                            } else if (fuActive) {
                                                fuBuffer.write(pkt, payloadOffset + 2, payloadLen - 2)
                                                if (end) {
                                                    fuActive = false
                                                    onAnnexBNal(fuBuffer.toByteArray())
                                                    fuBuffer.reset()
                                                }
                                            }
                                        }
                                    }
                                }

                                if (marker && currentAuTimestamp != null) {
                                    flushVideoAccessUnit(currentAuTimestamp!!)
                                    currentAuTimestamp = null
                                }
                            } else if (channel == 2 && muxerStarted && audioTrackIndex >= 0 && aTrack != null) {
                                // RFC 3640 MPEG4-GENERIC AAC depacketization
                                if (payloadLen < 4) continue
                                val prevA = prevAudioRtp32
                                if (prevA != null && rtpTs32 < prevA && (prevA - rtpTs32) > 0x8000_0000L) {
                                    audioRtpWrapAdd += 0x1_0000_0000L
                                }
                                prevAudioRtp32 = rtpTs32
                                val unwrappedAudioTs = rtpTs32 + audioRtpWrapAdd
                                if (firstAudioRtpUnwrapped == null) {
                                    firstAudioRtpUnwrapped = unwrappedAudioTs
                                }

                                val auHeadersLengthBits = ((pkt[payloadOffset].toInt() and 0xFF) shl 8) or
                                    (pkt[payloadOffset + 1].toInt() and 0xFF)
                                val auHeadersBytes = (auHeadersLengthBits + 7) / 8
                                val auDataStart = payloadOffset + 2 + auHeadersBytes
                                if (auDataStart >= payloadEnd) continue

                                val entryBits = aTrack.sizeLength + aTrack.indexLength
                                val auCount = if (entryBits > 0) auHeadersLengthBits / entryBits else 1
                                var bitCursor = 0
                                var dataCursor = auDataStart

                                for (auIdx in 0 until auCount) {
                                    val auSize = readBitsFromSlice(pkt, payloadOffset + 2, bitCursor, aTrack.sizeLength)
                                    bitCursor += entryBits
                                    if (auSize <= 0 || dataCursor + auSize > payloadEnd) break

                                    val deltaTicks = (unwrappedAudioTs - firstAudioRtpUnwrapped!!).coerceAtLeast(0L)
                                    var aPtsUs = basePtsOffsetUs +
                                        ((deltaTicks + auIdx * 1024L) * 1_000_000L) / aTrack.sampleRate.toLong()
                                    if (aPtsUs <= lastAudioPtsUs) {
                                        aPtsUs = lastAudioPtsUs + 1_000L
                                    }
                                    lastAudioPtsUs = aPtsUs

                                    val aBytes = pkt.copyOfRange(dataCursor, dataCursor + auSize)
                                    val aBuf = ByteBuffer.wrap(aBytes)
                                    bufInfo.set(0, auSize, aPtsUs, 0)
                                    muxer?.writeSampleData(audioTrackIndex, aBuf, bufInfo)
                                    dataCursor += auSize
                                }
                            }
                        }

                        // Clean TEARDOWN when user stops recording
                        currentAuTimestamp?.let { flushVideoAccessUnit(it) }
                        runCatching { client.sendRawRequest("TEARDOWN", ep.cleanUri) }
                    } catch (loopErr: Throwable) {
                        if (!rec.startedSignal.isCompleted) {
                            rec.startedSignal.complete(Result.failure(loopErr))
                            break
                        }
                        if (rec.keepRunning.get() && muxerStarted) {
                            // Mid-match Wi-Fi hiccup: bump PTS offset and seamlessly reconnect RTSP!
                            basePtsOffsetUs = lastVideoPtsUs + 40_000L
                            delay(750)
                        } else {
                            break
                        }
                    } finally {
                        runCatching { socket.close() }
                    }
                }
            } catch (fatal: Throwable) {
                if (!rec.startedSignal.isCompleted) {
                    rec.startedSignal.complete(Result.failure(fatal))
                }
            } finally {
                runCatching {
                    if (muxerStarted) {
                        muxer?.stop()
                    }
                }
                runCatching { muxer?.release() }

                if (videoSamplesWritten > 0 && rec.outputFile.exists() && rec.outputFile.length() > 0L) {
                    rec.finishedSignal.complete(Result.success(rec.outputFile))
                } else {
                    runCatching { rec.outputFile.delete() }
                    rec.finishedSignal.complete(
                        Result.failure(IllegalStateException("No video frames were captured from RTSP stream."))
                    )
                }
            }
        }

        private fun skipRtspTextReply(firstByte: Int, input: InputStream) {
            var prev = firstByte
            var crlfCount = 0
            val headerBuf = ByteArrayOutputStream(256)
            headerBuf.write(firstByte)
            while (headerBuf.size() < 8192) {
                val c = input.read()
                if (c < 0) break
                headerBuf.write(c)
                if (prev == '\r'.code && c == '\n'.code) {
                    crlfCount++
                    if (crlfCount == 2) break
                } else if (c != '\r'.code) {
                    crlfCount = 0
                }
                prev = c
            }
            val hdrStr = String(headerBuf.toByteArray(), StandardCharsets.UTF_8)
            val contentLen = Regex("""Content-Length:\s*(\d+)""", RegexOption.IGNORE_CASE)
                .find(hdrStr)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            if (contentLen > 0) {
                skipFully(input, contentLen)
            }
        }

        private fun readBitsFromSlice(buf: ByteArray, baseOffset: Int, startBit: Int, bitCount: Int): Int {
            var value = 0
            for (i in 0 until bitCount) {
                val bitIdx = startBit + i
                val bytePos = baseOffset + (bitIdx ushr 3)
                if (bytePos >= buf.size) return value
                val shift = 7 - (bitIdx and 7)
                value = (value shl 1) or ((buf[bytePos].toInt() ushr shift) and 1)
            }
            return value
        }
    }
}
