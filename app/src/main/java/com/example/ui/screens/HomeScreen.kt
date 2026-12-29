package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.core.content.ContextCompat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.example.R
import com.example.ui.AssistantViewModel
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: AssistantViewModel,
    onNavigateToChat: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToOffline: () -> Unit
) {
    val sessions by viewModel.sessions.collectAsState()
    val isListening by viewModel.isListening.collectAsState()
    val micRss by viewModel.micRssLevel.collectAsState()
    val personality by viewModel.aiPersonality.collectAsState()

    // Active bottom navigation tab: "home", "chat", "memory", "workspace", "settings"
    val activeTabState = remember { mutableStateOf("home") }
    var activeTab by activeTabState

    // Listen to changes in the current session so that selecting a session switches tab to chat automatically
    val currentSessionId by viewModel.currentSessionId.collectAsState()
    var lastSessionId by remember { mutableStateOf<Long?>(null) }
    var showIntro by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(currentSessionId) {
        if (currentSessionId != null && currentSessionId != lastSessionId) {
            lastSessionId = currentSessionId
            activeTab = "chat"
        }
    }

    BackHandler(enabled = activeTab != "home") {
        activeTab = "home"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBg)
    ) {
        // 1. Futuristic Slow-Moving Twinkle Ambient Background
        AmbientBackground()

        // 2. Tab Content Renderer
        Scaffold(
            bottomBar = {
                GlassBottomNavigation(
                    selectedTab = activeTab,
                    onTabSelected = { selected ->
                        activeTab = selected
                    }
                )
            },
            containerColor = Color.Transparent
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (activeTab) {
                    "home" -> HomeTabContent(
                        viewModel = viewModel,
                        isListening = isListening,
                        micRss = micRss,
                        personality = personality,
                        sessions = sessions,
                        onNavigateToOffline = onNavigateToOffline,
                        onNavigateToChatTab = { activeTab = "chat" }
                    )
                    "chat" -> ChatScreen(
                        viewModel = viewModel,
                        onNavigateBack = { activeTab = "home" }
                    )
                    "memory" -> MemoryTabContent(viewModel = viewModel)
                    "workspace" -> WorkspaceTabContent(
                        viewModel = viewModel,
                        activeTabState = activeTabState
                    )
                    "settings" -> SettingsScreen(
                        viewModel = viewModel,
                        onNavigateBack = { activeTab = "home" }
                    )
                }
            }
        }

        // 3. Futuristic Companion Initialization Overlay
        AnimatedVisibility(
            visible = showIntro,
            enter = fadeIn(animationSpec = tween(600)),
            exit = fadeOut(animationSpec = tween(1200))
        ) {
            CompanionIntroOverlay(
                onDismiss = { showIntro = false }
            )
        }
    }
}

