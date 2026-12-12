package com.relayon.app.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

enum class AlertKind { CREDIT, DEBIT, OTHER, SUSPICIOUS }

enum class Channel { SMS, TELEGRAM }

enum class DeliveryStatus { PENDING, SENDING, SENT, FAILED }

/** One bank message received on this phone. */
@Entity(
    tableName = "alerts",
    indices = [Index(value = ["fingerprint"], unique = true), Index("receivedAt")],
)
data class AlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val bankName: String,
    val body: String,
    val kind: AlertKind,
    val amount: String?,
    val payer: String?,
    val reference: String?,
    val receivedAt: Long,
    val subscriptionId: Int,
    val fingerprint: String,
    val isTest: Boolean = false,
    /** Masked phone of the payer when the bank shows it, e.g. telebirr "2519****0217". */
    val payerPhone: String? = null,
    /** Last digits of the receiving account, e.g. "2468". */
    val account: String? = null,
)

/** One attempt-tracked delivery of an alert to a single destination. */
@Entity(
    tableName = "deliveries",
    foreignKeys = [
        ForeignKey(
            entity = AlertEntity::class,
            parentColumns = ["id"],
            childColumns = ["alertId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("alertId"), Index("status")],
)
data class DeliveryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val alertId: Long,
    val channel: Channel,
    val target: String,
    val status: DeliveryStatus = DeliveryStatus.PENDING,
    val attempts: Int = 0,
    val error: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    /** Set after the network rejected the full bank text; later attempts send the short summary. */
    @ColumnInfo(defaultValue = "0") val useSummary: Boolean = false,
)

data class AlertWithDeliveries(
    @Embedded val alert: AlertEntity,
    @Relation(parentColumn = "id", entityColumn = "alertId")
    val deliveries: List<DeliveryEntity>,
) {
    val overall: DeliveryStatus
        get() = when {
            deliveries.isEmpty() -> DeliveryStatus.SENT
            deliveries.any { it.status == DeliveryStatus.FAILED } -> DeliveryStatus.FAILED
            deliveries.all { it.status == DeliveryStatus.SENT } -> DeliveryStatus.SENT
            else -> DeliveryStatus.PENDING
        }

    fun channelStatus(channel: Channel): DeliveryStatus? {
        val list = deliveries.filter { it.channel == channel }
        if (list.isEmpty()) return null
        return when {
            list.any { it.status == DeliveryStatus.FAILED } -> DeliveryStatus.FAILED
            list.all { it.status == DeliveryStatus.SENT } -> DeliveryStatus.SENT
            else -> DeliveryStatus.PENDING
        }
    }
}
