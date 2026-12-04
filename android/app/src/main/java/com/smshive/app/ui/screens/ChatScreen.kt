package com.smshive.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.Context
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Intent
import com.smshive.app.telephony.RcsHandoff
import android.telephony.SmsMessage
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.LocationManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.smshive.app.data.db.MessageTemplateEntity
import com.smshive.app.data.model.SmsReactions
import com.smshive.app.data.model.ChatMessage
import com.smshive.app.data.model.DeviceContact
import com.smshive.app.data.model.MessageStatus
import com.smshive.app.data.model.SimInfo
import com.smshive.app.data.prefs.BubbleAccent
import com.smshive.app.data.prefs.ChatWallpaper
import kotlinx.coroutines.launch
import java.io.File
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
    wallpaper: ChatWallpaper,
    bubbleAccent: BubbleAccent,
    onBack: () -> Unit,
    focusedMessageId: Long?,
    onFocusedMessageShown: () -> Unit,
    onSend: (address: String, body: String, subId: Int) -> Unit,
    onSendAttachment: (address: String, body: String, mediaUri: String?, mimeType: String?, subId: Int) -> Unit,
    onSchedule: (address: String, body: String, delayMinutes: Long, subId: Int) -> Unit,
    onCopyOtp: (String) -> Unit,
    onCopyMessage: (String) -> Unit,
    onDeleteMessage: (Long) -> Unit,
    onUseTemplate: (MessageTemplateEntity) -> Unit,
    onChangeAppearance: (ChatWallpaper, BubbleAccent) -> Unit,
    notificationsMuted: Boolean,
    onMuteNotifications: ((Boolean) -> Unit)?,
    isGroup: Boolean,
    isMmsGroup: Boolean,
    starredMessages: Set<Long>,
    onToggleStar: (Long) -> Unit,
    onArchive: (() -> Unit)?,
    onBlock: (() -> Unit)?,
    isArchived: Boolean,
    isBlocked: Boolean
) {
    val context = LocalContext.current
    var editor by rememberSaveable(address, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    val reactionAppIntent = remember(context, address, isBlocked) {
        if (isBlocked) null else RcsHandoff.composeIntent(context, address, "")
    }
    val draft = editor.text
    var replyQuote by rememberSaveable(address) { mutableStateOf<String?>(null) }
    val outgoingText = replyQuote?.let { "> $it\n${draft.trim()}" } ?: draft.trim()
    val composerFocus = remember { FocusRequester() }
    var targetAddress by remember(address) { mutableStateOf(address) }
    var selectedContactName by remember(address) { mutableStateOf("") }
    var selectedSubId by remember(initialSubId, sims) {
        mutableIntStateOf(
            if (initialSubId > 0) initialSubId else sims.firstOrNull()?.subscriptionId ?: -1
        )
    }

    var showSimMenu by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showTemplatesSheet by remember { mutableStateOf(false) }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var showContactAttachDialog by remember { mutableStateOf(false) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showChatDetails by remember(address) { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showChatSearch by remember { mutableStateOf(false) }
    var chatSearchQuery by remember { mutableStateOf("") }

    var isRecording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.release() }
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val dest = targetAddress.trim()
        if (uri != null && dest.isNotEmpty()) {
            onSendAttachment(dest, draft.trim(), uri.toString(), "image/*", selectedSubId)
        }
    }
    val pickVideoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val dest = targetAddress.trim()
        if (uri != null && dest.isNotEmpty()) {
            onSendAttachment(dest, draft.trim(), uri.toString(), "video/*", selectedSubId)
        }
    }
    val pickAudioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val dest = targetAddress.trim()
        if (uri != null && dest.isNotEmpty()) {
            onSendAttachment(dest, draft.trim(), uri.toString(), "audio/*", selectedSubId)
        }
    }
    val audioPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(context, "נדרשת הרשאת מיקרופון להקלטה", Toast.LENGTH_SHORT).show()
    }
    val locationPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val dest = targetAddress.trim()
            if (dest.isNotEmpty()) {
                val locText = readLastLocationText(context)
                onSend(dest, locText, selectedSubId)
            }
        }
    }

    val reactionTimeline = remember(messages) { SmsReactions.resolve(messages) }
    val displayedMessages = remember(reactionTimeline, chatSearchQuery) {
        if (chatSearchQuery.isBlank()) reactionTimeline.messages
        else reactionTimeline.messages.filter { it.body.contains(chatSearchQuery, ignoreCase = true) }
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(displayedMessages.size) {
        if (focusedMessageId != null) {
            val index = displayedMessages.indexOfFirst { it.id == focusedMessageId }
            if (index >= 0) {
                listState.scrollToItem(index)
                onFocusedMessageShown()
            }
        } else if (displayedMessages.isNotEmpty() && chatSearchQuery.isBlank()) {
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

    val outgoingBubbleColor = when (bubbleAccent) {
        BubbleAccent.GOOGLE_BLUE -> MaterialTheme.colorScheme.primaryContainer
        BubbleAccent.VIOLET -> Color(0xFF4C1D95).copy(alpha = 0.85f)
        BubbleAccent.EMERALD -> Color(0xFF065F46).copy(alpha = 0.85f)
        BubbleAccent.CORAL -> Color(0xFF9F1239).copy(alpha = 0.85f)
        BubbleAccent.AMBER -> Color(0xFF92400E).copy(alpha = 0.85f)
    }

    val wallpaperModifier = when (wallpaper) {
        ChatWallpaper.DEFAULT -> Modifier.background(MaterialTheme.colorScheme.background)
        ChatWallpaper.AMOLED_PURE -> Modifier.background(Color.Black)
        ChatWallpaper.MIDNIGHT -> Modifier.background(
            Brush.verticalGradient(listOf(Color(0xFF090D16), Color(0xFF1E1B4B)))
        )
        ChatWallpaper.OCEAN -> Modifier.background(
            Brush.verticalGradient(listOf(Color(0xFF042F2E), Color(0xFF0C4A6E)))
        )
        ChatWallpaper.EMERALD -> Modifier.background(
            Brush.verticalGradient(listOf(Color(0xFF022C22), Color(0xFF064E3B)))
        )
        ChatWallpaper.SUNSET -> Modifier.background(
            Brush.verticalGradient(listOf(Color(0xFF2E1065), Color(0xFF831843)))
        )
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
                    Row(
                        modifier = if (address.isNotBlank()) Modifier.clickable { showChatDetails = true } else Modifier,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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
                            Text(
                                text = buildString {
                                    if (isGroup) {
                                        append("${address.split(',').size} משתתפים • ${if (isMmsGroup) "MMS" else "SMS"}")
                                    } else {
                                        if (headerAddr.isNotBlank() && headerTitle != headerAddr) append("$headerAddr • ")
                                        append("SMS / MMS")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (address.isNotBlank()) {
                        IconButton(onClick = { showChatDetails = true }) {
                            Icon(Icons.Default.Info, contentDescription = "פרטי שיחה וקישורים")
                        }
                    }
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
                .then(wallpaperModifier)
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
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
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
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(displayedMessages, key = { idx, it -> "msg_${idx}_${it.id}_${it.timestamp}" }) { index, msg ->
                        val prevMsg = displayedMessages.getOrNull(index - 1)
                        val showDateHeader = prevMsg == null || !isSameDay(prevMsg.timestamp, msg.timestamp)
                        if (showDateHeader) {
                            DateDividerPill(msg.timestamp)
                            Spacer(Modifier.height(6.dp))
                        }
                        MessageBubble(
                            msg = msg,
                            sims = sims,
                            reactions = reactionTimeline.byTarget[msg].orEmpty(),
                            onReact = if (msg.isIncoming && !msg.isSpam && msg.body.isNotBlank() &&
                                targetAddress.matches(Regex("\\+?[0-9][0-9 ()-]*"))
                            ) {
                                { emoji -> onSend(targetAddress, SmsReactions.encode(emoji, msg.body), selectedSubId) }
                            } else null,
                            onExternalReaction = reactionAppIntent?.let { intent ->
                                {
                                    runCatching { context.startActivity(intent) }.onFailure {
                                        Toast.makeText(context, "לא ניתן לפתוח את אפליקציית ה-RCS", Toast.LENGTH_SHORT).show()
                                    }
                                    Unit
                                }
                            },
                            outgoingColor = outgoingBubbleColor,
                            onCopyOtp = onCopyOtp,
                            onCopyMessage = onCopyMessage,
                            starred = msg.id in starredMessages,
                            onToggleStar = { onToggleStar(msg.id) },
                            onReply = {
                                replyQuote = msg.body.trim().lineSequence().firstOrNull().orEmpty().take(140)
                                composerFocus.requestFocus()
                            },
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

            // SMS composer
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    replyQuote?.let { quote ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                quote, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(start = 10.dp),
                                style = MaterialTheme.typography.bodySmall
                            )
                            IconButton(onClick = { replyQuote = null }) {
                                Icon(Icons.Default.Close, contentDescription = "בטל מענה")
                            }
                        }
                    }
                    if (draft.isNotEmpty() && !isMmsGroup) {
                        val (parts, units, remaining) = remember(outgoingText) {
                            SmsMessage.calculateLength(outgoingText, false)
                        }
                        Text(
                            text = "$units/${units + remaining} · $parts SMS",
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
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        if (!isGroup || isMmsGroup) IconButton(onClick = { showAttachSheet = true }) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "הוסף מדיה או מיקום",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = { showEmojiPicker = true }) {
                            Icon(
                                Icons.Default.EmojiEmotions,
                                contentDescription = "אימוג׳ים",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }

                        OutlinedTextField(
                            value = editor,
                            onValueChange = { editor = it },
                            placeholder = {
                                Text(if (isGroup) "הודעה לחברי הקבוצה" else "הודעת SMS")
                            },
                            maxLines = 5,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier.weight(1f).focusRequester(composerFocus),
                            shape = RoundedCornerShape(26.dp)
                        )

                        Spacer(Modifier.width(6.dp))

                        if (draft.isBlank() && !isGroup) {
                            // Voice note button
                            Surface(
                                onClick = {
                                    val dest = targetAddress.trim()
                                    if (dest.isEmpty()) {
                                        Toast.makeText(context, "בחר נמען קודם", Toast.LENGTH_SHORT).show()
                                        return@Surface
                                    }
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                        audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        return@Surface
                                    }
                                    if (!isRecording) {
                                        val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
                                        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            MediaRecorder(context)
                                        } else {
                                            @Suppress("DEPRECATION")
                                            MediaRecorder()
                                        }
                                        runCatching {
                                            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
                                            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                                            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                                            rec.setOutputFile(file.absolutePath)
                                            rec.prepare()
                                            rec.start()
                                            recorder = rec
                                            recordingFile = file
                                            isRecording = true
                                        }.onFailure {
                                            Toast.makeText(context, "לא ניתן להתחיל הקלטה", Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        runCatching {
                                            recorder?.stop()
                                            recorder?.release()
                                        }
                                        recorder = null
                                        isRecording = false
                                        recordingFile?.let { f ->
                                            onSendAttachment(dest, "🎙️ הקלטה קולית", Uri.fromFile(f).toString(), "audio/mp4", selectedSubId)
                                        }
                                    }
                                },
                                shape = CircleShape,
                                color = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                                        contentDescription = "הקלטה קולית",
                                        tint = if (isRecording) Color.White else MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        } else {
                            Surface(
                                onClick = {
                                    val text = draft.trim()
                                    val dest = targetAddress.trim()
                                    if (text.isNotEmpty() && dest.isNotEmpty()) {
                                        onSend(dest, outgoingText, selectedSubId)
                                        editor = TextFieldValue()
                                        replyQuote = null
                                    }
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "שלח",
                                        tint = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Rich Attachments Sheet
    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("כלים לשיחה", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "תמונות, סרטונים ושמע נשלחים ב-MMS לפי מגבלת הגודל של המפעיל.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    AttachGridItem(Icons.Default.Image, "תמונה") {
                        showAttachSheet = false
                        pickImageLauncher.launch("image/*")
                    }
                    AttachGridItem(Icons.Default.Videocam, "סרטון") {
                        showAttachSheet = false
                        pickVideoLauncher.launch("video/*")
                    }
                    AttachGridItem(Icons.Default.Mic, "שמע") {
                        showAttachSheet = false
                        pickAudioLauncher.launch("audio/*")
                    }
                    AttachGridItem(Icons.Default.LocationOn, "מיקום") {
                        showAttachSheet = false
                        val dest = targetAddress.trim()
                        if (dest.isNotEmpty()) {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                                onSend(dest, readLastLocationText(context), selectedSubId)
                            } else {
                                locationPermLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    AttachGridItem(Icons.Default.Person, "איש קשר") {
                        showAttachSheet = false
                        showContactAttachDialog = true
                    }
                    AttachGridItem(Icons.Default.EmojiEmotions, "אימוג׳ים") {
                        showAttachSheet = false
                        showEmojiPicker = true
                    }
                    AttachGridItem(Icons.Default.FlashOn, "תבניות") {
                        showAttachSheet = false
                        showTemplatesSheet = true
                    }
                    if (!isGroup) AttachGridItem(Icons.Default.Schedule, "תזמון") {
                        showAttachSheet = false
                        if (draft.isNotBlank() && targetAddress.isNotBlank()) {
                            showScheduleDialog = true
                        } else {
                            Toast.makeText(context, "כתוב הודעה כדי לתזמן", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showEmojiPicker) {
        EmojiPicker(onDismiss = { showEmojiPicker = false }) { emoji ->
            val start = editor.selection.min
            val end = editor.selection.max
            val text = editor.text.replaceRange(start, end, emoji)
            editor = TextFieldValue(text, TextRange(start + emoji.length))
        }
    }

    // Chat Appearance Customizer Sheet
    if (showChatDetails) {
        val uriHandler = LocalUriHandler.current
        val links = remember(messages) {
            val urlPattern = Regex("""https?://[^\s]+""", RegexOption.IGNORE_CASE)
            messages.asReversed().asSequence()
                .filterNot { it.isSpam }
                .flatMap { message -> urlPattern.findAll(message.body).map { it.value } }
                .distinct()
                .toList()
        }
        val sharedMedia = remember(messages) {
            messages.asReversed().filter { !it.isSpam && it.mediaUri != null }
                .distinctBy { it.mediaUri }
        }
        var detailsTab by remember { mutableIntStateOf(0) }
        val starred = remember(messages, starredMessages) {
            messages.asReversed().filter { it.id in starredMessages }
        }
        ModalBottomSheet(onDismissRequest = { showChatDetails = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(title.ifBlank { address }, style = MaterialTheme.typography.headlineSmall)
                if (title.isNotBlank() && title != address) {
                    Text(if (isGroup) address.split(',').joinToString(" • ") else address)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        showChatDetails = false
                        showAppearanceSheet = true
                    }) { Text("עיצוב שיחה") }
                    if (onArchive != null) {
                        TextButton(onClick = {
                            showChatDetails = false
                            onArchive()
                        }) { Text(if (isArchived) "החזרה מהארכיון" else "העברה לארכיון") }
                    }
                    if (onBlock != null && !isGroup) {
                        TextButton(onClick = {
                            showChatDetails = false
                            onBlock()
                        }) { Text(if (isBlocked) "ביטול חסימה" else "חסימה") }
                    }
                }
                if (onMuteNotifications != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("השתקת התראות SMS")
                        Switch(checked = notificationsMuted, onCheckedChange = onMuteNotifications)
                    }
                }
                if (!isGroup && !isBlocked && RcsHandoff.composeIntent(context, address, "") != null) {
                    TextButton(onClick = {
                        val intent = RcsHandoff.composeIntent(context, address, draft)
                        runCatching { intent?.let(context::startActivity) }.onFailure {
                            Toast.makeText(context, "לא ניתן לפתוח את אפליקציית ההודעות", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("פתח באפליקציית RCS") }
                }
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = detailsTab == 0, onClick = { detailsTab = 0 }, label = { Text("קישורים") })
                    FilterChip(selected = detailsTab == 1, onClick = { detailsTab = 1 }, label = { Text("מדיה") })
                    FilterChip(selected = detailsTab == 2, onClick = { detailsTab = 2 }, label = { Text("מסומנות") })
                }
                if (detailsTab == 2) {
                    if (starred.isEmpty()) Text("אין הודעות מסומנות")
                    else LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        itemsIndexed(starred, key = { index, message -> "${message.id}_$index" }) { _, message ->
                            DropdownMenuItem(
                                text = { Text(message.body.ifBlank { mediaLabel(message.mediaMimeType) }, maxLines = 3) },
                                trailingIcon = {
                                    IconButton(onClick = { onToggleStar(message.id) }) {
                                        Icon(Icons.Default.Star, contentDescription = "הסר סימון")
                                    }
                                },
                                onClick = {
                                    if (message.mediaUri != null) openMessageMedia(context, message)
                                    else onCopyMessage(message.body)
                                }
                            )
                        }
                    }
                } else if (detailsTab == 1) {
                    if (sharedMedia.isEmpty()) {
                        Text("אין מדיה להצגה", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyColumn(Modifier.heightIn(max = 300.dp)) {
                            itemsIndexed(sharedMedia, key = { _, message -> message.mediaUri.orEmpty() }) { _, message ->
                                TextButton(onClick = { openMessageMedia(context, message) }) {
                                    Icon(Icons.Default.AttachFile, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(mediaLabel(message.mediaMimeType))
                                }
                            }
                        }
                    }
                } else if (links.isEmpty()) {
                    Text("אין קישורים להצגה", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        itemsIndexed(links, key = { _, link -> link }) { _, link ->
                            TextButton(onClick = {
                                runCatching { uriHandler.openUri(link) }.onFailure {
                                    Toast.makeText(context, "לא ניתן לפתוח את הקישור", Toast.LENGTH_SHORT).show()
                                }
                            }) {
                                Text(link, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAppearanceSheet) {
        ModalBottomSheet(onDismissRequest = { showAppearanceSheet = false }) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("עיצוב ורקע הצ'אט", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("רקע שיחה", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        ChatWallpaper.DEFAULT to "ברירת מחדל",
                        ChatWallpaper.AMOLED_PURE to "AMOLED שחור",
                        ChatWallpaper.MIDNIGHT to "לילה",
                        ChatWallpaper.OCEAN to "אוקיינוס",
                        ChatWallpaper.EMERALD to "יער",
                        ChatWallpaper.SUNSET to "שקיעה"
                    ).forEach { (wp, label) ->
                        FilterChip(
                            selected = wallpaper == wp,
                            onClick = { onChangeAppearance(wp, bubbleAccent) },
                            label = { Text(label) }
                        )
                    }
                }
                Text("צבע בועות יוצאות", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        BubbleAccent.GOOGLE_BLUE to "צבע המערכת",
                        BubbleAccent.VIOLET to "סגול",
                        BubbleAccent.EMERALD to "ירוק",
                        BubbleAccent.CORAL to "קורל",
                        BubbleAccent.AMBER to "ענבר"
                    ).forEach { (acc, label) ->
                        FilterChip(
                            selected = bubbleAccent == acc,
                            onClick = { onChangeAppearance(wallpaper, acc) },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    // Attach Contact Dialog
    if (showContactAttachDialog) {
        AlertDialog(
            onDismissRequest = { showContactAttachDialog = false },
            title = { Text("שלח איש קשר") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                    itemsIndexed(contacts.take(40)) { _, c ->
                        Surface(
                            onClick = {
                                val dest = targetAddress.trim()
                                if (dest.isNotEmpty()) {
                                    onSend(dest, "👤 ${c.name}: ${c.phoneNumber}", selectedSubId)
                                }
                                showContactAttachDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(c.name, fontWeight = FontWeight.SemiBold)
                                Text(c.phoneNumber, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showContactAttachDialog = false }) { Text("סגור") }
            }
        )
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
                            editor = TextFieldValue(if (draft.isBlank()) tpl.body else "$draft\n${tpl.body}").let { it.copy(selection = TextRange(it.text.length)) }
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
                                onSchedule(targetAddress.trim(), outgoingText, mins, selectedSubId)
                                editor = TextFieldValue()
                                replyQuote = null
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
private fun AttachGridItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(8.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@SuppressLint("MissingPermission")
private fun readLastLocationText(context: Context): String {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    val loc = runCatching {
        lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
    }.getOrNull()
    return if (loc != null) {
        "📍 המיקום שלי: https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
    } else {
        "📍 המיקום שלי (לא נמצא GPS זמין כרגע)"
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
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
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
    reactions: List<String>,
    onReact: ((String) -> Unit)?,
    onExternalReaction: (() -> Unit)?,
    outgoingColor: Color,
    onCopyOtp: (String) -> Unit,
    onCopyMessage: (String) -> Unit,
    onReply: () -> Unit,
    starred: Boolean,
    onToggleStar: () -> Unit,
    onDeleteMessage: () -> Unit
) {
    val isOutgoing = !msg.isIncoming
    val simSlot = if (sims.size > 1) {
        sims.firstOrNull { it.subscriptionId == msg.subscriptionId }?.let { "SIM ${it.slotIndex + 1}" }
    } else null
    var showBubbleMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val urlPattern = remember { Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE) }
    val firstUrl = remember(msg.body) { urlPattern.find(msg.body)?.value }
    val linkColor = MaterialTheme.colorScheme.primary

    val annotatedBody = remember(msg.body, msg.isSpam, linkColor) {
        buildAnnotatedString {
            if (msg.isSpam) {
                append(msg.body)
            } else {
                var lastIndex = 0
                for (match in urlPattern.findAll(msg.body)) {
                    if (match.range.first > lastIndex) {
                        append(msg.body.substring(lastIndex, match.range.first))
                    }
                    val url = match.value
                    withLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline,
                                    fontWeight = FontWeight.Medium
                                )
                            )
                        )
                    ) {
                        append(url)
                    }
                    lastIndex = match.range.last + 1
                }
                if (lastIndex < msg.body.length) {
                    append(msg.body.substring(lastIndex))
                }
            }
        }
    }

    val imageThumbnail = remember(msg.mediaUri, msg.mediaMimeType) {
        if (msg.mediaUri != null && msg.mediaMimeType?.startsWith("image/") == true) {
            try {
                context.contentResolver.openInputStream(Uri.parse(msg.mediaUri))?.use { stream ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                    BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
                }
            } catch (_: Throwable) {
                null
            }
        } else null
    }

    var replyOffset by remember(msg.id) { mutableStateOf(0f) }
    val currentReply by rememberUpdatedState(onReply)
    val swipeModifier = if (msg.body.isNotBlank()) Modifier.pointerInput(msg.id) {
        val threshold = 58.dp.toPx()
        detectHorizontalDragGestures(
            onDragCancel = { replyOffset = 0f },
            onDragEnd = {
                val reply = kotlin.math.abs(replyOffset) >= threshold
                replyOffset = 0f
                if (reply) currentReply()
            }
        ) { change, delta ->
            change.consume()
            replyOffset = (replyOffset + delta).coerceIn(-threshold * 1.35f, threshold * 1.35f)
        }
    } else Modifier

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
                color = if (isOutgoing) outgoingColor.copy(alpha = 0.86f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                border = if (msg.isSpam) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f))
                } else {
                    BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                },
                modifier = Modifier
                    .widthIn(max = 315.dp)
                    .then(swipeModifier)
                    .graphicsLayer { translationX = replyOffset }
                    .combinedClickable(
                        onClick = { if (msg.mediaUri != null && !msg.isSpam) openMessageMedia(context, msg) },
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

                    if (imageThumbnail != null) {
                        Image(
                            bitmap = imageThumbnail,
                            contentDescription = "תמונה מצורפת",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .padding(bottom = 6.dp)
                        )
                    } else if (msg.mediaUri != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                            modifier = Modifier.padding(bottom = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.AttachFile, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    mediaLabel(msg.mediaMimeType),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }

                    Text(
                        text = annotatedBody,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (firstUrl != null && !msg.isSpam) {
                        val domain = remember(firstUrl) {
                            runCatching { Uri.parse(firstUrl).host?.removePrefix("www.") ?: firstUrl }
                                .getOrDefault(firstUrl)
                        }
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            onClick = { runCatching { uriHandler.openUri(firstUrl) } },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.OpenInBrowser,
                                            null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = domain,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = firstUrl,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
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
                                MessageStatus.PENDING, MessageStatus.SENDING -> Icons.Default.Schedule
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
                if (onReact != null) {
                    Text("שליחה כתגובת SMS", modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium)
                    SmsReactions.choices.chunked(3).forEach { choices ->
                        Row(Modifier.padding(horizontal = 8.dp)) {
                            choices.forEach { (emoji, label) ->
                                TextButton(onClick = {
                                    showBubbleMenu = false
                                    onReact(emoji)
                                }) {
                                    Text("$emoji $label")
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                }
                if (onReact != null && onExternalReaction != null) {
                    DropdownMenuItem(
                        text = { Text("פתח את השיחה באפליקציית RCS") },
                        onClick = { showBubbleMenu = false; onExternalReaction() }
                    )
                }
                DropdownMenuItem(
                    text = { Text(if (starred) "הסר סימון" else "סמן בכוכב") },
                    leadingIcon = { Icon(if (starred) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = null) },
                    onClick = { showBubbleMenu = false; onToggleStar() }
                )
                if (msg.body.isNotBlank()) {
                    DropdownMenuItem(
                        text = { Text("השב בציטוט") },
                        onClick = { showBubbleMenu = false; onReply() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("העתק הודעה") },
                    leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                    onClick = { showBubbleMenu = false; onCopyMessage(msg.body) }
                )
                if (msg.body.isNotBlank()) {
                    DropdownMenuItem(
                        text = { Text("שתף טקסט") },
                        onClick = {
                            showBubbleMenu = false
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, msg.body)
                            }
                            context.startActivity(Intent.createChooser(share, null))
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("מחק הודעה", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { showBubbleMenu = false; onDeleteMessage() }
                )
            }
        }
        if (reactions.isNotEmpty()) {
            Surface(
                modifier = Modifier.padding(top = 4.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    reactions.joinToString(" "),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

private fun mediaLabel(mime: String?): String = when (mime?.substringBefore('/')) {
    "image" -> "תמונה"
    "video" -> "סרטון"
    "audio" -> "שמע"
    else -> "קובץ מדיה"
}

private fun openMessageMedia(context: Context, message: ChatMessage) {
    val uri = message.mediaUri?.let(Uri::parse) ?: return
    if (uri.scheme != "content") {
        Toast.makeText(context, "הקובץ אינו זמין לפתיחה", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, message.mediaMimeType ?: "application/octet-stream")
            clipData = ClipData.newRawUri("MMS", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }.onFailure {
        Toast.makeText(context, "לא נמצאה אפליקציה לפתיחת המדיה", Toast.LENGTH_SHORT).show()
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
