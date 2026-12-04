package com.smshive.app.telephony

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.telephony.SmsManager
import com.google.android.mms.pdu_alt.BoundedPduParser
import com.google.android.mms.pdu_alt.PduHeaders
import com.google.android.mms.pdu_alt.SendConf
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MmsTransferReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SENT && intent.action != DOWNLOADED) return
        val data = intent.data ?: return
        val success = resultCode == Activity.RESULT_OK
        val file = intent.getStringExtra("file")?.takeIf { it == File(it).name }?.let {
            File(File(context.cacheDir, "mms-transfer"), it)
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    SENT -> {
                        val response = intent.getByteArrayExtra(SmsManager.EXTRA_MMS_DATA)
                        val accepted = success && ((response == null || response.isEmpty()) || runCatching {
                            val decoded = BoundedPduParser(response, false).parse() as? SendConf
                            decoded?.responseStatus == PduHeaders.RESPONSE_STATUS_OK
                        }.getOrDefault(false))
                        MmsTransport.updateSendStatus(context, data, accepted)
                    }
                    DOWNLOADED -> if (success && file?.isFile == true) {
                        MmsTransport(context).persistDownload(
                            file, intent.getIntExtra("sub_id", -1), intent.getStringExtra("location"),
                            intent.getBooleanExtra("disposition", true)
                        )
                    }
                }
            } catch (error: Exception) {
                Log.w("MisronMms", "Could not process carrier MMS transfer", error)
            } finally {
                intent.getStringExtra("transfer_uri")?.let {
                    context.revokeUriPermission(
                        Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                }
                file?.delete()
                pending.finish()
            }
        }
    }

    companion object {
        const val SENT = "com.smshive.app.MMS_SENT"
        const val DOWNLOADED = "com.smshive.app.MMS_DOWNLOADED"
    }
}
