package com.relayon.app.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

data class SimInfo(val subscriptionId: Int, val slot: Int, val carrier: String) {
    val label get() = "SIM $slot · $carrier"
}

/** Lists the phone's active SIM cards (needs READ_PHONE_STATE). */
object Sims {

    fun canList(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun list(context: Context): List<SimInfo> {
        if (!canList(context)) return emptyList()
        val sm = context.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
        return runCatching {
            sm.activeSubscriptionInfoList.orEmpty().map {
                SimInfo(
                    subscriptionId = it.subscriptionId,
                    slot = it.simSlotIndex + 1,
                    carrier = (it.carrierName?.toString()?.takeIf { n -> n.isNotBlank() } ?: it.displayName?.toString() ?: "Unknown"),
                )
            }.sortedBy { it.slot }
        }.getOrDefault(emptyList())
    }

    /** True when [subscriptionId] is a SIM that is still in the phone. */
    fun isActive(context: Context, subscriptionId: Int): Boolean {
        if (subscriptionId < 0) return false
        if (!canList(context)) return true // can't check; trust the saved choice
        return list(context).any { it.subscriptionId == subscriptionId }
    }

    /**
     * Turns an SmsManager result into words the owner understands.
     * Returns the text and whether the network itself refused the message (vs. no signal etc.).
     */
    fun describeSendError(resultCode: Int, modemCode: Int): Pair<String, Boolean> {
        val (text, rejected) = when (resultCode) {
            1 -> "Rejected by the network. The text may be filtered, or the SIM has no SMS balance" to true
            2 -> "Airplane mode is on" to false
            3 -> "The message could not be encoded" to false
            4 -> "No mobile signal" to false
            5 -> "Android's SMS limit was reached. Tap “Always allow” if Android asks" to false
            6 -> "Number is not on the SIM's allowed list (FDN)" to false
            7, 8 -> "This number is not allowed to receive SMS" to false
            9 -> "The SIM radio is not ready" to false
            10 -> "Rejected by the network" to true
            13, 22 -> "The phone is out of memory for SMS" to false
            16, 17 -> "Network error while sending" to true
            19 -> "The SIM's SMS centre number is wrong" to false
            29 -> "Blocked during an emergency call" to false
            30 -> "The network kept rejecting the message" to true
            else -> "SIM could not send the message" to (resultCode >= 100)
        }
        val code = if (modemCode > 0) "code $resultCode/$modemCode" else "code $resultCode"
        return "$text ($code)" to rejected
    }
}
