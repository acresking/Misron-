package com.smshive.app.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.provider.Telephony
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import com.smshive.app.ui.screens.ChatScreen
import com.smshive.app.ui.screens.HiveScreen
import com.smshive.app.ui.screens.InboxScreen
import com.smshive.app.ui.screens.ProtocolsScreen
import com.smshive.app.ui.screens.SettingsScreen
import com.smshive.app.ui.screens.VaultScreen
import com.smshive.app.ui.theme.SmsHiveTheme

private enum class Screen {
    INBOX, CHAT, HIVE, VAULT, SETTINGS, PROTOCOLS
}

class MainActivity : FragmentActivity() {

    private lateinit var vm: MainViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        vm = ViewModelProvider(this)[MainViewModel::class.java]

        setContent {
            val settings by vm.settings.collectAsState()

            SmsHiveTheme(themeMode = settings.themeMode) {
                MisronRoot(
                    vm = vm,
                    onRequestBiometric = { onSuccess -> showBiometricPrompt(onSuccess) },
                    onOpenAppSettings = { openAppPermissionsSettings() },
                    shouldShowRationale = { perm ->
                        ActivityCompat.shouldShowRequestPermissionRationale(this, perm)
                    },
                    requestDefaultSms = { launcher ->
                        launchDefaultSmsDialog(launcher)
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::vm.isInitialized) {
            vm.refreshPermissionsAndDefault()
        }
    }

    private fun launchDefaultSmsDialog(
        launcher: androidx.activity.result.ActivityResultLauncher<Intent>
    ) {
        val launched = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS) && !rm.isRoleHeld(RoleManager.ROLE_SMS)) {
                    launcher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_SMS))
                    return@runCatching true
                }
            }
            val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName)
            launcher.launch(intent)
            true
        }.getOrDefault(false)

        if (!launched) {
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            }.onFailure {
                Toast.makeText(this, "פתח הגדרות > אפליקציות ברירת מחדל > SMS", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openAppPermissionsSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }
    }

    private fun showBiometricPrompt(onSuccess: () -> Unit) {
        runCatching {
            val executor = ContextCompat.getMainExecutor(this)
            val prompt = BiometricPrompt(
                this,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onSuccess()
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("פתיחת כספת פרטית")
                .setSubtitle("אמת זהות כדי לצפות בהודעות מוסתרות")
                .setNegativeButtonText("ביטול")
                .build()
            prompt.authenticate(info)
        }
    }
}

