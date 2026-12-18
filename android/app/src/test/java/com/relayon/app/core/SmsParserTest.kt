package com.relayon.app.core

import com.relayon.app.data.AlertEntity
import com.relayon.app.data.AlertKind
import com.relayon.app.relay.Messages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real Ethiopian bank / telebirr SMS wording (names, accounts and phones masked, wording kept),
 * collected from open-source SMS parser fixtures. Every bank rule change must keep these passing.
 */
class SmsParserTest {

    private fun credit(body: String) = SmsParser.parse(body).also {
        assertFalse("should not be ignored: $body", it.ignore)
        assertEquals("should be money in: $body", AlertKind.CREDIT, it.kind)
    }

    private fun debit(body: String) = SmsParser.parse(body).also {
        assertEquals("should be money out: $body", AlertKind.DEBIT, it.kind)
    }

    private fun ignored(body: String) = assertTrue("should be ignored: $body", SmsParser.parse(body).ignore)

    // --- telebirr ----------------------------------------------------------------------------

    @Test fun telebirrReceived() {
        val p = credit(
            "Dear TAMRAT \nYou have received ETB 5.00 from Natnael Yirga(2519****0217)  on 19/10/2026 15:54:53. " +
                "Your transaction number is DJJ928K0V3. Your current E-Money Account balance is ETB 5.00.\nThank you for using telebirr\nEthio telecom",
        )
        assertEquals("5.00", p.amount)
        assertEquals("Natnael Yirga", p.payer)
        assertEquals("2519****0217", p.payerPhone)
        assertEquals("DJJ928K0V3", p.reference)
    }

    @Test fun telebirrReceivedSingleLine() {
        val p = credit(
            "Dear Abebe You have received ETB 53.00 from Selam Girma(2519****4846) on 02/06/2026 13:14:04. Your transaction number is DF24QK7M1Z. " +
                "Your current E-Money Account balance is ETB 2,828.26. Thank you for using telebirr",
        )
        assertEquals("53.00", p.amount)
        assertEquals("Selam Girma", p.payer)
        assertEquals("DF24QK7M1Z", p.reference)
    }

    @Test fun telebirrTransferredOut() = debit(
        "Dear Samuel You have transferred ETB 260.00 to SELAM AWULACHEW (2519****9626) on 09/10/2026 08:07:05. Your transaction number is DJ90L0YWR6. " +
            "The service fee is  ETB 1.74 and  15% VAT on the service fee is ETB 0.26. Your current E-Money Account balance is ETB 6,338.90.",
    ).let { }

    @Test fun telebirrAtmWithdrawal() = debit(
        "Dear Abebe The request to withdraw ETB 2,000.00 from your telebirr account 2519******69  via secret code ****** on  2026-08-15 19:50:48 " +
            "using Awash International Bank S C ATM with transaction number  DHF9XR4512 is successfully completed.",
    ).let { }

    @Test fun telebirrNotPayments() {
        ignored("Dear Customer You have received ETB 100.00 airtime from 251911234567 on 03/06/2026 12:45:39.")
        ignored("Dear Abebe You have recharged ETB 100.00 airtime for 911234567 on 03/06/2026 12:45:39.")
        ignored("Dear Customer  Your request for transaction number DCD7MZQ8HN with amount ETB 150.00 is cancelled.  Your current E-Money Account  balance is  ETB 2,923.74.")
        ignored("Dear  Abebe Congratulations! You have got ETB 67.65 bonus that is used for airtime and package purchase.")
        ignored("Dear Customer, 827103 is your telebirr verification code. Thank you for using telebirr.")
    }

    // --- CBE -------------------------------------------------------------------------------------

    @Test fun cbeCreditedWithPayer() {
        val p = credit(
            "Dear Abebe your Account 1*********2468 has been Credited with ETB 1,000.00 from Elias Y., on 11/06/2026 at 21:30:35 " +
                "with Ref No FT26163H5W1N Your Current Balance is ETB 259,981.06. Thank you for Banking with CBE!",
        )
        assertEquals("1,000.00", p.amount)
        assertEquals("Elias Y.", p.payer)
        assertEquals("FT26163H5W1N", p.reference)
        assertEquals("2468", p.account)
    }

