package com.smshive.app.smart

import android.app.assist.AssistStructure
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews

/**
 * System AutofillService that suggests recently received SMS OTP codes
 * inside browsers (Chrome) and third-party apps.
 */
class MisronAutofillService : AutofillService() {

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        val otpPair = OtpCache.getValidOtp()
        if (otpPair == null) {
            callback.onSuccess(null)
            return
        }
        val (code, sender) = otpPair
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }

        val otpFieldIds = mutableListOf<AutofillId>()
        collectOtpFields(structure, otpFieldIds)

        if (otpFieldIds.isEmpty()) {
            callback.onSuccess(null)
            return
        }

        val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(android.R.id.text1, "מִסְרוֹן OTP: $code ($sender)")
        }

        val datasetBuilder = Dataset.Builder()
        otpFieldIds.forEach { id ->
            @Suppress("DEPRECATION")
            datasetBuilder.setValue(id, AutofillValue.forText(code), presentation)
        }

        val response = FillResponse.Builder()
            .addDataset(datasetBuilder.build())
            .build()
        callback.onSuccess(response)
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        callback.onSuccess()
    }

    private fun collectOtpFields(structure: AssistStructure, out: MutableList<AutofillId>) {
        for (i in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(i).rootViewNode ?: continue
            traverseNode(root, out)
        }
    }

    private fun traverseNode(node: AssistStructure.ViewNode, out: MutableList<AutofillId>) {
        val id = node.autofillId
        val hints = node.autofillHints?.joinToString(" ").orEmpty().lowercase()
        val hintText = node.hint.orEmpty().lowercase()
        val idEntry = node.idEntry.orEmpty().lowercase()
        val combined = "$hints $hintText $idEntry"

        val isOtpLike = combined.contains("otp") ||
            combined.contains("code") ||
            combined.contains("pin") ||
            combined.contains("verify") ||
            combined.contains("token") ||
            combined.contains("one-time") ||
            combined.contains("קוד") ||
            combined.contains("אימות")

        if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT && isOtpLike) {
            out.add(id)
        }

        for (i in 0 until node.childCount) {
            traverseNode(node.getChildAt(i), out)
        }
    }
}
