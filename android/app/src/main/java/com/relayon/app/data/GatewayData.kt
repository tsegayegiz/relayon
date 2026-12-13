package com.relayon.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/** A message the Relayon server asked this phone to send (SMS gateway mode). */
@Entity(tableName = "gateway_jobs", indices = [Index("status", "sendAt"), Index("toPhone")])
data class GatewayJob(
    @PrimaryKey val id: String,
    val toPhone: String,
    val body: String,
    val sendAt: Long,
    /** pending | sending | sent | delivered | failed | cancelled */
    val status: String = "pending",
    val error: String? = null,
    val receivedAt: Long = System.currentTimeMillis(),
    val sentAt: Long? = null,
)

/** Reports waiting to reach the server; deleted only after the server acknowledges them. */
@Entity(tableName = "gateway_outbox")
data class GatewayEvent(
    @PrimaryKey val eid: String,
    val json: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface GatewayDao {
    /** New jobs only; a job the phone already knows (e.g. sent before a reconnect) is never re-sent. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertJobs(jobs: List<GatewayJob>): List<Long>

    @Query("SELECT * FROM gateway_jobs WHERE id IN (:ids)")
    suspend fun jobs(ids: List<String>): List<GatewayJob>

    @Query("SELECT * FROM gateway_jobs WHERE status = 'pending' AND sendAt <= :now ORDER BY sendAt LIMIT 1")
    suspend fun nextDue(now: Long): GatewayJob?

    @Query("SELECT MIN(sendAt) FROM gateway_jobs WHERE status = 'pending'")
    suspend fun nextSendAt(): Long?

    /** Claims a job for sending so it can't be sent twice. */
    @Query("UPDATE gateway_jobs SET status = 'sending' WHERE id = :id AND status = 'pending'")
    suspend fun claim(id: String): Int

    @Query("UPDATE gateway_jobs SET status = :status, error = :error, sentAt = COALESCE(sentAt, :sentAt) WHERE id = :id")
    suspend fun setStatus(id: String, status: String, error: String?, sentAt: Long?)

    @Query("UPDATE gateway_jobs SET status = 'cancelled' WHERE id IN (:ids) AND status = 'pending'")
    suspend fun cancel(ids: List<String>)

    /** A "sending" job older than this was interrupted (phone restarted mid-send): report it failed rather than risk a double send. */
    @Query("SELECT * FROM gateway_jobs WHERE status = 'sending' AND sentAt IS NULL AND receivedAt < :before")
    suspend fun stuckSending(before: Long): List<GatewayJob>

    @Query("SELECT COUNT(*) FROM gateway_jobs WHERE sentAt >= :since")
    suspend fun sentSince(since: Long): Int

    @Query("SELECT COUNT(*) FROM gateway_jobs WHERE status = 'pending'")
    suspend fun pendingCount(): Int

    /** Replies are only forwarded from numbers this phone messaged recently. */
    @Query("SELECT COUNT(*) FROM gateway_jobs WHERE toPhone = :phone AND sentAt >= :since")
    suspend fun messagedSince(phone: String, since: Long): Int

    @Query("DELETE FROM gateway_jobs WHERE receivedAt < :before AND status IN ('sent','delivered','failed','cancelled')")
    suspend fun deleteOld(before: Long)

    @Query("DELETE FROM gateway_jobs")
    suspend fun clearJobs()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun queueEvent(event: GatewayEvent)

    @Query("SELECT * FROM gateway_outbox ORDER BY createdAt LIMIT :limit")
    suspend fun outbox(limit: Int): List<GatewayEvent>

    @Query("DELETE FROM gateway_outbox WHERE eid = :eid")
    suspend fun ack(eid: String)

    @Query("DELETE FROM gateway_outbox")
    suspend fun clearOutbox()
}
