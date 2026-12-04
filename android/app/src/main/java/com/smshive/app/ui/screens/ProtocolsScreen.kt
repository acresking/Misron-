package com.smshive.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.smshive.app.telephony.RcsHandoff
import android.widget.Toast
import androidx.compose.material.icons.filled.Bluetooth
import android.telephony.TelephonyManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtocolsScreen(
    onBack: () -> Unit,
    onOpenHive: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var ussdCode by remember { mutableStateOf("*100#") }
    var ussdResponse by remember { mutableStateOf<String?>(null) }

    var matrixUrl by remember { mutableStateOf("https://matrix.org") }
    var matrixStatus by remember { mutableStateOf<String?>(null) }

    val callPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            runUssd(context, ussdCode) { ussdResponse = it }
        } else {
            ussdResponse = "נדרשת הרשאת טלפון (CALL_PHONE) להרצת USSD"
        }
    }

    val hasSatelliteHardware = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            context.packageManager.hasSystemFeature("android.hardware.telephony.satellite")
        } else false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "חזרה")
                    }
                },
                title = { Text("פרוטוקולים, USSD וגשרים", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // USSD Dialer Card
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Dialpad, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("חייגן USSD (*#)", fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(
                        value = ussdCode,
                        onValueChange = { ussdCode = it },
                        label = { Text("קוד USSD (לדוגמה *100#)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Button(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                                ussdResponse = "שולח בקשת USSD..."
                                runUssd(context, ussdCode) { ussdResponse = it }
                            } else {
                                callPermLauncher.launch(Manifest.permission.CALL_PHONE)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("שלח בקשת USSD")
                    }
                    if (ussdResponse != null) {
                        Text(ussdResponse!!, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // Matrix Client-Server check
            Card(
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Hub, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Matrix Protocol (Client-Server)", fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(
                        value = matrixUrl,
                        onValueChange = { matrixUrl = it },
                        label = { Text("שרת Matrix (Homeserver)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedButton(
                        onClick = {
                            matrixStatus = "בודק שרת Matrix..."
                            scope.launch {
                                matrixStatus = testMatrixServer(matrixUrl)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("בדוק חיבור Matrix")
                    }
                    if (matrixStatus != null) {
                        Text(matrixStatus!!, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // Protocol Status Cards
            ProtocolStatusCard(
                icon = Icons.Default.CellTower,
                title = "SMS / MMS",
                status = "שליחה וקבלה ב-SMS וב-MMS",
                desc = "אפשר לשלוח טקסט, תגובות טקסט ומדיה גם לאייפון כשהמפעיל תומך בכך."
            )

            val messagingApp = remember(context) { RcsHandoff.messagingAppIntent(context) }
            ProtocolStatusCard(
                icon = Icons.Default.CellTower,
                title = "RCS",
                status = if (messagingApp != null) "פתיחה באפליקציית הודעות תואמת" else "נדרשת אפליקציית RCS",
                desc = "השליחה מתבצעת באפליקציה החיצונית לפי מצב ה-RCS שלה ותמיכת המפעיל והנמען.",
                actionLabel = if (messagingApp != null) "פתח אפליקציית הודעות" else null,
                onAction = {
                    runCatching { messagingApp?.let(context::startActivity) }.onFailure {
                        Toast.makeText(context, "לא ניתן לפתוח את אפליקציית ההודעות", Toast.LENGTH_SHORT).show()
                    }
                }
            )

            ProtocolStatusCard(
                icon = Icons.Default.Warning,
                title = "Cell Broadcast (התרעות חירום)",
                status = "מנוהל ע\"י מערכת אנדרואיד",
                desc = "התרעות פיקוד העורף וחירום מופעלות ברמת המערכת.",
                actionLabel = "פתח הגדרות התרעות חירום",
                onAction = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                    }
                }
            )

            ProtocolStatusCard(
                icon = Icons.Default.SatelliteAlt,
                title = "Satellite Messaging (הודעות לוויין)",
                status = if (hasSatelliteHardware) "חומרה נתמכת (דרוש מפעיל)" else "לא נתמך במכשיר / API מוגבל למערכת",
                desc = "שליחת הודעות חירום בלוויין תלויה בתמיכת אנדרואיד 15+, חומרת המודם ואישור מפעיל סלולרי."
            )

            val beaconLinkIntent = remember(context) {
                runCatching { context.packageManager.getLaunchIntentForPackage("com.oplus.beaconlink") }.getOrNull()
            }
            ProtocolStatusCard(
                icon = Icons.Default.Bluetooth,
                title = "BeaconLink / Free Call",
                status = if (beaconLinkIntent != null) "זמין דרך אפליקציית המכשיר" else "פתיחה דרך הגדרות המכשיר",
                desc = "שיחות מקומיות במכשירי OnePlus ו-OPPO נתמכים. הפעולה נפתחת מחוץ ל-Misron.",
                actionLabel = if (beaconLinkIntent != null) "פתח BeaconLink" else "פתח הגדרות רשת",
                onAction = {
                    runCatching {
                        context.startActivity(beaconLinkIntent ?: Intent(Settings.ACTION_WIRELESS_SETTINGS))
                    }.onFailure {
                        Toast.makeText(context, "לא ניתן לפתוח את BeaconLink במכשיר הזה", Toast.LENGTH_SHORT).show()
                    }
                }
            )

            ProtocolStatusCard(
                icon = Icons.Default.Security,
                title = "XMPP / Signal / iMessage",
                status = "טרם משולב ב-Misron",
                desc = "Hive מסנכרן הודעות עם שרת שהוגדר באפליקציה. iMessage זמין בין מכשירי Apple.",
                actionLabel = "הגדר גשר שרת (Hive)",
                onAction = onOpenHive
            )
        }
    }
}

@Composable
private fun ProtocolStatusCard(
    icon: ImageVector,
    title: String,
    status: String,
    desc: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold)
                    Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                Surface(onClick = onAction, shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                        actionLabel,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun runUssd(context: Context, code: String, onResult: (String) -> Unit) {
    val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    if (tm == null) {
        onResult("שירות טלפוניה לא זמין")
        return
    }
    runCatching {
        tm.sendUssdRequest(
            code,
            object : TelephonyManager.UssdResponseCallback() {
                override fun onReceiveUssdResponse(telephonyManager: TelephonyManager, request: String, response: CharSequence) {
                    onResult("תגובת רשת:\n$response")
                }

                override fun onReceiveUssdResponseFailed(telephonyManager: TelephonyManager, request: String, failureCode: Int) {
                    onResult("בקשת USSD נכשלה (קוד $failureCode)")
                }
            },
            Handler(Looper.getMainLooper())
        )
    }.onFailure {
        onResult("שגיאה: ${it.message}")
    }
}

private suspend fun testMatrixServer(baseUrl: String): String = withContext(Dispatchers.IO) {
    runCatching {
        val clean = baseUrl.trim().trimEnd('/')
        val client = OkHttpClient()
        val req = Request.Builder().url("$clean/_matrix/client/versions").get().build()
        client.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) "שרת Matrix זמין! (HTTP ${resp.code})"
            else "שגיאה משרת Matrix: HTTP ${resp.code}"
        }
    }.getOrElse { "שגיאת חיבור: ${it.message}" }
}
