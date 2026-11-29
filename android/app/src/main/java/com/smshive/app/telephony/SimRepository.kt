package com.smshive.app.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.smshive.app.data.model.SimInfo

class SimRepository(private val context: Context) {

    @SuppressLint("MissingPermission")
    fun getActiveSims(): List<SimInfo> {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPerm) return emptyList()

        val subManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE)
            as? SubscriptionManager ?: return emptyList()

        val list: List<SubscriptionInfo> = runCatching {
            subManager.activeSubscriptionInfoList ?: emptyList()
        }.getOrDefault(emptyList())

        return list.map { info ->
            val phone = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { subManager.getPhoneNumber(info.subscriptionId) }.getOrDefault("")
            } else {
                @Suppress("DEPRECATION")
                info.number ?: ""
            }
            SimInfo(
                subscriptionId = info.subscriptionId,
                slotIndex = info.simSlotIndex,
                displayName = info.displayName?.toString().orEmpty(),
                carrierName = info.carrierName?.toString().orEmpty(),
                phoneNumber = phone,
                iccId = info.iccId.orEmpty(),
                colorTint = info.iconTint,
                isEmbedded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.isEmbedded else false
            )
        }.sortedBy { it.slotIndex }
    }

    fun getDefaultSmsSubscriptionId(): Int {
        return SubscriptionManager.getDefaultSmsSubscriptionId()
    }
}
