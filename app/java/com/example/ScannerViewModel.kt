package com.example

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.atomic.AtomicInteger

data class ScanResult(
    val id: Int,
    val target: String,
    val resolvedIp: String,
    val cdn: String,
    val pingOk: Boolean,
    val pingMs: Double?,
    val tcpOk: Boolean,
    val tcpMs: Double?,
    val status: String, // "both", "tcp_only", "ping_only", "dead"
    val time: String
)

data class TemplateItem(
    val name: String,
    val desc: String,
    val icon: String,
    val content: String,
    val count: Int
)

class ScannerViewModel : ViewModel() {

    private val _rawTargetsInput = MutableStateFlow("")
    val rawTargetsInput = _rawTargetsInput.asStateFlow()

    private val _tcpPort = MutableStateFlow(443)
    val tcpPort = _tcpPort.asStateFlow()

    private val _pingTimeoutMs = MutableStateFlow(1500f)
    val pingTimeoutMs = _pingTimeoutMs.asStateFlow()

    private val _tcpTimeoutSec = MutableStateFlow(2f)
    val tcpTimeoutSec = _tcpTimeoutSec.asStateFlow()

    private val _workers = MutableStateFlow(50f)
    val workers = _workers.asStateFlow()

    private val _isAutoSort = MutableStateFlow(true)
    val isAutoSort = _isAutoSort.asStateFlow()

    private val _sortBy = MutableStateFlow("status") // "status", "ping", "tcp", etc.
    val sortBy = _sortBy.asStateFlow()

    // Scanned status
    private val _results = MutableStateFlow<List<ScanResult>>(emptyList())
    val results = _results.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning = _isScanning.asStateFlow()

    private val _scannedCount = MutableStateFlow(0)
    val scannedCount = _scannedCount.asStateFlow()

    private val _totalTargetsCount = MutableStateFlow(0)
    val totalTargetsCount = _totalTargetsCount.asStateFlow()

    private var scanJob: Job? = null

    val templates = listOf(
        TemplateItem(
            name = "Popular DNS Servers",
            desc = "Common fast DNS resolvers including Cloudflare, Google, Quad9, etc.",
            icon = "📡",
            content = """1.1.1.1
1.0.0.1
8.8.8.8
8.8.4.4
9.9.9.9
149.112.112.112
208.67.222.222
208.67.220.220
77.88.8.8
185.228.168.9""",
            count = 10
        ),
        TemplateItem(
            name = "Popular Fronted/CDN Sites",
            desc = "High-availability websites powered by different global CDNs.",
            icon = "🌐",
            content = """cloudflare.com
github.com
vercel.app
netlify.app
fastly.com
gcore.com
bunny.net
google.com
arvancloud.ir
microsoft.com""",
            count = 10
        ),
        TemplateItem(
            name = "Cloudflare IP Snippet (/24)",
            desc = "Sample block of IPs that expands to check subnet connectivity.",
            icon = "⛅",
            content = "104.16.8.0/24",
            count = 254
        )
    )

    fun updateRawTargetsInput(value: String) {
        _rawTargetsInput.value = value
    }

    fun updateTcpPort(value: Int) {
        _tcpPort.value = value
    }

    fun updatePingTimeout(value: Float) {
        _pingTimeoutMs.value = value
    }

    fun updateTcpTimeout(value: Float) {
        _tcpTimeoutSec.value = value
    }

    fun updateWorkers(value: Float) {
        _workers.value = value
    }

    fun updateAutoSort(value: Boolean) {
        _isAutoSort.value = value
    }

    fun updateSortBy(value: String) {
        _sortBy.value = value
    }

    fun loadTemplate(template: TemplateItem) {
        _rawTargetsInput.value = template.content
    }