@Composable
private fun MisronRoot(
    vm: MainViewModel,
    onRequestBiometric: (onSuccess: () -> Unit) -> Unit,
    onOpenAppSettings: () -> Unit,
    shouldShowRationale: (String) -> Boolean,
    requestDefaultSms: (androidx.activity.result.ActivityResultLauncher<Intent>) -> Unit
) {
    val settings by vm.settings.collectAsState()
    val threads by vm.threads.collectAsState()
    val isLoadingThreads by vm.isLoadingThreads.collectAsState()
    val sims by vm.sims.collectAsState()
    val contacts by vm.contacts.collectAsState()
    val selectedThreadIds by vm.selectedThreadIds.collectAsState()
    val hiveState by vm.hiveState.collectAsState()
    val queuedCount by vm.queuedSyncCount.collectAsState()
    val templates by vm.templates.collectAsState()
    val scheduled by vm.scheduledMessages.collectAsState()
    val spamRules by vm.spamRules.collectAsState()
    val messages by vm.currentMessages.collectAsState()
    val searchQuery by vm.searchQuery.collectAsState()
    val activeFilter by vm.activeFilter.collectAsState()
    val vaultUnlocked by vm.vaultUnlocked.collectAsState()
    val isDefaultSms by vm.isDefaultSms.collectAsState()
    val hasPermissions by vm.hasPermissions.collectAsState()
    val hiveTestStatus by vm.hiveTestStatus.collectAsState()

    var currentScreen by remember { mutableStateOf(Screen.INBOX) }
    var activeThreadId by remember { mutableLongStateOf(-1L) }
    var activeAddress by remember { mutableStateOf("") }
    var activeTitle by remember { mutableStateOf("") }
    var activeSubId by remember { mutableIntStateOf(-1) }
    var askedOnce by remember { mutableStateOf(false) }
    var showNewGroupDialog by remember { mutableStateOf(false) }

    val requiredPerms = remember {
        buildList {
            add(Manifest.permission.READ_SMS)
            add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.RECEIVE_SMS)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(Manifest.permission.READ_PHONE_NUMBERS)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        vm.refreshPermissionsAndDefault()
        val anySmsDenied = results[Manifest.permission.READ_SMS] == false ||
            results[Manifest.permission.SEND_SMS] == false
        if (anySmsDenied && askedOnce && !shouldShowRationale(Manifest.permission.READ_SMS)) {
            onOpenAppSettings()
        }
        askedOnce = true
    }

    val defaultSmsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        vm.refreshPermissionsAndDefault()
    }

    // Automatically prompt for permissions on first launch if missing
    LaunchedEffect(hasPermissions) {
        if (!hasPermissions && !askedOnce) {
            askedOnce = true
            permLauncher.launch(requiredPerms)
        }
    }

    when (currentScreen) {
        Screen.INBOX -> InboxScreen(
            threads = threads,
            isLoadingThreads = isLoadingThreads,
            sims = sims,
            selectedIds = selectedThreadIds,
            searchQuery = searchQuery,
            activeFilter = activeFilter,
            isDefaultSms = isDefaultSms,
            dismissDefaultSmsBanner = settings.dismissDefaultSmsBanner,
            hasPermissions = hasPermissions,
            userName = settings.userName,
            userAvatarEmoji = settings.userAvatarEmoji,
            userPhotoUri = settings.userPhotoUri,
            onSaveUserProfile = vm::setUserProfile,
            onRequestPermissions = {
                if (askedOnce && !shouldShowRationale(Manifest.permission.READ_SMS)) {
                    onOpenAppSettings()
                } else {
                    permLauncher.launch(requiredPerms)
                }
            },
            onRequestDefaultSms = { requestDefaultSms(defaultSmsLauncher) },
            onDismissDefaultSmsBanner = vm::dismissDefaultSmsBanner,
            onMarkAllRead = vm::markAllRead,
            onToggleSelectThread = vm::toggleSelectThread,
            onSelectAllVisible = vm::selectAllThreads,
            onClearSelection = vm::clearSelection,
            onBatchMarkRead = vm::batchMarkRead,
            onBatchArchive = vm::batchArchive,
            onBatchTrash = vm::batchTrash,
            onSearchChange = vm::setSearchQuery,
            onFilterChange = vm::setFilter,
            onThreadClick = { t ->
                activeThreadId = t.threadId
                activeAddress = t.address
                activeTitle = t.displayTitle
                activeSubId = t.preferredSubId ?: t.subscriptionId
                vm.openThread(t.threadId, t.address)
                currentScreen = Screen.CHAT
            },
            onNewMessageClick = {
                activeThreadId = -1L
                activeAddress = ""
                activeTitle = "הודעה חדשה"
                activeSubId = -1
                currentScreen = Screen.CHAT
            },
            onNewGroupClick = { showNewGroupDialog = true },
            onVaultClick = { currentScreen = Screen.VAULT },
            onSettingsClick = { currentScreen = Screen.SETTINGS },
            onCopyOtp = vm::copyOtp,
            onTogglePin = vm::togglePin,
            onToggleArchive = vm::toggleArchive,
            onToggleVault = vm::toggleVault,
            onToggleBlock = vm::toggleBlock,
            onToggleSpam = vm::toggleSpam,
            onMarkThreadRead = vm::markThreadRead,
            onMoveToTrash = vm::moveToTrash,
            onRestoreFromTrash = vm::restoreFromTrash,
            onEmptyTrash = vm::emptyTrash,
            onDeleteThread = vm::deleteThread
        )

        Screen.CHAT -> {
            val thread = threads.firstOrNull { it.threadId == activeThreadId }
            val group = activeAddress.contains(',')
            val appearance by remember(activeThreadId) { vm.chatAppearance(activeThreadId) }.collectAsState(initial = null)
            val starredMessages by remember(activeThreadId) { vm.starredMessages(activeThreadId) }.collectAsState(initial = emptySet())
            ChatScreen(
                title = activeTitle,
                address = activeAddress,
                messages = if (activeThreadId != 0L) messages else emptyList(),
                sims = sims,
                contacts = contacts,
                initialSubId = activeSubId,
                templates = templates,
                wallpaper = appearance?.first ?: settings.chatWallpaper,
                bubbleAccent = appearance?.second ?: settings.bubbleAccent,
                onBack = {
                    vm.closeActiveThread()
                    currentScreen = Screen.INBOX
                },
                onSend = { addr, body, subId ->
                    if (group) {
                        vm.sendGroupSms(activeAddress.split(','), activeTitle, body, subId, useMms = activeThreadId > 0)
                    } else vm.sendSms(addr, body, subId) { newThreadId ->
                        if (activeThreadId == 0L || activeThreadId == -1L) {
                            if (newThreadId != 0L) {
                                activeThreadId = newThreadId
                                activeAddress = addr
                                activeTitle = addr
                            }
                        }
                    }
                },
                onSendAttachment = { addr, body, mediaUri, _, subId ->
                    vm.sendRichAttachment(addr, body, mediaUri, subId) { newThreadId ->
                        if (activeThreadId == 0L || activeThreadId == -1L) {
                            if (newThreadId != 0L) {
                                activeThreadId = newThreadId
                                activeAddress = addr
                                activeTitle = addr
                            }
                        }
                    }
                },
                onSchedule = vm::scheduleSms,
                onCopyOtp = vm::copyOtp,
                onCopyMessage = vm::copyText,
                onDeleteMessage = { msgId ->
                    if (activeThreadId != 0L) vm.deleteMessage(msgId, activeThreadId)
                },
                onUseTemplate = vm::useTemplate,
                onChangeAppearance = { wallpaper, accent -> vm.setChatAppearance(activeThreadId, wallpaper, accent) },
                notificationsMuted = thread?.isMuted ?: false,
                onMuteNotifications = thread?.let { summary -> { muted -> vm.setThreadMuted(summary, muted) } },
                onNewGroup = { showNewGroupDialog = true },
                isGroup = group,
                isMmsGroup = group && activeThreadId > 0,
                starredMessages = starredMessages,
                onToggleStar = { messageId -> vm.toggleStarredMessage(activeThreadId, messageId) },
                onArchive = thread?.let { item -> { vm.toggleArchive(item) } },
                onBlock = thread?.let { item -> { vm.toggleBlock(item) } },
                isArchived = thread?.isArchived == true,
                isBlocked = thread?.isBlocked == true
            )
        }

        Screen.HIVE -> HiveScreen(
            settings = settings,
            hiveState = hiveState,
            queuedCount = queuedCount,
            sims = sims,
            testStatus = hiveTestStatus,
            onBack = { currentScreen = Screen.SETTINGS },
            onTestConnection = vm::testHiveConnection,
            onSave = vm::saveHiveConfig,
            onSyncHistoryNow = vm::syncHistoryNow
        )

        Screen.VAULT -> VaultScreen(
            hasPinConfigured = settings.vaultPinHash.isNotBlank(),
            isUnlocked = vaultUnlocked,
            vaultedThreads = threads.filter { it.isVaulted },
            onBack = { currentScreen = Screen.INBOX },
            onSetPin = vm::setVaultPin,
            onVerifyPin = vm::tryUnlockVault,
            onRequestBiometric = {
                onRequestBiometric { vm.unlockVaultBiometric() }
            },
            onLockVault = vm::lockVault,
            onThreadClick = { t ->
                activeThreadId = t.threadId
                activeAddress = t.address
                activeTitle = t.displayTitle
                activeSubId = t.preferredSubId ?: t.subscriptionId
                vm.openThread(t.threadId, t.address)
                currentScreen = Screen.CHAT
            },
            onRemoveFromVault = vm::toggleVault
        )

        Screen.SETTINGS -> SettingsScreen(
            settings = settings,
            spamRules = spamRules,
            templates = templates,
            scheduledMessages = scheduled,
            onBack = { currentScreen = Screen.INBOX },
            onOpenHive = { currentScreen = Screen.HIVE },
            onOpenProtocols = { currentScreen = Screen.PROTOCOLS },
            onThemeChange = vm::setThemeMode,
            onOtpChange = vm::setOtpSettings,
            onSpamShieldChange = vm::setSpamShield,
            onAddSpamRule = { pattern, isSender ->
                vm.addSpamRule(pattern, isSender, isRegex = false, reason = "חסימה ידנית")
            },
            onDeleteSpamRule = vm::deleteSpamRule,
            onAddTemplate = vm::addTemplate,
            onDeleteTemplate = vm::deleteTemplate,
            onDeleteScheduled = vm::deleteScheduled
        )

        Screen.PROTOCOLS -> ProtocolsScreen(
            onBack = { currentScreen = Screen.SETTINGS },
            onOpenHive = { currentScreen = Screen.HIVE }
        )
    }

    if (showNewGroupDialog) {
        NewGroupDialog(
            contacts = contacts,
            onDismiss = { showNewGroupDialog = false },
            onCreateGroup = { members, groupName, firstMsg, useMms ->
                showNewGroupDialog = false
                vm.sendGroupSms(members, groupName, firstMsg, -1, useMms) { gid, title ->
                    activeThreadId = gid
                    activeAddress = members.joinToString(",")
                    activeTitle = title
                    currentScreen = Screen.CHAT
                }
            }
        )
    }
}

