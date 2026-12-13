package com.relayon.app.relay

import com.relayon.app.core.BankCatalog
import com.relayon.app.data.AlertEntity
import com.relayon.app.data.AlertKind
import com.relayon.app.relay.TelegramApi.escape
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The exact text Relayon sends to staff phones and to the Telegram group. */
object Messages {

    private fun time(ms: Long) = SimpleDateFormat("HH:mm", Locale.US).format(Date(ms))

    fun money(value: Double): String = DecimalFormat("#,##0.00").format(value)

    private const val SMS_LIMIT = 160

    /** Keeps only plain characters, because one non-GSM character cuts the SMS limit from 160 to 70. */
    private fun plain(s: String): String =
        s.filter { it.code in 32..126 && it !in "[]{}|^~\\`" }.replace(Regex("\\s+"), " ").trim()

    /**
     * One-part staff SMS, one fact per line. Plain ASCII, never longer than one SMS (less important
     * lines are dropped first, then the name is shortened), and deliberately not worded like a bank
     * SMS ("Dear Customer… Credited… Balance"), which networks may filter as fake-payment scams.
     * The account balance is never included. [dayNumber] is the payment's number today ("#5 today").
     */
    fun staffSummary(alert: AlertEntity, dayNumber: Int? = null): String {
        val bank = BankCatalog.shortName(alert.bankName)
        val title = when (alert.kind) {
            AlertKind.CREDIT -> "Payment received"
            AlertKind.DEBIT -> "Money sent"
            else -> "Bank message"
        }
        val name = alert.payer?.let(::plain)?.takeIf { it.isNotBlank() }
        val phone = alert.payerPhone?.let(::plain)
        val acct = alert.account?.let { " (acct ..$it)" }.orEmpty()

        fun build(nameMax: Int, withPhone: Boolean, withAcct: Boolean, withCount: Boolean): String = buildList {
            add("Relayon" + (if (alert.isTest) " TEST" else "") + " - " + title)
            alert.amount?.let { add("Amount: $it ETB") }
            if (name != null) {
                val n = if (name.length > nameMax) name.take(nameMax - 1).trimEnd() + "." else name
                add("From: " + n + if (withPhone && phone != null) " ($phone)" else "")
            } else if (withPhone && phone != null) {
                add("From: $phone")
            }
            add("Via: " + plain(bank) + if (withAcct) acct else "")
            alert.reference?.let { add("Ref: " + plain(it)) }
            add("Time: " + SimpleDateFormat("dd MMM, HH:mm", Locale.US).format(Date(alert.receivedAt)))
            if (alert.kind == AlertKind.OTHER) add("Please check the bank app.")
            if (withCount && dayNumber != null && alert.kind == AlertKind.CREDIT) add("#$dayNumber today")
        }.joinToString("\n")

        // Most detailed version that still fits in one SMS.
        val attempts = sequence {
            yield(build(40, withPhone = true, withAcct = true, withCount = true))
            yield(build(40, withPhone = true, withAcct = false, withCount = true))
            yield(build(40, withPhone = true, withAcct = false, withCount = false))
            yield(build(40, withPhone = false, withAcct = false, withCount = false))
            for (max in 30 downTo 8 step 4) yield(build(max, withPhone = false, withAcct = false, withCount = false))
        }
        return attempts.firstOrNull { it.length <= SMS_LIMIT } ?: build(8, false, false, false).take(SMS_LIMIT)
    }

    fun staffText(alert: AlertEntity, summary: Boolean, prefixBankName: Boolean, dayNumber: Int? = null): String =
        if (summary) staffSummary(alert, dayNumber) else staffSms(alert, prefixBankName)

    fun staffSms(alert: AlertEntity, prefixBankName: Boolean): String {
        val tag = buildString {
            if (alert.isTest) append("[TEST] ")
            if (prefixBankName) append("[").append(BankCatalog.shortName(alert.bankName)).append("] ")
        }
        return tag + alert.body
    }