    @Test fun cbeCreditedOldStyleWithLink() {
        val p = credit(
            "Dear Abebe Kebede your Account 1****2468 has been credited with ETB 5000.00. Your Current Balance is ETB 201239.71. " +
                "Thank you for Banking with CBE! for Reciept https://apps.cbe.com.et:100/BranchReceipt/FT26147K7Q2M&13572468",
        )
        assertEquals("5,000.00", p.amount)
        assertEquals("FT26147K7Q2M", p.reference)
        assertNull(p.payer)
    }

    @Test fun cbeTransfersOutAreNeverPayments() {
        debit(
            "Dear  Abebe Kebede Tesfaye You have successfully transferred ETB1100.00 from account 1**2468 to account 1**4607 (Yonas Tadesse Bekele). " +
                "Service charge of ETB 1.00 and VAT(15%) of ETB0.15 and Disaster Recovery(5%) of 0.05 with total of ETB1101.20 .Your current balance is ETB89,468.32.",
        )
        debit(
            "Dear Abebe, You have transfered ETB 1,000.00 to Mr Dagim on 22/05/2026 at 18:49:22 from your account 1*********2468. " +
                "Your account has been debited with a S.charge of ETB 0.50 and VAT(15%) of ETB0.08 and a total of ETB1000.58.",
        )
        debit("Dear Abebe your Account 1*****2468 has been debited with ETB5,000.00. Service charge of ETB 10.00 and VAT(15%) of ETB1.50.")
        debit("Dear Abebe A debit transaction of ETB 100.0. has occurred on your account 1********2468. Service charge of ETB 10.00.")
    }

    // --- Hibret ------------------------------------------------------------------------------

    @Test fun hibretIncomingTransfer() {
        val p = credit(
            "Dear customer, Please be informed that ETB 300 Mobile Funds Transfer is made to your account 474041*******013 from Tsega A. ,Remarks - nsndnd . " +
                "Available Balance : 6746.14 Current Balance : 6746.14  .For further queries please call 995. United, We Prosper!",
        )
        assertEquals("300.00", p.amount)
        assertEquals("Tsega A.", p.payer)
        assertEquals("013", p.account)
    }

    @Test fun hibretOutgoing() {
        debit("Dear customer, Please be informed that ETB 10012 Outgoing Transfer To Tele-Birr Via Mobile is made from your account 474041*******013  . Available Balance : 6452.14")
        debit("Dear customer, Please be informed that ETB -10027.6 Outgoing Instant Payment To Other Bank - (Ips) is made from your account 474041*******013  . Available Balance : 15458.92")
        ignored("Dear Customer,  Account No : 4740************13 Account Name : ABEBE K.  is  Available Balance ETB 419.37 Current Balance   ETB 419.37  Hibir Mobile")
    }

    // --- Others ------------------------------------------------------------------------------

    @Test fun abyssiniaDebit() = debit("Dear Samuel, your account 2*93 was debited with ETB 300.00. Available Balance: ETB 113,349.37").let { }

    @Test fun abyssiniaCreditMadeBy() {
        val p = credit("Dear Abebe, your account 2*93 has been credited with ETB 750.00 for a transfer made by Hana T. through Telebirr. Available Balance: ETB 900.00")
        assertEquals("750.00", p.amount)
        assertEquals("Hana T.", p.payer)
    }

    @Test fun mpesaAmharicReceived() {
        val p = credit(
            "ውድ Abebe፣ 2,000.00 ብር ከ 9000811 - Hibret Bank S.C-B2C በ 13/3/26 በ 4:43 PM ላይ ተቀብለዋል። የገንዘብ ዝውውር መለያ ቁጥር UCD1LRXBYF ነው። " +
                "የእርስዎ አሁን ያለው የM-PESA ቀሪ ሒሳብ 2,369.00 ብር ነው።",
        )
        assertEquals("2,000.00", p.amount)
        assertEquals("UCD1LRXBYF", p.reference)
    }

