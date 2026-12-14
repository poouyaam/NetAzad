package com.example.core.network

import com.example.core.parser.SubscriptionLinkParser
import com.example.core.parser.UniversalConfigParser
import com.example.data.local.AzadDao
import com.example.data.local.SubscriptionEntity
import com.example.data.local.VpnProfileEntity
import com.example.data.model.BotRepoSource
import com.example.data.model.BotSyncReport
import com.example.data.model.ManagedServiceStatus
import com.example.data.model.ServerBenchmarkResult
import com.example.data.model.ServiceHealthStatus
import com.example.data.model.SourceEcosystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Controls the health of all upstream services and saved servers, and runs an
 * automated Proxy Repository Bot that crawls primary anti-censorship GitHub repos,
 * benchmarks candidates over real TCP/TLS sockets, and publishes live servers into AzadNet.
 */
class UpstreamProxyBotAndMonitor(
    private val dao: AzadDao,
    private val subscriptionFetcher: SubscriptionFetcher,
    private val speedTester: NetworkSpeedAndReachabilityTester,
    private val vpnGateClient: VpnGateClient,
    private val warpClient: WarpRegistrationClient,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .dns(DohDns())
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {

    suspend fun auditCoreServices(dohServerUrl: String): List<ManagedServiceStatus> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            coroutineScope {
                val dohJob = async {
                    val host = dohServerUrl.substringAfter("://").substringBefore("/")
                    val startNs = System.nanoTime()
                    val ok = runCatching {
                        val req = Request.Builder()
                            .url("${dohServerUrl.trimEnd('/')}?name=cloudflare.com&type=A")
                            .header("Accept", "application/dns-json")
                            .build()
                        httpClient.newCall(req).execute().use { it.isSuccessful }
                    }.getOrDefault(false)
                    val rtt = if (ok) ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1) else null
                    ManagedServiceStatus(
                        id = "svc_doh",
                        nameEn = "Encrypted DoH & Sing-Box Core",
                        nameFa = "هسته Sing-Box و DNS رمزنگاری شده",
                        endpoint = host,
                        status = if (ok) ServiceHealthStatus.HEALTHY else ServiceHealthStatus.DEGRADED,
                        latencyMs = rtt,
                        detailEn = if (ok) "DoH query verified (${rtt}ms)" else "DoH unreachable on current network",
                        detailFa = if (ok) "پاسخ DoH سالم (${rtt}ms)" else "عدم دسترسی به DoH در شبکه فعلی",
                        lastCheckedAtMs = now
                    )
                }

                val warpJob = async {
                    val scanned = runCatching { warpClient.scanWarpEndpoints() }.getOrDefault(emptyList())
                    val reachable = scanned.filter { it.reachable }
                    val best = reachable.firstOrNull()
                    ManagedServiceStatus(
                        id = "svc_warp",
                        nameEn = "Cloudflare WARP + AmneziaWG",
                        nameFa = "سرویس Cloudflare WARP و AmneziaWG",
                        endpoint = best?.endpoint ?: "engage.cloudflareclient.com:2408",
                        status = when {
                            reachable.size >= 2 -> ServiceHealthStatus.HEALTHY
                            reachable.isNotEmpty() -> ServiceHealthStatus.DEGRADED
                            else -> ServiceHealthStatus.OFFLINE
                        },
                        latencyMs = best?.latencyMs?.toInt(),
                        detailEn = "${reachable.size}/${scanned.size} clean WARP endpoints reachable",
                        detailFa = "${reachable.size} از ${scanned.size} اندپوینت WARP در دسترس",
                        lastCheckedAtMs = now
                    )
                }

                val vpnGateJob = async {
                    val startNs = System.nanoTime()
                    val relays = runCatching { vpnGateClient.fetchLiveRelays().getOrThrow() }.getOrNull()
                    val rtt = if (relays != null) ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1) else null
                    ManagedServiceStatus(
                        id = "svc_vpngate",
                        nameEn = "SoftEther VPN Gate Feed (OpenVPN3)",
                        nameFa = "فید زنده SoftEther VPN Gate",
                        endpoint = "vpngate.net/api/iphone/",
                        status = when {
                            !relays.isNullOrEmpty() -> ServiceHealthStatus.HEALTHY
                            else -> ServiceHealthStatus.OFFLINE
                        },
                        latencyMs = rtt,
                        detailEn = if (!relays.isNullOrEmpty()) "${relays.size} live relays synced" else "VPN Gate API unreachable",
                        detailFa = if (!relays.isNullOrEmpty()) "${relays.size} رله زنده دریافت شد" else "عدم دسترسی به سرور VPN Gate",
                        lastCheckedAtMs = now
                    )
                }

                val githubJob = async {
                    val startNs = System.nanoTime()
                    val tlsOk = runCatching {
                        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                        (factory.createSocket() as SSLSocket).use { sock ->
                            sock.connect(InetSocketAddress("raw.githubusercontent.com", 443), 3000)
                            sock.soTimeout = 3000
                            sock.startHandshake()
                        }
                        true
                    }.getOrDefault(false)
                    val rtt = if (tlsOk) ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1) else null
                    ManagedServiceStatus(
                        id = "svc_github_bot",
                        nameEn = "GitHub Proxy Repo Bot CDN",
                        nameFa = "مخازن گیت‌هاب ربات پروکسی",
                        endpoint = "raw.githubusercontent.com:443",
                        status = if (tlsOk) ServiceHealthStatus.HEALTHY else ServiceHealthStatus.OFFLINE,
                        latencyMs = rtt,
                        detailEn = if (tlsOk) "TLS 443 ready for bot crawl (${rtt}ms)" else "GitHub raw CDN blocked/offline",
                        detailFa = if (tlsOk) "اتصال TLS مخازن برقرار است (${rtt}ms)" else "عدم دسترسی مستقیم به مخزن گیت‌هاب",
                        lastCheckedAtMs = now
                    )
                }

                listOf(
                    dohJob.await(),
                    warpJob.await(),
                    vpnGateJob.await(),
                    githubJob.await()
                )
            }
        }

    suspend fun controlAndRefreshAllServers(
        selectedProfileId: String?,
        onBenchmarksUpdated: (Map<String, ServerBenchmarkResult>) -> Unit = {}
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val allProfiles = dao.getAllProfilesSnapshot()
        val semaphore = Semaphore(10)
        val benchmarks = coroutineScope {
            allProfiles.map { profile ->
                async {
                    semaphore.withPermit {
                        val bench = speedTester.benchmarkServer(profile)
                        dao.updateLatency(profile.id, bench.tcpLatencyMs ?: -1, bench.checkedAtMs)
                        bench
                    }
                }
            }.awaitAll()
        }
        onBenchmarksUpdated(benchmarks.associateBy { it.profileId })

        val benchmarkMap = benchmarks.associateBy { it.profileId }
        var removedDeadBot = 0
        allProfiles.forEach { profile ->
            val isReachable = benchmarkMap[profile.id]?.reachable == true
            if (profile.subscriptionId == BOT_SUBSCRIPTION_ID &&
                !isReachable &&
                !profile.isFavorite &&
                profile.id != selectedProfileId
            ) {
                dao.deleteProfile(profile.id)
                removedDeadBot++
            }
        }

        val healthyCount = benchmarks.count { it.reachable }
        healthyCount to removedDeadBot
    }

    suspend fun crawlAndPublishUpstreamProxies(
        sources: List<BotRepoSource>,
        selectedProfileId: String?,
        maxPublishCount: Int = 20,
        onBenchmarksUpdated: (Map<String, ServerBenchmarkResult>) -> Unit = {}
    ): BotSyncReport = withContext(Dispatchers.IO) {
        val startedMs = System.currentTimeMillis()
        val enabledSources = sources.filter { it.enabled }

        // 1. Audit & prune dead saved servers first
        val (existingHealthy, removedDead) = controlAndRefreshAllServers(
            selectedProfileId = selectedProfileId,
            onBenchmarksUpdated = onBenchmarksUpdated
        )

        // 2. Crawl all enabled upstream GitHub proxy repos concurrently
        val crawledProfiles = coroutineScope {
            enabledSources.map { src ->
                async {
                    fetchAndParseBotSource(src)
                }
            }.awaitAll().flatten()
        }

        // 3. Deduplicate by (protocol, serverAddress, serverPort)
        val uniqueCandidates = deduplicateCandidates(crawledProfiles)

        // 4. Sample up to 36 diverse candidates prioritizing TLS / Reality / Shadowsocks / VMess
        val samplePool = selectBalancedCandidatePool(uniqueCandidates, limit = 36)

        val probeSemaphore = Semaphore(8)
        val probedPairs = coroutineScope {
            samplePool.map { candidate ->
                async {
                    probeSemaphore.withPermit {
                        val bench = speedTester.benchmarkServer(candidate)
                        candidate.copy(
                            latencyMs = bench.tcpLatencyMs ?: -1,
                            lastTestedAt = bench.checkedAtMs
                        ) to bench
                    }
                }
            }.awaitAll()
        }

        val verifiedBenchmarks = probedPairs.associate { it.first.id to it.second }
        if (verifiedBenchmarks.isNotEmpty()) {
            onBenchmarksUpdated(verifiedBenchmarks)
        }

        val verifiedToPublish = probedPairs
            .filter { it.second.reachable && (it.first.latencyMs ?: -1) > 0 }
            .sortedBy { it.first.latencyMs ?: Int.MAX_VALUE }
            .map { it.first }
            .take(maxPublishCount)

        // 5. Publish verified configs into Room under BOT_SUBSCRIPTION_ID
        if (verifiedToPublish.isNotEmpty()) {
            val currentBotProfiles = dao.getAllProfilesSnapshot().filter {
                it.subscriptionId == BOT_SUBSCRIPTION_ID && !it.isFavorite && it.id != selectedProfileId
            }
            val newIds = verifiedToPublish.map { it.id }.toSet()
            currentBotProfiles.filter { it.id !in newIds }.forEach { obsolete ->
                dao.deleteProfile(obsolete.id)
            }
            dao.upsertProfiles(verifiedToPublish)
            dao.upsertSubscription(
                SubscriptionEntity(
                    id = BOT_SUBSCRIPTION_ID,
                    name = "AzadBot Auto-Published Feeds",
                    url = "https://github.com/mahdibland/V2RayAggregator",
                    ecosystem = SourceEcosystem.HIDDIFY.name,
                    lastUpdatedAt = System.currentTimeMillis(),
                    profileCount = verifiedToPublish.size
                )
            )
        }

        val durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
        val totalProfilesAfter = dao.getAllProfilesSnapshot().size

        BotSyncReport(
            fetchedCount = crawledProfiles.size,
            uniqueCandidates = uniqueCandidates.size,
            verifiedPublishedCount = verifiedToPublish.size,
            removedOfflineCount = removedDead,
            auditedServersCount = totalProfilesAfter,
            healthyServersCount = existingHealthy + verifiedToPublish.size,
            activeSources = enabledSources.size,
            totalSources = sources.size,
            durationMs = durationMs,
            syncedAtMs = System.currentTimeMillis(),
            errorSummary = if (crawledProfiles.isEmpty() && enabledSources.isNotEmpty()) {
                "Upstream GitHub repositories unreachable on current network."
            } else {
                null
            }
        )
    }

    private fun fetchAndParseBotSource(source: BotRepoSource): List<VpnProfileEntity> {
        val eco = runCatching { SourceEcosystem.valueOf(source.ecosystemName) }.getOrDefault(SourceEcosystem.HIDDIFY)
        val urlsToTry = resolveCandidateRawUrls(source.rawUrl)
        for (candidateUrl in urlsToTry) {
            val res = runCatching {
                val req = Request.Builder()
                    .url(candidateUrl)
                    .header("User-Agent", "AzadNet-ProxyBot/1.0 (Android)")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val rawBody = resp.body?.string().orEmpty()
                    val decoded = SubscriptionLinkParser.decodeSubscriptionPayload(rawBody)
                    UniversalConfigParser.parseBatch(
                        rawInput = decoded.normalizedBody,
                        defaultEcosystem = eco,
                        subscriptionId = BOT_SUBSCRIPTION_ID
                    )
                }
            }.getOrDefault(emptyList())
            if (res.isNotEmpty()) return res
        }
        return emptyList()
    }

    companion object {
        const val BOT_SUBSCRIPTION_ID = "azad_upstream_proxy_bot"

        fun deduplicateCandidates(profiles: List<VpnProfileEntity>): List<VpnProfileEntity> {
            val seen = HashSet<String>()
            val out = mutableListOf<VpnProfileEntity>()
            for (p in profiles) {
                val key = "${p.protocol}|${p.serverAddress.lowercase()}|${p.serverPort}"
                if (seen.add(key)) {
                    out.add(p)
                }
            }
            return out
        }

        fun selectBalancedCandidatePool(
            candidates: List<VpnProfileEntity>,
            limit: Int = 36
        ): List<VpnProfileEntity> {
            if (candidates.size <= limit) return candidates
            val grouped = candidates.groupBy { it.protocol }
            val result = mutableListOf<VpnProfileEntity>()
            val iterators = grouped.values.map { it.iterator() }
            while (result.size < limit) {
                var addedAny = false
                for (it in iterators) {
                    if (it.hasNext() && result.size < limit) {
                        result.add(it.next())
                        addedAny = true
                    }
                }
                if (!addedAny) break
            }
            return result
        }

        /**
         * Resolves a standard GitHub repo URL (https://github.com/user/repo) or direct raw URL
         * into candidate raw subscription feed URLs.
         */
        fun resolveCandidateRawUrls(inputUrl: String): List<String> {
            val trimmed = inputUrl.trim()
            if (trimmed.isBlank()) return emptyList()
            val githubMatch = Regex("""^https?://github\.com/([^/]+)/([^/#?]+)(?:/tree/([^/]+))?/?$""")
                .find(trimmed)
            if (githubMatch != null) {
                val owner = githubMatch.groupValues[1]
                val repo = githubMatch.groupValues[2].removeSuffix(".git")
                val branch = githubMatch.groupValues[3].ifBlank { "main" }
                return listOf(
                    "https://raw.githubusercontent.com/$owner/$repo/$branch/sub/sub_merge.txt",
                    "https://raw.githubusercontent.com/$owner/$repo/$branch/All_Configs_Sub.txt",
                    "https://raw.githubusercontent.com/$owner/$repo/$branch/Sub1.txt",
                    "https://raw.githubusercontent.com/$owner/$repo/master/sub/sub_merge.txt"
                )
            }
            val githubBlob = Regex("""^https?://github\.com/([^/]+)/([^/]+)/blob/(.+)$""").find(trimmed)
            if (githubBlob != null) {
                val (owner, repo, rest) = githubBlob.destructured
                return listOf("https://raw.githubusercontent.com/$owner/$repo/$rest")
            }
            val normalized = SubscriptionLinkParser.parseSubscriptionLink(trimmed)?.normalizedUrl ?: trimmed
            return listOf(normalized)
        }
    }
}
