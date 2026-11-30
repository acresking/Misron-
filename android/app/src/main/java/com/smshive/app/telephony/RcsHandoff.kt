package com.smshive.app.telephony

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Opens a compose screen in a messaging app with its own carrier RCS integration. */
internal object RcsHandoff {
    private val supportedPackages = listOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging"
    )

    fun composeIntent(context: Context, address: String, draft: String): Intent? {
        val number = MmsTransport.mmsPhoneNumber(address) ?: return null
        return supportedPackages.asSequence().map { packageName ->
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).apply {
                setPackage(packageName)
                putExtra("sms_body", draft)
            }
        }.firstOrNull { it.resolveActivity(context.packageManager) != null }
    }

    fun messagingAppIntent(context: Context): Intent? =
        supportedPackages.firstNotNullOfOrNull(context.packageManager::getLaunchIntentForPackage)
}
