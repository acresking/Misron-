package com.smshive.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.smshive.app.data.db.MessageTemplateEntity
import com.smshive.app.data.model.ChatMessage
import com.smshive.app.data.model.DeviceContact
import com.smshive.app.data.model.MessageStatus
import com.smshive.app.data.model.SimInfo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    title: String,
    address: String,
    messages: List<ChatMessage>,
    sims: List<SimInfo>,
    contacts: List<DeviceContact>,
    initialSubId: Int,
    templates: List<MessageTemplateEntity>,
    onBack: () -> Unit,
    onSend: (address: String, body: String, subId: Int) -> Unit,
    onSchedule: (address: String, body: String, delayMinutes: Long, subId: Int) -> Unit,
    onCopyOtp: (String) -> Unit,
    onCopyMessage: (String) -> Unit,
    onDeleteMessage: (Long) -> Unit,
    onUseTemplate: (MessageTemplateEntity) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var targetAddress by remember(address) { mutableStateOf(address) }
    var selectedContactName by remember(address) { mutableStateOf("") }
    var selectedSubId by remember(initialSubId, sims) {
        mutableIntStateOf(
            if (initialSubId > 0) initialSubId else sims.firstOrNull()?.subscriptionId ?: -1
        )
    }
    var showSimMenu by remember { mutableStateOf(false) }
    var showTemplatesSheet by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showChatSearch by remember { mutableStateOf(false) }
    var chatSearchQuery by remember { mutableStateOf("") }

    val displayedMessages = remember(messages, chatSearchQuery) {
        if (chatSearchQuery.isBlank()) messages
        else messages.filter { it.body.contains(chatSearchQuery, ignoreCase = true) }
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(displayedMessages.size) {
        if (displayedMessages.isNotEmpty() && chatSearchQuery.isBlank()) {
            listState.animateScrollToItem(displayedMessages.size - 1)
        }
    }

    val activeSim = sims.firstOrNull { it.subscriptionId == selectedSubId }
    val matchingContacts = remember(targetAddress, contacts, address) {
        if (address.isNotBlank() || selectedContactName.isNotBlank()) {
            emptyList()
        } else if (targetAddress.isBlank()) {
            contacts.take(8)
        } else {
            contacts.filter {
                it.name.contains(targetAddress, ignoreCase = true) ||
                    it.phoneNumber.contains(targetAddress)
            }.take(8)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "חזרה")
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val headerTitle = selectedContactName.ifBlank { title }.ifBlank { "הודעה חדשה" }
                        val headerAddr = address.ifBlank { targetAddress }
                        if (headerAddr.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(avatarGradientFor(headerAddr)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = headerTitle.take(1).uppercase(),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                        }
                        Column {
                            Text(
                                text = headerTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (headerAddr.isNotBlank() && headerTitle != headerAddr) {
                                Text(
                                    text = headerAddr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (messages.isNotEmpty()) {
                        IconButton(onClick = {
                            showChatSearch = !showChatSearch
                            if (!showChatSearch) chatSearchQuery = ""
                        }) {
                            Icon(
                                if (showChatSearch) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = "חיפוש בשיחה"
                            )
                        }
                    }
                    if (sims.isNotEmpty()) {
                        Box {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                onClick = { showSimMenu = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.SimCard,
                                        null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = activeSim?.let { "SIM ${it.slotIndex + 1}" } ?: "SIM",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            DropdownMenu(expanded = showSimMenu, onDismissRequest = { showSimMenu = false }) {
                                sims.forEach { sim ->
                                    DropdownMenuItem(
                                        text = { Text("${sim.label} ${sim.phoneNumber}") },
                                        leadingIcon = { Icon(Icons.Default.SimCard, null) },
                                        onClick = {
                                            selectedSubId = sim.subscriptionId
                                            showSimMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (showChatSearch) {
                OutlinedTextField(
                    value = chatSearchQuery,
                    onValueChange = { chatSearchQuery = it },
                    placeholder = { Text("חיפוש בתוך השיחה...") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(16.dp)
                )
            }

            if (address.isBlank()) {
                OutlinedTextField(
                    value = targetAddress,
                    onValueChange = {
                        targetAddress = it
                        selectedContactName = ""
                    },
                    label = { Text("שם איש קשר או מספר טלפון") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(16.dp)
                )

                if (matchingContacts.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(matchingContacts, key = { i, c -> "${i}_${c.phoneNumber}" }) { _, c ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        targetAddress = c.phoneNumber
                                        selectedContactName = c.name
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(avatarGradientFor(c.phoneNumber)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            c.name.take(1).uppercase(),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(c.name, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            c.phoneNumber,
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

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(displayedMessages, key = { _, it -> "msg_${it.id}_${it.timestamp}" }) { index, msg ->
                        val prevMsg = displayedMessages.getOrNull(index - 1)
                        val showDateHeader = prevMsg == null || !isSameDay(prevMsg.timestamp, msg.timestamp)
                        if (showDateHeader) {
                            DateDividerPill(msg.timestamp)
                            Spacer(Modifier.height(6.dp))
                        }
                        MessageBubble(
                            msg = msg,
                            sims = sims,
                            onCopyOtp = onCopyOtp,
                            onCopyMessage = onCopyMessage,
                            onDeleteMessage = { onDeleteMessage(msg.id) }
                        )
                    }
                }

                if (listState.canScrollForward && displayedMessages.isNotEmpty()) {
                    Surface(
                        onClick = {
                            coroutineScope.launch {
                                listState.animateScrollToItem(displayedMessages.size - 1)
                            }
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        tonalElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(14.dp)
                            .size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = "גלול לסוף",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            // Floating Pill Composer
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (draft.isNotEmpty()) {
                        val isUnicode = draft.any { it.code > 127 }
                        val limit = if (isUnicode) 70 else 160
                        val parts = ((draft.length - 1) / limit) + 1
                        Text(
                            text = "${draft.length}/$limit ($parts SMS)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(horizontal = 18.dp, vertical = 2.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        IconButton(onClick = { showTemplatesSheet = true }) {
                            Icon(
                                Icons.Default.FlashOn,
                                contentDescription = "תבניות מהירות",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = {
                                if (draft.isNotBlank() && targetAddress.isNotBlank()) {
                                    showScheduleDialog = true
                                }
                            }
                        ) {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = "תזמון שליחה",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }

                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = { Text("כתוב הודעה...") },
                            maxLines = 5,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                unfocusedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(24.dp)
                        )

                        Spacer(Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            Color(0xFF0EA5E9),
                                            Color(0xFF6366F1)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            IconButton(
                                onClick = {
                                    val text = draft.trim()
                                    val dest = targetAddress.trim()
                                    if (text.isNotEmpty() && dest.isNotEmpty()) {
                                        onSend(dest, text, selectedSubId)
                                        draft = ""
                                    }
                                }
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "שלח",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTemplatesSheet) {
        ModalBottomSheet(onDismissRequest = { showTemplatesSheet = false }) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "תבניות מהירות",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                templates.forEach { tpl ->
                    Surface(
                        onClick = {
                            draft = if (draft.isBlank()) tpl.body else "$draft\n${tpl.body}"
                            onUseTemplate(tpl)
                            showTemplatesSheet = false
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(tpl.title, fontWeight = FontWeight.SemiBold)
                            Text(
                                tpl.body,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showScheduleDialog) {
        AlertDialog(
            onDismissRequest = { showScheduleDialog = false },
            title = { Text("תזמון שליחת הודעה") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        15L to "בעוד 15 דקות",
                        60L to "בעוד שעה",
                        180L to "בעוד 3 שעות",
                        720L to "בעוד 12 שעות"
                    ).forEach { (mins, label) ->
                        Surface(
                            onClick = {
                                onSchedule(targetAddress.trim(), draft.trim(), mins, selectedSubId)
                                draft = ""
                                showScheduleDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(label, modifier = Modifier.padding(14.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showScheduleDialog = false }) { Text("ביטול") }
            }
        )
    }
}

@Composable
private fun DateDividerPill(timestamp: Long) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
        ) {
            Text(
                text = formatDayLabel(timestamp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    msg: ChatMessage,
    sims: List<SimInfo>,
    onCopyOtp: (String) -> Unit,
    onCopyMessage: (String) -> Unit,
    onDeleteMessage: () -> Unit
) {
    val isOutgoing = !msg.isIncoming
    val simSlot = if (sims.size > 1) {
        sims.firstOrNull { it.subscriptionId == msg.subscriptionId }?.let { "SIM ${it.slotIndex + 1}" }
    } else null
    var showBubbleMenu by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val firstUrl = remember(msg.body) {
        Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE).find(msg.body)?.value
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start
    ) {
        Box {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 20.dp,
                    topEnd = 20.dp,
                    bottomStart = if (isOutgoing) 20.dp else 6.dp,
                    bottomEnd = if (isOutgoing) 6.dp else 20.dp
                ),
                color = if (isOutgoing) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                border = if (msg.isSpam) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                } else null,
                modifier = Modifier
                    .widthIn(max = 315.dp)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { showBubbleMenu = true }
                    )
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (msg.isSpam) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Warning,
                                null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                msg.spamReason ?: "חשד לספאם / פישינג",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }

                    Text(
                        text = msg.body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (firstUrl != null && !msg.isSpam) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            onClick = { runCatching { uriHandler.openUri(firstUrl) } },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.OpenInBrowser,
                                    null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "פתח קישור",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (msg.detectedOtp != null && !msg.isSpam) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            onClick = { onCopyOtp(msg.detectedOtp) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "העתק קוד ${msg.detectedOtp}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestamp)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (simSlot != null) {
                            Text(
                                text = simSlot,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (isOutgoing) {
                            val icon = when (msg.status) {
                                MessageStatus.DELIVERED -> Icons.Default.DoneAll
                                MessageStatus.FAILED -> Icons.Default.ErrorOutline
                                else -> Icons.Default.Done
                            }
                            Icon(
                                icon,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = if (msg.status == MessageStatus.FAILED) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                    }
                }
            }

            DropdownMenu(
                expanded = showBubbleMenu,
                onDismissRequest = { showBubbleMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("העתק הודעה") },
                    leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                    onClick = { showBubbleMenu = false; onCopyMessage(msg.body) }
                )
                DropdownMenuItem(
                    text = { Text("מחק הודעה", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { showBubbleMenu = false; onDeleteMessage() }
                )
            }
        }
    }
}

private fun isSameDay(ts1: Long, ts2: Long): Boolean {
    val c1 = Calendar.getInstance().apply { timeInMillis = ts1 }
    val c2 = Calendar.getInstance().apply { timeInMillis = ts2 }
    return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
        c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
}

private fun formatDayLabel(ts: Long): String {
    val now = System.currentTimeMillis()
    if (isSameDay(ts, now)) return "היום"
    if (isSameDay(ts, now - 86_400_000L)) return "אתמול"
    return SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(ts))
}
