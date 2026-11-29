package com.smshive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smshive.app.data.db.MessageTemplateEntity
import com.smshive.app.data.db.ScheduledMessageEntity
import com.smshive.app.data.db.SpamRuleEntity
import com.smshive.app.data.prefs.AppSettings
import com.smshive.app.data.prefs.ThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    spamRules: List<SpamRuleEntity>,
    templates: List<MessageTemplateEntity>,
    scheduledMessages: List<ScheduledMessageEntity>,
    onBack: () -> Unit,
    onOpenHive: () -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onRcsChange: (Boolean) -> Unit,
    onOtpChange: (autoDetect: Boolean, autoCopy: Boolean) -> Unit,
    onSpamShieldChange: (Boolean) -> Unit,
    onAddSpamRule: (pattern: String, isSender: Boolean) -> Unit,
    onDeleteSpamRule: (SpamRuleEntity) -> Unit,
    onAddTemplate: (title: String, body: String) -> Unit,
    onDeleteTemplate: (MessageTemplateEntity) -> Unit,
    onDeleteScheduled: (ScheduledMessageEntity) -> Unit
) {
    var showAddSpamDialog by remember { mutableStateOf(false) }
    var showAddTemplateDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "חזרה")
                    }
                },
                title = { Text("הגדרות ופיצ'רים חכמים", fontWeight = FontWeight.Bold) }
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
            OutlinedButton(
                onClick = onOpenHive,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("הגדרות שרת, כוורת וסנכרון רב-מכשירי")
            }

            // Theme selector
            Text("ערכת עיצוב", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ThemeMode.AMOLED to "AMOLED",
                    ThemeMode.DARK to "כהה",
                    ThemeMode.LIGHT to "בהיר",
                    ThemeMode.SYSTEM to "Material You"
                ).forEach { (mode, label) ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { onThemeChange(mode) },
                        label = { Text(label) }
                    )
                }
            }

            // RCS Rich Chat
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("מצב RCS / צ'אט עשיר", fontWeight = FontWeight.Bold)
                    Text(
                        "תומך בשיתוף מדיה, הקלטות, סטיקרים ונפח הודעה מורחב עם גיבוי אוטומטי ל-SMS",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = settings.rcsEnabled, onCheckedChange = onRcsChange)
            }

            // OTP Settings
            Text("זיהוי קודי אימות (OTP)", fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("זיהוי והדגשת קודי OTP בהודעות", modifier = Modifier.weight(1f))
                Switch(
                    checked = settings.otpAutoDetect,
                    onCheckedChange = { onOtpChange(it, settings.otpAutoCopy) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("העתקה אוטומטית ללוח בקבלת OTP", modifier = Modifier.weight(1f))
                Switch(
                    checked = settings.otpAutoCopy,
                    onCheckedChange = { onOtpChange(settings.otpAutoDetect, it) }
                )
            }

            // Spam Shield
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("הגנת ספאם ופישינג חכמה", fontWeight = FontWeight.Bold)
                Switch(checked = settings.spamShieldEnabled, onCheckedChange = onSpamShieldChange)
            }

            // Custom Spam Rules
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("חוקי חסימה מותאמים (${spamRules.size})", fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { showAddSpamDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "הוסף חוק חסימה")
                }
            }
            spamRules.forEach { rule ->
                Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${if (rule.isSenderRule) "שולח" else "תוכן"}: ${rule.pattern}",
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onDeleteSpamRule(rule) }) {
                            Icon(Icons.Default.Delete, null)
                        }
                    }
                }
            }

            // Templates
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("תבניות מהירות (${templates.size})", fontWeight = FontWeight.Bold)
                IconButton(onClick = { showAddTemplateDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "הוסף תבנית")
                }
            }
            templates.forEach { tpl ->
                Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tpl.title, fontWeight = FontWeight.SemiBold)
                            Text(tpl.body, style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { onDeleteTemplate(tpl) }) {
                            Icon(Icons.Default.Delete, null)
                        }
                    }
                }
            }

            // Scheduled messages
            Text("הודעות מתוזמנות (${scheduledMessages.size})", fontWeight = FontWeight.Bold)
            scheduledMessages.forEach { item ->
                Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${item.address} • ${item.status}", fontWeight = FontWeight.SemiBold)
                            Text(item.body, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            Text(
                                SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(item.scheduledAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = { onDeleteScheduled(item) }) {
                            Icon(Icons.Default.Delete, null)
                        }
                    }
                }
            }
        }
    }

    if (showAddSpamDialog) {
        var pattern by remember { mutableStateOf("") }
        var isSender by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showAddSpamDialog = false },
            title = { Text("הוסף חוק חסימה") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = { pattern = it },
                        label = { Text("מספר, שם שולח או מילת מפתח") }
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("חסימה לפי שולח", modifier = Modifier.weight(1f))
                        Switch(checked = isSender, onCheckedChange = { isSender = it })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pattern.isNotBlank()) onAddSpamRule(pattern, isSender)
                    showAddSpamDialog = false
                }) { Text("הוסף") }
            },
            dismissButton = {
                TextButton(onClick = { showAddSpamDialog = false }) { Text("ביטול") }
            }
        )
    }

    if (showAddTemplateDialog) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddTemplateDialog = false },
            title = { Text("הוסף תבנית מהירה") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("כותרת") })
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("תוכן ההודעה") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (title.isNotBlank() && body.isNotBlank()) onAddTemplate(title, body)
                    showAddTemplateDialog = false
                }) { Text("שמור") }
            },
            dismissButton = {
                TextButton(onClick = { showAddTemplateDialog = false }) { Text("ביטול") }
            }
        )
    }
}
