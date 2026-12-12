package com.relayon.app.core

import com.relayon.app.data.BankRule

/**
 * Known Ethiopian bank / mobile-money SMS sender IDs. Sender names vary by bank and can change,
 * so the owner can switch each one on or off and add the exact sender they see on their phone.
 */
object BankCatalog {
    val defaults: List<BankRule> = listOf(
        BankRule("Commercial Bank of Ethiopia", listOf("CBE", "8906"), true),
        BankRule("CBE Birr", listOf("CBEBIRR", "8907"), true),
        BankRule("telebirr", listOf("127", "TELEBIRR", "ETHIOTELECOM"), true),
        BankRule("Awash Bank", listOf("AWASHBANK", "AWASH"), true),
        BankRule("Dashen Bank", listOf("DASHENBANK", "DASHEN"), true),
        BankRule("Bank of Abyssinia", listOf("BOA", "BANKOFABYSSINIA", "ABYSSINIA"), true),
        BankRule("Coopbank of Oromia", listOf("COOPBANK", "COOP", "CBO"), true),
        BankRule("Hibret Bank", listOf("HIBRETBANK", "HIBRET"), true),
        BankRule("Wegagen Bank", listOf("WEGAGEN", "WEGAGENBANK"), true),
        BankRule("Zemen Bank", listOf("ZEMENBANK", "ZEMEN"), true),
        BankRule("Nib Bank", listOf("NIBBANK", "NIB", "NIBTERA"), true),
        BankRule("Abay Bank", listOf("ABAYBANK", "ABAY"), true),
        BankRule("Amhara Bank", listOf("AMHARABANK", "AMHARA"), true),
        BankRule("Enat Bank", listOf("ENATBANK", "ENAT"), true),
        BankRule("Siinqee Bank", listOf("SIINQEEBANK", "SIINQEE", "SINQEE"), true),
        BankRule("Bunna Bank", listOf("BUNNABANK", "BUNNA"), true),
        BankRule("Oromia Bank", listOf("OROMIABANK"), true),
        BankRule("M-Pesa", listOf("MPESA"), true),
    )

    /**
     * Adds banks and sender names introduced in app updates to the owner's saved list,
     * without touching what the owner switched off or added by hand.
     */
    fun mergeWithDefaults(saved: List<BankRule>): List<BankRule> {
        val merged = saved.map { rule ->
            val def = defaults.firstOrNull { it.name == rule.name } ?: return@map rule
            // CBE Birr used to be listed under CBE; it now has its own entry.
            val own = if (rule.name == "Commercial Bank of Ethiopia") rule.senders - "CBEBIRR" else rule.senders
            rule.copy(senders = (own + def.senders).distinct())
        }.toMutableList()
        defaults.filter { d -> merged.none { it.name == d.name } }.forEach { merged += it }
        return merged
    }

    fun normalize(sender: String): String = sender.uppercase().filter { it.isLetterOrDigit() }

    /** Short label for UI chips and SMS, e.g. "Commercial Bank of Ethiopia" -> "CBE". */
    fun shortName(name: String): String = when {
        name.startsWith("Commercial Bank") -> "CBE"
        name.startsWith("Bank of Abyssinia") -> "BoA"
        name.startsWith("Coopbank") -> "Coopbank"
        name == "telebirr" || name == "CBE Birr" || name == "M-Pesa" -> name
        else -> name.removeSuffix(" Bank")
    }

    /** Exact sender names win over prefixes, so "CBEBIRR" is CBE Birr, not CBE. */
    fun match(sender: String, rules: List<BankRule>): BankRule? {
        val s = normalize(sender)
        if (s.isEmpty()) return null
        val active = rules.filter { it.enabled }
        active.firstOrNull { r -> r.senders.any { normalize(it) == s } }?.let { return it }
        return active.firstOrNull { r ->
            r.senders.any { alias ->
                val a = normalize(alias)
                // Numeric short codes must match exactly; names may carry a suffix ("CBE-ALERT").
                a.isNotEmpty() && !a.all { it.isDigit() } && s.startsWith(a)
            }
        }
    }

    /** A sender that is a normal phone number, not a bank's registered name. */
    fun looksLikePhoneNumber(sender: String): Boolean {
        val digits = sender.replace(" ", "").replace("-", "")
        return Regex("^\\+?\\d{7,15}$").matches(digits)
    }
}
