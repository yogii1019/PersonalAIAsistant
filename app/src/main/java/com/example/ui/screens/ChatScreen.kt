package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.AssistantViewModel
import com.example.ui.theme.*
import com.example.util.LanguageDetector
import java.io.ByteArrayOutputStream
import java.io.InputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: AssistantViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val currentSessionId by viewModel.currentSessionId.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val isGenerating by viewModel.isGenerating.collectAsState()
    val streamedContent by viewModel.streamedContent.collectAsState()
    val isListening by viewModel.isListening.collectAsState()

    var textInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    // Pick Image Attachment States
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var selectedImageBase64 by remember { mutableStateOf<String?>(null) }
    var selectedImageMime by remember { mutableStateOf<String?>(null) }

    // Pick PDF Attachment States
    var selectedPdfUri by remember { mutableStateOf<Uri?>(null) }
    var selectedPdfName by remember { mutableStateOf<String?>(null) }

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

    // Launchers for Image and Document selection
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            selectedImageUri = uri
            selectedPdfUri = null // clear PDF if image selected
            selectedPdfName = null
            
            // Convert to Base64 for API
            try {
                val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
                val bitmap = BitmapFactory.decodeStream(inputStream)
                val outputStream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 70, outputStream)
                val byteArray = outputStream.toByteArray()
                selectedImageBase64 = Base64.encodeToString(byteArray, Base64.NO_WRAP)
                selectedImageMime = "image/jpeg"
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to load image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            selectedPdfUri = uri
            selectedImageUri = null // clear Image if PDF selected
            selectedImageBase64 = null
            selectedImageMime = null
            
            // Get PDF filename
            var filename = "Document.pdf"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    filename = cursor.getString(nameIndex)
                }
            }
            selectedPdfName = filename
        }
    }

    // Auto-scroll on new message
    LaunchedEffect(messages.size, streamedContent) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    BackHandler {
        viewModel.stopSpeaking()
        onNavigateBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "NOVA COMPANION",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.sp
                            )
                        )
                        Text(
                            text = if (isGenerating) "Generating response..." else "Online Base Connected",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isGenerating) AccentCyan else Color(0xFF10B981)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.stopSpeaking()
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("chat_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Go Back"
                        )
                    }
                },
                actions = {
                    if (currentSessionId != null) {
                        IconButton(
                            onClick = {
                                val file = viewModel.exportChatHistory(currentSessionId!!)
                                if (file != null) {
                                    try {
                                        val contentUri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file
                                        )
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/markdown"
                                            putExtra(Intent.EXTRA_STREAM, contentUri)
                                            putExtra(Intent.EXTRA_SUBJECT, "Nova Chat Transcript")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(shareIntent, "Share Chat Transcript")
                                        )
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Unable to open share sheet", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    Toast.makeText(context, "Export failed", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("export_chat_button")
                        ) {
                            Icon(imageVector = Icons.Default.Share, contentDescription = "Export Chat")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                )
            )
        },
        containerColor = Color.Transparent
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            // 1. Chat Messages View Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (messages.isEmpty() && streamedContent.isEmpty()) {
                    // Futuristic Empty State
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(100.dp)
                                .clip(CircleShape)
                                .background(AccentRed.copy(alpha = 0.05f))
                                .border(1.dp, AccentRed.copy(alpha = 0.2f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                tint = AccentRed,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Awaiting Directive",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Ask Nova questions, scan images, or upload PDFs for intelligent translation and summarization.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 280.dp)
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val suggestions = listOf(
                                Triple("✨ Learn Programming", "Explain object-oriented design and write a sample program", AccentIndigo),
                                Triple("📄 Summarize Notes", "Summarize my active notes and outline key steps", AccentPurple),
                                Triple("💻 Explain Code", "Explain how coroutines work in Android and Jetpack Compose", AccentCyan),
                                Triple("🧠 Brainstorm", "Brainstorm creative app ideas for generative AI models", Color(0xFFF59E0B)),
                                Triple("📚 Study Mode", "Quiz me on database concepts and normalization", Color(0xFF10B981))
                            )
                            items(suggestions) { (label, prompt, color) ->
                                Card(
                                    modifier = Modifier
                                        .width(180.dp)
                                        .clickable { textInput = prompt },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                                    border = BorderStroke(1.dp, BorderGlassLight)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)
                                        Text(prompt, fontSize = 11.sp, color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        itemsIndexed(messages) { _, message ->
                            ChatBubble(
                                role = message.role,
                                content = message.content,
                                mimeType = message.mimeType,
                                mediaData = message.mediaData,
                                onVoicePlay = {
                                    val lang = LanguageDetector.detectLanguage(message.content)
                                    viewModel.sendMessage("Speak this out loud: " + message.content)
                                }
                            )
                        }

                        // Display active stream chunk
                        if (streamedContent.isNotEmpty()) {
                            item {
                                ChatBubble(
                                    role = "assistant",
                                    content = streamedContent,
                                    mimeType = null,
                                    mediaData = null,
                                    onVoicePlay = {},
                                    isStreaming = true
                                )
                            }
                        }
                    }
                }
            }

            // 2. Active Attachments Overlay Indicators
            AnimatedVisibility(
                visible = selectedImageUri != null || selectedPdfUri != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selectedImageUri != null) {
                            AsyncImage(
                                model = selectedImageUri,
                                contentDescription = "Picked Image",
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Text(
                                text = "Image Attached",
                                style = MaterialTheme.typography.labelMedium,
                                color = AccentCyan
                            )
                        } else if (selectedPdfUri != null) {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                tint = AccentRed,
                                contentDescription = null,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = selectedPdfName ?: "Document.pdf",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 200.dp),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            selectedImageUri = null
                            selectedImageBase64 = null
                            selectedImageMime = null
                            selectedPdfUri = null
                            selectedPdfName = null
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear attachment",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // 3. User Text Input & Action Button Area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xE60F0F11))
                    .border(1.dp, BorderGlass, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Attachment Action Icon
                    IconButton(
                        onClick = {
                            // Bottom sheet or alert popup to choose image or document
                            imagePickerLauncher.launch("image/*")
                        },
                        modifier = Modifier.testTag("attach_image_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AddPhotoAlternate,
                            contentDescription = "Add image",
                            tint = AccentCyan
                        )
                    }

                    IconButton(
                        onClick = {
                            docPickerLauncher.launch("application/pdf")
                        },
                        modifier = Modifier.testTag("attach_pdf_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AttachFile,
                            contentDescription = "Add PDF",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Text Field input
                    TextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        placeholder = { Text("Nova Directive...") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_text_input"),
                        shape = RoundedCornerShape(24.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        )
                    )

                    // Microphone Speak Activator
                    IconButton(
                        onClick = {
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
                        },
                        modifier = Modifier
                            .background(
                                if (isListening) AccentCyan.copy(alpha = 0.15f) else Color.Transparent,
                                CircleShape
                            )
                            .testTag("chat_mic_btn")
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Default.Mic else Icons.Default.MicNone,
                            contentDescription = "Speech",
                            tint = if (isListening) AccentCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Send Action Button
                    IconButton(
                        onClick = {
                            val pdfUri = selectedPdfUri
                            val imgBase64 = selectedImageBase64
                            if (textInput.trim().isNotEmpty() || imgBase64 != null || pdfUri != null) {
                                val prompt = if (pdfUri != null) {
                                    val extractedText = com.example.util.PdfTextExtractor.extractTextFromPdfUri(context, pdfUri)
                                    "Attached Document [${selectedPdfName}]:\n\n$extractedText\n\nUser Prompt: ${textInput.trim()}"
                                } else {
                                    textInput.trim()
                                }
                                viewModel.sendMessage(
                                    content = prompt,
                                    mimeType = selectedImageMime,
                                    mediaData = imgBase64
                                )
                                textInput = ""
                                // Reset attachments
                                selectedImageUri = null
                                selectedImageBase64 = null
                                selectedImageMime = null
                                selectedPdfUri = null
                                selectedPdfName = null
                            }
                        },
                        enabled = textInput.trim().isNotEmpty() || selectedImageBase64 != null || selectedPdfUri != null,
                        modifier = Modifier
                            .background(
                                if (textInput.trim().isNotEmpty() || selectedImageBase64 != null || selectedPdfUri != null) {
                                    AccentRed
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                                },
                                CircleShape
                            )
                            .testTag("chat_send_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Send,
                            contentDescription = "Send",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ChatBubble(
    role: String,
    content: String,
    mimeType: String?,
    mediaData: String?,
    onVoicePlay: () -> Unit,
    isStreaming: Boolean = false
) {
    val isUser = role == "user"
    val alignment = if (isUser) Alignment.End else Alignment.Start
    val shape = if (isUser) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 4.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    }

    val bubbleBg = if (isUser) {
        // Modern User Bubble Gradient (Crisp M3 Palette)
        Brush.linearGradient(colors = listOf(AccentIndigo, AccentPurple))
    } else {
        // High fidelity glassmorphic background: Semi-translucent with subtle sheen
        Brush.linearGradient(
            colors = listOf(
                Color(0x2BFFFFFF), // 17% translucent white frosting
                Color(0x12FFFFFF), // 7% translucent white frosting
                Color(0x19141414)  // 10% translucent dark base
            )
        )
    }

    val borderStroke = if (isUser) {
        BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
    } else {
        // 25% translucent border highlighting the glassmorphism card outline
        BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(if (isUser) "user_message_bubble" else "nova_message_bubble"),
        horizontalAlignment = alignment
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            if (!isUser) {
                // Assistant Icon
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(AccentPurple.copy(alpha = 0.15f))
                        .border(1.dp, AccentPurple.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        tint = AccentPurple,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .background(bubbleBg, shape)
                    .border(borderStroke, shape)
                    .padding(14.dp)
            ) {
                // Inline multimodal image attachment inside bubble
                if (mimeType != null && mediaData != null) {
                    val bitmap = remember(mediaData) {
                        try {
                            val base64Bytes = Base64.decode(mediaData, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(base64Bytes, 0, base64Bytes.size)
                        } catch (e: Exception) {
                            null
                        }
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Attached Media",
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Text("[Media Attachment Error]", style = MaterialTheme.typography.labelSmall)
                    }
                }

                // Render Chat Message text with clean Markdown support (Code blocks, bold, etc.)
                SelectionContainer {
                    MarkdownText(
                        text = content,
                        color = if (isUser) Color.White else TextPrimary,
                        fontSize = 15.sp,
                        isStreaming = isStreaming
                    )
                }
            }

            if (isUser) {
                // User Avatar
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(AccentCyan.copy(alpha = 0.1f))
                        .border(1.dp, AccentCyan.copy(alpha = 0.3f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PersonOutline,
                        tint = AccentCyan,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

// Custom Markdown Text Renderer with high quality styling (Code blocks, headers, bold, bullet points)
@Composable
fun MarkdownText(
    text: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    isStreaming: Boolean = false
) {
    val lines = text.split("\n")
    var inCodeBlock = false
    val codeBlockBuilder = StringBuilder()

    val infiniteTransition = rememberInfiniteTransition("cursor_blink")
    val cursorAlpha by infiniteTransition.animateFloat(
        initialValue = 0.1f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursor_alpha"
    )

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEachIndexed { index, line ->
            val isLastLine = index == lines.lastIndex

            if (line.trim().startsWith("```")) {
                if (inCodeBlock) {
                    // Code block ends, render block
                    CodeBlock(code = codeBlockBuilder.toString().trim(), isStreaming = isLastLine && isStreaming)
                    codeBlockBuilder.setLength(0)
                    inCodeBlock = false
                } else {
                    inCodeBlock = true
                }
            } else if (inCodeBlock) {
                codeBlockBuilder.append(line).append("\n")
            } else {
                // Render standard line with bold, italics or inline code parsing
                val annotatedString = parseInlineFormatting(line, color)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start
                ) {
                    Text(
                        text = annotatedString,
                        fontSize = fontSize,
                        lineHeight = 22.sp,
                        color = color,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isLastLine && isStreaming) {
                        Spacer(modifier = Modifier.width(3.dp))
                        Box(
                            modifier = Modifier
                                .size(width = 8.dp, height = 15.dp)
                                .background(AccentCyan.copy(alpha = cursorAlpha))
                        )
                    }
                }
            }
        }
        
        // Handle unclosed code blocks gracefully
        if (inCodeBlock && codeBlockBuilder.isNotEmpty()) {
            CodeBlock(code = codeBlockBuilder.toString().trim(), isStreaming = isStreaming)
        }
    }
}

@Composable
fun CodeBlock(code: String, isStreaming: Boolean = false) {
    val context = LocalContext.current
    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
    val infiniteTransition = rememberInfiniteTransition("code_cursor")
    val cursorAlpha by infiniteTransition.animateFloat(
        initialValue = 0.1f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursor_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(DarkSurfaceSecondary)
            .border(1.dp, BorderGlassLight, RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CODE SNIPPET",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentIndigo,
                    letterSpacing = 1.sp
                )
                IconButton(
                    onClick = {
                        clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(code))
                        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("copy_code_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy Code",
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = code,
                        color = Color(0xFFA5B4FC), // Elegant light indigo text
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    if (isStreaming) {
                        Spacer(modifier = Modifier.width(3.dp))
                        Box(
                            modifier = Modifier
                                .size(width = 8.dp, height = 13.dp)
                                .background(Color(0xFFA5B4FC).copy(alpha = cursorAlpha))
                        )
                    }
                }
            }
        }
    }
}

// Quick Inline formatting helper (bolds `**text**`, inline codes ``code``, lists `* item`)
fun parseInlineFormatting(line: String, defaultColor: Color): androidx.compose.ui.text.AnnotatedString {
    return buildAnnotatedString {
        var currentText = line
        
        // Handle Bullet Points
        if (currentText.trim().startsWith("* ") || currentText.trim().startsWith("- ")) {
            withStyle(style = SpanStyle(fontWeight = FontWeight.Bold, color = AccentRed)) {
                append("• ")
            }
            currentText = currentText.trim().substring(2)
        }

        val parts = currentText.split("**")
        parts.forEachIndexed { index, part ->
            if (index % 2 == 1) {
                withStyle(style = SpanStyle(fontWeight = FontWeight.Bold, color = AccentCyan)) {
                    append(part)
                }
            } else {
                // Parse inline code `` ` `` within non-bold text
                val codeParts = part.split("`")
                codeParts.forEachIndexed { codeIndex, codePart ->
                    if (codeIndex % 2 == 1) {
                        withStyle(
                            style = SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF00FFCC),
                                background = Color(0x3300FFCC)
                            )
                        ) {
                            append(codePart)
                        }
                    } else {
                        append(codePart)
                    }
                }
            }
        }
    }
}
