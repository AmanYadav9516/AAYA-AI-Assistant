package com.aaya.assistant.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aaya.assistant.AayaApplication
import com.aaya.assistant.data.model.*
import com.aaya.assistant.data.remote.GeminiClient
import com.aaya.assistant.engine.audio.*
import com.aaya.assistant.data.local.QuoteLibrary
import com.aaya.assistant.engine.contacts.MultilingualContactMatcher
import com.aaya.assistant.engine.festival.FestivalManager
import com.aaya.assistant.engine.router.CommandRouter
import com.aaya.assistant.engine.sensor.ShakeDetectorService
import com.aaya.assistant.engine.wellness.HydrationReceiver
import com.aaya.assistant.ui.assistant.GlowingVoiceOrb
import com.aaya.assistant.ui.assistant.VoiceOverlaySheet
import com.aaya.assistant.ui.festival.FestivalGreetingDialog
import com.aaya.assistant.ui.memory.MemoryDashboardScreen
import com.aaya.assistant.ui.notes.NotesAndScheduleScreen
import com.aaya.assistant.ui.permissions.PermissionWizardScreen
import com.aaya.assistant.ui.settings.ApiSettingsScreen
import com.aaya.assistant.ui.settings.VoiceCustomizerDialog
import com.aaya.assistant.ui.systum.AayaSystumScreen
import com.aaya.assistant.ui.wallpaper.WallpaperStudioScreen
import com.aaya.assistant.ui.music.AudioJamDialog
import com.aaya.assistant.ui.assistant.AmbientMusicPill
import com.aaya.assistant.ui.theme.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {

    private lateinit var speechRecognizer: StreamingSpeechRecognizer
    private lateinit var ttsManager: TextToSpeechManager
    private lateinit var commandRouter: CommandRouter

    private var assistantState by mutableStateOf(AssistantState())
    private var audioLevelRms by mutableFloatStateOf(0f)
    private var showVoiceSheet by mutableStateOf(false)
    private var showAayaTunes by mutableStateOf(false)
    private var showWallpaperStudio by mutableStateOf(false)
    private var showAudioJamDialog by mutableStateOf(false)
    private var currentNavIndex by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as AayaApplication
        val prefs = app.preferenceManager
        val geminiClient = GeminiClient(prefs)
        val contactMatcher = MultilingualContactMatcher(this)

        ttsManager = TextToSpeechManager(this, object : TtsCallback {
            override fun onSpeechStarted() {
                assistantState = assistantState.copy(voiceState = VoiceState.SPEAKING)
            }

            override fun onSpeechFinished() {
                assistantState = assistantState.copy(voiceState = VoiceState.IDLE)
            }

            override fun onSpeechError(error: String) {
                assistantState = assistantState.copy(voiceState = VoiceState.ERROR)
            }
        })

        speechRecognizer = StreamingSpeechRecognizer(this, object : SpeechRecognitionCallback {
            override fun onReady() {
                assistantState = assistantState.copy(voiceState = VoiceState.LISTENING)
            }

            override fun onAudioLevelChanged(rmsDb: Float) {
                audioLevelRms = rmsDb
            }

            override fun onPartialTranscript(text: String) {
                assistantState = assistantState.copy(streamingTranscript = text)
            }

            override fun onFinalTranscript(text: String, confidence: Float) {
                assistantState = assistantState.copy(
                    voiceState = VoiceState.PROCESSING,
                    streamingTranscript = text,
                    confidenceScore = confidence
                )
                processVoiceCommand(text)
            }

            override fun onError(errorMessage: String) {
                assistantState = assistantState.copy(
                    voiceState = VoiceState.ERROR,
                    finalResponseText = errorMessage
                )
            }
        })

        commandRouter = CommandRouter(this, ttsManager, geminiClient, contactMatcher)

        // Start background shake detector service if enabled and setup complete
        try {
            if (prefs.isShakeEnabled && prefs.isInitialSetupDone) {
                ShakeDetectorService.start(this)
            }
        } catch (t: Throwable) {
            // Safeguarded against Android 14 FGS restrictions
        }

        // Start background wake-word listening service if enabled, setup done, and mic permission granted
        try {
            val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (prefs.isWakeWordEnabled && prefs.isInitialSetupDone && hasMic) {
                com.aaya.assistant.engine.service.WakeWordForegroundService.start(this)
            }
        } catch (t: Throwable) {
            // Safeguarded
        }

        // Schedule proactive hydration & rest guardian reminders
        try {
            if (prefs.isWaterReminderEnabled) {
                HydrationReceiver.scheduleNext(this)
            }
        } catch (t: Throwable) {
            // Ignore
        }

        handleVoiceTriggerIntent(intent)

        setContent {
            AayaTheme {
                MainAppScaffold(
                    assistantState = assistantState,
                    audioLevelRms = audioLevelRms,
                    showVoiceSheet = showVoiceSheet,
                    showAayaTunes = showAayaTunes,
                    showWallpaperStudio = showWallpaperStudio,
                    showAudioJamDialog = showAudioJamDialog,
                    currentNavIndex = currentNavIndex,
                    onNavIndexChange = { currentNavIndex = it },
                    ttsManager = ttsManager,
                    onOpenAayaTunes = { showAayaTunes = true },
                    onCloseAayaTunes = { showAayaTunes = false },
                    onOpenWallpaperStudio = { showWallpaperStudio = true },
                    onCloseWallpaperStudio = { showWallpaperStudio = false },
                    onOpenAudioJam = { showAudioJamDialog = true },
                    onCloseAudioJam = { showAudioJamDialog = false },
                    onToggleVoiceSession = { toggleVoiceListening() },
                    onStopSpeech = { ttsManager.stop() },
                    onSuggestionClicked = { suggestion ->
                        assistantState = assistantState.copy(streamingTranscript = suggestion)
                        processVoiceCommand(suggestion)
                    },
                    onDismissVoiceSheet = {
                        speechRecognizer.stopListening()
                        ttsManager.stop()
                        showVoiceSheet = false
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleVoiceTriggerIntent(intent)
    }

    private fun handleVoiceTriggerIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_TRIGGER_VOICE, false) == true) {
            showVoiceSheet = true
            startVoiceListening()
        }
        when (intent?.getStringExtra("OPEN_SCREEN")) {
            "AAYA_TUNES" -> showAayaTunes = true
            "WALLPAPER_STUDIO" -> showWallpaperStudio = true
            "AUDIO_JAM" -> showAudioJamDialog = true
            "AAYA_SYSTUM" -> currentNavIndex = 1
        }
    }

    private fun toggleVoiceListening() {
        if (speechRecognizer.isCurrentlyListening()) {
            speechRecognizer.stopListening()
            assistantState = assistantState.copy(voiceState = VoiceState.IDLE)
        } else {
            startVoiceListening()
        }
    }

    private fun startVoiceListening() {
        ttsManager.stop()
        showVoiceSheet = true
        assistantState = assistantState.copy(
            voiceState = VoiceState.LISTENING,
            streamingTranscript = "",
            finalResponseText = "",
            executedActionDescription = ""
        )
        speechRecognizer.startListening()
    }

    private fun processVoiceCommand(commandText: String) {
        if (commandText.isBlank()) return
        lifecycleScope.launch {
            val result = commandRouter.routeAndExecute(commandText)
            assistantState = assistantState.copy(
                finalResponseText = result.speechResponse,
                executedActionDescription = result.actionSummary ?: ""
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        speechRecognizer.stopListening()
        ttsManager.shutdown()
    }

    companion object {
        const val EXTRA_TRIGGER_VOICE = "extra_trigger_voice"
    }
}

@Composable
fun MainAppScaffold(
    assistantState: AssistantState,
    audioLevelRms: Float,
    showVoiceSheet: Boolean,
    showAayaTunes: Boolean = false,
    showWallpaperStudio: Boolean = false,
    showAudioJamDialog: Boolean = false,
    currentNavIndex: Int = 0,
    onNavIndexChange: (Int) -> Unit = {},
    ttsManager: TextToSpeechManager,
    onOpenAayaTunes: () -> Unit = {},
    onCloseAayaTunes: () -> Unit = {},
    onOpenWallpaperStudio: () -> Unit = {},
    onCloseWallpaperStudio: () -> Unit = {},
    onOpenAudioJam: () -> Unit = {},
    onCloseAudioJam: () -> Unit = {},
    onToggleVoiceSession: () -> Unit,
    onStopSpeech: () -> Unit,
    onSuggestionClicked: (String) -> Unit,
    onDismissVoiceSheet: () -> Unit
) {
    val app = AayaApplication.instance
    var showLoginScreen by remember { mutableStateOf(!app.preferenceManager.isLoggedIn && !app.preferenceManager.isGuestUser) }
    var showAgreementDialog by remember { mutableStateOf(!app.preferenceManager.hasAcceptedAgreement) }
    var showPermissionsSetup by remember { mutableStateOf(!app.preferenceManager.isInitialSetupDone) }
    val scope = rememberCoroutineScope()

    if (showLoginScreen) {
        com.aaya.assistant.ui.auth.LoginScreen(
            userManager = app.firebaseUserManager,
            onContinue = {
                showLoginScreen = false
            }
        )
        return
    }

    if (showAgreementDialog) {
        com.aaya.assistant.ui.onboarding.UserAgreementDialog(
            onAccept = {
                app.preferenceManager.hasAcceptedAgreement = true
                showAgreementDialog = false
            }
        )
    }

    if (showPermissionsSetup) {
        com.aaya.assistant.ui.permissions.PermissionWizardScreen(
            onAllGranted = {
                app.preferenceManager.isInitialSetupDone = true
                showPermissionsSetup = false
            }
        )
        return
    }

    if (showWallpaperStudio) {
        WallpaperStudioScreen(onBack = onCloseWallpaperStudio)
        return
    }

    if (showAayaTunes) {
        com.aaya.assistant.ui.music.AayaTunesScreen(
            onBack = onCloseAayaTunes,
            onOpenAudioJam = onOpenAudioJam
        )
        return
    }

    if (showAudioJamDialog) {
        AudioJamDialog(onDismiss = onCloseAudioJam)
    }

    if (app.preferenceManager.isUserBlocked) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("⚠️ Account Suspended", color = ErrorRed, fontWeight = FontWeight.Bold) },
            text = { Text(app.preferenceManager.userBlockedReason.ifBlank { "Your account has been temporarily disabled by the administrator. Please contact support." }, color = TextPrimary) },
            confirmButton = {}
        )
    }

    androidx.activity.compose.BackHandler(enabled = showVoiceSheet || currentNavIndex != 0) {
        if (showVoiceSheet) {
            onDismissVoiceSheet()
        } else if (currentNavIndex != 0) {
            onNavIndexChange(0)
        }
    }

    var showVoiceCustomizer by remember { mutableStateOf(false) }
    var selectedFestivalForDialog by remember { mutableStateOf<com.aaya.assistant.data.model.FestivalModel?>(null) }

    val memories by app.database.aayaDao().getAllMemory().collectAsState(initial = emptyList())
    val routines by app.database.aayaDao().getAllRoutines().collectAsState(initial = emptyList())
    val vips by app.database.aayaDao().getAllVipContacts().collectAsState(initial = emptyList())
    val notes by app.database.aayaDao().getAllNotes().collectAsState(initial = emptyList())
    val shoppingList by app.database.aayaDao().getNotesByCategory("Shopping").collectAsState(initial = emptyList())
    val expenses by app.database.aayaDao().getAllExpenses().collectAsState(initial = emptyList())
    val scheduledTasks by app.database.aayaDao().getPendingScheduledTasks().collectAsState(initial = emptyList())
    val auditLogs by app.database.aayaDao().getRecentAuditLogs().collectAsState(initial = emptyList())

    val pendingReplyPopup by com.aaya.assistant.engine.comm.IntelligentReplyAssistant.pendingReplyPopup.collectAsState()
    var showWhatsNewModal by remember { mutableStateOf(false) }
    var whatsNewTab by remember { mutableIntStateOf(0) }

    pendingReplyPopup?.let { replyReq ->
        com.aaya.assistant.ui.comm.ReplyAssistantDialog(
            request = replyReq,
            onDismiss = { com.aaya.assistant.engine.comm.IntelligentReplyAssistant.dismissDraftPopup() }
        )
    }

    if (showWhatsNewModal) {
        com.aaya.assistant.ui.systum.WhatsNewAndUpcomingDialog(
            initialTab = whatsNewTab,
            onDismiss = { showWhatsNewModal = false }
        )
    }

    if (showVoiceCustomizer) {
        VoiceCustomizerDialog(
            ttsManager = ttsManager,
            onDismiss = { showVoiceCustomizer = false }
        )
    }

    selectedFestivalForDialog?.let { festival ->
        FestivalGreetingDialog(
            festival = festival,
            onDismiss = { selectedFestivalForDialog = null }
        )
    }

    Scaffold(
        containerColor = DeepIndigoBg,
        bottomBar = {
            // Floating Liquid-Glass Blur Window Dock
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xFF101436).copy(alpha = 0.86f),
                    border = androidx.compose.foundation.BorderStroke(
                        1.2.dp,
                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                            listOf(NeonCyan.copy(alpha = 0.65f), RadiantPurple.copy(alpha = 0.6f), ElectricViolet.copy(alpha = 0.65f))
                        )
                    ),
                    shadowElevation = 22.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val navItems = listOf(
                            Triple(0, "AAYA", Icons.Default.GraphicEq),
                            Triple(1, "SYSTUM", Icons.Default.Tune),
                            Triple(2, "Hub", Icons.Default.EventNote),
                            Triple(3, "Memory", Icons.Default.Psychology),
                            Triple(4, "Settings", Icons.Default.Settings)
                        )
                        navItems.forEach { (idx, label, icon) ->
                            val selected = currentNavIndex == idx
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(
                                        if (selected) NeonCyan.copy(alpha = 0.16f)
                                        else Color.Transparent
                                    )
                                    .border(
                                        width = if (selected) 1.dp else 0.dp,
                                        color = if (selected) NeonCyan.copy(alpha = 0.5f) else Color.Transparent,
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                    .clickable { onNavIndexChange(idx) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint = if (selected) NeonCyan else TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = label,
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                    color = if (selected) NeonCyan else TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(DeepIndigoBg)
        ) {
            when (currentNavIndex) {
                0 -> HomeScreen(
                    isListening = assistantState.voiceState == VoiceState.LISTENING,
                    audioLevelRms = audioLevelRms,
                    totalRequests = app.preferenceManager.totalApiRequests,
                    nextTask = scheduledTasks.firstOrNull(),
                    onOrbClick = onToggleVoiceSession,
                    onOpenFeature = { query -> onSuggestionClicked(query) },
                    onOpenAayaTunes = onOpenAayaTunes,
                    onOpenSystum = { onNavIndexChange(1) },
                    onOpenWallpapers = onOpenWallpaperStudio,
                    onOpenAudioJam = onOpenAudioJam,
                    onNavigateToHub = { onNavIndexChange(2) },
                    onOpenVoiceStudio = { showVoiceCustomizer = true },
                    onOpenFestivalCard = { fest -> selectedFestivalForDialog = fest },
                    onSpeakQuote = { quoteText -> ttsManager.speak(quoteText) },
                    onOpenWhatsNew = {
                        whatsNewTab = 0
                        showWhatsNewModal = true
                    },
                    onOpenUpcoming = {
                        whatsNewTab = 1
                        showWhatsNewModal = true
                    }
                )
                1 -> AayaSystumScreen(
                    onOpenTunes = onOpenAayaTunes,
                    onOpenWallpapers = onOpenWallpaperStudio,
                    onSpeakText = { ttsManager.speak(it) }
                )
                2 -> NotesAndScheduleScreen(
                    notes = notes,
                    shoppingList = shoppingList,
                    expenses = expenses,
                    scheduledTasks = scheduledTasks,
                    auditLogs = auditLogs,
                    onToggleShoppingItem = { item ->
                        scope.launch {
                            app.database.aayaDao().updateNote(item.copy(isCompleted = !item.isCompleted))
                        }
                    },
                    onDeleteNote = { item -> scope.launch { app.database.aayaDao().deleteNote(item) } },
                    onDeleteExpense = { exp -> scope.launch { app.database.aayaDao().deleteExpense(exp) } },
                    onDeleteScheduledTask = { task -> scope.launch { app.database.aayaDao().deleteScheduledTask(task) } },
                    onAddNote = { title, content, cat ->
                        scope.launch {
                            app.database.aayaDao().insertNote(
                                NoteItem(title = title, content = content, category = cat)
                            )
                        }
                    },
                    onAddExpense = { amount, cat, desc ->
                        scope.launch {
                            app.database.aayaDao().insertExpense(
                                ExpenseItem(amount = amount, category = cat, description = desc)
                            )
                        }
                    }
                )
                3 -> MemoryDashboardScreen(
                    memories = memories,
                    routines = routines,
                    vipContacts = vips,
                    onDeleteMemory = { item -> scope.launch { app.database.aayaDao().deleteMemory(item) } },
                    onToggleRoutine = { routine -> scope.launch { app.database.aayaDao().updateRoutine(routine) } },
                    onDeleteVip = { vip -> scope.launch { app.database.aayaDao().deleteVipContact(vip) } },
                    onAddMemory = { k, v, cat -> scope.launch { app.database.aayaDao().insertMemory(MemoryItem(category = cat, key = k, value = v)) } },
                    onAddVip = { name, phone, rel -> scope.launch { app.database.aayaDao().insertVipContact(VipContact(name = name, phoneNumber = phone, relationship = rel)) } }
                )
                4 -> ApiSettingsScreen(
                    onLogout = {
                        showLoginScreen = true
                    }
                )
            }

            // Ambient Dynamic Island Music Pill
            val musicPlayer = remember { AayaMusicPlayer.getInstance(app) }
            val currentSong by musicPlayer.currentSong.collectAsState()
            val isMusicPlaying by musicPlayer.isPlaying.collectAsState()
            val jamServer = remember { AudioJamServer.getInstance() }
            val isJamActive by jamServer.isBroadcasting.collectAsState()

            if (currentSong != null || isJamActive) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .align(Alignment.BottomCenter)
                ) {
                    AmbientMusicPill(
                        currentSong = currentSong ?: com.aaya.assistant.data.model.SongItem(
                            id = "jam_live",
                            title = "Audio Jam Broadcasting",
                            artist = "Local Wi-Fi Stream",
                            audioUrl = ""
                        ),
                        isPlaying = isMusicPlaying || isJamActive,
                        onOpenPlayer = onOpenAayaTunes
                    )
                }
            }

            // Floating Assistant Voice Overlay Sheet
            if (showVoiceSheet) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DeepIndigoBg.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    VoiceOverlaySheet(
                        voiceState = assistantState.voiceState,
                        streamingTranscript = assistantState.streamingTranscript,
                        responseText = assistantState.finalResponseText,
                        actionSummary = assistantState.executedActionDescription,
                        audioLevelRms = audioLevelRms,
                        onOrbClick = onToggleVoiceSession,
                        onStopSpeechClick = onStopSpeech,
                        onSuggestionClick = onSuggestionClicked,
                        onDismiss = onDismissVoiceSheet
                    )
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    isListening: Boolean,
    audioLevelRms: Float,
    totalRequests: Int,
    nextTask: ScheduledTask?,
    onOrbClick: () -> Unit,
    onOpenFeature: (String) -> Unit,
    onOpenAayaTunes: () -> Unit,
    onOpenSystum: () -> Unit = {},
    onOpenWallpapers: () -> Unit = {},
    onOpenAudioJam: () -> Unit = {},
    onNavigateToHub: () -> Unit,
    onOpenVoiceStudio: () -> Unit,
    onOpenFestivalCard: (com.aaya.assistant.data.model.FestivalModel) -> Unit,
    onSpeakQuote: (String) -> Unit,
    onOpenWhatsNew: () -> Unit = {},
    onOpenUpcoming: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = AayaApplication.instance.preferenceManager
    val userName = prefs.userName.ifBlank { "Friend" }
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = when {
        hour in 5..11 -> "Good morning, $userName"
        hour in 12..16 -> "Good afternoon, $userName"
        hour in 17..21 -> "Good evening, $userName"
        else -> "Good night, $userName"
    }

    val latestOtp by com.aaya.assistant.engine.shield.OtpAndVipShieldManager.latestOtp.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF141B4D),
                        DeepIndigoBg,
                        Color(0xFF050714)
                    )
                )
            )
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AAYA NEURAL CORE • v3.5.0",
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonCyan,
                        letterSpacing = 1.4.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = greeting,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlassSurface)
                        .border(1.dp, RadiantPurple.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .clickable { onOpenVoiceStudio() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Voice", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f)
            ) {
                GlowingVoiceOrb(
                    isListening = isListening,
                    audioLevelRms = audioLevelRms,
                    size = 250.dp,
                    onClick = onOrbClick
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = if (isListening) "LISTENING TO VOICE BEAT..." else "TAP CLOUD OR SHAKE TO SPEAK",
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.5.sp,
                    color = if (isListening) NeonCyan else TextSecondary
                )

                latestOtp?.let { otp ->
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF0E1B3A).copy(alpha = 0.9f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF00E676).copy(alpha = 0.7f)),
                        modifier = Modifier.clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("AAYA OTP", otp.code))
                            android.widget.Toast.makeText(context, "OTP ${otp.code} copied!", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF00E676), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "OTP ${otp.code} • Tap to Copy",
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF00E676)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = GlassSurface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, NeonCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenWhatsNew() }
                ) {
                    Text(
                        text = "✨ What's New",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonCyan,
                        modifier = Modifier.padding(vertical = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = GlassSurface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, GoldAccent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenUpcoming() }
                ) {
                    Text(
                        text = "🚀 Upcoming",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = GoldAccent,
                        modifier = Modifier.padding(vertical = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = GlassSurface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, RadiantPurple.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenSystum() }
                ) {
                    Text(
                        text = "⚡ SYSTUM",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = RadiantPurple,
                        modifier = Modifier.padding(vertical = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun QuickActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = GlassSurface),
        modifier = modifier
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
    ) {
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
            border = null
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(NeonCyan.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                    Text(subtitle, fontSize = 11.sp, color = TextSecondary)
                }
            }
        }
    }
}