    @Test fun cbeBirrOromo() {
        val p = credit(
            "Kabajamoo maamilaa, gaafa 12/11/26 08:51, lakkoofsa nagahee DKC91UYZ5WH tiin qarshiin 5,000.00Br. herreega CBE Birr tti galeera. " +
                "Hafteen herreega keessanii 5,348.80Br. dha. Galatoomaa!",
        )
        assertEquals("5,000.00", p.amount)
        assertEquals("DKC91UYZ5WH", p.reference)
        debit("Kabajamoo maamilaa, gaafa 06/11/26 14:57, lakkoofsa nagahee DK691U9D1R1tiin qarshii 200.00Br., 000005 - ATM irraa baastaniirtu. Galatoomaa!")
    }

    // Real messages from the first shop's phone (names kept as given, account digits already masked)

    @Test fun awashCredited() {
        val p = credit(
            "Dear Customer, ETB 3,000 has been credited to your account from Tsegahun Assefa on : 2026-12-07 10:23:48  with Txn ID: 261207102315176 . " +
                "Your available balance is now ETB 43,780.07. Receipt  Link: https://awashpay.awashbank.com:8225/-2KL8VWJU08-6RQ30K. Contact center  8980. " +
                "Help us do better – Please take our mini survey: https://shorturl.at/WISQB \n\n" +
                "Alert: Awash Bank will never ask for your PIN, password, or OTP. Do not share your confidential information with anyone.",
        )
        assertEquals("3,000.00", p.amount)
        assertEquals("Tsegahun Assefa", p.payer)
        assertEquals("261207102315176", p.reference)
    }

    @Test fun dashenCredited() {
        val p = credit(
            "Dear Customer, your account '5484******011' is credited with ETB 225.00 on 15/05/2026 at 03:02:14 PM. Your current balance is ETB 225.00.\n" +
                "Dashen Bank - Always one step ahead!.\n Feedback: https://forms.gle/VUEBDtQu2WFg8VBJ9",
        )
        assertEquals("225.00", p.amount)
        assertEquals("011", p.account)
        assertNull(p.payer)
    }

    // The first client's three banks (real messages, 16 Dec 2026)

    @Test fun abyssiniaCreditedBy() {
        val p = credit(
            "Dear Biruk, your account 1*44 was credited with ETB 3,700.00 by Abduljawad Badahassen. Available Balance: ETB 13,842.20.\n" +
                "Receipt: https://cs.bankofabyssinia.com/slip/?trx=FT26350PZF9019814\nFeedback: https://cs.bankofabyssinia.com/cs/?trx=CFT26350PZF90\n" +
                "Link your Fayda: https://cs.bankofabyssinia.com/fayda_connect \nFor help, call 8397 (24/7 Toll-Free). Bank of Abyssinia.",
        )
        assertEquals("3,700.00", p.amount)
        assertEquals("Abduljawad Badahassen", p.payer)
        assertEquals("FT26350PZF90", p.reference)
        assertEquals("44", p.account)
    }

    @Test fun cbeReceivedFromAccountWithName() {
        val p = credit(
            "Dear Biruk Getye Beneberu You have received ETB 1.00 from account 1**3931 (Meskerem Zewdu Abebe) to your account 1**6087. " +
                "Your current balance is ETB 1,789,470.09. Thanks for Banking with CBE. https://mbreciept.cbe.com.et/v2-hfHCxOLV4CkjoyFSU3sD  " +
                "for feedback: https://forms.gle/kGNGQpG3mQCCk3iD6",
        )
        assertEquals("1.00", p.amount)
        assertEquals("Meskerem Zewdu Abebe", p.payer)
        assertEquals("6087", p.account) // the shop's account, not the sender's 3931
        assertNull(p.reference) // nothing to show staff…
        assertEquals("V2-HFHCXOLV4CKJOYFSU3SD", p.receiptCode) // …but the payment is still identifiable
    }

