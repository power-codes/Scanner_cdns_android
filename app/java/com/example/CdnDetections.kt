package com.example

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.net.InetSocketAddress
import java.net.Socket
import java.net.InetAddress
import java.net.URLEncoder

data class CdnRange(val cdnName: String, val baseIp: Long, val prefix: Int)

object CdnDetections {

    private val CIDR_PATTERN = Regex("""\b(?:(?:25[0-5]|2[0-4]\d|[01]?\d\d?)\.){3}(?:25[0-5]|2[0-4]\d|[01]?\d\d?)/\d{1,2}\b""")
    private val IP_PATTERN = Regex("""\b(?:(?:25[0-5]|2[0-4]\d|[01]?\d\d?)\.){3}(?:25[0-5]|2[0-4]\d|[01]?\d\d?)\b""")
    private val DOMAIN_PATTERN = Regex("""\b(?:[a-zA-Z0-9](?:[a-zA-Z0-9\-]{0,61}[a-zA-Z0-9])?\.)+[a-zA-Z]{2,}\b""")

    private val CDN_RANGES_RAW = listOf(
        "Cloudflare" to listOf(
            "1.0.0.0/24", "1.1.1.0/24", "103.21.244.0/22", "103.22.200.0/22",
            "103.31.4.0/22", "104.16.0.0/13", "104.24.0.0/14", "108.162.192.0/18",
            "131.0.72.0/22", "141.101.64.0/18", "162.158.0.0/15", "172.64.0.0/13",
            "173.245.48.0/20", "188.114.96.0/20", "190.93.240.0/20",
            "197.234.240.0/22", "198.41.128.0/17"
        ),
        "Google" to listOf(
            "8.8.4.0/24", "8.8.8.0/24",
            "64.233.160.0/19", "66.102.0.0/20", "66.249.64.0/19", "74.125.0.0/16",
            "104.132.0.0/14", "108.177.0.0/17", "142.250.0.0/15",
            "172.217.0.0/16", "172.253.0.0/16", "173.194.0.0/16",
            "209.85.128.0/17", "216.58.192.0/19", "216.239.32.0/19"
        ),
        "Fastly" to listOf(
            "23.235.32.0/20", "43.249.72.0/22", "103.244.50.0/24",
            "104.156.80.0/20", "146.75.0.0/16", "151.101.0.0/16",
            "157.52.64.0/18", "167.82.0.0/17", "199.27.72.0/21", "199.232.0.0/16"
        ),
        "Akamai" to listOf(
            "2.16.0.0/13", "23.0.0.0/12", "23.32.0.0/11", "23.64.0.0/14",
            "23.72.0.0/13", "23.192.0.0/11", "63.0.0.0/8", "69.192.0.0/16",
            "72.246.0.0/15", "88.221.0.0/16", "95.100.0.0/15", "104.64.0.0/10",
            "184.24.0.0/13", "184.50.0.0/15", "184.84.0.0/14"
        ),
        "Netlify" to listOf(
            "3.33.128.0/17", "13.32.0.0/15", "13.35.0.0/16", "18.64.0.0/14",
            "44.226.105.0/24", "50.7.4.0/24", "50.7.85.0/24", "50.7.87.0/24",
            "44.235.184.0/24", "52.84.0.0/15", "35.157.26.0/24", "63.176.8.0/24",
            "54.182.0.0/16", "99.83.128.0/17", "162.159.128.0/20"
        ),
        "Vercel" to listOf(
            "64.29.17.0/24", "64.29.18.0/24", "64.29.19.0/24",
            "66.33.60.0/24", "66.33.61.0/24", "76.76.21.0/24", "76.223.126.0/24"
        ),
        "CloudFront" to listOf(
            "52.46.0.0/18", "52.84.0.0/15", "54.182.0.0/16",
            "99.84.0.0/16", "130.176.0.0/17"
        ),
        "BunnyCDN" to listOf("89.187.160.0/19", "147.75.0.0/16"),
        "Gcore" to listOf("92.223.0.0/16", "95.85.0.0/16", "185.158.0.0/16"),
        "AbrArvan" to listOf("185.220.226.0/24", "185.143.232.0/22")
    )

    private val CDN_RANGES_COMPILED: List<CdnRange> by lazy {
        val list = mutableListOf<CdnRange>()
        for ((cdn, nets) in CDN_RANGES_RAW) {
            for (net in nets) {
                val parts = net.split("/")
                if (parts.size == 2) {
                    val ipLong = ipv4ToLong(parts[0])
                    val pref = parts[1].toIntOrNull()
                    if (ipLong != null && pref != null) {
                        list.add(CdnRange(cdn, ipLong, pref))
                    }
                }
            }
        }
        list
    }

    fun ipv4ToLong(ip: String): Long? {
        val parts = ip.split(".")
        if (parts.size != 4) return null
        return try {
            var result = 0L
            for (i in 0..3) {
                val part = parts[i].toInt()
                if (part < 0 || part > 255) return null
                result = (result shl 8) or part.toLong()
            }
            result
        } catch (e: Exception) {
            null
        }
    }

    fun longToIpv4(ipLong: Long): String {
        return "${(ipLong ushr 24) and 0xFF}.${(ipLong ushr 16) and 0xFF}.${(ipLong ushr 8) and 0xFF}.${ipLong and 0xFF}"
    }

