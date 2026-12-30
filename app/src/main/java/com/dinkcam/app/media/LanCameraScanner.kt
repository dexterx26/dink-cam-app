package com.dinkcam.app.media

import android.content.Context
import android.net.wifi.WifiManager
import com.dinkcam.app.model.DiscoveredCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Native Android port of `scripts/discover-cameras.cjs`.
 * Scans the court's local Wi-Fi network directly from the phone/tablet using:
 *   1. ONVIF WS-Discovery (UDP multicast 239.255.255.250:3702)
 *   2. Bounded parallel TCP port 554 & 8554 scan across active local /24 subnets
 *   3. RTSP OPTIONS banner probe to confirm RTSP & identify Dahua / Imou / Hikvision / ONVIF cameras
 */
object LanCameraScanner {

    private val RTSP_PORTS = listOf(554, 8554)
    private const val TCP_TIMEOUT_MS = 450
    private const val ONVIF_WAIT_MS = 1100
    private const val RTSP_BANNER_TIMEOUT_MS = 450

    private data class OnvifHit(
        val ip: String,
        val hardware: String?,
        val name: String?
    )

    private data class RtspBanner(
        val ip: String,
        val port: Int,
        val rtspConfirmed: Boolean,
        val server: String?,
        val realm: String?
    )

    suspend fun discoverLocalLanCameras(context: Context): List<DiscoveredCamera> =
        withContext(Dispatchers.IO) {
            val subnets = getLocalSubnets()
            if (subnets.isEmpty()) return@withContext emptyList()

            val wifiManager = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val multicastLock = wifiManager?.createMulticastLock("dinkcam_onvif_scan")?.apply {
                setReferenceCounted(false)
                runCatching { acquire() }
            }

            try {
                coroutineScope {
                    val onvifDeferred = async { discoverOnvif() }
                    val openHostsDeferred = async { scanSubnetsForRtsp(subnets) }

                    val onvifMap = onvifDeferred.await()
                    val openHosts = openHostsDeferred.await()

                    val banners = openHosts.map { (ip, port) ->
                        async { probeRtspBanner(ip, port) }
                    }.awaitAll()

                    mergeDiscoveredCameras(banners, onvifMap)
                }
            } finally {
                runCatching {
                    if (multicastLock?.isHeld == true) multicastLock.release()
                }
            }
        }