@Composable
fun HomeTabContent(
    viewModel: AssistantViewModel,
    isListening: Boolean,
    micRss: Float,
    personality: String,
    sessions: List<com.example.data.database.ChatSessionEntity>,
    onNavigateToOffline: () -> Unit,
    onNavigateToChatTab: () -> Unit
) {
    val context = LocalContext.current
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.startListening()
        } else {
            Toast.makeText(
                context,
                "Microphone permission is required for voice input",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val onVoiceToggle: () -> Unit = {
        if (isListening) {
            viewModel.stopListening()
        } else {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) {
                viewModel.startListening()
            } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    // Animated Personalized Greeting based on time of day
    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val timeGreeting = when (hour) {
            in 0..11 -> "Good Morning"
            in 12..16 -> "Good Afternoon"
            else -> "Good Evening"
        }
        "$timeGreeting, Yogi"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 100.dp)
    ) {
        // Top Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                brush = Brush.linearGradient(
                                    colors = listOf(AccentIndigo, AccentPurple)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "YG",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Column {
                        Text(
                            text = "SYSTEM ONLINE",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp,
                            color = AccentIndigo
                        )
                        Text(
                            text = "Aura 12 Companion",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // Center Hero section: AI Orb & Greeting
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // AI Orb centered
                AIOrb(
                    isListening = isListening,
                    isGenerating = false, // Or dynamic generation state if exposed
                    micRssLevel = micRss,
                    modifier = Modifier.clickable {
                        onVoiceToggle()
                    }
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Light,
                            letterSpacing = (-0.5).sp
                        ),
                        color = Color.White
                    )
                    Text(
                        text = "Personality Matrix: $personality Mode",
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentPurple,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .border(1.dp, AccentPurple.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Physical floating style Microphone activation button
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .clickable {
                            onVoiceToggle()
                        }
                        .testTag("main_mic_button"),
                    contentAlignment = Alignment.Center
                ) {
                    val infiniteTransition = rememberInfiniteTransition("mic_pulse")
                    val pulseScale by infiniteTransition.animateFloat(
                        initialValue = 1f,
                        targetValue = if (isListening) 1.25f + (micRss / 42f) else 1.1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1200, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "pulse"
                    )

                    // Soft purple active glowing aura
                    Box(
                        modifier = Modifier
                            .size(88.dp * pulseScale)
                            .clip(CircleShape)
                            .background(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        AccentPurple.copy(alpha = 0.25f),
                                        AccentIndigo.copy(alpha = 0.1f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )

                    // Centered micro physical button
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Default.Mic else Icons.Default.MicNone,
                            contentDescription = "Microphone Button",
                            tint = DarkBg,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Text(
                    text = if (isListening) "Listening... Tap Orb to stop" else "Tap to Voice Chat",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isListening) AccentIndigo else TextSecondary
                )
            }
        }

        // Quick Automation section
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "QUICK AUTOMATION",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickActionCard(
                        icon = Icons.Outlined.ChatBubbleOutline,
                        title = "Conversations",
                        desc = "Continuous chat",
                        color = AccentIndigo,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                viewModel.createNewSession()
                                onNavigateToChatTab()
                            }
                            .testTag("quick_action_chat")
                    )
                    QuickActionCard(
                        icon = Icons.Outlined.Visibility,
                        title = "Visual Lens",
                        desc = "Scan image & ask",
                        color = AccentPurple,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                viewModel.createNewSession("Visual Exploration")
                                onNavigateToChatTab()
                            }
                            .testTag("quick_action_lens")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickActionCard(
                        icon = Icons.Outlined.DocumentScanner,
                        title = "PDF Analysis",
                        desc = "Summarize docs",
                        color = Color(0xFFF59E0B),
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                viewModel.createNewSession("PDF Analytics")
                                onNavigateToChatTab()
                            }
                            .testTag("quick_action_pdf")
                    )
                    QuickActionCard(
                        icon = Icons.Outlined.WifiOff,
                        title = "Offline Base",
                        desc = "Notes, tools & info",
                        color = Color(0xFF10B981),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onNavigateToOffline() }
                            .testTag("quick_action_offline")
                    )
                }
            }
        }

        // Recent Memories Section
        if (sessions.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "RECENT MEMORIES",
                        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
                        color = TextSecondary
                    )
                    TextButton(
                        onClick = { viewModel.clearAllHistory() },
                        colors = ButtonDefaults.textButtonColors(contentColor = AccentPurple)
                    ) {
                        Text("Clear All", fontSize = 12.sp)
                    }
                }
            }

            items(sessions.take(3)) { session ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.selectSession(session.id)
                            onNavigateToChatTab()
                        }
                        .testTag("session_item_${session.id}"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = DarkSurface
                    ),
                    border = BorderStroke(1.dp, BorderGlassLight)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (session.provider == "Google Gemini") AccentIndigo.copy(alpha = 0.15f) else AccentPurple.copy(alpha = 0.15f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (session.provider == "Google Gemini") Icons.Default.AutoAwesome else Icons.Default.ChatBubble,
                                    contentDescription = null,
                                    tint = if (session.provider == "Google Gemini") AccentIndigo else AccentPurple,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = session.title,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = Color.White
                                )
                                Text(
                                    text = "${session.provider} • ${session.personality}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        IconButton(
                            onClick = { viewModel.deleteSession(session.id) },
                            modifier = Modifier.testTag("delete_session_btn_${session.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MemoryTabContent(viewModel: AssistantViewModel) {
    val sessions by viewModel.sessions.collectAsState()

    val groupedSessions = remember(sessions) {
        val now = Calendar.getInstance()
        val startOfToday = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val startOfYesterday = startOfToday - 24L * 60 * 60 * 1000
        val startOfLastWeek = startOfToday - 7L * 24 * 60 * 60 * 1000

        val today = mutableListOf<com.example.data.database.ChatSessionEntity>()
        val yesterday = mutableListOf<com.example.data.database.ChatSessionEntity>()
        val lastWeek = mutableListOf<com.example.data.database.ChatSessionEntity>()
        val earlier = mutableListOf<com.example.data.database.ChatSessionEntity>()

        sessions.sortedByDescending { it.timestamp }.forEach { session ->
            when {
                session.timestamp >= startOfToday -> today.add(session)
                session.timestamp >= startOfYesterday -> yesterday.add(session)
                session.timestamp >= startOfLastWeek -> lastWeek.add(session)
                else -> earlier.add(session)
            }
        }

        listOf(
            "Today" to today,
            "Yesterday" to yesterday,
            "Last Week" to lastWeek,
            "Earlier" to earlier
        ).filter { it.second.isNotEmpty() }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 100.dp)
    ) {
        item {
            Column {
                Text(
                    text = "MEMORY TIMELINE",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Text(
                    text = "A ledger of your saved conversations",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary.copy(alpha = 0.7f),
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }
        }

        if (groupedSessions.isEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = BorderStroke(1.dp, BorderGlassLight)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(AccentIndigo.copy(alpha = 0.12f))
                                .border(1.dp, AccentIndigo.copy(alpha = 0.3f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccessTime,
                                contentDescription = "No saved conversations",
                                tint = AccentIndigo,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = "No Memories Yet",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Text(
                            text = "Start a conversation with Nova and your chats will appear here, grouped by day.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        } else {
            groupedSessions.forEach { (label, bucketSessions) ->
                item(key = "header_$label") {
                    TimelineHeader(label)
                }
                items(items = bucketSessions, key = { it.id }) { session ->
                    val timeStr = remember(session.timestamp) {
                        SimpleDateFormat("MMM dd • HH:mm", Locale.getDefault()).format(Date(session.timestamp))
                    }
                    TimelineCard(
                        title = session.title,
                        desc = "${session.provider} • ${session.modelName} • ${session.personality}",
                        time = timeStr,
                        accentColor = if (session.provider == "Google Gemini") AccentIndigo else AccentPurple,
                        onClick = { viewModel.selectSession(session.id) },
                        onDelete = { viewModel.deleteSession(session.id) },
                        deleteTestTag = "memory_delete_session_${session.id}"
                    )
                }
            }
        }
    }
}

data class WorkspaceItem(
    val name: String,
    val description: String,
    val color: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val samplePrompt: String
)

@Composable
fun WorkspaceTabContent(
    viewModel: AssistantViewModel,
    activeTabState: MutableState<String>
) {
    val workspaces = listOf(
        WorkspaceItem("Coding", "Software engineering, algorithm solving, design patterns", AccentIndigo, Icons.Default.Code, "Write a complex Kotlin algorithm with comments"),
        WorkspaceItem("Study", "Intellectual synthesis, textbook learning, academic quizzes", AccentPurple, Icons.Default.School, "Help me study advanced mobile operating systems"),
        WorkspaceItem("Career", "Resume crafting, mock interviewing, industry mapping", AccentCyan, Icons.Default.Work, "Review my career goals and prepare a mock interview"),
        WorkspaceItem("Research", "Deep exploration, scientific analysis, summary generation", Color(0xFFF59E0B), Icons.Default.Search, "Research the state-of-the-art in machine learning agents"),
        WorkspaceItem("Personal", "Task sorting, routine structuring, life goals advice", Color(0xFF10B981), Icons.Default.Face, "Help me plan a highly productive daily schedule")
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 100.dp)
    ) {
        item {
            Column {
                Text(
                    text = "ACTIVE WORKSPACES",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Text(
                    text = "Select focus area to specialize Nova's persona",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary.copy(alpha = 0.7f),
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }
        }

        items(workspaces) { workspace ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        viewModel.createNewSession("${workspace.name} Focus")
                        viewModel.sendMessage("Initialize ${workspace.name} focus context. Directive: ${workspace.samplePrompt}")
                        activeTabState.value = "chat"
                    },
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, BorderGlassLight)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(workspace.color.copy(alpha = 0.15f))
                            .border(BorderStroke(1.dp, workspace.color.copy(alpha = 0.3f)), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = workspace.icon,
                            contentDescription = workspace.name,
                            tint = workspace.color,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = workspace.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = workspace.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = TextSecondary.copy(alpha = 0.5f)
                    )
                }
            }
        }
    }
}

@Composable
fun TimelineHeader(title: String) {
    Text(
        text = title.uppercase(),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = TextSecondary.copy(alpha = 0.8f),
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

@Composable
fun TimelineCard(
    title: String,
    desc: String,
    time: String,
    accentColor: Color,
    onClick: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    deleteTestTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null, onClick = onClick ?: {}),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Timeline Dot & Thread Line representation
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(20.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(accentColor)
                    .border(BorderStroke(2.dp, Color.Black), CircleShape)
            )
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(72.dp)
                    .background(BorderGlassLight)
            )
        }

        // Timeline Detail Card
        Card(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.dp, BorderGlassLight)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = time,
                            fontSize = 11.sp,
                            color = TextSecondary.copy(alpha = 0.7f)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = if (deleteTestTag != null) Modifier.testTag(deleteTestTag) else Modifier
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete conversation",
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.75f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AmbientBackground(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition("stars")
    val starAlpha1 by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse),
        label = "alpha1"
    )
    val starAlpha2 by transition.animateFloat(
        initialValue = 0.8f,
        targetValue = 0.1f,
        animationSpec = infiniteRepeatable(tween(3300, easing = LinearEasing), RepeatMode.Reverse),
        label = "alpha2"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        // Deep Obsidian Background
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF060607), Color(0xFF09090C), Color(0xFF020202)),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
        )

        // Aurora soft atmospheric glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(AccentIndigo.copy(alpha = 0.15f), Color.Transparent),
                radius = size.width * 0.8f
            ),
            center = Offset(size.width * 0.15f, size.height * 0.2f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(AccentPurple.copy(alpha = 0.12f), Color.Transparent),
                radius = size.width * 0.9f
            ),
            center = Offset(size.width * 0.85f, size.height * 0.75f)
        )

        // Cosmic twinkling small stars
        val stars = listOf(
            Offset(size.width * 0.15f, size.height * 0.12f) to starAlpha1,
            Offset(size.width * 0.85f, size.height * 0.18f) to starAlpha2,
            Offset(size.width * 0.3f, size.height * 0.45f) to starAlpha2,
            Offset(size.width * 0.75f, size.height * 0.35f) to starAlpha1,
            Offset(size.width * 0.22f, size.height * 0.78f) to starAlpha1,
            Offset(size.width * 0.68f, size.height * 0.82f) to starAlpha2,
            Offset(size.width * 0.48f, size.height * 0.25f) to starAlpha1,
            Offset(size.width * 0.9f, size.height * 0.6f) to starAlpha2,
            Offset(size.width * 0.08f, size.height * 0.55f) to starAlpha1,
        )

        stars.forEach { (pos, alpha) ->
            drawCircle(
                color = Color.White.copy(alpha = alpha * 0.35f),
                radius = 1.5.dp.toPx(),
                center = pos
            )
            drawCircle(
                color = AccentIndigo.copy(alpha = alpha * 0.12f),
                radius = 4.5.dp.toPx(),
                center = pos
            )
        }
    }
}