@Composable
private fun NewGroupDialog(
    contacts: List<com.smshive.app.data.model.DeviceContact>,
    onDismiss: () -> Unit,
    onCreateGroup: (members: List<String>, groupName: String, firstMsg: String, useMms: Boolean) -> Unit
) {
    var groupName by remember { mutableStateOf("") }
    var firstMsg by remember { mutableStateOf("") }
    var selectedNumbers by remember { mutableStateOf(setOf<String>()) }
    var query by remember { mutableStateOf("") }
    var useMms by remember { mutableStateOf(true) }
    val shownContacts = remember(contacts, query) {
        contacts.filter { it.name.contains(query, true) || it.phoneNumber.contains(query) }
    }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { androidx.compose.material3.Text("יצירת קבוצה חדשה") },
        text = {
            androidx.compose.foundation.layout.Column(
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
            ) {
                androidx.compose.material3.OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { androidx.compose.material3.Text("שם הקבוצה") },
                    singleLine = true
                )
                androidx.compose.material3.OutlinedTextField(
                    value = firstMsg,
                    onValueChange = { firstMsg = it },
                    label = { androidx.compose.material3.Text("הודעה ראשונה לקבוצה") }
                )
                androidx.compose.material3.OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { androidx.compose.material3.Text("חיפוש משתתפים") },
                    singleLine = true
                )
                androidx.compose.foundation.layout.Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Switch(checked = useMms, onCheckedChange = { useMms = it })
                    androidx.compose.material3.Text(
                        if (useMms) "  שיחת MMS קבוצתית" else "  SMS נפרד לכל משתתף"
                    )
                }
                androidx.compose.material3.Text("${selectedNumbers.size} משתתפים")
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                ) {
                    items(shownContacts.size) { idx ->
                        val c = shownContacts[idx]
                        val checked = c.phoneNumber in selectedNumbers
                        androidx.compose.material3.Surface(
                            onClick = {
                                selectedNumbers = if (checked) selectedNumbers - c.phoneNumber
                                else selectedNumbers + c.phoneNumber
                            }
                        ) {
                            androidx.compose.foundation.layout.Row(
                                modifier = androidx.compose.ui.Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                androidx.compose.material3.Checkbox(
                                    checked = checked,
                                    onCheckedChange = null
                                )
                                androidx.compose.material3.Text("${c.name} (${c.phoneNumber})")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.Button(
                enabled = selectedNumbers.size >= 2 && firstMsg.isNotBlank(),
                onClick = { onCreateGroup(selectedNumbers.toList(), groupName.trim(), firstMsg.trim(), useMms) }
            ) { androidx.compose.material3.Text("צור ושלח") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                androidx.compose.material3.Text("ביטול")
            }
        }
    )
}
