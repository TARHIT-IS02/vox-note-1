package com.example.service

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NoteAlt
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.R
import com.example.VoxNoteApplication
import com.example.data.preferences.BubbleIconStyle
import com.example.ui.theme.InterFontFamily
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class OverlayTranscriptionService :
    LifecycleService(),
    SavedStateRegistryOwner,
    ViewModelStoreOwner {

    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val store = ViewModelStore()
    override val viewModelStore: ViewModelStore
        get() = store

    private val container by lazy { (application as VoxNoteApplication).container }
    private val windowManager by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }

    private var bubbleView: ComposeView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var closeTargetView: ComposeView? = null

    private var isDockedLeft by mutableStateOf(false)
    private var isBubbleExpanded by mutableStateOf(false)
    private var isPreviewVisible by mutableStateOf(false)
    private var isDraggingBubble by mutableStateOf(false)
    private var isCloseTargetVisible by mutableStateOf(false)
    private var isHoveringCloseTarget by mutableStateOf(false)

    // Raw absolute screen X tracked during drag so docking is always pixel-accurate
    private var dragAbsX: Float = 0f
    private var dragAbsY: Float = 0f

    private var notepadView: ComposeView? = null
    private var notepadParams: WindowManager.LayoutParams? = null

    private var edgeAnimator: ValueAnimator? = null

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        createNotificationChannel()
        startAsForeground()

        lifecycleScope.launch {
            container.transcriptionCoordinator.state.collect {
                updateNotification()
            }
        }
        lifecycleScope.launch {
            container.transcriptionCoordinator.isFloatingBubbleVisible.collect { visible ->
                if (visible && Settings.canDrawOverlays(this@OverlayTranscriptionService)) {
                    ensureBubbleAttached()
                } else {
                    removeCloseTarget()
                    removeBubble()
                }
                updateNotification()
            }
        }
        lifecycleScope.launch {
            container.transcriptionCoordinator.isFloatingNotepadOpen.collect { open ->
                if (open && Settings.canDrawOverlays(this@OverlayTranscriptionService)) {
                    ensureNotepadAttached()
                } else {
                    removeNotepad()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        startAsForeground()
        when (intent?.action) {
            ACTION_STOP_RECORDING -> container.transcriptionCoordinator.stopLiveTranscription()
            ACTION_HIDE_BUBBLE -> container.transcriptionCoordinator.hideFloatingBubble()
            ACTION_SHOW_BUBBLE -> {
                if (Settings.canDrawOverlays(this)) ensureBubbleAttached()
            }
            ACTION_OPEN_NOTEPAD -> {
                if (Settings.canDrawOverlays(this)) {
                    ensureBubbleAttached()
                    ensureNotepadAttached()
                }
            }
            ACTION_START_RECORDING, ACTION_SYNC_NOTIFICATION -> updateNotification()
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "VoxNote Floating Bubble",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Shows the active VoxNote floating bubble and Stop control"
                setShowBadge(true)
            }
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val st = container.transcriptionCoordinator.state.value
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (st.isRecording) {
            "VoxNote · Live Transcription"
        } else {
            "VoxNote · Floating Bubble"
        }
        val text = if (st.isRecording) {
            "${st.activeModelName} · ${formatDuration(st.elapsedSeconds)}"
        } else {
            "Tap the bubble to open quick controls"
        }

        val stopBubbleIntent = PendingIntent.getService(
            this,
            12,
            Intent(this, OverlayTranscriptionService::class.java).apply {
                action = ACTION_HIDE_BUBBLE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_voxnote)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)

        if (st.isRecording) {
            val stopRecIntent = PendingIntent.getService(
                this,
                11,
                Intent(this, OverlayTranscriptionService::class.java).apply {
                    action = ACTION_STOP_RECORDING
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Stop Rec", stopRecIntent)
            builder.addAction(0, "Stop Bubble", stopBubbleIntent)
        } else {
            builder.addAction(0, "Stop", stopBubbleIntent)
        }

        return builder.build()
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun screenMetrics() = resources.displayMetrics

    private fun edgeMarginPx(): Int = (10 * screenMetrics().density).roundToInt()

    private fun minTopPx(): Int = (44 * screenMetrics().density).roundToInt()

    private fun maxBottomPx(bubbleSizePx: Int): Int =
        (screenMetrics().heightPixels - bubbleSizePx - (24 * screenMetrics().density).roundToInt())
            .coerceAtLeast(minTopPx())

    private fun bubbleSizePx(): Int {
        val dp = container.transcriptionCoordinator.settingsFlow.value.bubbleSizeDp
        return (dp * screenMetrics().density).roundToInt()
    }

    private fun ensureCloseTargetAttached() {
        if (closeTargetView != null) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            (210 * screenMetrics().density).roundToInt(),
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }

        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(this@OverlayTranscriptionService)
            setViewTreeSavedStateRegistryOwner(this@OverlayTranscriptionService)
            setViewTreeViewModelStoreOwner(this@OverlayTranscriptionService)
            setContent {
                DragToCloseTarget(
                    visible = isCloseTargetVisible,
                    hovering = isHoveringCloseTarget
                )
            }
        }

        runCatching {
            windowManager.addView(view, params)
            closeTargetView = view
        }.onFailure { Log.e(TAG, "Failed adding close target overlay", it) }
    }

    private fun removeCloseTarget() {
        closeTargetView?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        closeTargetView = null
        isCloseTargetVisible = false
        isHoveringCloseTarget = false
    }

    private fun ensureBubbleAttached() {
        if (bubbleView != null) return
        val metrics = screenMetrics()
        val margin = edgeMarginPx()
        isDockedLeft = false

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = margin
            y = (metrics.heightPixels * 0.32f).roundToInt().coerceIn(minTopPx(), maxBottomPx(bubbleSizePx()))
        }
        bubbleParams = params

        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(this@OverlayTranscriptionService)
            setViewTreeSavedStateRegistryOwner(this@OverlayTranscriptionService)
            setViewTreeViewModelStoreOwner(this@OverlayTranscriptionService)
            setContent {
                DockedBubbleWithSidePanel(
                    onDragStart = {
                        edgeAnimator?.cancel()
                        isBubbleExpanded = false
                        isPreviewVisible = false
                        isDraggingBubble = true
                        isCloseTargetVisible = false
                        isHoveringCloseTarget = false

                        val p = bubbleParams ?: return@DockedBubbleWithSidePanel
                        val bSize = bubbleSizePx()
                        dragAbsX = if (isDockedLeft) {
                            p.x.toFloat()
                        } else {
                            (metrics.widthPixels - bSize - p.x).toFloat()
                        }
                        dragAbsY = p.y.toFloat()

                        // Switch to TOP|START during free drag for exact 1:1 finger tracking
                        p.gravity = Gravity.TOP or Gravity.START
                        p.x = dragAbsX.roundToInt().coerceIn(0, (metrics.widthPixels - bSize).coerceAtLeast(0))
                        p.y = dragAbsY.roundToInt().coerceIn(minTopPx(), maxBottomPx(bSize))
                        runCatching { windowManager.updateViewLayout(this, p) }
                    },
                    onDragDelta = { dx, dy ->
                        val p = bubbleParams ?: return@DockedBubbleWithSidePanel
                        val m = screenMetrics()
                        val bSize = bubbleSizePx()
                        dragAbsX = (dragAbsX + dx).coerceIn(0f, (m.widthPixels - bSize).coerceAtLeast(0).toFloat())
                        dragAbsY = (dragAbsY + dy).coerceIn(minTopPx().toFloat(), (m.heightPixels - bSize).coerceAtLeast(minTopPx()).toFloat())
                        p.x = dragAbsX.roundToInt()
                        p.y = dragAbsY.roundToInt()
                        runCatching { windowManager.updateViewLayout(this, p) }

                        val centerX = dragAbsX + bSize / 2f
                        val centerY = dragAbsY + bSize / 2f
                        // Show the bottom close gradient + X ONLY after dragging past the lower threshold
                        val pastRevealThreshold = centerY >= m.heightPixels * 0.56f
                        if (pastRevealThreshold) {
                            ensureCloseTargetAttached()
                            isCloseTargetVisible = true
                        } else {
                            isCloseTargetVisible = false
                        }

                        val inCloseZone = pastRevealThreshold &&
                            centerY >= m.heightPixels - (200f * m.density) &&
                            kotlin.math.abs(centerX - m.widthPixels / 2f) <= (105f * m.density)

                        if (inCloseZone && !isHoveringCloseTarget) {
                            container.transcriptionCoordinator.performHapticFeedback()
                        }
                        isHoveringCloseTarget = inCloseZone
                    },
                    onDragEnd = {
                        val shouldDismiss = isHoveringCloseTarget
                        isDraggingBubble = false
                        isCloseTargetVisible = false
                        isHoveringCloseTarget = false
                        removeCloseTarget()

                        if (shouldDismiss) {
                            container.transcriptionCoordinator.performHapticFeedback()
                            container.transcriptionCoordinator.hideFloatingBubble()
                        } else {
                            snapBubbleToNearestEdge(this)
                        }
                    }
                )
            }
        }

        runCatching {
            windowManager.addView(view, params)
            bubbleView = view
        }.onFailure { Log.e(TAG, "Failed adding floating bubble view", it) }
    }

    private fun snapBubbleToNearestEdge(view: ComposeView) {
        val params = bubbleParams ?: return
        val m = screenMetrics()
        val margin = edgeMarginPx()
        val bSize = bubbleSizePx()
        val currentCenterX = params.x + bSize / 2f
        val dockLeft = currentCenterX < m.widthPixels / 2f

        val targetAbsX = if (dockLeft) margin else (m.widthPixels - bSize - margin).coerceAtLeast(margin)
        val clampedY = params.y.coerceIn(minTopPx(), maxBottomPx(bSize))

        edgeAnimator?.cancel()
        edgeAnimator = ValueAnimator.ofInt(params.x, targetAbsX).apply {
            duration = 210L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                params.y = clampedY
                runCatching { windowManager.updateViewLayout(view, params) }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    isDockedLeft = dockLeft
                    // Re-anchor strictly to the docked edge so expanding the side panel NEVER shifts the bubble!
                    params.gravity = Gravity.TOP or if (dockLeft) Gravity.START else Gravity.END
                    params.x = margin
                    params.y = clampedY
                    runCatching { windowManager.updateViewLayout(view, params) }
                }
            })
            start()
        }
    }

    private fun removeBubble() {
        edgeAnimator?.cancel()
        bubbleView?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        bubbleView = null
        bubbleParams = null
        isBubbleExpanded = false
        isPreviewVisible = false
        isDraggingBubble = false
        isHoveringCloseTarget = false
    }

    private fun ensureNotepadAttached() {
        if (notepadView != null) return
        val metrics = screenMetrics()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = (metrics.heightPixels * 0.14f).roundToInt()
            @Suppress("DEPRECATION")
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        notepadParams = params

        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(this@OverlayTranscriptionService)
            setViewTreeSavedStateRegistryOwner(this@OverlayTranscriptionService)
            setViewTreeViewModelStoreOwner(this@OverlayTranscriptionService)
            setContent {
                FloatingNotepadOverlay(
                    onDragDelta = { dx, dy ->
                        val p = notepadParams ?: return@FloatingNotepadOverlay
                        val m = screenMetrics()
                        val maxOffsetX = (m.widthPixels / 2 - (100 * m.density).roundToInt()).coerceAtLeast(0)
                        p.x = (p.x + dx.roundToInt()).coerceIn(-maxOffsetX, maxOffsetX)
                        p.y = (p.y + dy.roundToInt()).coerceIn(minTopPx(), (m.heightPixels - (220 * m.density).roundToInt()).coerceAtLeast(minTopPx()))
                        runCatching { windowManager.updateViewLayout(this, p) }
                    },
                    onClose = {
                        container.transcriptionCoordinator.closeFloatingNotepad()
                    }
                )
            }
        }

        runCatching {
            windowManager.addView(view, params)
            notepadView = view
        }.onFailure { Log.e(TAG, "Failed adding floating notepad view", it) }
    }

    private fun removeNotepad() {
        notepadView?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        notepadView = null
        notepadParams = null
    }

    @Composable
    private fun DragToCloseTarget(
        visible: Boolean,
        hovering: Boolean
    ) {
        val targetScale by animateFloatAsState(
            targetValue = if (hovering) 1.18f else 1.0f,
            animationSpec = tween(durationMillis = 140),
            label = "close_target_scale"
        )
        val circleColor by animateColorAsState(
            targetValue = if (hovering) Color(0xFFE06C75) else Color(0xCC1E2129),
            animationSpec = tween(durationMillis = 140),
            label = "close_target_color"
        )
        val borderColor by animateColorAsState(
            targetValue = if (hovering) Color(0xFFFF8C94) else Color.White.copy(alpha = 0.25f),
            animationSpec = tween(durationMillis = 140),
            label = "close_target_border"
        )

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0x8806070A),
                                Color(0xE806070A)
                            )
                        )
                    )
                    .padding(bottom = 52.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .size(if (hovering) 88.dp else 72.dp)
                        .graphicsLayer {
                            scaleX = targetScale
                            scaleY = targetScale
                        }
                        .clip(CircleShape)
                        .background(circleColor)
                        .border(2.dp, borderColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Drag here to close bubble",
                        tint = Color.White,
                        modifier = Modifier.size(if (hovering) 38.dp else 32.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun DockedBubbleWithSidePanel(
        onDragStart: () -> Unit,
        onDragDelta: (Float, Float) -> Unit,
        onDragEnd: () -> Unit
    ) {
        val coordinator = container.transcriptionCoordinator
        val settings by coordinator.settingsFlow.collectAsStateWithLifecycle()
        val liveState by coordinator.state.collectAsStateWithLifecycle()
        val amplitude by coordinator.audioAmplitude.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()

        val surfaceColor = Color(settings.darkSurfaceShade.surfaceHex)
        val cardColor = Color(settings.darkSurfaceShade.cardHex)
        val borderColor = Color(settings.darkSurfaceShade.borderHex)
        val accentColor = Color(settings.accentColor.colorHex)
        val bubbleSize = settings.bubbleSizeDp.dp
        val maxPanelWidth = (248 * (settings.floatingContainerSizePercent / 100f)).dp

        val bubbleComposable: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .size(bubbleSize)
                    .alpha(settings.bubbleOpacity)
                    .shadow(elevation = 10.dp, shape = CircleShape)
                    .clip(CircleShape)
                    .background(
                        if (liveState.isRecording) surfaceColor else surfaceColor.copy(alpha = 0.96f)
                    )
                    .border(
                        width = if (liveState.isRecording) 2.dp else 1.2.dp,
                        color = if (liveState.isRecording) accentColor else borderColor,
                        shape = CircleShape
                    )
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { onDragStart() },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() }
                        ) { change, dragAmount ->
                            change.consume()
                            onDragDelta(dragAmount.x, dragAmount.y)
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        coordinator.performHapticFeedback()
                        if (isBubbleExpanded) {
                            isBubbleExpanded = false
                            isPreviewVisible = false
                        } else {
                            isBubbleExpanded = true
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isBubbleExpanded) Icons.Outlined.Close else bubbleVectorIcon(settings.bubbleIconStyle),
                    contentDescription = "VoxNote Floating Bubble",
                    tint = if (liveState.isRecording && !isBubbleExpanded) accentColor else Color(0xFFF5F6F8),
                    modifier = Modifier.size((settings.bubbleSizeDp * 0.43f).dp)
                )
                if (liveState.isRecording) {
                    val dotSize by animateDpAsState(
                        targetValue = (7 + amplitude * 4f).dp,
                        animationSpec = tween(90),
                        label = "live_dot"
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(dotSize)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                }
            }
        }

        val sidePanelComposable: @Composable () -> Unit = {
            AnimatedVisibility(
                visible = isBubbleExpanded && !isDraggingBubble,
                enter = fadeIn(tween(150)) + expandHorizontally(
                    expandFrom = if (isDockedLeft) Alignment.Start else Alignment.End,
                    animationSpec = tween(200, easing = FastOutSlowInEasing)
                ),
                exit = fadeOut(tween(120)) + shrinkHorizontally(
                    shrinkTowards = if (isDockedLeft) Alignment.Start else Alignment.End,
                    animationSpec = tween(160, easing = FastOutSlowInEasing)
                )
            ) {
                val actions = settings.bubbleActions
                val previewText = liveState.displayTranscript

                Surface(
                    modifier = Modifier
                        .width(maxPanelWidth)
                        .alpha(settings.containerOpacity)
                        .shadow(elevation = 14.dp, shape = RoundedCornerShape(18.dp)),
                    shape = RoundedCornerShape(18.dp),
                    color = surfaceColor
                ) {
                    Column(
                        modifier = Modifier
                            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Symmetrical Pro Action Row (Only Record, Note, Copy, Preview)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (actions.showTranscribeToggle) {
                                BubbleActionButton(
                                    icon = if (liveState.isRecording) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                    label = if (liveState.isRecording) "Stop" else "Record",
                                    active = liveState.isRecording,
                                    accentColor = if (liveState.isRecording) Color(0xFFE06C75) else accentColor,
                                    cardColor = cardColor,
                                    borderColor = borderColor,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (liveState.isRecording) {
                                            coordinator.stopLiveTranscription()
                                        } else {
                                            scope.launch { coordinator.startLiveTranscription() }
                                        }
                                    }
                                )
                            }
                            if (actions.showFloatingNotepadButton) {
                                BubbleActionButton(
                                    icon = Icons.Outlined.Add,
                                    label = "Note",
                                    active = false,
                                    accentColor = accentColor,
                                    cardColor = cardColor,
                                    borderColor = borderColor,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        coordinator.openFloatingNotepad()
                                        isBubbleExpanded = false
                                        isPreviewVisible = false
                                    }
                                )
                            }
                            if (actions.showCopyTranscriptButton) {
                                BubbleActionButton(
                                    icon = Icons.Outlined.ContentCopy,
                                    label = "Copy",
                                    active = false,
                                    accentColor = accentColor,
                                    cardColor = cardColor,
                                    borderColor = borderColor,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        coordinator.copyToClipboard(previewText)
                                    }
                                )
                            }
                            if (actions.showTranscriptPreviewButton) {
                                BubbleActionButton(
                                    icon = Icons.Outlined.Visibility,
                                    label = "Preview",
                                    active = isPreviewVisible,
                                    accentColor = accentColor,
                                    cardColor = cardColor,
                                    borderColor = borderColor,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        coordinator.performHapticFeedback()
                                        isPreviewVisible = !isPreviewVisible
                                    }
                                )
                            }
                        }

                        // Collapsible Live Transcript Preview Drawer (triggered by Preview button)
                        AnimatedVisibility(
                            visible = isPreviewVisible,
                            enter = fadeIn(tween(130)) + expandVertically(tween(170)),
                            exit = fadeOut(tween(100)) + shrinkVertically(tween(140))
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HorizontalDivider(color = borderColor, thickness = 1.dp)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (liveState.isRecording) {
                                            "Live · ${formatDuration(liveState.elapsedSeconds)}"
                                        } else {
                                            "Transcript Preview"
                                        },
                                        style = TextStyle(
                                            fontFamily = InterFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (liveState.isRecording) accentColor else Color(0xFFA0A6B2)
                                        )
                                    )
                                    Text(
                                        text = liveState.statusText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(
                                            fontFamily = InterFontFamily,
                                            fontSize = 10.sp,
                                            color = Color(0xFF69707D)
                                        )
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp, max = 128.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(cardColor)
                                        .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                                        .padding(10.dp)
                                ) {
                                    val scrollState = rememberScrollState()
                                    LaunchedEffect(previewText.length) {
                                        scrollState.scrollTo(scrollState.maxValue)
                                    }
                                    Text(
                                        text = previewText.ifBlank {
                                            if (liveState.isRecording) {
                                                "Listening for speech..."
                                            } else {
                                                "No active transcript yet. Tap Record to start."
                                            }
                                        },
                                        modifier = Modifier.verticalScroll(scrollState),
                                        style = TextStyle(
                                            fontFamily = InterFontFamily,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = if (previewText.isBlank()) Color(0xFF69707D) else Color(0xFFF5F6F8)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Strict side-anchored Row: bubble stays PINNED on its edge while panel opens cleanly beside it!
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isDockedLeft) {
                bubbleComposable()
                sidePanelComposable()
            } else {
                sidePanelComposable()
                bubbleComposable()
            }
        }
    }

    @Composable
    private fun FloatingNotepadOverlay(
        onDragDelta: (Float, Float) -> Unit,
        onClose: () -> Unit
    ) {
        val coordinator = container.transcriptionCoordinator
        val noteRepository = container.noteRepository
        val settings by coordinator.settingsFlow.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()

        var noteId by remember { mutableStateOf<Long?>(null) }
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var savedBanner by remember { mutableStateOf(false) }

        val surfaceColor = Color(settings.darkSurfaceShade.surfaceHex)
        val cardColor = Color(settings.darkSurfaceShade.cardHex)
        val borderColor = Color(settings.darkSurfaceShade.borderHex)
        val accentColor = Color(settings.accentColor.colorHex)
        val windowWidth = (312 * (settings.floatingContainerSizePercent / 100f)).dp

        Surface(
            modifier = Modifier
                .width(windowWidth)
                .alpha(settings.containerOpacity)
                .shadow(elevation = 16.dp, shape = RoundedCornerShape(18.dp)),
            shape = RoundedCornerShape(18.dp),
            color = surfaceColor
        ) {
            Column(
                modifier = Modifier
                    .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                onDragDelta(dragAmount.x, dragAmount.y)
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DragIndicator,
                            contentDescription = "Drag floating notepad",
                            tint = Color(0xFF69707D),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Floating Notepad",
                            style = TextStyle(
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = Color(0xFFF5F6F8)
                            )
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                val combined = if (title.isBlank()) body else "$title\n\n$body"
                                coordinator.copyToClipboard(combined)
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Copy floating note",
                                tint = Color(0xFFA0A6B2),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close floating notepad",
                                tint = Color(0xFFA0A6B2),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = borderColor, thickness = 1.dp)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(cardColor)
                        .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    if (title.isEmpty()) {
                        Text(
                            text = "Note title...",
                            style = TextStyle(
                                fontFamily = InterFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF69707D)
                            )
                        )
                    }
                    BasicTextField(
                        value = title,
                        onValueChange = {
                            title = it
                            savedBanner = false
                        },
                        singleLine = true,
                        cursorBrush = SolidColor(accentColor),
                        textStyle = TextStyle(
                            fontFamily = InterFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFF5F6F8)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(168.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(cardColor)
                        .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    if (body.isEmpty()) {
                        Text(
                            text = "Write a quick note over any app...",
                            style = TextStyle(
                                fontFamily = InterFontFamily,
                                fontSize = settings.editorFontSizeSp.sp,
                                color = Color(0xFF69707D)
                            )
                        )
                    }
                    BasicTextField(
                        value = body,
                        onValueChange = {
                            body = it
                            savedBanner = false
                        },
                        cursorBrush = SolidColor(accentColor),
                        textStyle = TextStyle(
                            fontFamily = InterFontFamily,
                            fontSize = settings.editorFontSizeSp.sp,
                            lineHeight = (settings.editorFontSizeSp + 6).sp,
                            color = Color(0xFFF5F6F8)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = {
                            noteId = null
                            title = ""
                            body = ""
                            savedBanner = false
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = cardColor,
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                tint = Color(0xFFA0A6B2),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "New",
                                style = TextStyle(
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFFF5F6F8)
                                )
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            if (title.isBlank() && body.isBlank()) {
                                coordinator.showToast("Nothing to save yet")
                                return@Surface
                            }
                            scope.launch {
                                val existingId = noteId
                                if (existingId == null) {
                                    noteId = noteRepository.createBlankNote(title, body)
                                } else {
                                    noteRepository.saveNote(existingId, title, body)
                                }
                                savedBanner = true
                                coordinator.performHapticFeedback()
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = accentColor,
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = Color(0xFF0A0B0E),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (savedBanner) "Saved" else "Save Note",
                                style = TextStyle(
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF0A0B0E)
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun BubbleActionButton(
        icon: ImageVector,
        label: String,
        active: Boolean,
        accentColor: Color,
        cardColor: Color,
        borderColor: Color,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        Column(
            modifier = modifier
                .height(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (active) accentColor.copy(alpha = 0.2f) else cardColor)
                .border(
                    width = 1.dp,
                    color = if (active) accentColor else borderColor,
                    shape = RoundedCornerShape(12.dp)
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) accentColor else Color(0xFFF5F6F8),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = InterFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (active) accentColor else Color(0xFFA0A6B2)
                )
            )
        }
    }

    private fun bubbleVectorIcon(style: BubbleIconStyle): ImageVector {
        return when (style) {
            BubbleIconStyle.MIC -> Icons.Outlined.Mic
            BubbleIconStyle.WAVEFORM -> Icons.Outlined.GraphicEq
            BubbleIconStyle.NOTE -> Icons.Outlined.NoteAlt
            BubbleIconStyle.SPARK -> Icons.Outlined.AutoAwesome
            BubbleIconStyle.PEN -> Icons.Outlined.Edit
            BubbleIconStyle.VOICE -> Icons.Outlined.RecordVoiceOver
        }
    }

    private fun formatDuration(seconds: Long): String {
        val m = seconds / 60
        val s = seconds % 60
        return String.format("%02d:%02d", m, s)
    }

    override fun onDestroy() {
        removeCloseTarget()
        removeNotepad()
        removeBubble()
        store.clear()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "OverlayService"
        private const val CHANNEL_ID = "voxnote_live_session_v2"
        private const val NOTIFICATION_ID = 4091

        const val ACTION_SHOW_BUBBLE = "com.example.action.SHOW_BUBBLE"
        const val ACTION_HIDE_BUBBLE = "com.example.action.HIDE_BUBBLE"
        const val ACTION_START_RECORDING = "com.example.action.START_RECORDING"
        const val ACTION_STOP_RECORDING = "com.example.action.STOP_RECORDING"
        const val ACTION_OPEN_NOTEPAD = "com.example.action.OPEN_NOTEPAD"
        const val ACTION_SYNC_NOTIFICATION = "com.example.action.SYNC_NOTIFICATION"
    }
}
