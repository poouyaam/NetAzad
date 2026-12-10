package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AzadDao {
    @Query("SELECT * FROM vpn_profiles ORDER BY isFavorite DESC, CASE WHEN latencyMs IS NULL THEN 1 WHEN latencyMs < 0 THEN 2 ELSE 0 END, latencyMs ASC, createdAt DESC")
    fun observeAllProfiles(): Flow<List<VpnProfileEntity>>

    @Query("SELECT * FROM vpn_profiles")
    suspend fun getAllProfilesSnapshot(): List<VpnProfileEntity>

    @Query("SELECT * FROM vpn_profiles WHERE id = :id LIMIT 1")
    suspend fun getProfileById(id: String): VpnProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: VpnProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfiles(profiles: List<VpnProfileEntity>)

    @Query("UPDATE vpn_profiles SET latencyMs = :latencyMs, lastTestedAt = :testedAt WHERE id = :id")
    suspend fun updateLatency(id: String, latencyMs: Int, testedAt: Long)

    @Query("UPDATE vpn_profiles SET isFavorite = :favorite WHERE id = :id")
    suspend fun updateFavorite(id: String, favorite: Boolean)

    @Query("DELETE FROM vpn_profiles WHERE id = :id")
    suspend fun deleteProfile(id: String)

    @Query("DELETE FROM vpn_profiles WHERE subscriptionId = :subscriptionId")
    suspend fun deleteProfilesBySubscription(subscriptionId: String)

    @Query("SELECT * FROM subscriptions ORDER BY lastUpdatedAt DESC")
    fun observeAllSubscriptions(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions WHERE id = :id LIMIT 1")
    suspend fun getSubscriptionById(id: String): SubscriptionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubscription(subscription: SubscriptionEntity)

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun deleteSubscription(id: String)
}
