package com.relayon.app.core

import com.relayon.app.data.AlertKind
import java.security.MessageDigest
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * What Relayon understood from one bank SMS.
 * [ignore] is true for messages that are not a money movement (airtime, bonus, cancelled,
 * balance checks, promotions, one-time codes); those are never forwarded.
 */
data class ParsedSms(
    val kind: AlertKind,
    val amount: String?,
    val payer: String?,
    val payerPhone: String?,
    val reference: String?,
    val account: String?,
    val ignore: Boolean = false,
    /**
     * An ID for this transaction even when the SMS has no reference to show staff: the reference,
     * or CBE's receipt-link code. Used for duplicate checks and payment confirmation only.
     */
    val receiptCode: String? = null,
)

/**
 * Reads Ethiopian bank / telebirr SMS. The shop phone only receives messages from the shop's own
 * bank, so a transfer from Awash to CBE arrives in CBE's wording; one set of rules per *receiving*
 * institution covers every sending bank.
 *
 * Wording comes from real (masked) messages: telebirr ("You have received ETB … from NAME(2519****0217)
 * … Your transaction number is DJJ928K0V3"), CBE ("has been Credited with ETB … from NAME, on … with
 * Ref No FT26163H5W1N" and "You have successfully transferred ETB…"), Hibret ("… is made to/from your
 * account"), Bank of Abyssinia, M-Pesa (Amharic) and CBE Birr (Afaan Oromo).
 *
 * The rules are deliberately strict about money going OUT (never tell staff a payment arrived when
 * the owner sent money) and fail safe otherwise: an unclear bank message with an amount is still
 * forwarded, labelled as a bank message to check.
 */
object SmsParser {

    private val I = RegexOption.IGNORE_CASE

    // --- Not money: never forwarded -----------------------------------------------------------
    private val otp = Regex(
        "\\b(otp|one[- ]?time|verification code|passcode|password|pin code|security code|activation code)\\b|ሚስጥር|የማረጋገጫ", I,
    )
    private val shortCode = Regex("\\b\\d{4,8}\\b")
    private val notMoney = Regex(
        "\\bairtime\\b|\\bbonus\\b|\\bis cancell?ed\\b|\\bhas been cancell?ed\\b|\\bcashback\\b|ተመላሽ ገንዘብ|" +
            "\\bAccount Name\\s*:|\\bbalance inquiry\\b|\\bloan offer\\b|\\bcongratulations\\b|\\bwon\\b|ሽልማት|ያልታሰበ",
        I,
    )

    // --- Direction ----------------------------------------------------------------------------
    private val outgoing = Regex(
        "\\bdebited\\b|\\bdebit transaction\\b|\\bwithdrawn?\\b|\\bwithdrawal\\b|\\bwithdraw\\b|" +
            "\\b(?:successfully\\s+)?transferr?ed\\s+(?:ETB|Birr|Br|to|from your)|\\byou have transferr?ed\\b|\\byou have transfered\\b|" +
            "\\byou have (?:sent|paid|bought|purchased|recharged)\\b|\\bpaid (?:to|for)\\b|\\bsent to (?!your)|" +
            "\\bis made from your account\\b|\\boutgoing\\b|\\bcash withdrawal\\b|\\bATM\\b|" +
            "ወጪ|ተቀንሷል|ገዝተዋል|ልከዋል|ከፍለዋል|baastaniirtu|irraa baaf",
        I,
    )
    private val incoming = Regex(
        "\\bcredited\\b|\\bhas been received\\b|\\byou have received\\b|\\breceived (?:ETB|Birr|Br)|\\bdeposited\\b|" +
            "\\bis made to your account\\b|\\bsalary credit\\b|\\btransfer from\\b|\\btransfer made by\\b|" +
            "ተቀብለዋል|ገቢ ሆኗል|ገቢ ተደርጓል|galeera|tti gale",
        I,
    )

    // --- Facts --------------------------------------------------------------------------------
    private const val NUM = "(-?\\s?[0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]{1,2})?|-?\\s?[0-9]{1,9}(?:\\.[0-9]{1,2})?)"
    private val moneyAfter = Regex("(?:ETB|Birr|Br\\.?|ብር)\\s*:?\\s*$NUM(?![0-9])", I)
    private val moneyBefore = Regex("(?<![0-9*])$NUM\\s*(?:ETB|Birr|Br\\.?|ብር)", I)