    fun telegram(alert: AlertEntity, dayNumber: Int? = null): String = buildString {
        if (alert.isTest) append("🧪 <b>TEST</b>\n")
        when (alert.kind) {
            AlertKind.SUSPICIOUS -> {
                append("⚠️ <b>Possible fake payment SMS</b>\n")
                append("Sent from the phone number <code>").append(escape(alert.sender)).append("</code>, not from a bank.\n")
                append("Check the bank app before handing over goods.\n\n")
                append("<blockquote>").append(escape(alert.body)).append("</blockquote>\n")
                append("<i>").append(time(alert.receivedAt)).append(" · Relayon</i>")
                return@buildString
            }
            AlertKind.CREDIT -> append("🟢 <b>Payment received</b>\n")
            AlertKind.DEBIT -> append("🔴 <b>Money sent</b>\n")
            AlertKind.OTHER -> append("🏦 <b>Bank message</b>\n")
        }
        val bank = escape(BankCatalog.shortName(alert.bankName)) + (alert.account?.let { " ··" + escape(it) } ?: "")
        if (alert.amount != null) append("<b>ETB ").append(escape(alert.amount)).append("</b>  ·  ").append(bank).append('\n')
        else append(bank).append('\n')
        if (alert.payer != null || alert.payerPhone != null) {
            append("👤 ").append(escape(alert.payer ?: ""))
            alert.payerPhone?.let { append(" <code>").append(escape(it)).append("</code>") }
            append('\n')
        }
        alert.reference?.let { append("🧾 <code>").append(escape(it)).append("</code>\n") }
        append("\n<blockquote expandable>").append(escape(alert.body)).append("</blockquote>\n")
        append("<i>").append(time(alert.receivedAt))
        if (dayNumber != null && alert.kind == AlertKind.CREDIT) append(" · #").append(dayNumber).append(" today")
        append(" · Relayon</i>")
    }

    /**
     * End-of-day summary as one plain SMS, for example:
     * Relayon - Daily summary / 12 Dec: 14 payments / Total: 21,300.00 ETB / CBE 9, telebirr 5 / Largest: 5,000.00 ETB
     */
    fun dailySummarySms(dayMs: Long, payments: List<AlertEntity>): String {
        val day = SimpleDateFormat("dd MMM", Locale.US).format(Date(dayMs))
        if (payments.isEmpty()) return "Relayon - Daily summary\n$day: no payments received today."
        val values = payments.map { com.relayon.app.core.SmsParser.amountValue(it.amount) }
        val byBank = payments.groupingBy { BankCatalog.shortName(it.bankName) }.eachCount()
            .entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${it.value}" }
        val lines = mutableListOf(
            "Relayon - Daily summary",
            "$day: ${payments.size} payment" + (if (payments.size == 1) "" else "s"),
            "Total: ${money(values.sum())} ETB",
            byBank,
            "Largest: ${money(values.max())} ETB",
        )
        var text = lines.joinToString("\n")
        // Many banks in one day can make the bank line long; drop it rather than send two SMS.
        if (text.length > 160) text = (lines - byBank).joinToString("\n")
        return text.take(160)
    }

    fun dailySummaryTelegram(dayMs: Long, payments: List<AlertEntity>): String = buildString {
        val day = SimpleDateFormat("EEE d MMM", Locale.US).format(Date(dayMs))
        append("📊 <b>Daily summary</b> · ").append(day).append('\n')
        if (payments.isEmpty()) {
            append("No payments received today.")
            return@buildString
        }
        val values = payments.map { com.relayon.app.core.SmsParser.amountValue(it.amount) }
        append("<b>").append(payments.size).append("</b> payment").append(if (payments.size == 1) "" else "s")
        append(" · <b>ETB ").append(money(values.sum())).append("</b>\n\n")
        payments.groupBy { BankCatalog.shortName(it.bankName) }.entries.sortedByDescending { it.value.size }.forEach { (bank, list) ->
            append("🏦 ").append(escape(bank)).append(": ").append(list.size)
            append(" · ETB ").append(money(list.sumOf { com.relayon.app.core.SmsParser.amountValue(it.amount) })).append('\n')
        }
        append("\nLargest: ETB ").append(money(values.max()))
    }

    fun heartbeat(payments: Int, total: Double, pending: Int, battery: Int?): String = buildString {
        append("✅ <b>Relayon is running</b>\n")
        append("Today so far: <b>").append(payments).append("</b> payment").append(if (payments == 1) "" else "s")
        append(" · <b>ETB ").append(money(total)).append("</b>\n")
        append("Waiting to send: ").append(pending)
        battery?.let { append(" · Battery ").append(it).append('%') }
    }

    const val CONNECTED = "👋 <b>Relayon is connected</b>\nBank payment alerts from the shop phone will appear here."
    const val REBOOTED = "📱 <b>Shop phone restarted</b>\nRelayon is back online and watching for payments."
}