@Composable
fun AIOrb(
    isListening: Boolean,
    isGenerating: Boolean,
    micRssLevel: Float,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition("orb_animations")

    val floatY by infiniteTransition.animateFloat(
        initialValue = -8f,
        targetValue = 8f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "float_y"
    )

    val breathingGlow by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathing"
    )

    val rippleProgress1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ripple1"
    )

    Box(
        modifier = modifier
            .offset(y = floatY.dp)
            .size(160.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.width * 0.38f

            val glowRadius = baseRadius * breathingGlow * (1f + if (isListening) micRssLevel / 45f else 0.04f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AccentIndigo.copy(alpha = 0.38f),
                        AccentPurple.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = glowRadius * 1.5f
                ),
                radius = glowRadius * 1.5f,
                center = center
            )

            if (isListening || isGenerating) {
                val r1 = baseRadius * (1f + rippleProgress1 * 0.8f)
                drawCircle(
                    color = AccentIndigo.copy(alpha = (1f - rippleProgress1) * 0.35f),
                    radius = r1,
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                )

                val r2 = baseRadius * (1f + ((rippleProgress1 + 0.5f) % 1f) * 0.8f)
                drawCircle(
                    color = AccentPurple.copy(alpha = (1f - ((rippleProgress1 + 0.5f) % 1f)) * 0.35f),
                    radius = r2,
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
                )
            }

            val gradientColors = when {
                isListening -> listOf(AccentIndigo, AccentPurple, AccentCyan, AccentIndigo)
                isGenerating -> listOf(AccentPurple, AccentCyan, AccentIndigo, AccentPurple)
                else -> listOf(AccentIndigo, AccentPurple, AccentIndigo)
            }

            drawCircle(
                brush = Brush.sweepGradient(
                    colors = gradientColors,
                    center = center
                ),
                radius = baseRadius,
                center = center
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.42f),
                        Color.Transparent
                    ),
                    center = Offset(center.x - baseRadius * 0.35f, center.y - baseRadius * 0.35f),
                    radius = baseRadius * 0.85f
                ),
                radius = baseRadius,
                center = center
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.65f)
                    ),
                    center = center,
                    radius = baseRadius
                ),
                radius = baseRadius,
                center = center
            )

            drawCircle(
                color = Color.White.copy(alpha = 0.3f),
                radius = baseRadius,
                center = center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
            )
        }
    }
}

