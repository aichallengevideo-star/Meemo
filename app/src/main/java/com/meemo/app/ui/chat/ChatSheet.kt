package com.meemo.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meemo.app.core.AssistantState
import com.meemo.app.core.ChatMessage
import com.meemo.app.core.ChatSender
import com.meemo.app.ui.hud.HudActionButton
import com.meemo.app.ui.theme.MeemoColors

/**
 * Phase 2 live Text + Voice chat panel.
 * Always usable even if microphone permission is denied or speech recognition is unavailable.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatSheet(
    messages: List<ChatMessage>,
    assistantState: AssistantState,
    liveTranscript: String,
    isSending: Boolean,
    onDismiss: () -> Unit,
    onSendMessage: (String) -> Unit,
    onMicTapped: () -> Unit,
    onStopSpeaking: () -> Unit,
    onClearChat: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var composerText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MeemoColors.BgSurfaceSolid,
        contentColor = MeemoColors.IceWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "MEEMO LIVE • GEMINI / JARVIS",
                        style = MaterialTheme.typography.labelMedium,
                        color = MeemoColors.CyanCore
                    )
                    Text(
                        text = "Try: \"YouTube kholo\", \"7 baje ka alarm\", \"Torch on\", \"RAM status\"",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeemoColors.TextSecondary
                    )
                }
                if (messages.isNotEmpty()) {
                    HudActionButton(
                        label = "Clear",
                        accentColor = MeemoColors.MutedSlate,
                        onClick = onClearChat
                    )
                }
            }

            HorizontalDivider(color = MeemoColors.CyanCore.copy(alpha = 0.25f))

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Type a message or tap Mic for live voice chat with MEEMO.\nAsk anything or say \"YouTube kholo\", \"Torch on\", \"5 min timer\".",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MeemoColors.TextSecondary
                            )
                        }
                    }
                }
                items(messages, key = { it.id }) { msg ->
                    ChatBubble(msg = msg)
                }
            }

            if (assistantState == AssistantState.LISTENING && liveTranscript.isNotBlank()) {
                Text(
                    text = "Hearing: \"$liveTranscript\"",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MeemoColors.SuccessTeal
                )
            }

            if (isSending) {
                Text(
                    text = "MEEMO is thinking...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MeemoColors.AmberSoft
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = composerText,
                    onValueChange = { composerText = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Ask MEEMO...") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            val trimmed = composerText.trim()
                            if (trimmed.isNotEmpty()) {
                                onSendMessage(trimmed)
                                composerText = ""
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MeemoColors.CyanCore,
                        unfocusedBorderColor = MeemoColors.MutedSlate,
                        focusedTextColor = MeemoColors.IceWhite,
                        unfocusedTextColor = MeemoColors.IceWhite,
                        cursorColor = MeemoColors.CyanCore
                    )
                )
                HudActionButton(
                    label = "Send",
                    accentColor = MeemoColors.CyanCore,
                    isActive = composerText.isNotBlank(),
                    onClick = {
                        val trimmed = composerText.trim()
                        if (trimmed.isNotEmpty()) {
                            onSendMessage(trimmed)
                            composerText = ""
                        }
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudActionButton(
                    label = if (assistantState == AssistantState.LISTENING) "Stop Mic" else "Mic",
                    accentColor = if (assistantState == AssistantState.LISTENING) {
                        MeemoColors.SuccessTeal
                    } else {
                        MeemoColors.CyanElectric
                    },
                    isActive = assistantState == AssistantState.LISTENING,
                    onClick = onMicTapped,
                    modifier = Modifier.weight(1f)
                )
                if (assistantState == AssistantState.SPEAKING) {
                    HudActionButton(
                        label = "Stop Voice",
                        accentColor = MeemoColors.DangerCoral,
                        isActive = true,
                        onClick = onStopSpeaking,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@Composable
private fun ChatBubble(msg: ChatMessage) {
    val isUser = msg.sender == ChatSender.USER
    val accent = when {
        msg.isError -> MeemoColors.DangerCoral
        isUser -> MeemoColors.CyanCore
        else -> MeemoColors.AmberAccent
    }
    val bubbleShape = CutCornerShape(
        topStart = if (isUser) 10.dp else 2.dp,
        bottomEnd = if (isUser) 2.dp else 10.dp,
        topEnd = 10.dp,
        bottomStart = 10.dp
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(bubbleShape)
                .background(if (isUser) MeemoColors.CyanDeep.copy(alpha = 0.34f) else MeemoColors.BgDeepNavy)
                .border(1.dp, accent.copy(alpha = 0.52f), bubbleShape)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isUser) "YOU" else if (msg.sender == ChatSender.SYSTEM) "SYSTEM" else "MEEMO",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.5.sp,
                    color = accent
                )
                Text(
                    text = msg.timestampLabel,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.sp,
                    color = MeemoColors.TextSecondary
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = msg.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MeemoColors.IceWhite
            )
        }
    }
}