    @Test fun telebirrReceivedNameTidied() {
        val p = credit(
            "Dear Biruk \nYou have received ETB 4,500.00 from ABdulmejed Aberare(2519****5233)  on 16/12/2026 16:52:47. " +
                "Your transaction number is DLG3NH3TUB. Your current E-Money Account balance is ETB 65,979.96.\nThank you for using telebirr\nEthio telecom",
        )
        assertEquals("4,500.00", p.amount)
        assertEquals("Abdulmejed Aberare", p.payer)
        assertEquals("2519****5233", p.payerPhone)
        assertEquals("DLG3NH3TUB", p.reference)
    }

    @Test fun clientMessagesBecomeOneShortStaffSms() {
        val alert = AlertEntity(
            sender = "BOA", bankName = "Bank of Abyssinia", body = "", kind = AlertKind.CREDIT, amount = "3,700.00",
            payer = "Abduljawad Badahassen", reference = "FT26350PZF90", receivedAt = 1_765_000_000_000, subscriptionId = -1,
            fingerprint = "x", account = "44",
        )
        val text = Messages.staffSummary(alert, dayNumber = 1)
        assertTrue(text.contains("From: Abduljawad Badahassen"))
        assertTrue(text.contains("Via: BoA (acct ..44)"))
        assertTrue(text.length <= 160)
    }

    @Test fun promotionWithoutAmountIsIgnored() = ignored("Awash Bank: Open a savings account today and enjoy great benefits!")

    // --- Senders -----------------------------------------------------------------------------

    @Test fun senderMatching() {
        val rules = BankCatalog.defaults
        assertEquals("telebirr", BankCatalog.match("127", rules)?.name)
        assertEquals("telebirr", BankCatalog.match("Ethio telecom", rules)?.name)
        assertEquals("CBE Birr", BankCatalog.match("CBEBirr", rules)?.name)
        assertEquals("Commercial Bank of Ethiopia", BankCatalog.match("CBE", rules)?.name)
        assertEquals("Hibret Bank", BankCatalog.match("HibretBank", rules)?.name)
        assertNull(BankCatalog.match("+251911223344", rules))
        assertNull(BankCatalog.match("1270", rules))
    }

    // --- Staff SMS ---------------------------------------------------------------------------

    @Test fun dailySummaryIsOnePlainSms() {
        val banks = listOf("Commercial Bank of Ethiopia", "telebirr", "Awash Bank", "Dashen Bank", "Hibret Bank", "Bank of Abyssinia", "M-Pesa", "CBE Birr")
        val payments = (1..40).map { i ->
            AlertEntity(
                sender = "x", bankName = banks[i % banks.size], body = "", kind = AlertKind.CREDIT, amount = "${i * 250}.00",
                payer = null, reference = null, receivedAt = 1_765_000_000_000, subscriptionId = -1, fingerprint = "$i",
            )
        }
        val text = Messages.dailySummarySms(1_765_000_000_000, payments)
        assertTrue("too long (${text.length}): $text", text.length <= 160)
        assertTrue(text.contains("40 payments"))
        assertTrue(Messages.dailySummarySms(1_765_000_000_000, emptyList()).contains("no payments"))
    }

    @Test fun staffSmsIsOnePlainSms() {
        val long = AlertEntity(
            sender = "127", bankName = "telebirr", body = "", kind = AlertKind.CREDIT, amount = "1,250,000.00",
            payer = "Abebe Kebede Tesfaye Woldemariam Gebremedhin", reference = "DJJ928K0V3", receivedAt = 1_765_000_000_000,
            subscriptionId = -1, fingerprint = "", isTest = true, payerPhone = "2519****0217", account = "4821",
        )
        val text = Messages.staffSummary(long, dayNumber = 12)
        assertTrue("too long (${text.length}): $text", text.length <= 160)
        assertTrue("must be plain ASCII: $text", text.all { it.code in 10..126 })
        assertFalse(text.contains("Credited", ignoreCase = true))
        assertFalse(text.contains("Balance", ignoreCase = true))
    }
}