    private val refPatterns = listOf(
        Regex("transaction number(?: is)?\\s*[:\\-]?\\s*([A-Z0-9]{8,})", I),
        // Awash: "with Txn ID: 261207102315176" (long all-digit IDs are real references here)
        Regex("\\b(?:Txn|Transaction)\\s*ID\\s*[:\\-]?\\s*([A-Z0-9]{6,})", I),
        Regex("Transaction Reference no\\.?\\s*([A-Z0-9]{6,})", I),
        Regex("\\bRef(?:erence)?\\.?\\s*(?:No\\.?|Number|#)?\\s*[:\\-]?\\s*([A-Z0-9]{6,})", I),
        Regex("\\b(FT[0-9]{5}[A-Z0-9]{5})"),
        Regex("[?&](?:trx|TID|id)=([A-Za-z0-9]{6,})", I),
        Regex("/receipt/([A-Za-z0-9]{6,})", I),
        Regex("lakkoofsa\\s+nagahee\\s+([A-Za-z0-9]{6,}?)(?:tiin|\\b)", I),
        Regex("መለያ ቁጥር\\s*([A-Za-z0-9]{6,})"),
    )
    // "from NAME(2519****0217)", "from Elias Y., on …", "from Tsega A. ,Remarks", "made by NAME through …",
    // Awash "from Tsegahun Assefa on : 2026-12-07"
    private val payerFrom = Regex(
        "\\bfrom\\s+([\\p{L}][\\p{L} .'-]{1,40}?)\\s*(?=\\(|,|\\bon\\s*:?\\s*\\d|\\bthrough\\b|\\bvia\\b|\\.\\s|\\.?$|\\s{2})", I,
    )
    // CBE new style: "from account 1**3931 (Meskerem Zewdu Abebe) to your account 1**6087"
    private val payerAccountParen = Regex("\\bfrom account\\s+[0-9*]+\\s*\\(\\s*([\\p{L}][\\p{L} .'-]{1,60}?)\\s*\\)", I)
    // Bank of Abyssinia: "was credited with ETB 3,700.00 by Abduljawad Badahassen."
    private val payerCreditedBy = Regex(
        "\\bcredited with\\s+(?:ETB|Birr)\\s*[0-9,]+(?:\\.[0-9]{1,2})?\\s+by\\s+([\\p{L}][\\p{L} .'-]{1,40}?)\\s*(?=\\.\\s|\\.?$|,|\\s{2}|\\bon\\s)", I,
    )
    private val yourAccount = Regex("\\b(?:to|in|into)?\\s*your account\\s*(?:No\\.?\\s*:?\\s*)?['\"‘’]?([0-9]+\\*+[0-9]+)", I)
    // CBE receipt link: https://mbreciept.cbe.com.et/v2-hfHCxOLV4CkjoyFSU3sD
    private val cbeReceipt = Regex("mbreciept\\.cbe\\.com\\.et/([A-Za-z0-9_-]{8,})", I)
    private val payerMadeBy = Regex("\\bmade by\\s+([\\p{L}][\\p{L} .'-]{1,40}?)\\s+(?:through|via|on)\\b", I)
    private val phone = Regex("\\(\\s*((?:\\+?251|0)[0-9*]{6,12})\\s*\\)")
    // "Account 1****2468", "account 474041*******013", Dashen "account '5484******011'"
    private val account = Regex("\\b(?:account|acc(?:t)?\\.?|A/C)\\s*(?:No\\.?\\s*:?\\s*)?['\"‘’]?([0-9]+\\*+[0-9]+)", I)