@Composable
fun GlassBottomNavigation(
    selectedTab: String,
    onTabSelected: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = 16.dp)
            .height(72.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(Color(0xE60F0F11))
            .border(BorderStroke(1.dp, BorderGlass), RoundedCornerShape(36.dp)),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val tabs = listOf(
                "home" to Icons.Default.Home,
                "chat" to Icons.Default.ChatBubble,
                "memory" to Icons.Default.AccessTime,
                "workspace" to Icons.Default.GridView,
                "settings" to Icons.Default.Settings
            )

            tabs.forEach { (tabId, icon) ->
                val active = selectedTab == tabId
                val infiniteTransition = rememberInfiniteTransition("glow_$tabId")
                val activeGlowAlpha by infiniteTransition.animateFloat(
                    initialValue = 0.15f,
                    targetValue = 0.35f,
                    animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Reverse),
                    label = "glow_alpha"
                )

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onTabSelected(tabId) }
                        .drawBehind {
                            if (active) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(AccentIndigo.copy(alpha = activeGlowAlpha), Color.Transparent),
                                        radius = size.width * 0.9f
                                    ),
                                    radius = size.width * 0.9f
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tabId.replaceFirstChar { it.uppercase() },
                        tint = if (active) AccentIndigo else TextSecondary.copy(alpha = 0.6f),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun QuickActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = DarkSurface
        ),
        border = BorderStroke(1.dp, BorderGlassLight)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun CompanionIntroOverlay(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fullLines = listOf(
        ">> PORTLINK: SYNCHRONIZING NEURAL PATHWAYS...",
        ">> MODULES: MOUNTING COGNITIVE SUB-ROUTINES...",
        ">> MATRIX STATE: ESTABLISHING INTEGRITY...",
        ">> STATUS: ONLINE. GREETINGS, COMPANION."
    )

    var typedLine1 by remember { mutableStateOf("") }
    var typedLine2 by remember { mutableStateOf("") }
    var typedLine3 by remember { mutableStateOf("") }
    var typedLine4 by remember { mutableStateOf("") }
    var bootProgress by remember { mutableStateOf(0f) }
    var showButton by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // Step-by-step sequential typing sequence with smooth delays
        for (i in 1..fullLines[0].length) {
            typedLine1 = fullLines[0].substring(0, i)
            bootProgress = 0.05f + (i.toFloat() / fullLines[0].length) * 0.20f
            delay(30)
        }
        delay(250)

        for (i in 1..fullLines[1].length) {
            typedLine2 = fullLines[1].substring(0, i)
            bootProgress = 0.25f + (i.toFloat() / fullLines[1].length) * 0.25f
            delay(30)
        }
        delay(250)

        for (i in 1..fullLines[2].length) {
            typedLine3 = fullLines[2].substring(0, i)
            bootProgress = 0.50f + (i.toFloat() / fullLines[2].length) * 0.25f
            delay(30)
        }
        delay(250)

        for (i in 1..fullLines[3].length) {
            typedLine4 = fullLines[3].substring(0, i)
            bootProgress = 0.75f + (i.toFloat() / fullLines[3].length) * 0.25f
            delay(30)
        }
        bootProgress = 1.0f
        delay(400)
        showButton = true
    }

    val infiniteTransition = rememberInfiniteTransition("intro_animations")

    val outerRingRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "outer_ring"
    )

    val innerRingRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "inner_ring"
    )

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val signalAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "signal_alpha"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xF2050508)) // Dark premium translucent backing
            .clickable(enabled = true) {} // Consumes taps to act as modal dialog
            .testTag("companion_intro_overlay")
    ) {
        // Holographic cyber background grid
        Canvas(modifier = Modifier.fillMaxSize().alpha(0.08f)) {
            val rows = 20
            val cols = 12
            val rowSpacing = size.height / rows
            val colSpacing = size.width / cols

            // Draw grids
            for (i in 0..rows) {
                drawLine(
                    color = AccentIndigo,
                    start = Offset(0f, i * rowSpacing),
                    end = Offset(size.width, i * rowSpacing),
                    strokeWidth = 1.dp.toPx()
                )
            }
            for (i in 0..cols) {
                drawLine(
                    color = AccentIndigo,
                    start = Offset(i * colSpacing, 0f),
                    end = Offset(i * colSpacing, size.height),
                    strokeWidth = 1.dp.toPx()
                )
            }
        }

        // Top Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 64.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .border(1.dp, AccentIndigo.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
                    .background(Color(0x1F818CF8), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(AccentCyan, CircleShape)
                )
                Text(
                    text = "AURA SECURE SYSTEM INIT",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Holographic Central Interactive Core
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 60.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(240.dp)
                    .scale(pulseScale),
                contentAlignment = Alignment.Center
            ) {
                // Drawing complex futuristic cyber rings & coordinates
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = size.minDimension / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)

                    // 1. Draw spinning outer dashed/ticks coordinate ring
                    withTransform({
                        rotate(outerRingRotation, center)
                    }) {
                        // Ring path outline
                        drawCircle(
                            color = AccentIndigo.copy(alpha = 0.25f),
                            radius = radius * 0.85f,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                        // Decorative coordinate ticks
                        for (angle in 0 until 360 step 15) {
                            val rad = Math.toRadians(angle.toDouble())
                            val innerPoint = Offset(
                                center.x + (radius * 0.82f * Math.cos(rad)).toFloat(),
                                center.y + (radius * 0.82f * Math.sin(rad)).toFloat()
                            )
                            val outerPoint = Offset(
                                center.x + (radius * 0.88f * Math.cos(rad)).toFloat(),
                                center.y + (radius * 0.88f * Math.sin(rad)).toFloat()
                            )
                            drawLine(
                                color = if (angle % 90 == 0) AccentCyan else AccentIndigo.copy(alpha = 0.4f),
                                start = innerPoint,
                                end = outerPoint,
                                strokeWidth = (if (angle % 90 == 0) 2.dp else 1.dp).toPx()
                            )
                        }
                    }

                    // 2. Draw counter-spinning inner tech ring
                    withTransform({
                        rotate(innerRingRotation, center)
                    }) {
                        // Semi-circle sweep layers
                        drawArc(
                            color = AccentPurple.copy(alpha = 0.35f),
                            startAngle = 45f,
                            sweepAngle = 90f,
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx()),
                            size = size * 0.65f,
                            topLeft = Offset(size.width * 0.175f, size.height * 0.175f)
                        )
                        drawArc(
                            color = AccentCyan.copy(alpha = 0.35f),
                            startAngle = 225f,
                            sweepAngle = 90f,
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx()),
                            size = size * 0.65f,
                            topLeft = Offset(size.width * 0.175f, size.height * 0.175f)
                        )
                    }

                    // 3. Central glowing satellite orbit core
                    drawCircle(
                        color = Color.White.copy(alpha = 0.05f),
                        radius = radius * 0.45f
                    )
                }

                // Inner breathing/pulsing cybernetic core
                Box(
                    modifier = Modifier
                        .size(90.dp)
                        .clip(CircleShape)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White,
                                    AccentCyan.copy(alpha = 0.8f),
                                    AccentPurple.copy(alpha = 0.4f),
                                    Color.Transparent
                                )
                            )
                        )
                        .border(
                            BorderStroke(2.dp, Color.White.copy(alpha = signalAlpha)),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AllInclusive,
                        contentDescription = "Companion Intelligence Hub",
                        tint = DarkBg,
                        modifier = Modifier
                            .size(36.dp)
                            .scale(pulseScale)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Sub-Heading
            Text(
                text = "NEURAL COGNITION SYSTEM v12.4",
                color = AccentCyan.copy(alpha = 0.85f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                fontFamily = FontFamily.Monospace
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Terminal display for typewriter text
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(115.dp)
                    .border(1.dp, BorderGlassLight, RoundedCornerShape(12.dp))
                    .background(Color(0x3B0A0A0F), RoundedCornerShape(12.dp))
                    .padding(14.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (typedLine1.isNotEmpty()) {
                        Text(
                            text = typedLine1,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    if (typedLine2.isNotEmpty()) {
                        Text(
                            text = typedLine2,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    if (typedLine3.isNotEmpty()) {
                        Text(
                            text = typedLine3,
                            color = if (typedLine3.contains("SUCCESS")) AccentCyan else TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    if (typedLine4.isNotEmpty()) {
                        Text(
                            text = typedLine4,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Progress Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF141419))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(bootProgress)
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(AccentIndigo, AccentCyan)
                            )
                        )
                )
            }
        }

        // Bottom interactive action section (Always visible or transitions on completion)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp)
                .padding(bottom = 64.dp)
                .align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = showButton,
                enter = fadeIn(animationSpec = tween(500)) + scaleIn(initialScale = 0.85f),
                exit = fadeOut(animationSpec = tween(300))
            ) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("init_enter_button")
                        .border(
                            BorderStroke(
                                2.dp,
                                Brush.linearGradient(colors = listOf(AccentCyan, AccentPurple))
                            ),
                            RoundedCornerShape(16.dp)
                        ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SYNC COGNITIVE MATRIX",
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            fontSize = 14.sp
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowForward,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Quick bypass action
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .testTag("skip_init_button")
            ) {
                Text(
                    text = "BYPASS INITIALIZATION",
                    color = TextSecondary.copy(alpha = 0.7f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}
