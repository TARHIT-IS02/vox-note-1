package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.NoteEntity
import com.example.data.preferences.AppSettings
import com.example.service.LiveTranscriptionState
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.LocalVoxPalette

@Composable
fun NoteEditorScreen(
    note: NoteEntity?,
    isLiveSessionEditor: Boolean,
    settings: AppSettings,
    transcriptionState: LiveTranscriptionState,
    audioAmplitude: Float,
    isRefining: Boolean,
    onBack: () -> Unit,
    onSave: (title: String, content: String) -> Unit,
    onStopTranscription: () -> Unit,
    onCopyText: (String) -> Unit,
    onRefineWithPro: (title: String, content: String, onUpdated: (String) -> Unit) -> Unit,
    onMoveToTrash: () -> Unit
) {
    val palette = LocalVoxPalette.current
    val isLiveForThisNote = transcriptionState.isRecording && (
        (isLiveSessionEditor && (transcriptionState.activeNoteId == null || transcriptionState.activeNoteId == note?.id)) ||
            (note != null && transcriptionState.activeNoteId == note.id)
        )

    var title by remember(note?.id) { mutableStateOf(note?.title.orEmpty()) }
    var content by remember(note?.id) { mutableStateOf(note?.content.orEmpty()) }
    var hasInitialized by remember(note?.id) { mutableStateOf(false) }

    LaunchedEffect(note?.id, note?.title, note?.content) {
        if (note != null && !hasInitialized) {
            title = note.title
            content = note.content
            hasInitialized = true
        }
    }

    // Stream live transcription directly into the editor while active
    LaunchedEffect(isLiveForThisNote, transcriptionState.displayTranscript) {
        if (isLiveForThisNote) {
            content = transcriptionState.displayTranscript
        }
    }

    // Auto-save only real existing notes when leaving editor (never save blank live drafts)
    DisposableEffect(note?.id) {
        onDispose {
            if (note != null && !isLiveForThisNote) {
                onSave(title, content)
            }
        }
    }

    Scaffold(
        containerColor = palette.background,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = {
                            if (note != null && !isLiveForThisNote) {
                                onSave(title, content)
                            }
                            onBack()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back to notes",
                            tint = palette.textPrimary
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!isLiveForThisNote) {
                            IconButton(
                                onClick = {
                                    onRefineWithPro(title, content) { refined ->
                                        content = refined
                                    }
                                },
                                enabled = !isRefining && content.isNotBlank(),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("editor_refine_button")
                            ) {
                                if (isRefining) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = palette.accent
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = "Refine note with Gemini 2.5 Pro",
                                        tint = if (content.isNotBlank()) palette.accent else palette.textMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            if (note != null || content.isNotBlank() || title.isNotBlank()) {
                                IconButton(
                                    onClick = { onSave(title, content) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("editor_save_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Save note",
                                        tint = palette.success,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            if (note != null) {
                                IconButton(
                                    onClick = {
                                        onMoveToTrash()
                                        onBack()
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("editor_trash_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Move to Trash",
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = isLiveForThisNote) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.accentContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(palette.accent)
                                )
                                Column {
                                    Text(
                                        text = transcriptionState.statusText,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.textPrimary
                                    )
                                    Text(
                                        text = "Live audio streaming · ${formatDuration(transcriptionState.elapsedSeconds)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textSecondary
                                    )
                                }
                            }

                            Icon(
                                imageVector = Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .size((18 + audioAmplitude * 6f).dp)
                            )

                            Button(
                                onClick = onStopTranscription,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.danger,
                                    contentColor = palette.onAccent
                                ),
                                modifier = Modifier.testTag("editor_stop_transcription_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Stop,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Stop", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                ) {
                    val scrollState = rememberScrollState()
                    LaunchedEffect(isLiveForThisNote, content.length) {
                        if (isLiveForThisNote) {
                            scrollState.scrollTo(scrollState.maxValue)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (title.isEmpty()) {
                                Text(
                                    text = if (isLiveForThisNote) "Voice Note (auto-saved when you speak)" else "Note Title",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = palette.textMuted
                                )
                            }
                            BasicTextField(
                                value = title,
                                onValueChange = { title = it },
                                singleLine = true,
                                cursorBrush = SolidColor(palette.accent),
                                textStyle = MaterialTheme.typography.titleLarge.copy(color = palette.textPrimary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("editor_title_input")
                            )
                        }

                        HorizontalDivider(color = palette.border, thickness = 1.dp)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                        ) {
                            if (content.isEmpty()) {
                                Text(
                                    text = if (isLiveForThisNote) {
                                        "Speak clearly into your microphone. A note will be saved automatically once speech is transcribed."
                                    } else {
                                        "Start typing your note..."
                                    },
                                    style = TextStyle(
                                        fontFamily = InterFontFamily,
                                        fontSize = settings.editorFontSizeSp.sp,
                                        lineHeight = (settings.editorFontSizeSp + 8).sp,
                                        color = palette.textMuted
                                    )
                                )
                            }
                            BasicTextField(
                                value = content,
                                onValueChange = { if (!isLiveForThisNote) content = it },
                                readOnly = isLiveForThisNote,
                                cursorBrush = SolidColor(palette.accent),
                                textStyle = TextStyle(
                                    fontFamily = InterFontFamily,
                                    fontSize = settings.editorFontSizeSp.sp,
                                    lineHeight = (settings.editorFontSizeSp + 8).sp,
                                    color = palette.textPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("editor_content_input")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { onCopyText(content) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.card,
                            contentColor = palette.textPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                            .testTag("editor_copy_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Copy Note Text",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    if (!isLiveForThisNote && content.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                onRefineWithPro(title, content) { refined ->
                                    content = refined
                                }
                            },
                            enabled = !isRefining,
                            shape = RoundedCornerShape(14.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("editor_refine_bottom_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Refine",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val m = seconds / 60
    val s = seconds % 60
    return String.format("%02d:%02d", m, s)
}
