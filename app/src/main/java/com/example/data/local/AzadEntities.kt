package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.SourceEcosystem
import com.example.data.model.VpnProtocol

@Entity(tableName = "vpn_profiles")
data class VpnProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val protocol: String,
    val sourceEcosystem: String,
    val serverAddress: String,
    val serverPort: Int,
    val countryCode: String,
    val rawUriOrConfig: String,
    val singBoxOutboundJson: String? = null,
    val awgConfigText: String? = null,
    val subscriptionId: String? = null,
    val latencyMs: Int? = null,
    val tlsFragmentSupported: Boolean = false,
    val lastTestedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false
) {
    fun protocolEnum(): VpnProtocol =
        runCatching { VpnProtocol.valueOf(protocol) }.getOrDefault(VpnProtocol.VLESS)

    fun ecosystemEnum(): SourceEcosystem =
        runCatching { SourceEcosystem.valueOf(sourceEcosystem) }.getOrDefault(SourceEcosystem.CUSTOM)
}

@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val ecosystem: String,
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val profileCount: Int = 0,
    val uploadBytes: Long? = null,
    val downloadBytes: Long? = null,
    val totalBytes: Long? = null,
    val expireEpochSec: Long? = null,
    val lastError: String? = null
) {
    fun ecosystemEnum(): SourceEcosystem =
        runCatching { SourceEcosystem.valueOf(ecosystem) }.getOrDefault(SourceEcosystem.CUSTOM)
}