    private fun getLocalSubnets(): List<String> {
        val subnets = LinkedHashSet<String>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return emptyList()
        while (interfaces.hasMoreElements()) {
            val iface = interfaces.nextElement()
            if (!runCatching { iface.isUp && !iface.isLoopback }.getOrDefault(false)) continue
            val name = iface.name.lowercase()
            if (name.contains("tun") || name.contains("rmnet") || name.contains("dummy") || name.contains("lo")) {
                continue
            }
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    val ip = addr.hostAddress ?: continue
                    if (ip.startsWith("169.254.") || ip.startsWith("10.0.2.")) continue
                    val parts = ip.split('.')
                    if (parts.size == 4) {
                        subnets.add("${parts[0]}.${parts[1]}.${parts[2]}")
                    }
                }
            }
        }
        return subnets.toList()
    }

    private fun discoverOnvif(): Map<String, OnvifHit> {
        val found = LinkedHashMap<String, OnvifHit>()
        val msgId = "uuid:${UUID.randomUUID()}"
        val probeXml =
            """<?xml version="1.0" encoding="UTF-8"?>""" +
                """<e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope" """ +
                """xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing" """ +
                """xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery" """ +
                """xmlns:dn="http://www.onvif.org/ver10/network/wsdl">""" +
                """<e:Header><w:MessageID>$msgId</w:MessageID>""" +
                """<w:To e:mustUnderstand="true">urn:schemas-xmlsoap-org:ws:2005:04/discovery</w:To>""" +
                """<w:Action a:mustUnderstand="true" xmlns:a="http://schemas.xmlsoap.org/ws/2004/08/addressing">http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action>""" +
                """</e:Header><e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body></e:Envelope>"""

        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 250
                val bytes = probeXml.toByteArray(StandardCharsets.UTF_8)
                val group = InetAddress.getByName("239.255.255.250")
                socket.send(DatagramPacket(bytes, bytes.size, group, 3702))

                val deadline = System.currentTimeMillis() + ONVIF_WAIT_MS
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < deadline) {
                    val pkt = DatagramPacket(buf, buf.size)
                    val received = runCatching { socket.receive(pkt); true }.getOrDefault(false)
                    if (!received) continue

                    val ip = pkt.address?.hostAddress ?: continue
                    val xml = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8)
                    val hw = Regex("""onvif://www\.onvif\.org/hardware/([^\s<]+)""", RegexOption.IGNORE_CASE)
                        .find(xml)?.groupValues?.getOrNull(1)?.let(::safeUrlDecode)
                    val nm = Regex("""onvif://www\.onvif\.org/name/([^\s<]+)""", RegexOption.IGNORE_CASE)
                        .find(xml)?.groupValues?.getOrNull(1)?.let(::safeUrlDecode)
                    found[ip] = OnvifHit(ip = ip, hardware = hw, name = nm)
                }
            }
        }
        return found
    }

    private suspend fun scanSubnetsForRtsp(subnets: List<String>): List<Pair<String, Int>> =
        coroutineScope {
            val sem = Semaphore(64)
            val jobs = buildList {
                for (sub in subnets) {
                    for (host in 1..254) {
                        val ip = "$sub.$host"
                        for (port in RTSP_PORTS) {
                            add(async {
                                sem.withPermit {
                                    if (isTcpPortOpen(ip, port, TCP_TIMEOUT_MS)) ip to port else null
                                }
                            })
                        }
                    }
                }
            }
            jobs.awaitAll().filterNotNull()
        }

    private fun isTcpPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return runCatching {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        }.getOrDefault(false)
    }

    private fun probeRtspBanner(ip: String, port: Int): RtspBanner {
        return runCatching {
            Socket().use { sock ->
                sock.soTimeout = RTSP_BANNER_TIMEOUT_MS
                sock.connect(InetSocketAddress(ip, port), RTSP_BANNER_TIMEOUT_MS)
                val req = "OPTIONS rtsp://$ip:$port/ RTSP/1.0\r\nCSeq: 1\r\nUser-Agent: DinkCam\r\n\r\n"
                sock.getOutputStream().write(req.toByteArray(StandardCharsets.UTF_8))
                sock.getOutputStream().flush()

                val buf = ByteArray(1024)
                val n = runCatching { sock.getInputStream().read(buf) }.getOrDefault(-1)
                val text = if (n > 0) String(buf, 0, n, StandardCharsets.UTF_8) else ""
                val isRtsp = Regex("""^RTSP/1\.\d""", RegexOption.IGNORE_CASE).containsMatchIn(text.trim())
                val server = Regex("""^Server:\s*(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
                    .find(text)?.groupValues?.getOrNull(1)?.trim()
                val realm = Regex("""realm="([^"]+)"""", RegexOption.IGNORE_CASE)
                    .find(text)?.groupValues?.getOrNull(1)?.trim()
                RtspBanner(ip, port, isRtsp, server, realm)
            }
        }.getOrDefault(RtspBanner(ip, port, false, null, null))
    }

    private fun mergeDiscoveredCameras(
        banners: List<RtspBanner>,
        onvifMap: Map<String, OnvifHit>
    ): List<DiscoveredCamera> {
        data class MutableCam(
            val ip: String,
            var port: Int,
            var rtspConfirmed: Boolean,
            var server: String?,
            var realm: String?,
            var hardware: String?,
            var name: String?,
            val protocols: MutableList<String>
        )

        val merged = LinkedHashMap<String, MutableCam>()
        for (b in banners) {
            val existing = merged[b.ip]
            if (existing == null || (existing.port != 554 && b.port == 554)) {
                merged[b.ip] = MutableCam(
                    ip = b.ip,
                    port = b.port,
                    rtspConfirmed = b.rtspConfirmed,
                    server = b.server,
                    realm = b.realm,
                    hardware = null,
                    name = null,
                    protocols = mutableListOf("rtsp")
                )
            }
        }

        for ((ip, info) in onvifMap) {
            val existing = merged[ip]
            if (existing != null) {
                existing.hardware = info.hardware ?: existing.hardware
                existing.name = info.name ?: existing.name
                if (!existing.protocols.contains("onvif")) existing.protocols.add("onvif")
            } else {
                merged[ip] = MutableCam(
                    ip = ip,
                    port = 554,
                    rtspConfirmed = false,
                    server = null,
                    realm = null,
                    hardware = info.hardware,
                    name = info.name,
                    protocols = mutableListOf("onvif")
                )
            }
        }

        return merged.values
            .sortedBy { ipToLong(it.ip) }
            .map { cam ->
                val desc = when {
                    !cam.name.isNullOrBlank() && !cam.hardware.isNullOrBlank() &&
                        !cam.name.equals(cam.hardware, ignoreCase = true) -> "${cam.name} (${cam.hardware})"
                    !cam.hardware.isNullOrBlank() -> cam.hardware!!
                    !cam.name.isNullOrBlank() -> cam.name!!
                    !cam.server.isNullOrBlank() -> cam.server!!
                    !cam.realm.isNullOrBlank() -> {
                        if (cam.realm!!.startsWith("Login to ", ignoreCase = true)) {
                            "Dahua / Imou CCTV Camera"
                        } else cam.realm!!
                    }
                    else -> "IP / CCTV Camera"
                }
                val protoTag = cam.protocols.joinToString(" + ") { it.uppercase() }
                DiscoveredCamera(
                    ip = cam.ip,
                    port = cam.port,
                    name = cam.name,
                    hardware = cam.hardware,
                    server = cam.server,
                    rtspConfirmed = cam.rtspConfirmed,
                    protocols = cam.protocols,
                    label = "${cam.ip}:${cam.port} — $desc [$protoTag]"
                )
            }
    }

    private fun safeUrlDecode(raw: String): String =
        runCatching { URLDecoder.decode(raw, StandardCharsets.UTF_8.name()) }
            .getOrDefault(raw)
            .replace('_', ' ')
            .trim()

    private fun ipToLong(ip: String): Long =
        ip.split('.').fold(0L) { acc, oct -> (acc shl 8) + (oct.toLongOrNull() ?: 0L) }
}

/**
 * RTSP URL masking & bidirectional IP/Port synchronization helpers matching `picklecam.js`.
 */
object RtspUrlHelper {

    fun maskRtspUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return url.replace(Regex("""^(rtsps?://[^:/@]+):([^@]+)@""", RegexOption.IGNORE_CASE), "$1:****@")
    }

    fun syncRtspFromIpPort(currentRtsp: String, ip: String, portStr: String): String {
        val trimmedIp = ip.trim()
        val trimmedRtsp = currentRtsp.trim()
        if (trimmedIp.isBlank()) return currentRtsp

        val match = Regex("""^(rtsps?://)([^/?#]*)(.*)$""", RegexOption.IGNORE_CASE).find(trimmedRtsp)
            ?: return currentRtsp
        val scheme = match.groupValues[1]
        val authority = match.groupValues[2]
        val rest = match.groupValues[3]

        val atIdx = authority.lastIndexOf('@')
        val userInfo = if (atIdx != -1) authority.substring(0, atIdx + 1) else ""
        val hostPort = if (atIdx != -1) authority.substring(atIdx + 1) else authority
        val oldPort = Regex(""":(\d+)$""").find(hostPort)?.groupValues?.getOrNull(1).orEmpty()
        val effectivePort = portStr.trim().ifBlank { oldPort }

        return "$scheme$userInfo$trimmedIp${if (effectivePort.isNotBlank()) ":$effectivePort" else ""}$rest"
    }

    fun parseIpAndPortFromRtsp(rtsp: String): Pair<String?, String?> {
        val match = Regex("""^rtsps?://([^/?#]*)""", RegexOption.IGNORE_CASE).find(rtsp.trim())
            ?: return null to null
        val authority = match.groupValues[1]
        val atIdx = authority.lastIndexOf('@')
        val hostPort = if (atIdx != -1) authority.substring(atIdx + 1) else authority
        val hp = Regex("""^([^:]+)(?::(\d+))?$""").find(hostPort) ?: return null to null
        return hp.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() } to
            hp.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }
    }
}
