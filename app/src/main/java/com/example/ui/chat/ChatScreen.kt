package com.example.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.CharacterPersona
import com.example.data.model.ChatMessage
import com.example.data.model.PersonaCatalog
import com.example.ui.components.ErrorBanner
import com.example.ui.components.PersonaAvatar
import com.example.ui.components.TraitPill
import com.example.ui.components.rememberCustomAvatarBitmap
import com.example.ui.components.rememberPresetAvatarBitmap
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onNavigateBack: () -> Unit,
    onEditCharacter: (String) -> Unit
) {
    val characterState by viewModel.characterState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val chatError by viewModel.chatError.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val memorySummary by viewModel.memorySummary.collectAsStateWithLifecycle()
    val savedSessions by viewModel.savedSessions.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val autoContinueEnabled by viewModel.autoContinueEnabled.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val speechReader = remember(context) { ChatSpeechReader(context) }
    DisposableEffect(speechReader) {
        onDispose { speechReader.release() }
    }
    val speakingMessageId by speechReader.speakingMessageId.collectAsStateWithLifecycle()
    val fallbackReaderText by speechReader.fallbackReaderText.collectAsStateWithLifecycle()

    var showPersonaSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showRestartDialog by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var messageToRestore by remember { mutableStateOf<ChatMessage?>(null) }
    var readerDialogText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(fallbackReaderText) {
        fallbackReaderText?.let { pendingFallback ->
            readerDialogText = pendingFallback
            speechReader.consumeFallbackReaderText()
        }
    }

    val persona = (characterState as? CharacterDetailState.Success)?.character
    val accent = persona?.let { PersonaCatalog.resolveAccent(it.accentKey) }
        ?: PersonaCatalog.accentPalettes.first()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0C12))
    ) {
        // Full-bleed character background image matching the card artwork
        if (persona != null) {
            ChatCharacterBackground(persona = persona)
        }

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xFF090B10).copy(alpha = 0.76f),
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                        actionIconContentColor = Color.White
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("chat_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to roster"
                            )
                        }
                    },
                    title = {
                        if (persona != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .clickable { showPersonaSheet = true }
                                    .padding(vertical = 4.dp)
                            ) {
                                PersonaAvatar(
                                    avatarKey = persona.avatarKey,
                                    accentKey = persona.accentKey,
                                    name = persona.name,
                                    size = 40.dp
                                )
                                Column {
                                    Text(
                                        text = persona.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (persona.tagline.isNotBlank()) {
                                        Text(
                                            text = persona.tagline,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accent.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Conversation",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                        }
                    },
                    actions = {
                        if (persona != null) {
                            IconButton(
                                onClick = { showHistorySheet = true },
                                modifier = Modifier.testTag("chat_history_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.History,
                                    contentDescription = "Character saved chat history"
                                )
                            }
                            IconButton(
                                onClick = { showPersonaSheet = true },
                                modifier = Modifier.testTag("inspect_persona_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Info,
                                    contentDescription = "Inspect character backstory"
                                )
                            }
                            Box {
                                IconButton(onClick = { menuExpanded = true }) {
                                    Icon(
                                        imageVector = Icons.Filled.MoreVert,
                                        contentDescription = "Chat options"
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Saved Chat History (${savedSessions.size})") },
                                        leadingIcon = {
                                            Icon(Icons.Filled.History, contentDescription = null)
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            showHistorySheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Save & Restart New Chat") },
                                        leadingIcon = {
                                            Icon(Icons.Filled.RestartAlt, contentDescription = null)
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            showRestartDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Edit Persona") },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Edit, contentDescription = null)
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onEditCharacter(persona.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            ) {
                AnimatedVisibility(visible = chatError != null) {
                    chatError?.let { msg ->
                        ErrorBanner(
                            message = msg,
                            onDismiss = viewModel::dismissError,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
                AnimatedVisibility(visible = statusBanner != null) {
                    statusBanner?.let { msg ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = Color(0xFF141824).copy(alpha = 0.88f),
                            border = BorderStroke(1.dp, accent.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = viewModel::dismissStatusBanner) {
                                    Text("OK", color = accent.primary)
                                }
                            }
                        }
                    }
                }

                when {
                    characterState is CharacterDetailState.Loading || messagesState is MessagesState.Loading -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Color.White)
                        }
                    }

                    characterState is CharacterDetailState.Error -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (characterState as CharacterDetailState.Error).message,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    persona == null -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "This character no longer exists.",
                                color = Color.White
                            )
                        }
                    }

                    else -> {
                        val messages = (messagesState as? MessagesState.Success)?.messages ?: emptyList()
                        ChatMessagesArea(
                            viewModel = viewModel,
                            messages = messages,
                            persona = persona,
                            accentColor = accent.primary,
                            speakingMessageId = speakingMessageId,
                            onReadAll = { msg ->
                                if (!speechReader.toggleRead(msg.id, msg.text)) {
                                    readerDialogText = msg.text
                                }
                            },
                            onRequestRestore = { msg -> messageToRestore = msg },
                            onRedoMessage = { msg ->
                                speechReader.stop()
                                viewModel.redoMessage(msg)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                        ConversationFlowBar(
                            isGenerating = isGenerating,
                            autoContinueEnabled = autoContinueEnabled,
                            accentColor = accent.primary,
                            onStayHere = viewModel::stayHere,
                            onForwardConversation = {
                                speechReader.stop()
                                viewModel.forwardConversation()
                            },
                            onToggleAutoContinue = viewModel::toggleAutoContinue
                        )
                        ChatComposerBar(
                            viewModel = viewModel,
                            personaName = persona.name
                        )
                    }
                }
            }
        }
    }

    if (showPersonaSheet && persona != null) {
        ModalBottomSheet(
            onDismissRequest = { showPersonaSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            PersonaInspectorContent(
                persona = persona,
                accentColor = accent.primary,
                memorySummary = memorySummary,
                onEdit = {
                    showPersonaSheet = false
                    onEditCharacter(persona.id)
                }
            )
        }
    }

    if (showHistorySheet && persona != null) {
        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            CharacterHistorySheetContent(
                persona = persona,
                savedSessions = savedSessions,
                accentColor = accent.primary,
                isGenerating = isGenerating,
                onRestartNewChat = {
                    showHistorySheet = false
                    speechReader.stop()
                    viewModel.restartConversation()
                },
                onLoadSession = { session ->
                    showHistorySheet = false
                    speechReader.stop()
                    viewModel.loadSavedSession(session)
                },
                onDeleteSession = { sessionId ->
                    viewModel.deleteSavedSession(sessionId)
                }
            )
        }
    }

    if (showRestartDialog && persona != null) {
        AlertDialog(
            onDismissRequest = { showRestartDialog = false },
            title = { Text("Save & restart conversation?") },
            text = {
                Text("Your current conversation will be saved inside ${persona.name}'s History so you can reload it anytime, and a fresh chat will begin.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestartDialog = false
                        speechReader.stop()
                        viewModel.restartConversation()
                    }
                ) {
                    Text("Save & Restart")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestartDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    messageToRestore?.let { targetMsg ->
        AlertDialog(
            onDismissRequest = { messageToRestore = null },
            title = { Text("Restore to this message?") },
            text = {
                Text("Rewinds the active chat back to this message. Any later messages are saved in ${persona?.name ?: "this character"}'s History first.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        messageToRestore = null
                        speechReader.stop()
                        viewModel.restoreToMessage(targetMsg)
                    }
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { messageToRestore = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    readerDialogText?.let { fullText ->
        FullMessageReaderDialog(
            personaName = persona?.name ?: "Message",
            rawText = fullText,
            onDismiss = { readerDialogText = null }
        )
    }
}

@Composable
private fun ChatMessagesArea(
    viewModel: ChatViewModel,
    messages: List<ChatMessage>,
    persona: CharacterPersona,
    accentColor: Color,
    speakingMessageId: String?,
    onReadAll: (ChatMessage) -> Unit,
    onRequestRestore: (ChatMessage) -> Unit,
    onRedoMessage: (ChatMessage) -> Unit,
    modifier: Modifier = Modifier
) {
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val replacingMessageId by viewModel.replacingMessageId.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val variantsByMessageId by viewModel.variantsByMessageId.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)

    var didInitialScroll by remember(persona.id) { mutableStateOf(false) }
    var autoFollowBottom by remember(persona.id) { mutableStateOf(true) }
    var userDragging by remember(persona.id) { mutableStateOf(false) }

    LaunchedEffect(listState, persona.id) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> userDragging = true
                is DragInteraction.Stop, is DragInteraction.Cancel -> userDragging = false
            }
        }
    }

    LaunchedEffect(listState, persona.id) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (scrolling, canScrollForward) ->
                if (userDragging || (!scrolling && !canScrollForward)) {
                    autoFollowBottom = !canScrollForward
                }
            }
    }

    // Scroll immediately to the true bottom once LazyColumn has laid out initial messages.
    LaunchedEffect(persona.id, messages.size, listState.layoutInfo.totalItemsCount) {
        val total = listState.layoutInfo.totalItemsCount
        if (!didInitialScroll && messages.isNotEmpty() && total >= messages.size) {
            didInitialScroll = true
            autoFollowBottom = true
            listState.scrollToItem((total - 1).coerceAtLeast(0))
        }
    }

    // Re-pin and scroll smoothly when user sends a message or triggers Forward.
    LaunchedEffect(isGenerating, replacingMessageId) {
        if (isGenerating && replacingMessageId == null && autoFollowBottom) {
            val total = listState.layoutInfo.totalItemsCount
            if (total > 0) {
                listState.animateScrollToItem(total - 1)
            }
        }
    }

    // Auto-scroll smoothly when a new message is appended.
    LaunchedEffect(messages.size, messages.lastOrNull()?.id) {
        if (messages.isNotEmpty()) {
            val lastIsUser = messages.lastOrNull()?.role == "user"
            if (lastIsUser) {
                autoFollowBottom = true
            }
            if (lastIsUser || autoFollowBottom) {
                val anchorIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                listState.animateScrollToItem(anchorIdx)
            }
        }
    }

    // Follow streaming chunks reliably even when tall replies exceed screen height, unless user scrolled up.
    val streamBucket = (streamingReply?.length ?: -1) / 80
    LaunchedEffect(streamingReply != null, streamBucket, listState.layoutInfo.totalItemsCount) {
        if (streamingReply != null && replacingMessageId == null && autoFollowBottom && !userDragging) {
            val anchorIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            listState.scrollToItem(anchorIdx)
        }
    }

    // Keep scrolled to bottom when the soft keyboard opens.
    LaunchedEffect(imeBottomPx) {
        if (imeBottomPx > 0 && autoFollowBottom && !listState.isScrollInProgress) {
            val anchorIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            listState.scrollToItem(anchorIdx)
        }
    }

    Box(modifier = modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (messages.isEmpty() && streamingReply == null) {
                item(key = "empty_greeting_card") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = Color(0xFF0E1017).copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            PersonaAvatar(
                                avatarKey = persona.avatarKey,
                                accentKey = persona.accentKey,
                                name = persona.name,
                                size = 64.dp
                            )
                            Text(
                                text = persona.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Text(
                                text = "Say hello to start your conversation with ${persona.name}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.76f)
                            )
                        }
                    }
                }
            }

            items(
                items = messages,
                key = { it.id },
                contentType = { it.role }
            ) { msg ->
                val isBeingRedone = (replacingMessageId == msg.id) && (streamingReply != null)
                ChatBubble(
                    message = msg,
                    overrideStreamingText = if (isBeingRedone) streamingReply else null,
                    variants = variantsByMessageId[msg.id],
                    isSpeaking = speakingMessageId == msg.id,
                    isGenerating = isGenerating,
                    persona = persona,
                    accentColor = accentColor,
                    onReadAll = { onReadAll(msg) },
                    onRestore = { onRequestRestore(msg) },
                    onRedo = { onRedoMessage(msg) },
                    onSelectVariant = { idx -> viewModel.selectAnswerVariant(msg.id, idx) }
                )
            }

            if (streamingReply != null && replacingMessageId == null) {
                item(key = "streaming_bubble") {
                    StreamingCharacterBubble(
                        text = streamingReply.orEmpty(),
                        persona = persona,
                        accentColor = accentColor
                    )
                }
            }

            // Dedicated 1dp anchor so scrolling to the last index shows the bottom of tall replies cleanly.
            item(key = "bottom_anchor") {
                Spacer(modifier = Modifier.height(4.dp))
            }
        }

        val showScrollBottomFab by remember {
            derivedStateOf {
                listState.canScrollForward && !autoFollowBottom && (messages.isNotEmpty() || streamingReply != null)
            }
        }
        if (showScrollBottomFab) {
            SmallFloatingActionButton(
                onClick = {
                    autoFollowBottom = true
                    coroutineScope.launch {
                        val anchorIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                        listState.animateScrollToItem(anchorIdx)
                    }
                },
                containerColor = Color(0xFF141824).copy(alpha = 0.92f),
                contentColor = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp)
                    .testTag("chat_scroll_bottom_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Scroll to bottom"
                )
            }
        }
    }
}

@Composable
private fun ChatComposerBar(
    viewModel: ChatViewModel,
    personaName: String
) {
    val composerText by viewModel.composerText.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()

    Surface(
        color = Color(0xFF090B10).copy(alpha = 0.84f),
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = composerText,
                onValueChange = viewModel::onComposerChanged,
                placeholder = {
                    Text(
                        text = stringResource(R.string.chat_input_hint, personaName),
                        color = Color.White.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                maxLines = 4,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send
                ),
                keyboardActions = KeyboardActions(
                    onSend = { viewModel.sendMessage() }
                ),
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.Black.copy(alpha = 0.72f),
                    unfocusedContainerColor = Color.Black.copy(alpha = 0.58f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Color.White,
                    focusedBorderColor = Color.White.copy(alpha = 0.55f),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_message_input")
            )

            FilledIconButton(
                onClick = viewModel::sendMessage,
                enabled = composerText.isNotBlank() && !isGenerating,
                modifier = Modifier
                    .size(50.dp)
                    .testTag("send_message_button"),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.White,
                    contentColor = Color.Black,
                    disabledContainerColor = Color.White.copy(alpha = 0.25f),
                    disabledContentColor = Color.Black.copy(alpha = 0.45f)
                )
            ) {
                if (isGenerating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color.Black,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send message"
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatCharacterBackground(persona: CharacterPersona) {
    val customBitmap = rememberCustomAvatarBitmap(persona.avatarKey)
    val avatar = remember(persona.avatarKey) { PersonaCatalog.resolveAvatar(persona.avatarKey) }
    val presetBitmap = if (customBitmap == null) rememberPresetAvatarBitmap(avatar.drawableRes) else null
    val accent = remember(persona.accentKey) { PersonaCatalog.resolveAccent(persona.accentKey) }
    val emblemBackdrop = remember(persona.accentKey) {
        Brush.verticalGradient(
            colors = listOf(
                accent.container,
                Color(0xFF0E1018),
                Color(0xFF07080D)
            )
        )
    }
    val scrimBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.42f),
                Color(0xFF090B10).copy(alpha = 0.54f),
                Color(0xFF090B10).copy(alpha = 0.72f)
            )
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val bitmapToDraw = customBitmap ?: presetBitmap
        if (bitmapToDraw != null) {
            Image(
                bitmap = bitmapToDraw,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrimBrush)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(emblemBackdrop),
                contentAlignment = Alignment.Center
            ) {
                avatar.icon?.let { emblemIcon ->
                    Icon(
                        imageVector = emblemIcon,
                        contentDescription = null,
                        tint = accent.primary.copy(alpha = 0.16f),
                        modifier = Modifier.size(220.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessage,
    overrideStreamingText: String?,
    variants: MessageVariantsState?,
    isSpeaking: Boolean,
    isGenerating: Boolean,
    persona: CharacterPersona,
    accentColor: Color,
    onReadAll: () -> Unit,
    onRestore: () -> Unit,
    onRedo: () -> Unit,
    onSelectVariant: (Int) -> Unit
) {
    val isUser = message.role == "user"
    val displayedText = overrideStreamingText ?: message.text
    val formattedBotText = remember(displayedText, isUser) {
        if (isUser) null else buildRoleplayAnnotatedString(displayedText)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom
        ) {
            if (!isUser) {
                PersonaAvatar(
                    avatarKey = persona.avatarKey,
                    accentKey = persona.accentKey,
                    name = persona.name,
                    size = 32.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            Surface(
                modifier = Modifier.widthIn(max = if (isUser) 300.dp else 340.dp),
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (isUser) 18.dp else 4.dp,
                    bottomEnd = if (isUser) 4.dp else 18.dp
                ),
                color = if (isUser) {
                    // High-contrast black-and-white user message bubble
                    Color(0xFF070709)
                } else {
                    // Semi-transparent dark glass bubble so character background shows softly through
                    Color(0xFF0F121B).copy(alpha = 0.72f)
                },
                border = if (isUser) {
                    BorderStroke(1.dp, Color.White.copy(alpha = 0.30f))
                } else {
                    BorderStroke(1.dp, accentColor.copy(alpha = 0.28f))
                }
            ) {
                when {
                    isUser -> {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }

                    overrideStreamingText != null && overrideStreamingText.isBlank() -> {
                        TypingIndicatorDots(
                            dotColor = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    }

                    else -> {
                        Text(
                            text = formattedBotText ?: AnnotatedString(displayedText),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }

        if (isUser) {
            UserMessageRestoreChip(
                messageId = message.id,
                isGenerating = isGenerating,
                onRestore = onRestore
            )
        } else {
            Column(modifier = Modifier.padding(start = 40.dp)) {
                if (variants != null && variants.answers.size > 1) {
                    AnswerVariantsSwitcher(
                        variants = variants,
                        enabled = !isGenerating,
                        accentColor = accentColor,
                        onSelectVariant = onSelectVariant
                    )
                }
                BotMessageActionsRow(
                    messageId = message.id,
                    isSpeaking = isSpeaking,
                    isGenerating = isGenerating,
                    onReadAll = onReadAll,
                    onRestore = onRestore,
                    onRedo = onRedo
                )
            }
        }
    }
}

@Composable
private fun StreamingCharacterBubble(
    text: String,
    persona: CharacterPersona,
    accentColor: Color
) {
    val formattedText = remember(text) {
        buildRoleplayAnnotatedString(text)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        PersonaAvatar(
            avatarKey = persona.avatarKey,
            accentKey = persona.accentKey,
            name = persona.name,
            size = 32.dp
        )
        Spacer(modifier = Modifier.width(8.dp))

        Surface(
            modifier = Modifier.widthIn(max = 340.dp),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = 4.dp,
                bottomEnd = 18.dp
            ),
            color = Color(0xFF0F121B).copy(alpha = 0.72f),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
        ) {
            if (text.isBlank()) {
                TypingIndicatorDots(
                    dotColor = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            } else {
                Text(
                    text = formattedText,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        }
    }
}

/**
 * Formats character roleplay messages with three distinct visual treatments:
 * - Emotions / vocal delivery in brackets `[...]` (or `**[... ]**`): **bold bracket letters** in bright white.
 * - Actions, movement, and physical cues `*...*`: lighter font weight, slightly less white, and *italic*.
 * - Spoken dialogue: crisp upright bright white text.
 */
internal fun buildRoleplayAnnotatedString(raw: String): AnnotatedString {
    val dialogueColor = Color.White
    val bracketEmotionColor = Color.White
    val actionColor = Color.White.copy(alpha = 0.72f)

    return buildAnnotatedString {
        var i = 0
        val n = raw.length
        while (i < n) {
            when {
                // Case 1: Bold bracketed emotion cue **[...]**
                raw.startsWith("**[", i) -> {
                    val closeIdx = raw.indexOf("]**", startIndex = i + 3)
                    val newlineIdx = raw.indexOf('\n', startIndex = i + 3)
                    if (closeIdx != -1 && (newlineIdx == -1 || closeIdx < newlineIdx)) {
                        val content = raw.substring(i + 2, closeIdx + 1)
                        withStyle(
                            SpanStyle(
                                fontWeight = FontWeight.Bold,
                                fontStyle = FontStyle.Normal,
                                color = bracketEmotionColor
                            )
                        ) {
                            append(content)
                        }
                        i = closeIdx + 3
                    } else {
                        withStyle(SpanStyle(color = dialogueColor)) {
                            append(raw[i])
                        }
                        i++
                    }
                }

                // Case 2: Plain bracketed emotion cue [...]
                raw[i] == '[' -> {
                    val closeIdx = raw.indexOf(']', startIndex = i + 1)
                    val newlineIdx = raw.indexOf('\n', startIndex = i + 1)
                    if (closeIdx != -1 && (newlineIdx == -1 || closeIdx < newlineIdx)) {
                        val content = raw.substring(i, closeIdx + 1)
                        withStyle(
                            SpanStyle(
                                fontWeight = FontWeight.Bold,
                                fontStyle = FontStyle.Normal,
                                color = bracketEmotionColor
                            )
                        ) {
                            append(content)
                        }
                        i = closeIdx + 1
                    } else {
                        withStyle(SpanStyle(color = dialogueColor)) {
                            append(raw[i])
                        }
                        i++
                    }
                }

                // Case 3: Bold emphasis **...**
                raw.startsWith("**", i) -> {
                    val closeIdx = raw.indexOf("**", startIndex = i + 2)
                    val paraBreak = raw.indexOf("\n\n", startIndex = i + 2)
                    if (closeIdx != -1 && (paraBreak == -1 || closeIdx < paraBreak)) {
                        val content = raw.substring(i + 2, closeIdx)
                        withStyle(
                            SpanStyle(
                                fontWeight = FontWeight.Bold,
                                fontStyle = FontStyle.Normal,
                                color = dialogueColor
                            )
                        ) {
                            append(content)
                        }
                        i = closeIdx + 2
                    } else {
                        i += 2
                    }
                }

                // Case 4: Action / movement / internal feeling *...* -> lighter, slightly less white, italic
                raw[i] == '*' -> {
                    val closeIdx = findClosingActionAsterisk(raw, i + 1)
                    if (closeIdx != -1) {
                        val content = raw.substring(i + 1, closeIdx)
                        appendStyledActionSegment(
                            content = content,
                            actionColor = actionColor,
                            bracketEmotionColor = bracketEmotionColor
                        )
                        i = closeIdx + 1
                    } else {
                        val paraBreak = raw.indexOf("\n\n", startIndex = i + 1)
                        if (paraBreak == -1) {
                            // Streaming mid-action in the trailing paragraph: style smoothly without dangling '*'
                            val rest = raw.substring(i + 1)
                            appendStyledActionSegment(
                                content = rest,
                                actionColor = actionColor,
                                bracketEmotionColor = bracketEmotionColor
                            )
                            i = n
                        } else {
                            // Stray unclosed '*' earlier in text: render literally without italicizing subsequent paragraphs
                            withStyle(SpanStyle(color = dialogueColor)) {
                                append('*')
                            }
                            i++
                        }
                    }
                }

                // Case 5: Spoken dialogue / regular text
                else -> {
                    val nextSpecial = findNextSpecialIndex(raw, i)
                    val segment = raw.substring(i, nextSpecial)
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Normal,
                            fontStyle = FontStyle.Normal,
                            color = dialogueColor
                        )
                    ) {
                        append(segment)
                    }
                    i = nextSpecial
                }
            }
        }
    }
}

private fun AnnotatedString.Builder.appendStyledActionSegment(
    content: String,
    actionColor: Color,
    bracketEmotionColor: Color
) {
    var j = 0
    val len = content.length
    while (j < len) {
        when {
            content.startsWith("**[", j) -> {
                val close = content.indexOf("]**", j + 3)
                val nl = content.indexOf('\n', j + 3)
                if (close != -1 && (nl == -1 || close < nl)) {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Normal,
                            color = bracketEmotionColor
                        )
                    ) {
                        append(content.substring(j + 2, close + 1))
                    }
                    j = close + 3
                } else {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Light,
                            fontStyle = FontStyle.Italic,
                            color = actionColor
                        )
                    ) {
                        append(content[j])
                    }
                    j++
                }
            }

            content[j] == '[' -> {
                val close = content.indexOf(']', j + 1)
                val nl = content.indexOf('\n', j + 1)
                if (close != -1 && (nl == -1 || close < nl)) {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Normal,
                            color = bracketEmotionColor
                        )
                    ) {
                        append(content.substring(j, close + 1))
                    }
                    j = close + 1
                } else {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Light,
                            fontStyle = FontStyle.Italic,
                            color = actionColor
                        )
                    ) {
                        append(content[j])
                    }
                    j++
                }
            }

            else -> {
                val nextBracket = content.indexOf('[', j).let { idx -> if (idx == -1) len else idx }
                val endIdx = content.indexOf("**[", j).let { idx ->
                    if (idx == -1) nextBracket else minOf(idx, nextBracket)
                }
                val chunkEnd = if (endIdx <= j) j + 1 else endIdx
                withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.Light,
                        fontStyle = FontStyle.Italic,
                        color = actionColor
                    )
                ) {
                    append(content.substring(j, chunkEnd))
                }
                j = chunkEnd
            }
        }
    }
}

private fun findClosingActionAsterisk(text: String, startIndex: Int): Int {
    var idx = startIndex
    val n = text.length
    while (idx < n) {
        if (text.startsWith("\n\n", idx)) return -1
        if (text.startsWith("**[", idx)) {
            val close = text.indexOf("]**", idx + 3)
            val nl = text.indexOf('\n', idx + 3)
            idx = if (close != -1 && (nl == -1 || close < nl)) close + 3 else idx + 2
            continue
        }
        if (text.startsWith("**", idx)) {
            idx += 2
            continue
        }
        if (text[idx] == '*') return idx
        idx++
    }
    return -1
}

private fun findNextSpecialIndex(text: String, startIndex: Int): Int {
    var idx = startIndex
    while (idx < text.length) {
        val c = text[idx]
        if (c == '*' || c == '[') return idx
        idx++
    }
    return text.length
}

@Composable
private fun TypingIndicatorDots(
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "typing")
    val alpha1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(450), RepeatMode.Reverse),
        label = "dot1"
    )
    val alpha2 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(450, delayMillis = 150), RepeatMode.Reverse),
        label = "dot2"
    )
    val alpha3 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(450, delayMillis = 300), RepeatMode.Reverse),
        label = "dot3"
    )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(alpha1, alpha2, alpha3).forEach { alpha ->
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .alpha(alpha)
                    .background(dotColor)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonaInspectorContent(
    persona: CharacterPersona,
    accentColor: Color,
    memorySummary: String,
    onEdit: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PersonaAvatar(
                avatarKey = persona.avatarKey,
                accentKey = persona.accentKey,
                name = persona.name,
                size = 64.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = persona.name,
                    style = MaterialTheme.typography.headlineSmall
                )
                if (persona.tagline.isNotBlank()) {
                    Text(
                        text = persona.tagline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = accentColor
                    )
                }
            }
        }

        if (persona.traits.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                persona.traits.forEach { trait ->
                    TraitPill(text = trait, accentColor = accentColor)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "BACKSTORY",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = persona.backstory,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        if (persona.speakingStyle.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "SPEAKING STYLE",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = persona.speakingStyle,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        if (memorySummary.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "ACTIVE CONVERSATION MEMORY",
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor
                )
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ) {
                    Text(
                        text = memorySummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onEdit,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Edit,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Edit Character Persona")
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
