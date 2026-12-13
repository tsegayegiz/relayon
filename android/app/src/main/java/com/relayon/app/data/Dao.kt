package com.relayon.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface AlertDao {

    /** Returns -1 when an alert with the same fingerprint already exists (duplicate). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlert(alert: AlertEntity): Long

    @Insert
    suspend fun insertDeliveries(deliveries: List<DeliveryEntity>): List<Long>

    @Transaction
    @Query("SELECT * FROM alerts ORDER BY receivedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<AlertWithDeliveries>>

    @Query("SELECT * FROM alerts WHERE id = :id")
    suspend fun getAlert(id: Long): AlertEntity?

    @Query("SELECT * FROM deliveries WHERE id = :id")
    suspend fun getDelivery(id: Long): DeliveryEntity?

    @Query("SELECT * FROM deliveries WHERE alertId = :alertId")
    suspend fun deliveriesFor(alertId: Long): List<DeliveryEntity>

    /**
     * Atomically claims a delivery for sending. Returns 1 only for the single caller that wins,
     * which is what stops the same message being sent twice by racing retries.
     * SENDING rows older than [staleBefore] are treated as abandoned (the process died mid-send).
     */
    @Query(
        """UPDATE deliveries SET status = 'SENDING', attempts = attempts + 1, updatedAt = :now
           WHERE id = :id AND (status IN ('PENDING','FAILED') OR (status = 'SENDING' AND updatedAt < :staleBefore))""",
    )
    suspend fun claim(id: Long, now: Long, staleBefore: Long): Int

    @Query("UPDATE deliveries SET status = :status, error = :error, updatedAt = :now WHERE id = :id")
    suspend fun setStatus(id: Long, status: DeliveryStatus, error: String?, now: Long = System.currentTimeMillis())

    /** Stops automatic retries for a delivery that cannot succeed until the owner fixes a setting. */
    @Query("UPDATE deliveries SET status = 'FAILED', error = :error, attempts = :maxAttempts, updatedAt = :now WHERE id = :id")
    suspend fun giveUp(id: Long, error: String, maxAttempts: Int, now: Long = System.currentTimeMillis())

    @Query("UPDATE deliveries SET useSummary = 1 WHERE id = :id")
    suspend fun switchToSummary(id: Long)

    /** Lets a failed delivery be retried again by hand, with a fresh attempt budget. */
    @Query("UPDATE deliveries SET status = 'PENDING', attempts = 0, error = NULL WHERE alertId = :alertId AND status = 'FAILED'")
    suspend fun resetFailed(alertId: Long)

    @Query("UPDATE deliveries SET target = :target WHERE channel = 'TELEGRAM' AND target = :old")
    suspend fun migrateTelegramTarget(old: String, target: String)

    @Query(
        """SELECT * FROM deliveries
           WHERE status = 'PENDING' OR (status = 'SENDING' AND updatedAt < :staleBefore)
              OR (status = 'FAILED' AND attempts < :maxAttempts)""",
    )
    suspend fun unfinished(staleBefore: Long, maxAttempts: Int): List<DeliveryEntity>

    @Query("SELECT COALESCE(amount, '0') FROM alerts WHERE receivedAt >= :since AND kind = 'CREDIT' AND isTest = 0")
    suspend fun creditAmountsSince(since: Long): List<String>

    /** Today's real payments, for the end-of-day summary. */
    @Query("SELECT * FROM alerts WHERE receivedAt >= :since AND kind = 'CREDIT' AND isTest = 0")
    suspend fun creditsSince(since: Long): List<AlertEntity>

    /** Payment number of the day ("#5 today"): credits from [from] up to and including [until]. */
    @Query("SELECT COUNT(*) FROM alerts WHERE kind = 'CREDIT' AND isTest = :isTest AND receivedAt >= :from AND receivedAt <= :until")
    suspend fun creditCountBetween(from: Long, until: Long, isTest: Boolean): Int

    @Query("SELECT COUNT(*) FROM deliveries WHERE status IN ('PENDING','SENDING')")
    suspend fun pendingCount(): Int

    @Query("DELETE FROM alerts WHERE receivedAt < :before")
    suspend fun deleteOlderThan(before: Long): Int
}
