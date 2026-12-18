package com.example.ui.chat

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CharacterPersona
import com.example.data.storage.SavedConversationSession
import java.util.Date

@Composable
fun AnswerVariantsSwitcher(
    variants: MessageVariantsState,
    enabled: Boolean,
    accentColor: Color,
    onSelectVariant: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val total = variants.answers.size
    val current = variants.selectedIndex
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF141824).copy(alpha = 0.78f))
                .clickable(enabled = enabled && current > 0) {
                    onSelectVariant(current - 1)
                }
                .padding(6.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Previous answer",
                tint = if (enabled && current > 0) Color.White else Color.White.copy(alpha = 0.35f),
                modifier = Modifier.size(16.dp)
            )
        }

        Text(
            text = "Answer ${current + 1}/$total",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        variants.answers.indices.forEach { idx ->
            val selected = idx == current
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (selected) accentColor.copy(alpha = 0.28f)
                        else Color(0xFF141824).copy(alpha = 0.75f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (selected) accentColor else Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50)
                    )
                    .clickable(enabled = enabled && !selected) {
                        onSelectVariant(idx)
                    }
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${idx + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.78f)
                )
            }
        }

        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF141824).copy(alpha = 0.78f))
                .clickable(enabled = enabled && current < total - 1) {
                    onSelectVariant(current + 1)
                }
                .padding(6.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Next answer",
                tint = if (enabled && current < total - 1) Color.White else Color.White.copy(alpha = 0.35f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun BotMessageActionsRow(
    messageId: String,
    isSpeaking: Boolean,
    isGenerating: Boolean,
    onReadAll: () -> Unit,
    onRestore: () -> Unit,
    onRedo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ActionPillButton(
            icon = if (isSpeaking) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp,
            label = if (isSpeaking) "Stop" else "Read all",
            enabled = true,
            highlighted = isSpeaking,
            onClick = onReadAll,
            modifier = Modifier.testTag("read_all_btn_$messageId")
        )
        ActionPillButton(
            icon = Icons.Filled.Restore,
            label = "Restore",
            enabled = !isGenerating,
            highlighted = false,
            onClick = onRestore,
            modifier = Modifier.testTag("restore_msg_btn_$messageId")
        )
        ActionPillButton(
            icon = Icons.Filled.Refresh,
            label = "Redo",
            enabled = !isGenerating,
            highlighted = false,
            onClick = onRedo,
            modifier = Modifier.testTag("redo_msg_btn_$messageId")
        )
    }
}

@Composable
fun UserMessageRestoreChip(
    messageId: String,
    isGenerating: Boolean,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.padding(top = 2.dp),
        horizontalArrangement = Arrangement.End
    ) {
        ActionPillButton(
            icon = Icons.Filled.Restore,
            label = "Restore",
            enabled = !isGenerating,
            highlighted = false,
            onClick = onRestore,
            modifier = Modifier.testTag("restore_user_msg_btn_$messageId")
        )
    }
}

@Composable
private fun ActionPillButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(
                if (highlighted) Color.White.copy(alpha = 0.24f)
                else Color(0xFF0E111A).copy(alpha = 0.72f)
            )
            .border(
                width = 1.dp,
                color = if (highlighted) Color.White.copy(alpha = 0.55f)
                else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(50)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.38f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.38f)
            )
        }
    }
}

@Composable
fun ConversationFlowBar(
    isGenerating: Boolean,
    autoContinueEnabled: Boolean,
    accentColor: Color,
    onStayHere: () -> Unit,
    onForwardConversation: () -> Unit,
    onToggleAutoContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xFF0A0D14).copy(alpha = 0.80f),
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.10f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionPillButton(
                icon = Icons.Filled.PauseCircleOutline,
                label = "Stay here",
                enabled = true,
                highlighted = !autoContinueEnabled,
                onClick = onStayHere,
                modifier = Modifier.testTag("stay_here_button")
            )

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .background(accentColor.copy(alpha = if (!isGenerating) 0.24f else 0.10f))
                    .border(
                        width = 1.dp,
                        color = accentColor.copy(alpha = if (!isGenerating) 0.65f else 0.25f),
                        shape = RoundedCornerShape(50)
                    )
                    .clickable(enabled = !isGenerating, onClick = onForwardConversation)
                    .padding(horizontal = 12.dp, vertical = 5.dp)
                    .testTag("forward_conversation_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.NavigateNext,
                        contentDescription = "Forward conversation",
                        tint = if (!isGenerating) Color.White else Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Forward / +Msg",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (!isGenerating) Color.White else Color.White.copy(alpha = 0.4f)
                    )
                }
            }

            ActionPillButton(
                icon = Icons.Filled.Autorenew,
                label = if (autoContinueEnabled) "Auto ON (Stop)" else "Auto +Msg",
                enabled = true,
                highlighted = autoContinueEnabled,
                onClick = onToggleAutoContinue,
                modifier = Modifier.testTag("auto_continue_button")
            )
        }
    }
}

@Composable
fun CharacterHistorySheetContent(
    persona: CharacterPersona,
    savedSessions: List<SavedConversationSession>,
    accentColor: Color,
    isGenerating: Boolean,
    onRestartNewChat: () -> Unit,
    onLoadSession: (SavedConversationSession) -> Unit,
    onDeleteSession: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.History,
                contentDescription = null,
                tint = accentColor
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${persona.name}'s History",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "Restart as many times as you like — past chats stay saved here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Button(
            onClick = onRestartNewChat,
            enabled = !isGenerating,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("history_restart_chat_button")
        ) {
            Icon(
                imageVector = Icons.Filled.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Save Current & Restart New Chat")
        }

        if (savedSessions.isEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No saved history yet for ${persona.name}. Tap Restart anytime to save your current conversation and begin a new timeline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = savedSessions,
                    key = { it.id }
                ) { session ->
                    val formattedTime = remember(session.savedAtMillis) {
                        if (session.savedAtMillis > 0L) {
                            DateFormat.format("MMM d, h:mm a", Date(session.savedAtMillis)).toString()
                        } else {
                            "Saved session"
                        }
                    }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$formattedTime • ${session.messageCount} msgs",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accentColor
                                )
                                IconButton(
                                    onClick = { onDeleteSession(session.id) },
                                    modifier = Modifier.testTag("delete_session_${session.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Delete saved chat",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (session.preview.isNotBlank()) {
                                Text(
                                    text = session.preview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = { onLoadSession(session) },
                                enabled = !isGenerating,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("load_session_${session.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Restore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Load This Conversation")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FullMessageReaderDialog(
    personaName: String,
    rawText: String,
    onDismiss: () -> Unit
) {
    val formatted = remember(rawText) { buildRoleplayAnnotatedString(rawText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(personaName) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF0F121B)
                ) {
                    Text(
                        text = formatted,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
