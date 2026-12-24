package com.ascend.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ascend.app.DashboardState
import com.ascend.app.core.database.SystemMessageEntity
import com.ascend.app.domain.SystemTone
import com.ascend.app.ui.components.*
import com.ascend.app.ui.theme.*
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SystemScreen(
    state: DashboardState,
    messages: List<SystemMessageEntity>,
    isThinking: Boolean,
    onSend: (String, SystemTone) -> Unit,
    onClear: () -> Unit,
    proposal: com.ascend.app.core.database.SystemProposalEntity? = null,
    actionBusy: Boolean = false,
    onConfirm: (String, Boolean) -> Unit = { _, _ -> },
    onTraining: () -> Unit = {},
) {
    var input by rememberSaveable { mutableStateOf("") }
    var toneName by rememberSaveable { mutableStateOf(SystemTone.DIRECT.name) }
    var showInfo by remember { mutableStateOf(false) }
    var showClear by remember { mutableStateOf(false) }
    val tone = SystemTone.valueOf(toneName)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val newestSystemId = messages.lastOrNull { it.role != "PLAYER" }?.id
    var lastRenderedSystemId by rememberSaveable { mutableStateOf(newestSystemId) }

    fun submit(text: String = input) {
        val message = text.trim()
        if (message.isNotEmpty() && !isThinking && !actionBusy) {
            onSend(message, tone)
            if (message == input.trim()) input = ""
        }
    }

    val keyboard = WindowInsets.isImeVisible
    val motion = LocalMotionEnabled.current
    var opened by remember { mutableStateOf(false) }
    var chatHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(messages.lastOrNull()?.id, isThinking, proposal?.id, keyboard, chatHeight) {
        if (messages.isEmpty()) return@LaunchedEffect
        val last = messages.lastIndex + (if (isThinking) 1 else 0) + (if (proposal != null) 1 else 0)
        if (opened && motion && !keyboard) listState.animateScrollToItem(last) else listState.scrollToItem(last)
        opened = true
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = if (keyboard) 4.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            SystemAvatar(size = if (keyboard) 36.dp else 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("SYSTEM", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(3.dp))
                Text(if (isThinking) "Thinking…" else if (keyboard) tone.displayName else "On device", style = MaterialTheme.typography.labelSmall, color = if (isThinking) EnergyAmber else EnergyCyan)
            }
            IconButton(onClick = { showInfo = true }) { Icon(Icons.Outlined.Info, "About SYSTEM", tint = TextSecondary) }
            IconButton(onClick = onTraining) { Icon(Icons.Outlined.FitnessCenter, "Open training plan", tint = EnergyCyan) }
            IconButton(onClick = { showClear = true }, enabled = messages.isNotEmpty() && !isThinking && !actionBusy) { Icon(Icons.Outlined.DeleteOutline, "Clear conversation", tint = TextSecondary) }
        }

        androidx.compose.animation.AnimatedVisibility(visible = !keyboard,
            enter = if (motion) fadeIn(tween(160)) + androidx.compose.animation.expandVertically(tween(210)) else androidx.compose.animation.EnterTransition.None,
            exit = if (motion) fadeOut(tween(90)) + androidx.compose.animation.shrinkVertically(tween(160)) else androidx.compose.animation.ExitTransition.None) {
            Column {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    SystemTone.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = tone == option, onClick = { toneName = option.name },
                            shape = SegmentedButtonDefaults.itemShape(index, SystemTone.entries.size), icon = {},
                            label = { Text(option.displayName.lowercase().replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.titleSmall) },
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Log food", "My macros", "My week", "Log water", "My habits", "Scan my day", "Motivate me", "Log weight", "Help").forEach { prompt ->
                        SuggestionChip(prompt, !isThinking && !actionBusy) { submit(prompt) }
                    }
                }
            }
        }

        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.weight(1f).fillMaxWidth().onSizeChanged { chatHeight = it.height },
            state = listState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (messages.isEmpty()) item {
                AscendCard(Modifier.fillMaxWidth().reveal(1), accent = EnergyCyan, highlighted = true) {
                    Text("What’s on your mind, ${state.profile?.displayName ?: "Player"}?", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(7.dp))
                    Text(
                        "Tell me how your day went, log a meal or adjust your training. I’ll ask before saving a change.",
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricTile("Energy", "${state.target?.calories ?: 0} kcal", Modifier.weight(1f))
                        MetricTile("Protein", "${state.target?.proteinGrams ?: 0} g", Modifier.weight(1f), EnergyCyan)
                    }
                }
            }
            items(messages, key = { it.id }) { message ->
                val player = message.role == "PLAYER"
                val cleaned = message.message.toDisplayText()
                val shouldAnimate = !player && message.id == newestSystemId && message.id != lastRenderedSystemId
                Box(if (motion) Modifier.animateItem() else Modifier) { MessageBubble(message.role, cleaned, player, shouldAnimate) { lastRenderedSystemId = message.id } }
            }
            if (isThinking) item(key = "system_processing") { SystemProcessingBubble() }
            if (proposal != null) item(key = proposal.id) {
                AscendCard(Modifier.fillMaxWidth(), accent = EnergyCyan, highlighted = true) {
                    val intake = remember(proposal.id) {
                        runCatching { com.ascend.app.cloud.SystemActionJson.decode(proposal.payload).type }.getOrNull() ==
                            com.ascend.app.domain.SystemActionType.LOG_INTAKE
                    }
                    Text(if (intake) "Review your log" else "Review change", style = MaterialTheme.typography.headlineSmall, color = EnergyCyan)
                    Spacer(Modifier.height(12.dp))
                    Text(proposal.summary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("Preview only · expires in 15 min", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Spacer(Modifier.height(12.dp))
                    SystemButton(if (actionBusy) "Saving…" else if (intake) "Confirm log" else "Confirm change", { onConfirm(proposal.id, true) }, Modifier.fillMaxWidth(), enabled = !actionBusy && !isThinking)
                    TextButton(onClick = { onConfirm(proposal.id, false) }, enabled = !actionBusy && !isThinking) { Text(if (intake) "Cancel log" else "Cancel change") }
                }
            }
        }

        Surface(color = Void) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(500) },
                    modifier = Modifier.weight(1f),
                    maxLines = 4,
                    placeholder = { Text(if (proposal != null) "Confirm or correct…" else "Message SYSTEM") },
                    shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EnergyCyan,
                        unfocusedBorderColor = Hairline,
                        focusedContainerColor = DeepSurface,
                        unfocusedContainerColor = DeepSurface,
                    ),
                )
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = { submit() },
                    enabled = input.isNotBlank() && !isThinking && !actionBusy,
                    modifier = Modifier.size(56.dp),
                    shape = RoundedCornerShape(18.dp),
                ) { Icon(Icons.AutoMirrored.Outlined.Send, "Send message") }
            }
        }
    }

    if (showClear) AlertDialog(
        onDismissRequest = { showClear = false },
        title = { Text("Clear this conversation?") },
        text = { Text("Chat history will be deleted from this device. Your habits, quests and workout progress will stay.") },
        confirmButton = { TextButton(onClick = { onClear(); showClear = false }, enabled = !isThinking && !actionBusy) { Text("Clear chat", color = EnergyCrimson) } },
        dismissButton = { TextButton(onClick = { showClear = false }) { Text("Keep chat") } },
    )

    if (showInfo) {
        ModalBottomSheet(onDismissRequest = { showInfo = false }, containerColor = DeepSurface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SystemAvatar(size = 50.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("About SYSTEM", style = MaterialTheme.typography.headlineMedium)
                        Text("Fitness, nutrition and behavior support", color = TextSecondary)
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    "Try “I had 2 eggs and a banana”, then “make it 3 eggs”. You can also log water, weigh in, complete a habit, or ask for a pep talk.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Messages are processed locally. On supported phones, an already installed Gemini Nano model can help with open conversation. ML Kit collects API usage and performance metrics. Changes require confirmation. For medical questions, consult a clinician.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(18.dp))
                SystemButton("Got it", { showInfo = false }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun SuggestionChip(text: String, enabled: Boolean, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        enabled = enabled,
        label = { Text(text, style = MaterialTheme.typography.bodySmall) },
        shape = RoundedCornerShape(14.dp),
        colors = AssistChipDefaults.assistChipColors(containerColor = DeepSurface),
        border = AssistChipDefaults.assistChipBorder(enabled = enabled, borderColor = Hairline),
    )
}

@Composable
private fun MessageBubble(role: String, text: String, player: Boolean, animate: Boolean, onComplete: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (player) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Top) {
        if (!player) {
            SystemAvatar(size = 30.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(
            Modifier
                .fillMaxWidth(if (player) .84f else .88f)
                .clip(
                    if (player) RoundedCornerShape(20.dp, 6.dp, 20.dp, 20.dp)
                    else RoundedCornerShape(6.dp, 20.dp, 20.dp, 20.dp),
                )
                .background(if (player) androidx.compose.ui.graphics.Color(0xFF33345F) else DeepSurface)
                .padding(horizontal = 15.dp, vertical = 13.dp),
        ) {
            if (role == "SYSTEM_SAFETY") {
                Text("Safety", style = MaterialTheme.typography.labelSmall, color = EnergyAmber)
                Spacer(Modifier.height(4.dp))
            }
            if (player) Text(text, style = MaterialTheme.typography.bodyLarge)
            else RobotTypewriterText(text, animate, onComplete)
        }
    }
}

@Composable
private fun RobotTypewriterText(text: String, animate: Boolean, onComplete: () -> Unit) {
    val motion = LocalMotionEnabled.current
    val typing = animate && motion
    var visibleCharacters by remember(text, typing) { mutableIntStateOf(if (typing) 0 else text.length) }
    val currentOnComplete by rememberUpdatedState(onComplete)

    LaunchedEffect(text, typing) {
        if (!typing) { if (animate) currentOnComplete(); return@LaunchedEffect }
        delay(70)
        while (visibleCharacters < text.length) {
            visibleCharacters = (visibleCharacters + if (text.length > 280) 5 else 3).coerceAtMost(text.length)
            delay(if (text.getOrNull(visibleCharacters - 1) in listOf('.', '!', '?', '\n')) 45 else 12)
        }
        currentOnComplete()
    }

    // Reserve the final text bounds so typing never pushes the newest reply under the composer.
    Box(Modifier.clearAndSetSemantics { contentDescription = text }) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.alpha(0f))
        Text(text.take(visibleCharacters) + if (typing && visibleCharacters < text.length) "▍" else "", style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SystemProcessingBubble() {
    val motion = LocalMotionEnabled.current
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(motion) {
        if (!motion) return@LaunchedEffect
        while (true) {
            delay(320)
            frame = (frame + 1) % 4
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SystemAvatar(size = 30.dp)
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.clip(RoundedCornerShape(6.dp, 20.dp, 20.dp, 20.dp)).background(RaisedSurface).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Thinking", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Spacer(Modifier.width(8.dp))
            AnimatedContent(
                targetState = frame,
                transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(120)) },
                label = "thinking dots",
            ) { dots -> Text("•".repeat(dots + 1), style = MaterialTheme.typography.labelMedium, color = EnergyCyan) }
        }
    }
}

private fun String.toDisplayText(): String =
    replace("**", "")
        .replace("__", "")
        .replace("`", "")
        .lineSequence()
        .joinToString("\n") { line -> line.replace(Regex("^#{1,4}\\s*"), "").replace(Regex("^[-*]\\s+"), "• ") }
        .trim()
