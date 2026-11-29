package com.smshive.app.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smshive.app.data.model.SimInfo
import com.smshive.app.data.model.ThreadSummary
import com.smshive.app.ui.InboxFilter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val avatarPalettes = listOf(
    listOf(Color(0xFF0EA5E9), Color(0xFF6366F1)),
    listOf(Color(0xFF10B981), Color(0xFF059669)),
    listOf(Color(0xFFF59E0B), Color(0xFFEF4444)),
    listOf(Color(0xFFEC4899), Color(0xFF8B5CF6)),
    listOf(Color(0xFF06B6D4), Color(0xFF3B82F6)),
    listOf(Color(0xFF84CC16), Color(0xFF10B981))
)

fun avatarGradientFor(key: String): Brush {
    val idx = abs(key.hashCode()) % avatarPalettes.size
    return Brush.linearGradient(avatarPalettes[idx])
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    threads: List<ThreadSummary>,
    sims: List<SimInfo>,
    selectedIds: Set<Long>,
    searchQuery: String,
    activeFilter: InboxFilter,
    isDefaultSms: Boolean,
    dismissDefaultSmsBanner: Boolean,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onRequestDefaultSms: () -> Unit,
    onDismissDefaultSmsBanner: () -> Unit,
    onMarkAllRead: () -> Unit,
    onToggleSelectThread: (Long) -> Unit,
    onSelectAllVisible: (List<Long>) -> Unit,
    onClearSelection: () -> Unit,
    onBatchMarkRead: () -> Unit,
    onBatchArchive: () -> Unit,
    onBatchTrash: () -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (InboxFilter) -> Unit,
    onThreadClick: (ThreadSummary) -> Unit,
    onNewMessageClick: () -> Unit,
    onVaultClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onCopyOtp: (String) -> Unit,
    onTogglePin: (ThreadSummary) -> Unit,
    onToggleArchive: (ThreadSummary) -> Unit,
    onToggleVault: (ThreadSummary) -> Unit,
    onToggleBlock: (ThreadSummary) -> Unit,
    onToggleSpam: (ThreadSummary) -> Unit,
    onMarkThreadRead: (ThreadSummary) -> Unit,
    onMoveToTrash: (ThreadSummary) -> Unit,
    onRestoreFromTrash: (ThreadSummary) -> Unit,
    onEmptyTrash: () -> Unit,
    onDeleteThread: (Long) -> Unit
) {
    val totalUnread = remember(threads) {
        threads.filter { !it.isVaulted && !it.isArchived && !it.isSpam && !it.isTrashed }.sumOf { it.unreadCount }
    }
    val spamCount = remember(threads) {
        threads.count { !it.isVaulted && !it.isTrashed && (it.isSpam || it.isBlocked) }
    }
    val otpCount = remember(threads) {
        threads.count { !it.isVaulted && !it.isArchived && !it.isTrashed && it.detectedOtp != null }
    }
    val trashCount = remember(threads) {
        threads.count { !it.isVaulted && it.isTrashed }
    }

    val filteredThreads = remember(threads, searchQuery, activeFilter) {
        threads.filter { t ->
            if (t.isVaulted) return@filter false
            val matchesFilter = when (activeFilter) {
                InboxFilter.ALL -> !t.isTrashed && !t.isArchived && !t.isSpam && !t.isBlocked
                InboxFilter.UNREAD -> !t.isTrashed && !t.isArchived && !t.isSpam && !t.isBlocked && t.unreadCount > 0
                InboxFilter.OTP -> !t.isTrashed && !t.isArchived && !t.isSpam && t.detectedOtp != null
                InboxFilter.ARCHIVED -> !t.isTrashed && t.isArchived
                InboxFilter.SPAM -> !t.isTrashed && (t.isSpam || t.isBlocked)
                InboxFilter.TRASH -> t.isTrashed
            }
            if (!matchesFilter) return@filter false
            if (searchQuery.isBlank()) return@filter true
            t.displayTitle.contains(searchQuery, ignoreCase = true) ||
                t.address.contains(searchQuery, ignoreCase = true) ||
                t.snippet.contains(searchQuery, ignoreCase = true)
        }
    }

    val selectionMode = selectedIds.isNotEmpty()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Default.Close, contentDescription = "בטל בחירה")
                        }
                    },
                    title = {
                        Text(
                            "${selectedIds.size} נבחרו",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        IconButton(onClick = { onSelectAllVisible(filteredThreads.map { it.threadId }) }) {
                            Icon(Icons.Default.SelectAll, contentDescription = "בחר הכל")
                        }
                        IconButton(onClick = onBatchMarkRead) {
                            Icon(Icons.Default.DoneAll, contentDescription = "סמן כנקרא")
                        }
                        IconButton(onClick = onBatchArchive) {
                            Icon(Icons.Default.Archive, contentDescription = "ארכיון")
                        }
                        IconButton(onClick = onBatchTrash) {
                            Icon(Icons.Default.Delete, contentDescription = "סל מחזור")
                        }
                    }
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Forum,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    "מִסְרוֹן",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (totalUnread > 0) "$totalUnread הודעות שלא נקראו" else "הודעות מאובטחות • RCS / SMS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        if (totalUnread > 0) {
                            IconButton(onClick = onMarkAllRead) {
                                Icon(Icons.Default.DoneAll, contentDescription = "סמן הכל כנקרא")
                            }
                        }
                        IconButton(onClick = onVaultClick) {
                            Icon(Icons.Default.Lock, contentDescription = "כספת פרטית")
                        }
                        IconButton(onClick = onSettingsClick) {
                            Icon(Icons.Default.Settings, contentDescription = "הגדרות")
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!selectionMode) {
                ExtendedFloatingActionButton(
                    onClick = onNewMessageClick,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = RoundedCornerShape(18.dp),
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("התחל צ'אט", fontWeight = FontWeight.SemiBold) }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Sleek Search Pill
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = {
                    Text(
                        "חיפוש בהודעות, אנשי קשר או קודי אימות...",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        Icons.Default.Search,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "נקה")
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(24.dp)
            )

            if (!hasPermissions) {
                SetupBanner(
                    title = "נדרשות הרשאות SMS ואנשי קשר",
                    subtitle = "אשר הרשאות כדי ש-Misron יוכל לקרוא, לשלוח ולסנן ספאם",
                    buttonText = "אשר הרשאות",
                    onClick = onRequestPermissions
                )
            } else if (!isDefaultSms && !dismissDefaultSmsBanner) {
                SetupBanner(
                    title = "הגדר את מִסְרוֹן כאפליקציית ה-SMS הראשית",
                    subtitle = "כדי לקבל הודעות, לזהות OTP ולחסום ספאם אוטומטית",
                    buttonText = "הפוך לברירת מחדל",
                    onClick = onRequestDefaultSms,
                    onDismiss = onDismissDefaultSmsBanner
                )
            }

            // Active SIMs bar when multiple SIMs are present
            if (sims.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sims.forEach { sim ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.SimCard,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    sim.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Smart Category Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val chipColors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                FilterChip(
                    selected = activeFilter == InboxFilter.ALL,
                    onClick = { onFilterChange(InboxFilter.ALL) },
                    label = { Text("הכל") },
                    colors = chipColors
                )
                FilterChip(
                    selected = activeFilter == InboxFilter.UNREAD,
                    onClick = { onFilterChange(InboxFilter.UNREAD) },
                    label = { Text(if (totalUnread > 0) "לא נקראו ($totalUnread)" else "לא נקראו") },
                    colors = chipColors
                )
                FilterChip(
                    selected = activeFilter == InboxFilter.OTP,
                    onClick = { onFilterChange(InboxFilter.OTP) },
                    label = { Text(if (otpCount > 0) "קודי OTP ($otpCount)" else "קודי OTP") },
                    leadingIcon = {
                        Icon(Icons.Default.VerifiedUser, null, modifier = Modifier.size(16.dp))
                    },
                    colors = chipColors
                )
                FilterChip(
                    selected = activeFilter == InboxFilter.SPAM,
                    onClick = { onFilterChange(InboxFilter.SPAM) },
                    label = { Text(if (spamCount > 0) "ספאם ($spamCount)" else "ספאם") },
                    leadingIcon = {
                        Icon(Icons.Default.Shield, null, modifier = Modifier.size(16.dp))
                    },
                    colors = chipColors
                )
                FilterChip(
                    selected = activeFilter == InboxFilter.ARCHIVED,
                    onClick = { onFilterChange(InboxFilter.ARCHIVED) },
                    label = { Text("ארכיון") },
                    colors = chipColors
                )
                FilterChip(
                    selected = activeFilter == InboxFilter.TRASH,
                    onClick = { onFilterChange(InboxFilter.TRASH) },
                    label = { Text(if (trashCount > 0) "סל מחזור ($trashCount)" else "סל מחזור") },
                    leadingIcon = {
                        Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp))
                    },
                    colors = chipColors
                )
            }

            if (activeFilter == InboxFilter.TRASH && trashCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "שיחות בסל המחזור",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onEmptyTrash,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("רוקן סל מחזור")
                    }
                }
            }

            if (filteredThreads.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Forum,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (hasPermissions) "אין שיחות בקטגוריה זו" else "יש לאשר הרשאות כדי לטעון הודעות",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredThreads, key = { "thread_${it.threadId}_${it.isArchived}_${it.isTrashed}" }) { thread ->
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { it != SwipeToDismissBoxValue.Settled }
                        )
                        LaunchedEffect(dismissState.currentValue) {
                            when (dismissState.currentValue) {
                                SwipeToDismissBoxValue.StartToEnd -> {
                                    onToggleArchive(thread)
                                    dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                                }
                                SwipeToDismissBoxValue.EndToStart -> {
                                    if (thread.isTrashed) {
                                        onDeleteThread(thread.threadId)
                                    } else {
                                        onMoveToTrash(thread)
                                    }
                                    dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                                }
                                SwipeToDismissBoxValue.Settled -> {}
                            }
                        }
                        SwipeToDismissBox(
                            state = dismissState,
                            backgroundContent = {
                                val dir = dismissState.dismissDirection
                                val isDelete = dir == SwipeToDismissBoxValue.EndToStart
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(
                                            if (isDelete) MaterialTheme.colorScheme.errorContainer
                                            else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                        )
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = if (isDelete) Alignment.CenterEnd else Alignment.CenterStart
                                ) {
                                    Icon(
                                        imageVector = if (isDelete) Icons.Default.Delete else Icons.Default.Archive,
                                        contentDescription = if (isDelete) "מחיקה לסל מחזור" else "ארכיון",
                                        tint = if (isDelete) MaterialTheme.colorScheme.onErrorContainer
                                        else MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        ) {
                            ThreadRowCard(
                                thread = thread,
                                sims = sims,
                                isSelected = thread.threadId in selectedIds,
                                onClick = {
                                    if (selectionMode) onToggleSelectThread(thread.threadId)
                                    else onThreadClick(thread)
                                },
                                onLongClick = { onToggleSelectThread(thread.threadId) },
                                onCopyOtp = { thread.detectedOtp?.let(onCopyOtp) },
                                onTogglePin = { onTogglePin(thread) },
                                onToggleArchive = { onToggleArchive(thread) },
                                onToggleVault = { onToggleVault(thread) },
                                onToggleBlock = { onToggleBlock(thread) },
                                onToggleSpam = { onToggleSpam(thread) },
                                onMarkRead = { onMarkThreadRead(thread) },
                                onMoveToTrash = { onMoveToTrash(thread) },
                                onRestoreFromTrash = { onRestoreFromTrash(thread) },
                                onDelete = { onDeleteThread(thread.threadId) }
                            )
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SetupBanner(
    title: String,
    subtitle: String,
    buttonText: String,
    onClick: () -> Unit,
    onDismiss: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onClick, shape = RoundedCornerShape(14.dp)) {
                Text(buttonText)
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "סגור",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThreadRowCard(
    thread: ThreadSummary,
    sims: List<SimInfo>,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCopyOtp: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onToggleVault: () -> Unit,
    onToggleBlock: () -> Unit,
    onToggleSpam: () -> Unit,
    onMarkRead: () -> Unit,
    onMoveToTrash: () -> Unit,
    onRestoreFromTrash: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val simLabel = if (sims.size > 1) {
        sims.firstOrNull { it.subscriptionId == (thread.preferredSubId ?: thread.subscriptionId) }
            ?.let { "SIM ${it.slotIndex + 1}" }
    } else null

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                thread.unreadCount > 0 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                else -> MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = when {
                isSelected -> MaterialTheme.colorScheme.primary
                thread.unreadCount > 0 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            }
        ),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (thread.isSpam) {
                            Brush.linearGradient(listOf(Color(0xFFEF4444), Color(0xFFB91C1C)))
                        } else {
                            avatarGradientFor(thread.address)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White)
                } else if (thread.isSpam) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color.White)
                } else {
                    Text(
                        text = thread.displayTitle.take(1).uppercase(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = thread.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (thread.unreadCount > 0) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (thread.isPinned) {
                        Icon(
                            Icons.Default.PushPin,
                            contentDescription = "מוצמד",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = formatTimestamp(thread.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (thread.unreadCount > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = if (thread.unreadCount > 0) FontWeight.Bold else FontWeight.Normal
                    )
                }

                Spacer(Modifier.height(3.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = thread.snippet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (thread.unreadCount > 0) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (thread.unreadCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Badge(containerColor = MaterialTheme.colorScheme.primary) {
                            Text(
                                thread.unreadCount.toString(),
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (thread.detectedOtp != null || simLabel != null || thread.isSpam) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (thread.detectedOtp != null && !thread.isSpam) {
                            Surface(
                                onClick = onCopyOtp,
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        "העתק קוד: ${thread.detectedOtp}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                        if (simLabel != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    simLabel,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (thread.isSpam) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Warning,
                                        null,
                                        modifier = Modifier.size(12.dp),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "ספאם / פישינג",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "אפשרויות")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (thread.unreadCount > 0) {
                        DropdownMenuItem(
                            text = { Text("סמן כנקרא") },
                            leadingIcon = { Icon(Icons.Default.DoneAll, null) },
                            onClick = { menuOpen = false; onMarkRead() }
                        )
                    }
                    if (thread.isTrashed) {
                        DropdownMenuItem(
                            text = { Text("שחזר שיחה") },
                            leadingIcon = { Icon(Icons.Default.RestoreFromTrash, null) },
                            onClick = { menuOpen = false; onRestoreFromTrash() }
                        )
                        DropdownMenuItem(
                            text = { Text("מחק לצמיתות", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(if (thread.isPinned) "בטל הצמדה" else "הצמד שיחה") },
                            leadingIcon = { Icon(Icons.Default.PushPin, null) },
                            onClick = { menuOpen = false; onTogglePin() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (thread.isArchived) "הוצא מארכיון" else "העבר לארכיון") },
                            leadingIcon = { Icon(Icons.Default.Archive, null) },
                            onClick = { menuOpen = false; onToggleArchive() }
                        )
                        DropdownMenuItem(
                            text = { Text("העבר לכספת הפרטית") },
                            leadingIcon = { Icon(Icons.Default.Lock, null) },
                            onClick = { menuOpen = false; onToggleVault() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (thread.isSpam) "סמן כלא ספאם" else "דווח כספאם") },
                            leadingIcon = { Icon(Icons.Default.Report, null) },
                            onClick = { menuOpen = false; onToggleSpam() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (thread.isBlocked) "בטל חסימה" else "חסום שולח") },
                            leadingIcon = { Icon(Icons.Default.Block, null) },
                            onClick = { menuOpen = false; onToggleBlock() }
                        )
                        DropdownMenuItem(
                            text = { Text("העבר לסל מחזור", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menuOpen = false; onMoveToTrash() }
                        )
                    }
                }
            }
        }
    }
}

private fun formatTimestamp(ts: Long): String {
    if (ts <= 0L) return ""
    val now = System.currentTimeMillis()
    val diff = now - ts
    val fmt = if (diff < 24 * 60 * 60 * 1000L) {
        SimpleDateFormat("HH:mm", Locale.getDefault())
    } else {
        SimpleDateFormat("dd/MM", Locale.getDefault())
    }
    return fmt.format(Date(ts))
}
