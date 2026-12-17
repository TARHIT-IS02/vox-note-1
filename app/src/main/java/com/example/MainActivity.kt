package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.popups.AdvancedHealthCheckPopup
import com.example.ui.popups.AiModelAndQuotaPopup
import com.example.ui.popups.AppearanceAndProPopup
import com.example.ui.popups.BubbleModulesPopup
import com.example.ui.popups.PermissionsPopup
import com.example.ui.popups.SettingsHubPopup
import com.example.ui.popups.SettingsPopupRoute
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NoteEditorScreen
import com.example.ui.screens.TrashScreen
import com.example.ui.theme.LocalVoxPalette
import com.example.ui.theme.VoxNoteTheme
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private const val ROUTE_HOME = "home"
private const val ROUTE_EDITOR = "editor/{noteId}"
private const val ROUTE_TRASH = "trash"
private const val LIVE_DRAFT_NOTE_ID = -1L

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VoxNoteAppRoot()
        }
    }
}

@Composable
private fun VoxNoteAppRoot(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val filteredNotes by viewModel.filteredNotes.collectAsStateWithLifecycle()
    val trashedNotes by viewModel.trashedNotes.collectAsStateWithLifecycle()
    val trashCount by viewModel.trashCount.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val transcriptionState by viewModel.transcriptionState.collectAsStateWithLifecycle()
    val audioAmplitude by viewModel.audioAmplitude.collectAsStateWithLifecycle()
    val hasSavedUserKey by viewModel.hasSavedUserKey.collectAsStateWithLifecycle()
    val maskedKeyPreview by viewModel.maskedKeyPreview.collectAsStateWithLifecycle()
    val healthReport by viewModel.healthReport.collectAsStateWithLifecycle()
    val quotaCountdown by viewModel.quotaResetCountdown.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastEvent.collectAsStateWithLifecycle()
    val isRefining by viewModel.isRefiningNote.collectAsStateWithLifecycle()

    var activePopup by remember { mutableStateOf(SettingsPopupRoute.NONE) }
    var showPermissionsPopup by remember { mutableStateOf(false) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    var hasOverlayPermission by remember {
        mutableStateOf(Settings.canDrawOverlays(context))
    }

    var pendingActionAfterMic by remember { mutableStateOf(false) }
    var pendingOverlayAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val micPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted && pendingActionAfterMic) {
            pendingActionAfterMic = false
            scope.launch {
                val started = viewModel.startLiveTranscription()
                if (started) {
                    navController.navigate("editor/$LIVE_DRAFT_NOTE_ID")
                }
            }
        } else {
            pendingActionAfterMic = false
        }
    }

    val notificationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    val overlaySettingsLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val granted = Settings.canDrawOverlays(context)
        hasOverlayPermission = granted
        if (granted) {
            pendingOverlayAction?.invoke()
        }
        pendingOverlayAction = null
    }

    fun launchOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        overlaySettingsLauncher.launch(intent)
    }

    fun handleStartOrStopTranscription() {
        if (transcriptionState.isRecording) {
            viewModel.stopLiveTranscription()
            return
        }
        val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        hasMicPermission = micOk
        if (!micOk) {
            pendingActionAfterMic = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        scope.launch {
            val started = viewModel.startLiveTranscription()
            if (started) {
                navController.navigate("editor/$LIVE_DRAFT_NOTE_ID")
            }
        }
    }

    fun handleToggleBubble(targetEnabled: Boolean) {
        val overlayOk = Settings.canDrawOverlays(context)
        hasOverlayPermission = overlayOk
        if (targetEnabled && !overlayOk) {
            pendingOverlayAction = { viewModel.setBubbleEnabled(true) }
            showPermissionsPopup = true
            return
        }
        viewModel.setBubbleEnabled(targetEnabled)
    }

    fun handleOpenFloatingNotepad() {
        val overlayOk = Settings.canDrawOverlays(context)
        hasOverlayPermission = overlayOk
        if (!overlayOk) {
            pendingOverlayAction = { viewModel.openFloatingNotepad() }
            showPermissionsPopup = true
            return
        }
        viewModel.openFloatingNotepad()
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2600L)
            viewModel.consumeToast()
        }
    }

    VoxNoteTheme(
        surfaceShade = settings.darkSurfaceShade,
        accentOption = settings.accentColor
    ) {
        val palette = LocalVoxPalette.current

        Box(modifier = Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = ROUTE_HOME
            ) {
                composable(ROUTE_HOME) {
                    HomeScreen(
                        notes = filteredNotes,
                        searchQuery = searchQuery,
                        trashCount = trashCount,
                        settings = settings,
                        transcriptionState = transcriptionState,
                        audioAmplitude = audioAmplitude,
                        onSearchChange = viewModel::setSearchQuery,
                        onStartOrStopTranscription = ::handleStartOrStopTranscription,
                        onCreateNewNote = {
                            scope.launch {
                                val id = viewModel.createBlankNote()
                                navController.navigate("editor/$id")
                            }
                        },
                        onOpenFloatingNotepad = ::handleOpenFloatingNotepad,
                        onToggleBubble = { handleToggleBubble(!settings.bubbleEnabled) },
                        onOpenNote = { noteId -> navController.navigate("editor/$noteId") },
                        onCopyNote = { note ->
                            val text = note.content.ifBlank { note.title }
                            viewModel.copyText(text)
                        },
                        onTrashNote = viewModel::moveToTrash,
                        onOpenTrash = { navController.navigate(ROUTE_TRASH) },
                        onOpenSettings = {
                            hasMicPermission = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            hasOverlayPermission = Settings.canDrawOverlays(context)
                            activePopup = SettingsPopupRoute.HUB
                        }
                    )
                }

                composable(
                    route = ROUTE_EDITOR,
                    arguments = listOf(navArgument("noteId") { type = NavType.LongType })
                ) { backStackEntry ->
                    val routeNoteId = backStackEntry.arguments?.getLong("noteId") ?: return@composable
                    val effectiveNoteId = if (routeNoteId == LIVE_DRAFT_NOTE_ID) {
                        transcriptionState.activeNoteId ?: LIVE_DRAFT_NOTE_ID
                    } else {
                        routeNoteId
                    }
                    val noteFlow = remember(effectiveNoteId) {
                        if (effectiveNoteId > 0L) viewModel.observeNote(effectiveNoteId)
                        else flowOf(null)
                    }
                    val note by noteFlow.collectAsStateWithLifecycle(initialValue = null)

                    NoteEditorScreen(
                        note = note,
                        isLiveSessionEditor = routeNoteId == LIVE_DRAFT_NOTE_ID,
                        settings = settings,
                        transcriptionState = transcriptionState,
                        audioAmplitude = audioAmplitude,
                        isRefining = isRefining,
                        onBack = { navController.popBackStack() },
                        onSave = { title, content -> viewModel.saveNote(effectiveNoteId, title, content) },
                        onStopTranscription = viewModel::stopLiveTranscription,
                        onCopyText = { text -> viewModel.copyText(text) },
                        onRefineWithPro = { title, content, onUpdated ->
                            viewModel.refineNoteWithPro(effectiveNoteId, title, content, onUpdated)
                        },
                        onMoveToTrash = { viewModel.moveToTrash(effectiveNoteId) }
                    )
                }

                composable(ROUTE_TRASH) {
                    TrashScreen(
                        trashedNotes = trashedNotes,
                        onBack = { navController.popBackStack() },
                        onRestore = viewModel::restoreFromTrash,
                        onDeletePermanently = viewModel::deletePermanently,
                        onEmptyTrash = viewModel::emptyTrash
                    )
                }
            }

            // Floating Status / Error Toast Banner
            val bannerError = transcriptionState.errorMessage
            val bannerInfo = toastMessage
            AnimatedVisibility(
                visible = bannerError != null || bannerInfo != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.card)
                        .border(
                            1.dp,
                            if (bannerError != null) palette.danger else palette.border,
                            RoundedCornerShape(14.dp)
                        )
                        .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (bannerError != null) Icons.Outlined.ErrorOutline else Icons.Outlined.Info,
                        contentDescription = null,
                        tint = if (bannerError != null) palette.danger else palette.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = bannerError ?: bannerInfo.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    TextButton(
                        onClick = {
                            if (bannerError != null) viewModel.clearTranscriptionError()
                            else viewModel.consumeToast()
                        }
                    ) {
                        Text("Dismiss", color = palette.accent)
                    }
                }
            }
        }

        // Centered Modal Popups
        when (activePopup) {
            SettingsPopupRoute.HUB -> {
                SettingsHubPopup(
                    settings = settings,
                    maskedKeyPreview = maskedKeyPreview,
                    hasMicPermission = hasMicPermission,
                    hasOverlayPermission = hasOverlayPermission,
                    onToggleBubble = ::handleToggleBubble,
                    onRequestPermissions = {
                        activePopup = SettingsPopupRoute.NONE
                        showPermissionsPopup = true
                    },
                    onNavigate = { next -> activePopup = next },
                    onDismiss = { activePopup = SettingsPopupRoute.NONE }
                )
            }
            SettingsPopupRoute.AI_AND_QUOTA -> {
                AiModelAndQuotaPopup(
                    settings = settings,
                    initialUserKey = viewModel.getCurrentEnteredApiKey(),
                    hasSavedUserKey = hasSavedUserKey,
                    maskedKeyPreview = maskedKeyPreview,
                    quotaResetCountdown = quotaCountdown,
                    onSaveApiKey = viewModel::saveApiKey,
                    onClearApiKey = viewModel::clearApiKey,
                    onSelectModel = viewModel::selectModel,
                    onResetModelToDefault = viewModel::resetModelToDefault,
                    onOpenHealthCheck = { activePopup = SettingsPopupRoute.HEALTH_CHECK },
                    onBack = { activePopup = SettingsPopupRoute.HUB }
                )
            }
            SettingsPopupRoute.HEALTH_CHECK -> {
                AdvancedHealthCheckPopup(
                    report = healthReport,
                    activeModel = settings.activeModel,
                    onRunCheck = viewModel::runAdvancedHealthCheck,
                    onDismiss = { activePopup = SettingsPopupRoute.HUB }
                )
            }
            SettingsPopupRoute.BUBBLE_MODULES -> {
                BubbleModulesPopup(
                    actions = settings.bubbleActions,
                    onUpdateActions = viewModel::updateBubbleActions,
                    onDismiss = { activePopup = SettingsPopupRoute.HUB }
                )
            }
            SettingsPopupRoute.APPEARANCE_AND_PRO -> {
                AppearanceAndProPopup(
                    settings = settings,
                    onBubbleSizeChange = viewModel::setBubbleSizeDp,
                    onContainerSizeChange = viewModel::setContainerSizePercent,
                    onBubbleOpacityChange = viewModel::setBubbleOpacity,
                    onContainerOpacityChange = viewModel::setContainerOpacity,
                    onBubbleIconChange = viewModel::setBubbleIconStyle,
                    onAccentColorChange = viewModel::setAccentColor,
                    onSurfaceShadeChange = viewModel::setDarkSurfaceShade,
                    onEditorFontSizeChange = viewModel::setEditorFontSizeSp,
                    onHapticChange = viewModel::setHapticFeedback,
                    onAutoCopyChange = viewModel::setAutoCopyOnStop,
                    onMicSensitivityChange = viewModel::setMicSensitivity,
                    onNoiseSuppressionChange = viewModel::setNoiseSuppression,
                    onDismiss = { activePopup = SettingsPopupRoute.HUB }
                )
            }
            SettingsPopupRoute.NONE -> Unit
        }

        if (showPermissionsPopup) {
            PermissionsPopup(
                hasMic = hasMicPermission,
                hasOverlay = hasOverlayPermission,
                hasNotifications = hasNotificationPermission,
                onRequestMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                onRequestOverlay = { launchOverlaySettings() },
                onRequestNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onDismiss = { showPermissionsPopup = false }
            )
        }
    }
}
