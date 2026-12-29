package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.AssistantViewModel
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: AssistantViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val settingError by viewModel.settingError.collectAsState()
    LaunchedEffect(settingError) {
        settingError?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.dismissSettingError()
        }
    }

    // Configuration state variables
    val provider by viewModel.aiProvider.collectAsState()
    val model by viewModel.aiModel.collectAsState()
    val personality by viewModel.aiPersonality.collectAsState()
    val theme by viewModel.themeMode.collectAsState()
    val fontSizeVal by viewModel.fontSize.collectAsState()
    val ttsVoiceVal by viewModel.ttsVoice.collectAsState()
    val openaiApiKeyVal by viewModel.openaiApiKey.collectAsState()

    var showApiKeyInput by remember { mutableStateOf(false) }
    var apiKeyText by remember { mutableStateOf(openaiApiKeyVal) }
    var apiKeyVisible by remember { mutableStateOf(false) }

    // Sync input box when storage loads
    LaunchedEffect(openaiApiKeyVal) {
        apiKeyText = openaiApiKeyVal
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("DIRECTIVE PARAMETERS", fontWeight = FontWeight.Bold, letterSpacing = 2.sp) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("settings_back_btn")) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        },
        containerColor = Color.Transparent
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            
            // 1. AI PROVIDER & COGNITION MODEL
            SectionHeader(title = "COGNITIVE SYNAPSE")
            SettingsCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Provider selector
                    Text("AI Provider", fontWeight = FontWeight.Bold, color = AccentRed)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Google Gemini", "OpenAI").forEach { item ->
                            val selected = provider == item
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) AccentRed.copy(alpha = 0.2f) else Color.Transparent)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) AccentRed else BorderGlass,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { viewModel.updateSetting("ai_provider", item) }
                                    .padding(vertical = 12.dp)
                                    .testTag("provider_btn_$item"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = item,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    // Model Selection
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Cognitive Model", fontWeight = FontWeight.Bold, color = AccentCyan)
                    
                    val modelsList = if (provider == "Google Gemini") {
                        listOf(
                            "gemini-4-hydrogen" to "Default • Smart reasoning & fast streaming",
                            "gemini-3.5-flash-lite" to "Ultra Fast • Lightweight fallback model",
                            "gemini-3.8-flash" to "Balanced • Multimodal Flash performance"
                        )
                    } else {
                        listOf(
                            "gpt-4o-mini" to "Fast & cost-effective OpenAI model",
                            "gpt-4o" to "Flagship multimodal OpenAI model"
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        modelsList.forEach { (item, subtitle) ->
                            val selected = model == item
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) AccentCyan.copy(alpha = 0.15f) else Color.Transparent)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) AccentCyan else BorderGlass,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { viewModel.updateSetting("ai_model", item) }
                                    .padding(14.dp)
                                    .testTag("model_btn_$item"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item,
                                        color = if (selected) Color.White else MaterialTheme.colorScheme.onBackground,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = AccentCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // OpenAI Custom API Key Field (Displays when OpenAI chosen)
            if (provider == "OpenAI") {
                SettingsCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("OpenAI API Key Integration", fontWeight = FontWeight.Bold, color = AccentRed)
                        Text(
                            text = "To query OpenAI providers directly, input your key. Keys are encrypted on-device with Android Keystore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        
                        TextField(
                            value = apiKeyText,
                            onValueChange = { apiKeyText = it },
                            placeholder = { Text("sk-proj-...") },
                            visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                                    Icon(
                                        imageVector = if (apiKeyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = null
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("openai_key_input"),
                            shape = RoundedCornerShape(12.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.background,
                                unfocusedContainerColor = MaterialTheme.colorScheme.background,
                                focusedIndicatorColor = AccentRed,
                                unfocusedIndicatorColor = BorderGlass
                            )
                        )

                        Button(
                            onClick = {
                                viewModel.updateSetting("custom_openai_key", apiKeyText.trim()) {
                                    Toast.makeText(context, "OpenAI API Key setting saved", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                            modifier = Modifier
                                .align(Alignment.End)
                                .testTag("save_openai_key_btn"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Secure Key")
                        }
                    }
                }
            }

            // Gemini Firebase AI Logic Info Card
            if (provider == "Google Gemini") {
                SettingsCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = "Secured by Firebase AI Logic",
                            tint = AccentIndigo,
                            modifier = Modifier.size(28.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Connected via Firebase AI Logic",
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Gemini is securely protected by Firebase App Check. No manual API key is required.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 2. ASSISTANT PERSONALITY
            SectionHeader(title = "MATRIX PERSONALITY")
            SettingsCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Select Tone Matrix", fontWeight = FontWeight.Bold, color = AccentRed)
                    val personalities = listOf("Friendly", "Professional", "Casual", "Motivational")
                    
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        personalities.forEach { item ->
                            val selected = personality == item
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) AccentRed.copy(alpha = 0.15f) else Color.Transparent)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) AccentRed else BorderGlass,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { viewModel.updateSetting("ai_personality", item) }
                                    .padding(14.dp)
                                    .testTag("personality_btn_$item"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = item,
                                        color = if (selected) Color.White else MaterialTheme.colorScheme.onBackground,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    val desc = when (item) {
                                        "Professional" -> "Objective, clean structure & technical metrics."
                                        "Casual" -> "Tech friend. Chill conversation & summaries."
                                        "Motivational" -> "Goal-oriented, self-discipline encouragement."
                                        else -> "Empathetic, helpful, utilizes emoji expressions."
                                    }
                                    Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = AccentRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. INTERFACE STYLE (Theme & Font Size)
            SectionHeader(title = "INTERFACE PROTOCOLS")
            SettingsCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Visual Theme selection
                    Text("Visual Matrix Theme", fontWeight = FontWeight.Bold, color = AccentCyan)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("System", "Light", "Dark").forEach { item ->
                            val selected = theme == item
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) AccentCyan.copy(alpha = 0.2f) else Color.Transparent)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) AccentCyan else BorderGlass,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { viewModel.updateSetting("theme_mode", item) }
                                    .padding(vertical = 12.dp)
                                    .testTag("theme_btn_$item"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = item,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    // Text Scale Font Sizes
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Typography Scale (Font Size)", fontWeight = FontWeight.Bold, color = AccentCyan)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(14, 16, 18).forEach { item ->
                            val selected = fontSizeVal == item
                            val label = when (item) {
                                14 -> "Compact"
                                16 -> "Standard"
                                else -> "Expanded"
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) AccentCyan.copy(alpha = 0.2f) else Color.Transparent)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) AccentCyan else BorderGlass,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { viewModel.updateSetting("font_size", item.toString()) }
                                    .padding(vertical = 12.dp)
                                    .testTag("font_btn_$item"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$label (${item}sp)",
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    // TTS Voice Select
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Voice Synthesizer Gender", fontWeight = FontWeight.Bold, color = AccentCyan)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("female", "male").forEach { item ->
                            val selected = ttsVoiceVal == item
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) AccentCyan.copy(alpha = 0.2f) else Color.Transparent)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) AccentCyan else BorderGlass,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { viewModel.updateSetting("tts_voice", item) }
                                    .padding(vertical = 12.dp)
                                    .testTag("voice_btn_$item"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = item.uppercase(),
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // 4. MEMORY RESETS & HOUSEKEEPING
            SectionHeader(title = "HOUSEKEEPING PROTOCOLS")
            SettingsCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button(
                        onClick = {
                            viewModel.clearAllHistory()
                            Toast.makeText(context, "All memory segments wiped clean.", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wipe_memories_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(imageVector = Icons.Default.DeleteForever, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("WIPE COGNITIVE MEMORIES (CLEAR CHATS)")
                    }

                    Button(
                        onClick = {
                            val deletedCount = viewModel.clearExportCache()
                            val message = if (deletedCount == 0) {
                                "Cache is already clean."
                            } else {
                                "Cleared $deletedCount cached export file${if (deletedCount == 1) "" else "s"}."
                            }
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clear_cache_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CleaningServices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("PURGE INTERMEDIATE CACHE", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurfaceGlass),
        border = BorderStroke(1.dp, BorderGlass),
        content = { content() }
    )
}
