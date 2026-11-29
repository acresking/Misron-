package com.smshive.app.ui.screens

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
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SimCard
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.smshive.app.data.model.SimInfo
import com.smshive.app.data.prefs.AppSettings
import com.smshive.app.hive.HiveConnectionStatus
import com.smshive.app.hive.HiveUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HiveScreen(
    settings: AppSettings,
    hiveState: HiveUiState,
    queuedCount: Int,
    sims: List<SimInfo>,
    testStatus: String?,
    onBack: () -> Unit,
    onTestConnection: (url: String, apiKey: String) -> Unit,
    onSave: (
        enabled: Boolean,
        serverUrl: String,
        deviceName: String,
        apiKey: String,
        e2eEnabled: Boolean,
        e2ePassphrase: String,
        autoForwardIncoming: Boolean,
        allowRemoteSend: Boolean
    ) -> Unit,
    onSyncHistoryNow: () -> Unit
) {
    var enabled by remember(settings.hiveEnabled) { mutableStateOf(settings.hiveEnabled) }
    var serverUrl by remember(settings.serverUrl) { mutableStateOf(settings.serverUrl) }
    var deviceName by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }
    var apiKey by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var e2eEnabled by remember(settings.e2eEnabled) { mutableStateOf(settings.e2eEnabled) }
    var e2ePassphrase by remember(settings.e2ePassphrase) { mutableStateOf(settings.e2ePassphrase) }
    var autoForward by remember(settings.autoForwardIncoming) { mutableStateOf(settings.autoForwardIncoming) }
    var allowRemoteSend by remember(settings.allowRemoteSend) { mutableStateOf(settings.allowRemoteSend) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "חזרה")
                    }
                },
                title = { Text("חיבור לשרת וכוורת (Hive)", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Status Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Hub, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        val statusText = when (hiveState.status) {
                            HiveConnectionStatus.CONNECTED -> "מחובר לשרת הכוורת בזמן אמת"
                            HiveConnectionStatus.CONNECTING -> "מתחבר לשרת..."
                            HiveConnectionStatus.ERROR -> "שגיאה: ${hiveState.lastError ?: "לא זמין"}"
                            HiveConnectionStatus.DISCONNECTED -> "מנותק מהשרת"
                        }
                        Text(statusText, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "מזהה מכשיר: ${settings.deviceId.ifBlank { "ייווצר בשמירה" }}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "נשלחו לשרת: ${hiveState.sentToServerCount} | פקודות מרחוק: ${hiveState.remoteCommandsHandled} | בתור: $queuedCount",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Enable switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("הפעל סנכרון שרת וכוורת", fontWeight = FontWeight.SemiBold)
                    Text(
                        "שמור חיבור WebSocket פתוח לקבלת ושליחת הודעות ממחשב, טלגרם, ווטסאפ ובוט AI",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = enabled, onCheckedChange = { enabled = it })
            }

            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = { Text("כתובת שרת הכוורת (URL)") },
                placeholder = { Text("https://hive.yourdomain.com או http://192.168.1.50:3000") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )

            OutlinedTextField(
                value = deviceName,
                onValueChange = { deviceName = it },
                label = { Text("שם המכשיר בכוורת") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )

            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("מפתח גישה (API Key / Token)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )

            // E2E Encryption Card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Security, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("הצפנה מקצה לקצה (AES-256-GCM)", fontWeight = FontWeight.Bold)
                        }
                        Switch(checked = e2eEnabled, onCheckedChange = { e2eEnabled = it })
                    }
                    if (e2eEnabled) {
                        OutlinedTextField(
                            value = e2ePassphrase,
                            onValueChange = { e2ePassphrase = it },
                            label = { Text("סיסמת הצפנה משותפת (E2E Passphrase)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("העבר הודעות נכנסות אוטומטית לשרת", modifier = Modifier.weight(1f))
                Switch(checked = autoForward, onCheckedChange = { autoForward = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("אפשר שליחת SMS מרחוק מהשרת / טלגרם / AI", modifier = Modifier.weight(1f))
                Switch(checked = allowRemoteSend, onCheckedChange = { allowRemoteSend = it })
            }

            if (testStatus != null) {
                Text(
                    testStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onTestConnection(serverUrl, apiKey) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("בדוק חיבור")
                }
                Button(
                    onClick = {
                        onSave(
                            enabled,
                            serverUrl,
                            deviceName,
                            apiKey,
                            e2eEnabled,
                            e2ePassphrase,
                            autoForward,
                            allowRemoteSend
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("שמור והתחבר")
                }
            }

            OutlinedButton(
                onClick = onSyncHistoryNow,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.CloudSync, null)
                Spacer(Modifier.width(8.dp))
                Text("סנכרן היסטוריית שיחות עכשיו")
            }

            // Active SIMs inventory
            Text("סימים פעילים במכשיר זה (זמינים לכוורת)", fontWeight = FontWeight.Bold)
            if (sims.isEmpty()) {
                Text(
                    "לא זוהו כרטיסי SIM או שחסרה הרשאת טלפון",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                sims.forEach { sim ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.SimCard, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(sim.label, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "SubID: ${sim.subscriptionId} | מספר: ${sim.phoneNumber.ifBlank { "לא ידוע" }} | ${if (sim.isEmbedded) "eSIM" else "SIM פיזי"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
