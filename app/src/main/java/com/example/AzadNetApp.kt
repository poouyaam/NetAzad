package com.example

import android.app.Application
import com.example.core.network.NetworkSpeedAndReachabilityTester
import com.example.core.network.SubscriptionFetcher
import com.example.core.network.UpstreamProxyBotAndMonitor
import com.example.core.network.VpnGateClient
import com.example.core.network.WarpRegistrationClient
import com.example.data.local.AzadDatabase
import com.example.data.local.UserPreferencesRepository
import com.example.vpn.VpnStateRepository
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.SetupOptions
import java.io.File

class AzadNetApp : Application() {

    val database: AzadDatabase by lazy { AzadDatabase.getInstance(this) }
    val preferencesRepository: UserPreferencesRepository by lazy { UserPreferencesRepository(this) }
    val vpnStateRepository: VpnStateRepository by lazy { VpnStateRepository(this) }
    val warpClient: WarpRegistrationClient by lazy { WarpRegistrationClient() }
    val vpnGateClient: VpnGateClient by lazy { VpnGateClient() }
    val subscriptionFetcher: SubscriptionFetcher by lazy { SubscriptionFetcher() }
    val speedAndReachabilityTester: NetworkSpeedAndReachabilityTester by lazy {
        NetworkSpeedAndReachabilityTester(subscriptionFetcher)
    }
    val upstreamProxyBot: UpstreamProxyBotAndMonitor by lazy {
        UpstreamProxyBotAndMonitor(
            dao = database.azadDao(),
            subscriptionFetcher = subscriptionFetcher,
            speedTester = speedAndReachabilityTester,
            vpnGateClient = vpnGateClient,
            warpClient = warpClient
        )
    }

    @Volatile
    private var libboxInitialized = false

    fun ensureLibboxInitialized() {
        if (libboxInitialized) return
        synchronized(this) {
            if (libboxInitialized) return
            runCatching {
                val baseDir = filesDir.absolutePath
                val workingDir = File(filesDir, "singbox").apply { mkdirs() }.absolutePath
                val tempDir = cacheDir.absolutePath
                val options = SetupOptions().apply {
                    basePath = baseDir
                    workingPath = workingDir
                    tempPath = tempDir
                    fixAndroidStack = true
                    logMaxLines = 250
                }
                Libbox.setup(options)
                libboxInitialized = true
            }
        }
    }
}