    private val moneyFmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))

    fun isOneTimeCode(body: String): Boolean =
        otp.containsMatchIn(body) && shortCode.containsMatchIn(body) && !incoming.containsMatchIn(body)

    /** A payment-looking text (used only to warn about fakes from normal phone numbers). */
    fun looksLikeTransaction(body: String): Boolean =
        (incoming.containsMatchIn(body) || outgoing.containsMatchIn(body)) && findAmount(body) != null

    private data class Amount(val text: String, val negative: Boolean, val at: Int)

    private fun findAmount(body: String): Amount? {
        val m = listOfNotNull(moneyAfter.find(body), moneyBefore.find(body)).minByOrNull { it.range.first } ?: return null
        val raw = m.groupValues[1].replace(" ", "")
        val negative = raw.startsWith("-")
        val value = raw.removePrefix("-").replace(",", "").toDoubleOrNull() ?: return null
        if (value <= 0.0 || value > 100_000_000.0) return null
        return Amount(moneyFmt.format(value), negative, m.range.first)
    }

    fun parse(body: String): ParsedSms {
        val text = body.replace('\n', ' ')
        val amount = findAmount(text)
        val ignore = isOneTimeCode(text) || notMoney.containsMatchIn(text) || amount == null

        val inAt = incoming.find(text)?.range?.first
        val outAt = outgoing.find(text)?.range?.first
        val kind = when {
            amount?.negative == true -> AlertKind.DEBIT
            inAt != null && outAt == null -> AlertKind.CREDIT
            outAt != null && inAt == null -> AlertKind.DEBIT
            // Both present: the first verb describes this transaction ("received … from X via ATM" is rare;
            // "transferred … to account … credited" style messages lead with the outgoing verb).
            inAt != null && outAt != null -> if (inAt < outAt) AlertKind.CREDIT else AlertKind.DEBIT
            else -> AlertKind.OTHER
        }

        val reference = refPatterns.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1) }
            ?.removeSuffix("tiin")?.uppercase()

        var payer: String? = null
        var payerPhone: String? = null
        if (kind == AlertKind.CREDIT) {
            val fromMatch = payerMadeBy.find(text) ?: payerAccountParen.find(text) ?: payerCreditedBy.find(text) ?: payerFrom.find(text)
            payer = fromMatch?.groupValues?.get(1)?.trim()?.trimEnd('.', ',', ' ')?.takeUnless { n ->
                n.isEmpty() || n.contains("account", true) || n.contains("your", true) || n.any { it.isDigit() } || n.length < 2
            }?.let { name ->
                // Keep the dot of a trailing initial ("Elias Y."), not the full stop after a whole name.
                if (Regex("\\s\\p{L}$").containsMatchIn(name) && text.contains("$name.")) "$name." else name
            }?.let(::tidyName)
            payerPhone = fromMatch?.let { m -> phone.find(text, m.range.first)?.takeIf { it.range.first - m.range.last < 6 } }
                ?.groupValues?.get(1)
        }

        // The receiving account: "to your account 1**6087" wins over the sender's "from account 1**3931".
        val acct = (yourAccount.find(text) ?: account.find(text))?.groupValues?.get(1)
            ?.substringAfterLast('*')?.takeLast(4)?.takeIf { it.isNotEmpty() }
        val receiptCode = reference ?: cbeReceipt.find(text)?.groupValues?.get(1)?.uppercase()

        return ParsedSms(
            kind = kind,
            amount = amount?.text,
            payer = payer,
            payerPhone = payerPhone,
            reference = reference,
            account = acct,
            ignore = ignore,
            receiptCode = receiptCode,
        )
    }

    /** "ABdulmejed ABERARE" -> "Abdulmejed Aberare"; initials such as "Y." stay as they are. */
    fun tidyName(name: String): String = name.split(' ').filter { it.isNotBlank() }.joinToString(" ") { w ->
        if (w.length <= 2 && w.endsWith('.')) w.uppercase()
        else w.lowercase().replaceFirstChar { it.titlecase() }.replace(Regex("([-'])(\\p{L})")) { it.groupValues[1] + it.groupValues[2].uppercase() }
    }

    /** Stable id of a transaction; two identical bank messages give the same value. */
    fun fingerprint(sender: String, body: String, reference: String?): String {
        val basis = BankCatalog.normalize(sender) + "|" + (reference ?: body.replace(Regex("\\s+"), " ").trim())
        return MessageDigest.getInstance("SHA-256").digest(basis.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    /** "1,500.00" -> 1500.0 (used for daily totals). */
    fun amountValue(amount: String?): Double = amount?.replace(",", "")?.toDoubleOrNull() ?: 0.0
}