    fun expandSubnet(cidr: String, maxIps: Int = 1024): List<String> {
        return try {
            val parts = cidr.split("/")
            if (parts.size != 2) return emptyList()
            val ipStr = parts[0]
            val prefix = parts[1].toIntOrNull() ?: return emptyList()
            if (prefix < 0 || prefix > 32) return emptyList()

            val ipInt = ipv4ToLong(ipStr) ?: return emptyList()

            if (prefix == 32) {
                return listOf(ipStr)
            }
            if (prefix == 31) {
                val base = ipInt and (0xFFFFFFFFL shl 1)
                return listOf(longToIpv4(base), longToIpv4(base + 1))
            }

            val mask = (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
            val networkAddress = ipInt and mask
            val broadcastAddress = networkAddress or (0xFFFFFFFFL ushr prefix)

            val results = mutableListOf<String>()
            val startIp = networkAddress + 1
            val endIp = broadcastAddress - 1

            val totalHosts = endIp - startIp + 1
            if (totalHosts <= 0) return emptyList()

            val count = Math.min(maxIps.toLong(), totalHosts)
            for (i in 0 until count) {
                results.add(longToIpv4(startIp + i))
            }
            results
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun cleanTargets(rawText: String, maxTotal: Int = 50000): List<String> {
        val targets = mutableSetOf<String>()
        val lines = rawText.lineSequence()
        for (rawLine in lines) {
            if (targets.size >= maxTotal) break
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue

            var tempLine = line
            val cidrs = CIDR_PATTERN.findAll(line).map { it.value }.toList()
            if (cidrs.isNotEmpty()) {
                for (cidr in cidrs) {
                    val expanded = expandSubnet(cidr)
                    for (ip in expanded) {
                        targets.add(ip)
                        if (targets.size >= maxTotal) break
                    }
                    if (targets.size >= maxTotal) break
                }
                tempLine = CIDR_PATTERN.replace(line, "")
            }

            val ips = IP_PATTERN.findAll(tempLine).map { it.value }.toList()
            for (ip in ips) {
                targets.add(ip)
                if (targets.size >= maxTotal) break
            }

            val lineWithoutIps = IP_PATTERN.replace(tempLine, "")

            val domains = DOMAIN_PATTERN.findAll(lineWithoutIps).map { it.value.lowercase() }.toList()
            for (dom in domains) {
                if (dom.length > 3 && dom.contains(".")) {
                    targets.add(dom)
                    if (targets.size >= maxTotal) break
                }
            }
        }
        return targets.sorted().take(maxTotal)
    }

    fun detectCdn(ipStr: String): String {
        val ipLong = ipv4ToLong(ipStr) ?: return "Unknown"
        for (range in CDN_RANGES_COMPILED) {
            val mask = (0xFFFFFFFFL shl (32 - range.prefix)) and 0xFFFFFFFFL
            if ((ipLong and mask) == (range.baseIp and mask)) {
                return range.cdnName
            }
        }
        return "Unknown"
    }

    suspend fun resolveDomain(target: String): String = withContext(Dispatchers.IO) {
        if (ipv4ToLong(target) != null) {
            target
        } else {
            try {
                InetAddress.getByName(target).hostAddress ?: target
            } catch (e: Exception) {
                target
            }
        }
    }

    suspend fun checkTcp(target: String, port: Int, timeoutMs: Int): Pair<Boolean, Double?> = withContext(Dispatchers.IO) {
        try {
            val start = System.nanoTime()
            val socket = Socket()
            socket.connect(InetSocketAddress(target, port), timeoutMs)
            socket.close()
            val elapsed = (System.nanoTime() - start) / 1_000_000.0
            Pair(true, Math.round(elapsed * 10.0) / 10.0)
        } catch (e: Exception) {
            Pair(false, null)
        }
    }

    suspend fun checkPing(host: String, timeoutMs: Int): Pair<Boolean, Double?> = withContext(Dispatchers.IO) {
        try {
            val timeoutSec = Math.max(1, timeoutMs / 1000)
            val process = Runtime.getRuntime().exec(arrayOf("ping", "-c", "1", "-W", "$timeoutSec", host))
            
            val reader = process.inputStream.bufferedReader()
            val errorReader = process.errorStream.bufferedReader()
            
            val output = StringBuilder()
            var line: String? = reader.readLine()
            while (line != null) {
                output.append(line).append("\n")
                line = reader.readLine()
            }
            var errLine: String? = errorReader.readLine()
            while (errLine != null) {
                output.append(errLine).append("\n")
                errLine = errorReader.readLine()
            }
            
            process.waitFor()
            val outputStr = output.toString()
            val regex = Regex("time[=<]\\s*(\\d+(\\.\\d+)?)\\s*ms", RegexOption.IGNORE_CASE)
            val match = regex.find(outputStr)
            val latency = match?.groupValues?.get(1)?.toDoubleOrNull()
            if (latency != null) {
                Pair(true, latency)
            } else {
                // simple fallback search for isReachable (sometimes standard ping CLI permission fails on some emulator/devices)
                val address = InetAddress.getByName(host)
                val start = System.nanoTime()
                val reachable = address.isReachable(timeoutMs)
                val elapsed = (System.nanoTime() - start) / 1_000_000.0
                if (reachable) {
                    Pair(true, Math.round(elapsed * 10.0) / 10.0)
                } else {
                    Pair(false, null)
                }
            }
        } catch (e: Exception) {
            try {
                // final fallback
                val address = InetAddress.getByName(host)
                val start = System.nanoTime()
                val reachable = address.isReachable(timeoutMs)
                val elapsed = (System.nanoTime() - start) / 1_000_000.0
                if (reachable) {
                    Pair(true, Math.round(elapsed * 10.0) / 10.0)
                } else {
                    Pair(false, null)
                }
            } catch (e2: Exception) {
                Pair(false, null)
            }
        }
    }
}
