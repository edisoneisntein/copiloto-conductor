package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface OfferDao {
    @Query("SELECT * FROM offers ORDER BY timestampMillis DESC")
    fun observeAllOffers(): Flow<List<OfferEntity>>

    @Query("SELECT * FROM offers ORDER BY timestampMillis DESC LIMIT 1")
    fun observeLatestOffer(): Flow<OfferEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOffer(offer: OfferEntity): Long

    @Query("DELETE FROM offers WHERE id = :id")
    suspend fun deleteOfferById(id: Long)

    @Query("DELETE FROM offers")
    suspend fun clearAllOffers()
}

@Dao
interface EventLogDao {
    @Query("SELECT * FROM event_logs ORDER BY timestampMillis DESC, id DESC LIMIT :limit")
    fun observeRecentLogs(limit: Int = 200): Flow<List<EventLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: EventLogEntity): Long

    @Query("DELETE FROM event_logs WHERE id NOT IN (SELECT id FROM event_logs ORDER BY timestampMillis DESC, id DESC LIMIT :keepCount)")
    suspend fun pruneOldLogs(keepCount: Int = 500)

    @Query("DELETE FROM event_logs")
    suspend fun clearAllLogs()
}
