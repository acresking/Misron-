package com.smshive.app.data.model

data class SimInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String,
    val phoneNumber: String,
    val iccId: String,
    val colorTint: Int,
    val isEmbedded: Boolean = false
) {
    val label: String
        get() = buildString {
            append("SIM ${slotIndex + 1}")
            if (carrierName.isNotBlank()) append(" • $carrierName")
            else if (displayName.isNotBlank()) append(" • $displayName")
        }
}
