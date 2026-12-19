package com.gstube.tv.player

import android.content.Context
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.gstube.tv.engine.TvPreferences
import com.liskovsoft.mediaserviceinterfaces.RemoteControlService
import com.liskovsoft.mediaserviceinterfaces.data.Command
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import io.reactivex.disposables.Disposable
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.Collections
import java.util.Locale

data class WifiRemoteUiState(
    val enabled: Boolean = true,
    val tvLinkCode: String? = null,
    val connectedDeviceName: String? = null,
    val dialEndpoint: String? = null
)

/**
 * Runs SmartTube's DIAL SSDP/HTTP server + YouTube Lounge listener so phones on the same Wi-Fi
 * (via YouTube Cast icon or "Link with TV code") receive live playback metadata & notifications
 * and can Play / Pause / Next / Previous / Seek / Cast videos onto GS Tube TV.
 */
class TvDialRemoteManager(
    context: Context,
    private val prefs: TvPreferences,
    private val onRemoteCommand: (Command) -> Unit,
    private val onQueryPlaybackState: () -> Triple<String?, Long, Pair<Long, Int>>
) {
    companion object {
        private const val TAG = "GSTvDialRemote"
        private const val SSDP_ADDRESS = "239.255.255.250"
        private const val SSDP_PORT = 1900
        private const val DIAL_ST = "urn:dial-multiscreen-org:service:dial:1"
        private const val APP_NAME = "YouTube"
        private const val HTTP_PORT = 8090
        private const val MAX_BODY_SIZE = 16 * 1024
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val remoteService: RemoteControlService
        get() = YouTubeServiceManager.instance().remoteControlService

    private val _uiState = MutableStateFlow(WifiRemoteUiState(enabled = prefs.state.value.dialRemoteEnabled))
    val uiState: StateFlow<WifiRemoteUiState> = _uiState.asStateFlow()

    @Volatile private var running = false
    @Volatile private var appRunning = false
    private var multicastLock: WifiManager.MulticastLock? = null
    private var ssdpSocket: MulticastSocket? = null
    private var httpSocket: ServerSocket? = null
    private var commandDisposable: Disposable? = null
    private var statePublishDisposable: Disposable? = null
    private var pairingJob: Job? = null

    fun setEnabled(enabled: Boolean) {
        prefs.setDialRemoteEnabled(enabled)
        _uiState.value = _uiState.value.copy(enabled = enabled)
        if (enabled) start() else stop()
    }

    fun start() {
        if (!prefs.state.value.dialRemoteEnabled || running) return
        running = true
        val friendlyName = "${Build.MODEL} (GS Tube TV)"
        val udn = prefs.getOrCreateDialUdn()
        val ip = getLocalIp()
        _uiState.value = _uiState.value.copy(
            enabled = true,
            dialEndpoint = ip?.let { "http://$it:$HTTP_PORT" }
        )

        runCatching {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wm?.createMulticastLock(TAG)?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }

        Thread({ runHttp(udn, friendlyName) }, "GSTvDialHttp").apply { isDaemon = true; start() }
        Thread({ runSsdp(udn) }, "GSTvDialSsdp").apply { isDaemon = true; start() }
        startLoungeListening()
        refreshPairingCode()
    }

    fun refreshPairingCode() {
        if (!running) return
        pairingJob?.cancel()
        pairingJob = scope.launch {
            delay(600L)
            val code = runCatching { remoteService.pairingCode }.getOrNull()
            if (!code.isNullOrBlank()) {
                val formatted = code.replace(" ", "").chunked(3).joinToString(" ")
                _uiState.value = _uiState.value.copy(tvLinkCode = formatted)
            }
        }
    }

    private fun startLoungeListening() {
        commandDisposable?.dispose()
        commandDisposable = remoteService.commandObserve
            .subscribeOn(Schedulers.io())
            .subscribe(
                { cmd -> handleIncomingCommand(cmd) },
                { err ->
                    Log.w(TAG, "Lounge listener error: ${err.localizedMessage}")
                    if (running) {
                        scope.launch {
                            delay(5_000L)
                            if (running) startLoungeListening()
                        }
                    }
                },
                {
                    if (running) {
                        scope.launch {
                            delay(3_000L)
                            if (running) startLoungeListening()
                        }
                    }
                }
            )
    }

    private fun handleIncomingCommand(cmd: Command) {
        when (cmd.type) {
            Command.TYPE_CONNECTED -> {
                _uiState.value = _uiState.value.copy(
                    connectedDeviceName = cmd.deviceName?.takeIf { it.isNotBlank() } ?: "Phone"
                )
                publishCurrentState()
            }
            Command.TYPE_DISCONNECTED -> {
                _uiState.value = _uiState.value.copy(connectedDeviceName = null)
            }
            Command.TYPE_GET_STATE -> {
                publishCurrentState()
            }
            Command.TYPE_VOLUME -> {
                val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (am != null) {
                    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val target = ((cmd.volume.coerceIn(0, 100) / 100f) * maxVol).toInt().coerceIn(0, maxVol)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                }
            }
            else -> onRemoteCommand(cmd)
        }
    }

    fun publishStartPlaying(videoId: String?, positionMs: Long, durationMs: Long, isPlaying: Boolean) {
        if (!running || videoId.isNullOrBlank()) return
        val stateCode = if (isPlaying) RemoteControlService.STATE_PLAYING else RemoteControlService.STATE_PAUSED
        statePublishDisposable?.dispose()
        statePublishDisposable = remoteService.postStartPlayingObserve(videoId, positionMs, durationMs, stateCode)
            .subscribeOn(Schedulers.io())
            .subscribe({}, { err -> Log.d(TAG, "postStartPlaying ignored: ${err.message}") })
    }

    fun publishStateChange(positionMs: Long, durationMs: Long, stateCode: Int) {
        if (!running) return
        statePublishDisposable?.dispose()
        statePublishDisposable = remoteService.postStateChangeObserve(positionMs, durationMs, stateCode)
            .subscribeOn(Schedulers.io())
            .subscribe({}, { err -> Log.d(TAG, "postStateChange ignored: ${err.message}") })
    }

    private fun publishCurrentState() {
        val (vid, pos, durAndState) = onQueryPlaybackState()
        if (!vid.isNullOrBlank()) {
            publishStartPlaying(vid, pos, durAndState.first, durAndState.second == RemoteControlService.STATE_PLAYING)
        } else {
            publishStateChange(0L, 0L, RemoteControlService.STATE_IDLE)
        }
    }

    fun stop() {
        running = false
        pairingJob?.cancel()
        commandDisposable?.dispose()
        commandDisposable = null
        statePublishDisposable?.dispose()
        statePublishDisposable = null
        runCatching { ssdpSocket?.close() }
        runCatching { httpSocket?.close() }
        ssdpSocket = null
        httpSocket = null
        runCatching { if (multicastLock?.isHeld == true) multicastLock?.release() }
        multicastLock = null
        _uiState.value = WifiRemoteUiState(enabled = prefs.state.value.dialRemoteEnabled)
    }

    private fun runSsdp(udn: String) {
        try {
            val sock = MulticastSocket(null).apply {
                reuseAddress = true
                bind(InetSocketAddress(SSDP_PORT))
                joinGroup(InetAddress.getByName(SSDP_ADDRESS))
            }
            ssdpSocket = sock
            val buf = ByteArray(2048)
            while (running) {
                val packet = DatagramPacket(buf, buf.size)
                sock.receive(packet)
                val req = String(packet.data, 0, packet.length, Charsets.UTF_8)
                if (!req.startsWith("M-SEARCH")) continue
                val st = getHeader(req, "ST")
                if (DIAL_ST != st && "ssdp:all" != st) continue
                val ip = getLocalIp() ?: continue
                val resp = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("CACHE-CONTROL: max-age=1800\r\n")
                    append("EXT:\r\n")
                    append("LOCATION: http://$ip:$HTTP_PORT/dd.xml\r\n")
                    append("SERVER: Linux/${Build.VERSION.RELEASE} UPnP/1.0 GS-Tube-TV/1.0\r\n")
                    append("ST: $DIAL_ST\r\n")
                    append("USN: uuid:$udn::$DIAL_ST\r\n")
                    append("BOOTID.UPNP.ORG: 1\r\n\r\n")
                }.toByteArray(Charsets.UTF_8)
                runCatching {
                    DatagramSocket().use { reply ->
                        reply.send(DatagramPacket(resp, resp.size, packet.address, packet.port))
                    }
                }
            }
        } catch (e: Exception) {
            if (running) Log.w(TAG, "DIAL SSDP stopped: ${e.message}")
        } finally {
            runCatching { ssdpSocket?.close() }
        }
    }

    private fun runHttp(udn: String, friendlyName: String) {
        try {
            val server = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(HTTP_PORT))
            }
            httpSocket = server
            while (running) {
                val client = server.accept()
                Thread({ handleHttpClient(client, udn, friendlyName) }, "GSTvDialClient").apply {
                    isDaemon = true
                    start()
                }
            }
        } catch (e: Exception) {
            if (running) Log.w(TAG, "DIAL HTTP stopped: ${e.message}")
        }
    }

    private fun handleHttpClient(socket: Socket, udn: String, friendlyName: String) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 10_000
                val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                val reqLine = reader.readLine() ?: return
                val parts = reqLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1]
                var contentLength = 0
                var line: String?
                while (reader.readLine().also { line = it } != null && line!!.isNotEmpty()) {
                    val colon = line!!.indexOf(':')
                    if (colon > 0 && line!!.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) {
                        contentLength = line!!.substring(colon + 1).trim().toIntOrNull() ?: 0
                    }
                }
                val body = if (contentLength in 1..MAX_BODY_SIZE) {
                    val chars = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val c = reader.read(chars, read, contentLength - read)
                        if (c < 0) break
                        read += c
                    }
                    String(chars, 0, read)
                } else ""

                val out = s.getOutputStream()
                val ip = getLocalIp() ?: "127.0.0.1"
                val base = "http://$ip:$HTTP_PORT"
                val appPath = "/apps/$APP_NAME"
                val cleanPath = path.substringBefore('?').trimEnd('/').ifEmpty { "/" }

                when {
                    method == "GET" && path.startsWith("/dd.xml") -> {
                        respond(
                            out,
                            "200 OK",
                            "text/xml; charset=utf-8",
                            deviceDescriptionXml(udn, friendlyName),
                            mapOf("Application-URL" to "$base/apps/")
                        )
                    }
                    method == "GET" && cleanPath == appPath -> {
                        respond(out, "200 OK", "text/xml; charset=utf-8", appStatusXml(), null)
                    }
                    method == "POST" && cleanPath == appPath -> {
                        val pairingCode = parseForm(body)["pairingCode"]
                        appRunning = true
                        respond(out, "201 Created", null, null, mapOf("Location" to "$base$appPath/run"))
                        if (!pairingCode.isNullOrBlank()) {
                            scope.launch {
                                runCatching {
                                    if (remoteService.registerPairingCode(pairingCode)) {
                                        publishCurrentState()
                                    }
                                }
                            }
                        }
                    }
                    method == "DELETE" && path.startsWith(appPath) -> {
                        appRunning = false
                        respond(out, "200 OK", null, null, null)
                    }
                    else -> respond(out, "404 Not Found", null, null, null)
                }
            }
        }
    }

    private fun deviceDescriptionXml(udn: String, friendlyName: String) = buildString {
        append("<?xml version=\"1.0\"?>\n")
        append("<root xmlns=\"urn:schemas-upnp-org:device-1-0\">\n")
        append("  <specVersion><major>1</major><minor>0</minor></specVersion>\n")
        append("  <device>\n")
        append("    <deviceType>$DIAL_ST</deviceType>\n")
        append("    <friendlyName>${escapeXml(friendlyName)}</friendlyName>\n")
        append("    <manufacturer>GS Tube</manufacturer>\n")
        append("    <modelName>${escapeXml(Build.MODEL)}</modelName>\n")
        append("    <UDN>uuid:$udn</UDN>\n")
        append("  </device>\n")
        append("</root>")
    }

    private fun appStatusXml() = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<service xmlns=\"urn:dial-multiscreen-org:schemas:dial\" dialVer=\"1.7\">\n")
        append("  <name>$APP_NAME</name>\n")
        append("  <options allowStop=\"false\"/>\n")
        append("  <state>${if (appRunning) "running" else "stopped"}</state>\n")
        append("</service>")
    }

    private fun respond(out: OutputStream, status: String, contentType: String?, body: String?, headers: Map<String, String>?) {
        val data = body?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val head = buildString {
            append("HTTP/1.1 $status\r\n")
            headers?.forEach { (k, v) -> append("$k: $v\r\n") }
            if (contentType != null) append("Content-Type: $contentType\r\n")
            append("Content-Length: ${data.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        out.write(head)
        out.write(data)
        out.flush()
    }

    private fun getHeader(msg: String, name: String): String? {
        for (line in msg.split("\r\n")) {
            val colon = line.indexOf(':')
            if (colon > 0 && line.substring(0, colon).trim().equals(name, ignoreCase = true)) {
                return line.substring(colon + 1).trim()
            }
        }
        return null
    }

    private fun parseForm(body: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (pair in body.split("&")) {
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            runCatching {
                map[URLDecoder.decode(pair.substring(0, eq), "UTF-8")] =
                    URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
            }
        }
        return map
    }

    private fun escapeXml(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun getLocalIp(): String? = runCatching {
        for (ni in Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
            val n = ni.name.lowercase(Locale.ROOT)
            if (!n.startsWith("wlan") && !n.startsWith("eth")) continue
            for (addr in Collections.list(ni.inetAddresses)) {
                if (addr is Inet4Address && !addr.isLoopbackAddress) return addr.hostAddress
            }
        }
        null
    }.getOrNull()
}