    fun startScan() {
        if (_isScanning.value) return
        val raw = _rawTargetsInput.value
        if (raw.isBlank()) return

        _results.value = emptyList()
        _scannedCount.value = 0
        _isScanning.value = true

        scanJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                // Parse and clean targets
                val cleaned = CdnDetections.cleanTargets(raw)
                _totalTargetsCount.value = cleaned.size

                if (cleaned.isEmpty()) {
                    _isScanning.value = false
                    return@launch
                }

                val port = _tcpPort.value
                val pingTimeout = _pingTimeoutMs.value.toInt()
                val tcpTimeout = (_tcpTimeoutSec.value * 1000).toInt()
                val activeWorkers = Math.min(_workers.value.toInt(), cleaned.size).coerceAtLeast(1)

                val targetChannel = Channel<String>(Channel.UNLIMITED)
                cleaned.forEach { targetChannel.trySend(it) }
                targetChannel.close()

                val completedCount = AtomicInteger(0)

                // Run workers concurrent pool
                coroutineScope {
                    val workersList = (1..activeWorkers).map {
                        launch(Dispatchers.IO) {
                            for (target in targetChannel) {
                                if (!isActive || !_isScanning.value) break

                                val resolvedIp = CdnDetections.resolveDomain(target)
                                val cdn = CdnDetections.detectCdn(resolvedIp)

                                val pingHost = if (resolvedIp.isNotEmpty()) resolvedIp else target
                                val (pingOk, pingMs) = CdnDetections.checkPing(pingHost, pingTimeout)
                                val (tcpOk, tcpMs) = CdnDetections.checkTcp(target, port, tcpTimeout)

                                val status = when {
                                    pingOk && tcpOk -> "both"
                                    tcpOk -> "tcp_only"
                                    pingOk -> "ping_only"
                                    else -> "dead"
                                }

                                val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

                                val item = ScanResult(
                                    id = completedCount.incrementAndGet(),
                                    target = target,
                                    resolvedIp = resolvedIp,
                                    cdn = cdn,
                                    pingOk = pingOk,
                                    pingMs = pingMs,
                                    tcpOk = tcpOk,
                                    tcpMs = tcpMs,
                                    status = status,
                                    time = timeStr
                                )

                                withContext(Dispatchers.Default) {
                                    _results.update { cur -> cur + item }
                                    _scannedCount.value = completedCount.get()
                                }
                            }
                        }
                    }
                    workersList.joinAll()
                }
            } catch (e: CancellationException) {
                // Stopped by user
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun stopScan() {
        if (!_isScanning.value) return
        _isScanning.value = false
        scanJob?.cancel()
    }

    fun getFilteredAndSortedResults(filter: String, customSort: String? = null): List<ScanResult> {
        val currentResults = _results.value
        val filtered = if (filter == "all") {
            currentResults
        } else if (filter in listOf("both", "tcp_only", "ping_only", "dead")) {
            currentResults.filter { it.status == filter }
        } else {
            // Filter by specific CDN name
            currentResults.filter { it.cdn.equals(filter, ignoreCase = true) }
        }

        val activeSort = customSort ?: _sortBy.value
        val autoSortActive = _isAutoSort.value || customSort != null

        return if (autoSortActive) {
            when (activeSort) {
                "status" -> filtered.sortedWith(compareBy<ScanResult> {
                    when (it.status) {
                        "both" -> 0
                        "tcp_only" -> 1
                        "ping_only" -> 2
                        else -> 3
                    }
                }.thenBy { it.pingMs ?: Double.MAX_VALUE })

                "ping" -> filtered.sortedBy { if (it.pingOk) it.pingMs ?: Double.MAX_VALUE else Double.MAX_VALUE }
                "tcp" -> filtered.sortedBy { if (it.tcpOk) it.tcpMs ?: Double.MAX_VALUE else Double.MAX_VALUE }
                "cdn_cf" -> filtered.sortedWith(compareByDescending<ScanResult> { it.cdn == "Cloudflare" }.thenBy { it.pingMs ?: Double.MAX_VALUE })
                "cdn_g" -> filtered.sortedWith(compareByDescending<ScanResult> { it.cdn == "Google" }.thenBy { it.pingMs ?: Double.MAX_VALUE })
                "cdn_nl" -> filtered.sortedWith(compareByDescending<ScanResult> { it.cdn == "Netlify" }.thenBy { it.pingMs ?: Double.MAX_VALUE })
                "cdn_vc" -> filtered.sortedWith(compareByDescending<ScanResult> { it.cdn == "Vercel" }.thenBy { it.pingMs ?: Double.MAX_VALUE })
                "cdn_fy" -> filtered.sortedWith(compareByDescending<ScanResult> { it.cdn == "Fastly" }.thenBy { it.pingMs ?: Double.MAX_VALUE })
                "cdn_ak" -> filtered.sortedWith(compareByDescending<ScanResult> { it.cdn == "Akamai" }.thenBy { it.pingMs ?: Double.MAX_VALUE })
                "cdn_cf2" -> filtered.sortedWith(compareByDescending<ScanResult> { it.cdn == "CloudFront" }.thenBy { it.pingMs ?: Double.MAX_VALUE })
                else -> filtered
            }
        } else {
            filtered
        }
    }
}
