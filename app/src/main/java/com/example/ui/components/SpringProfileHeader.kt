package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Pure math and detent resolution for the 3-state spring profile header:
 * - [-1.35f .. -1.0f): Elastic pull-down overscroll beyond the expanded hero state
 * - -1.0f: Full-bleed expanded hero photo with title & action buttons overlaid at bottom
 * -  0.0f: Resting state with centered circular avatar, centered title below, and action buttons row
 * - +1.0f: Fully collapsed compact sticky top bar (avatar and action buttons collapsed to 0dp)
 */
object SpringProfileHeaderMath {
    const val MIN_OVERSCROLL_PROGRESS = -1.35f
    const val EXPANDED_PROGRESS = -1.0f
    const val RESTING_PROGRESS = 0.0f
    const val COLLAPSED_PROGRESS = 1.0f

    private const val OVERSCROLL_SPAN = 0.35f
    private const val AVATAR_COLLAPSE_PHASE_END = 0.58f
    private const val BUTTONS_COLLAPSE_PHASE_START = 0.42f

    fun clampProgress(progress: Float): Float =
        progress.coerceIn(MIN_OVERSCROLL_PROGRESS, COLLAPSED_PROGRESS)

    fun computeExpandFraction(progress: Float): Float =
        (-progress).coerceIn(0f, 1f)

    fun computeOverscrollStretch(progress: Float): Float =
        ((-progress - 1f) / OVERSCROLL_SPAN).coerceIn(0f, 1f)

    fun computeCollapseFraction(progress: Float): Float =
        progress.coerceIn(0f, 1f)

    fun computeAvatarCollapseFraction(progress: Float): Float =
        (computeCollapseFraction(progress) / AVATAR_COLLAPSE_PHASE_END).coerceIn(0f, 1f)

    fun computeButtonsCollapseFraction(progress: Float): Float =
        ((computeCollapseFraction(progress) - BUTTONS_COLLAPSE_PHASE_START) /
            (1f - BUTTONS_COLLAPSE_PHASE_START)).coerceIn(0f, 1f)

    fun applyDelta(
        currentProgress: Float,
        deltaY: Float,
        expandTravelPx: Float,
        collapseTravelPx: Float
    ): Float {
        val safeExpandPx = expandTravelPx.coerceAtLeast(1f)
        val safeCollapsePx = collapseTravelPx.coerceAtLeast(1f)

        // Swiping down (deltaY > 0) decreases progress; swiping up (deltaY < 0) increases progress.
        val travelPx = if (currentProgress < 0f || (currentProgress == 0f && deltaY > 0f)) {
            safeExpandPx
        } else {
            safeCollapsePx
        }
        var rawDeltaProgress = -deltaY / travelPx

        // Apply elastic rubber-band resistance past full Hero (-1.0f)
        if (currentProgress <= EXPANDED_PROGRESS && rawDeltaProgress < 0f) {
            val overscrollRatio = ((-currentProgress - 1f) / OVERSCROLL_SPAN).coerceIn(0f, 1f)
            val damping = (1f - overscrollRatio).coerceIn(0.14f, 0.48f)
            rawDeltaProgress *= damping
        }

        return clampProgress(currentProgress + rawDeltaProgress)
    }

    /**
     * Resolves the spring detent target (-1f expanded, 0f resting, or 1f collapsed)
     * given current progress and release vertical velocity (in px/s, positive = downward).
     */
    fun resolveSnapTarget(
        currentProgress: Float,
        velocityY: Float,
        allowExpandFromScroll: Boolean = true
    ): Float {
        if (currentProgress < EXPANDED_PROGRESS) {
            return if (velocityY < -1100f) RESTING_PROGRESS else EXPANDED_PROGRESS
        }

        if (currentProgress < RESTING_PROGRESS) {
            return when {
                velocityY < -1900f -> COLLAPSED_PROGRESS
                velocityY < -420f -> RESTING_PROGRESS
                velocityY > 420f && allowExpandFromScroll -> EXPANDED_PROGRESS
                currentProgress <= -0.42f -> EXPANDED_PROGRESS
                else -> RESTING_PROGRESS
            }
        }

        // currentProgress in [0.0f .. 1.0f]
        return when {
            velocityY > 1900f && allowExpandFromScroll -> EXPANDED_PROGRESS
            velocityY > 400f -> RESTING_PROGRESS
            velocityY < -400f -> COLLAPSED_PROGRESS
            currentProgress >= 0.45f -> COLLAPSED_PROGRESS
            else -> RESTING_PROGRESS
        }
    }
}

@Stable
class SpringProfileHeaderState(
    initialProgress: Float = SpringProfileHeaderMath.RESTING_PROGRESS,
    val listState: LazyListState,
    private val scope: CoroutineScope
) {
    val progressAnimatable = Animatable(SpringProfileHeaderMath.clampProgress(initialProgress))

    val progress: Float
        get() = progressAnimatable.value

    val expandFraction: Float
        get() = SpringProfileHeaderMath.computeExpandFraction(progress)

    val overscrollStretch: Float
        get() = SpringProfileHeaderMath.computeOverscrollStretch(progress)

    val collapseFraction: Float
        get() = SpringProfileHeaderMath.computeCollapseFraction(progress)

    val avatarCollapseFraction: Float
        get() = SpringProfileHeaderMath.computeAvatarCollapseFraction(progress)

    val buttonsCollapseFraction: Float
        get() = SpringProfileHeaderMath.computeButtonsCollapseFraction(progress)

    internal var expandTravelPx by mutableFloatStateOf(420f)
    internal var collapseTravelPx by mutableFloatStateOf(520f)

    private var activeAnimationJob: Job? = null
    private var startedScrollFromCollapsed = false

    private val expandSpringSpec = spring<Float>(
        dampingRatio = 0.76f,
        stiffness = Spring.StiffnessMediumLow
    )
    private val collapseSpringSpec = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )

    private fun isListAtTop(): Boolean =
        listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0

    internal fun onDragDelta(deltaY: Float) {
        activeAnimationJob?.cancel()
        val current = progressAnimatable.value
        val next = SpringProfileHeaderMath.applyDelta(
            currentProgress = current,
            deltaY = deltaY,
            expandTravelPx = expandTravelPx,
            collapseTravelPx = collapseTravelPx
        )
        scope.launch {
            progressAnimatable.snapTo(next)
        }
    }

    internal fun onDragStopped(velocityY: Float, allowExpand: Boolean = true) {
        settleWithVelocity(velocityY, allowExpand)
    }

    fun settleWithVelocity(velocityY: Float, allowExpand: Boolean = true) {
        val current = progressAnimatable.value
        // If already settled at a valid detent and not overscrolling, do nothing
        if (abs(current - SpringProfileHeaderMath.EXPANDED_PROGRESS) < 0.001f && abs(velocityY) < 100f) return
        if (abs(current - SpringProfileHeaderMath.RESTING_PROGRESS) < 0.001f && abs(velocityY) < 100f) return
        if (abs(current - SpringProfileHeaderMath.COLLAPSED_PROGRESS) < 0.001f && abs(velocityY) < 100f) return

        val target = SpringProfileHeaderMath.resolveSnapTarget(
            currentProgress = current,
            velocityY = velocityY,
            allowExpandFromScroll = allowExpand
        )
        val travel = if (current < 0f || target < 0f) expandTravelPx else collapseTravelPx
        val progressVelocity = (-velocityY / travel.coerceAtLeast(1f)).coerceIn(-6f, 6f)
        val spec = if (target <= SpringProfileHeaderMath.RESTING_PROGRESS) {
            expandSpringSpec
        } else {
            collapseSpringSpec
        }

        activeAnimationJob?.cancel()
        activeAnimationJob = scope.launch {
            progressAnimatable.animateTo(
                targetValue = target,
                animationSpec = spec,
                initialVelocity = progressVelocity
            )
        }
    }

    fun animateToState(targetProgress: Float) {
        val clamped = SpringProfileHeaderMath.clampProgress(targetProgress)
        val spec = if (clamped <= SpringProfileHeaderMath.RESTING_PROGRESS) {
            expandSpringSpec
        } else {
            collapseSpringSpec
        }
        activeAnimationJob?.cancel()
        activeAnimationJob = scope.launch {
            progressAnimatable.animateTo(targetValue = clamped, animationSpec = spec)
        }
    }

    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val current = progressAnimatable.value

            // Swiping UP (available.y < 0): collapse header from -1 -> 0 -> 1 BEFORE scrolling list
            if (available.y < 0f && current < SpringProfileHeaderMath.COLLAPSED_PROGRESS) {
                activeAnimationJob?.cancel()
                val travel = if (current < 0f) expandTravelPx else collapseTravelPx
                val deltaProgress = (-available.y) / travel.coerceAtLeast(1f)
                val next = (current + deltaProgress).coerceAtMost(SpringProfileHeaderMath.COLLAPSED_PROGRESS)
                val actualDeltaProgress = next - current
                val consumedY = -(actualDeltaProgress * travel)

                scope.launch {
                    progressAnimatable.snapTo(next)
                }
                return Offset(0f, consumedY)
            }

            // Swiping DOWN (available.y > 0) when list is already at the very top
            if (available.y > 0f && isListAtTop()) {
                if (source == NestedScrollSource.SideEffect) {
                    // During list scroll-to-top fling momentum, stop gracefully at resting circle (0f)
                    if (current > SpringProfileHeaderMath.RESTING_PROGRESS) {
                        activeAnimationJob?.cancel()
                        val next = (current - (available.y / collapseTravelPx.coerceAtLeast(1f)))
                            .coerceAtLeast(SpringProfileHeaderMath.RESTING_PROGRESS)
                        val consumedY = (current - next) * collapseTravelPx
                        scope.launch { progressAnimatable.snapTo(next) }
                        return Offset(0f, consumedY)
                    }
                    return Offset.Zero
                }

                // Direct user drag down at top of list -> expand from 1 -> 0 -> -1 -> -1.35
                activeAnimationJob?.cancel()
                if (current >= SpringProfileHeaderMath.COLLAPSED_PROGRESS - 0.02f) {
                    startedScrollFromCollapsed = true
                }
                val next = SpringProfileHeaderMath.applyDelta(
                    currentProgress = current,
                    deltaY = available.y,
                    expandTravelPx = expandTravelPx,
                    collapseTravelPx = collapseTravelPx
                )
                scope.launch {
                    progressAnimatable.snapTo(next)
                }
                return Offset(0f, available.y)
            }

            return Offset.Zero
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            if (available.y > 0f && isListAtTop() && source == NestedScrollSource.UserInput) {
                activeAnimationJob?.cancel()
                val next = SpringProfileHeaderMath.applyDelta(
                    currentProgress = progressAnimatable.value,
                    deltaY = available.y,
                    expandTravelPx = expandTravelPx,
                    collapseTravelPx = collapseTravelPx
                )
                scope.launch {
                    progressAnimatable.snapTo(next)
                }
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            val current = progressAnimatable.value
            // Consume fling while header is actively transitioning so list doesn't simultaneously jump
            if (current < SpringProfileHeaderMath.COLLAPSED_PROGRESS && available.y < 0f && isListAtTop()) {
                settleWithVelocity(available.y, allowExpand = true)
                return available
            }
            if (current < SpringProfileHeaderMath.RESTING_PROGRESS ||
                (isListAtTop() && current < SpringProfileHeaderMath.COLLAPSED_PROGRESS)
            ) {
                val allowExpand = !startedScrollFromCollapsed || current < -0.15f
                startedScrollFromCollapsed = false
                settleWithVelocity(available.y, allowExpand = allowExpand)
                return available
            }
            startedScrollFromCollapsed = false
            return Velocity.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            val current = progressAnimatable.value
            if (current < SpringProfileHeaderMath.COLLAPSED_PROGRESS && isListAtTop()) {
                settleWithVelocity(available.y, allowExpand = true)
            }
            startedScrollFromCollapsed = false
            return Velocity.Zero
        }
    }
}

@Composable
fun rememberSpringProfileHeaderState(
    initialProgress: Float = SpringProfileHeaderMath.RESTING_PROGRESS,
    listState: LazyListState = rememberLazyListState()
): SpringProfileHeaderState {
    val scope = rememberCoroutineScope()
    return remember(listState, scope) {
        SpringProfileHeaderState(
            initialProgress = initialProgress,
            listState = listState,
            scope = scope
        )
    }
}

/**
 * Telegram-style 3-state Spring Profile Header supporting continuous swipe expansion & collapse:
 * - Swipe down from resting circle -> photo smoothly expands to full-bleed Hero with bottom overlay buttons
 * - Swipe up from resting circle -> photo shrinks & fades into top bar, title glides into sticky TopBar,
 *   and action buttons row smoothly compresses and collapses to 0dp underneath.
 */
@Composable
fun SpringProfileHeader(
    state: SpringProfileHeaderState,
    modifier: Modifier = Modifier,
    backgroundColor: Color = Color(0xFF0F1014),
    collapsedTopBarColor: Color = Color(0xFF0F1014).copy(alpha = 0.96f),
    heroBottomGradientColor: Color = backgroundColor,
    avatarCount: Int = 1,
    currentAvatarIndex: Int = 0,
    avatarRestingSize: Dp = 104.dp,
    topBarContentHeight: Dp = 56.dp,
    heroBackgroundContent: (@Composable BoxScope.(expandFraction: Float, collapseFraction: Float) -> Unit)? = null,
    avatarContent: @Composable BoxScope.(expandFraction: Float, avatarCollapseFraction: Float) -> Unit,
    avatarOverlayBadge: (@Composable BoxScope.(expandFraction: Float, avatarCollapseFraction: Float) -> Unit)? = null,
    uploadingBanner: (@Composable BoxScope.() -> Unit)? = null,
    topBarNavigationIcon: @Composable () -> Unit,
    topBarActions: @Composable RowScope.() -> Unit,
    titleContent: @Composable (expandFraction: Float, avatarCollapseFraction: Float) -> Unit,
    actionsContent: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val collapsedHeight = statusBarTopDp + topBarContentHeight

    var measuredTitleWidthDp by remember { mutableStateOf(200.dp) }
    var measuredTitleHeightDp by remember { mutableStateOf(52.dp) }
    var measuredActionsHeightDp by remember { mutableStateOf(66.dp) }

    val progress = state.progress
    val expandFraction = state.expandFraction
    val overscrollStretch = state.overscrollStretch
    val collapseFraction = state.collapseFraction
    val avatarCollapse = state.avatarCollapseFraction
    val buttonsCollapse = state.buttonsCollapseFraction

    val avatarRestingTop = statusBarTopDp + 14.dp
    val titleRestingTop = avatarRestingTop + avatarRestingSize + 10.dp
    val actionsRestingTop = titleRestingTop + measuredTitleHeightDp + 12.dp
    val restingHeight = actionsRestingTop + measuredActionsHeightDp + 12.dp

    val expandedBaseHeight = maxOf(390.dp, restingHeight + 76.dp)
    val expandedHeight = expandedBaseHeight + (48.dp * overscrollStretch)

    // Keep pixel travel metrics synced with real layout sizes
    with(density) {
        state.expandTravelPx = (expandedBaseHeight - restingHeight).toPx().coerceAtLeast(160f)
        state.collapseTravelPx = (restingHeight - collapsedHeight).toPx().coerceAtLeast(220f)
    }

    val actionsCurrentTop = if (progress <= 0f) {
        val heroActionsTop = expandedHeight - 12.dp - measuredActionsHeightDp
        lerp(actionsRestingTop, heroActionsTop, expandFraction)
    } else {
        val dockedBeforeSquish = collapsedHeight + 4.dp
        val baseTop = lerp(actionsRestingTop, dockedBeforeSquish, avatarCollapse)
        lerp(baseTop, collapsedHeight, buttonsCollapse)
    }

    val actionsVisibleHeight = if (progress <= 0f) {
        measuredActionsHeightDp
    } else {
        lerp(measuredActionsHeightDp, 0.dp, buttonsCollapse)
    }

    val bottomPadding = if (progress <= 0f) {
        12.dp
    } else {
        lerp(12.dp, 0.dp, buttonsCollapse)
    }

    val currentHeaderHeight = if (progress <= 0f) {
        lerp(restingHeight, expandedHeight, expandFraction)
    } else {
        maxOf(collapsedHeight, actionsCurrentTop + actionsVisibleHeight + bottomPadding)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(currentHeaderHeight)
            .background(backgroundColor)
            .clipToBounds()
            .pointerInput(state) {
                val velocityTracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = {
                        velocityTracker.resetTracking()
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        state.onDragDelta(dragAmount)
                    },
                    onDragEnd = {
                        val velY = velocityTracker.calculateVelocity().y
                        state.onDragStopped(velY, allowExpand = true)
                    },
                    onDragCancel = {
                        state.onDragStopped(0f, allowExpand = true)
                    }
                )
            }
    ) {
        val containerWidth = maxWidth

        // 0. Optional thematic background (e.g. Channel gradient + emoji scatter)
        if (heroBackgroundContent != null) {
            Box(modifier = Modifier.fillMaxSize()) {
                heroBackgroundContent(expandFraction, collapseFraction)
            }
        }

        // 1. Morphing Photo / Avatar Container
        val photoWidth = if (progress <= 0f) {
            lerp(avatarRestingSize, containerWidth, expandFraction)
        } else {
            lerp(avatarRestingSize, 32.dp, avatarCollapse)
        }
        val photoHeight = if (progress <= 0f) {
            lerp(avatarRestingSize, currentHeaderHeight, expandFraction)
        } else {
            lerp(avatarRestingSize, 32.dp, avatarCollapse)
        }
        val photoX = if (progress <= 0f) {
            lerp((containerWidth - avatarRestingSize) / 2f, 0.dp, expandFraction)
        } else {
            (containerWidth - photoWidth) / 2f
        }
        val photoY = if (progress <= 0f) {
            lerp(avatarRestingTop, 0.dp, expandFraction)
        } else {
            lerp(avatarRestingTop, statusBarTopDp + 12.dp, avatarCollapse)
        }
        val photoCornerTop = lerp(avatarRestingSize / 2f, 0.dp, expandFraction)
        val photoCornerBottom = lerp(avatarRestingSize / 2f, 0.dp, expandFraction)
        val photoAlpha = if (progress <= 0f) {
            1f
        } else {
            (1f - avatarCollapse * 1.15f).coerceIn(0f, 1f)
        }
        val photoZoom = 1f + overscrollStretch * 0.12f

        if (photoAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .offset(x = photoX, y = photoY)
                    .width(photoWidth)
                    .height(photoHeight)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(
                            RoundedCornerShape(
                                topStart = photoCornerTop,
                                topEnd = photoCornerTop,
                                bottomStart = photoCornerBottom,
                                bottomEnd = photoCornerBottom
                            )
                        )
                        .graphicsLayer {
                            alpha = photoAlpha
                            scaleX = photoZoom
                            scaleY = photoZoom
                            transformOrigin = TransformOrigin(0.5f, 0.35f)
                        }
                ) {
                    avatarContent(expandFraction, avatarCollapse)

                    // Bottom readability scrim fades in smoothly as photo expands into Hero
                    if (expandFraction > 0.02f) {
                        val headerHeightPx = with(density) { currentHeaderHeight.toPx().coerceAtLeast(1f) }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = expandFraction }
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.38f),
                                            Color.Transparent,
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.45f),
                                            heroBottomGradientColor.copy(alpha = 0.88f),
                                            heroBottomGradientColor
                                        ),
                                        startY = 0f,
                                        endY = headerHeightPx
                                    )
                                )
                        )
                    }
                }

                // Optional camera edit badge positioned over circular avatar, fades out when expanding/collapsing
                if (avatarOverlayBadge != null) {
                    val badgeAlpha = (1f - expandFraction * 2.5f).coerceIn(0f, 1f) *
                        (1f - avatarCollapse * 2.5f).coerceIn(0f, 1f)
                    if (badgeAlpha > 0.02f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = badgeAlpha }
                        ) {
                            avatarOverlayBadge(expandFraction, avatarCollapse)
                        }
                    }
                }
            }
        }

        // 2. Top Segmented Dash Indicators for Multi-Avatar Profiles (fades in when Hero is expanded)
        if (avatarCount > 1 && expandFraction > 0.05f) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 6.dp, start = 16.dp, end = 16.dp)
                    .graphicsLayer { alpha = expandFraction }
                    .zIndex(4f),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(avatarCount) { index ->
                    val isActive = index == currentAvatarIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (isActive) Color.White else Color.White.copy(alpha = 0.35f))
                    )
                }
            }
        }

        // 3. Optional Firebase Upload Progress Banner
        if (uploadingBanner != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 48.dp)
                    .zIndex(5f),
                contentAlignment = Alignment.TopCenter
            ) {
                uploadingBanner()
            }
        }

        // 4. Title + Badges + Subtitle interpolating smoothly across Hero / Resting / Collapsed TopBar
        val titleMaxWidth = if (progress > 0f) {
            lerp(containerWidth - 32.dp, (containerWidth - 184.dp).coerceAtLeast(140.dp), avatarCollapse)
        } else {
            containerWidth - 32.dp
        }
        val titleScale = if (progress > 0f) {
            androidx.compose.ui.util.lerp(1f, 0.86f, avatarCollapse)
        } else {
            1f
        }
        val titleX = if (progress <= 0f) {
            val centeredX = ((containerWidth - measuredTitleWidthDp) / 2f).coerceAtLeast(16.dp)
            lerp(centeredX, 16.dp, expandFraction)
        } else {
            val maxSafeX = (containerWidth - 118.dp - measuredTitleWidthDp).coerceAtLeast(60.dp)
            val centeredX = ((containerWidth - measuredTitleWidthDp) / 2f).coerceIn(60.dp, maxSafeX)
            lerp(((containerWidth - measuredTitleWidthDp) / 2f).coerceAtLeast(16.dp), centeredX, avatarCollapse)
        }
        val titleY = if (progress <= 0f) {
            val heroTitleY = (actionsCurrentTop - 12.dp - measuredTitleHeightDp).coerceAtLeast(collapsedHeight)
            lerp(titleRestingTop, heroTitleY, expandFraction)
        } else {
            val topBarTitleY = statusBarTopDp + ((topBarContentHeight - measuredTitleHeightDp) / 2f)
            lerp(titleRestingTop, topBarTitleY, avatarCollapse)
        }

        // Subtle dark translucent topbar backdrop fades in behind docked title & buttons during collapse
        val topBarBgAlpha = ((collapseFraction - 0.30f) / 0.55f).coerceIn(0f, 1f)
        if (topBarBgAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(collapsedHeight)
                    .background(collapsedTopBarColor.copy(alpha = collapsedTopBarColor.alpha * topBarBgAlpha))
                    .zIndex(6f)
            ) {
                if (topBarBgAlpha > 0.65f) {
                    HorizontalDivider(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .graphicsLayer { alpha = ((topBarBgAlpha - 0.65f) / 0.35f).coerceIn(0f, 1f) },
                        color = Color.White.copy(alpha = 0.08f)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .offset(x = titleX, y = titleY)
                .widthIn(max = titleMaxWidth)
                .onSizeChanged { size ->
                    with(density) {
                        measuredTitleWidthDp = size.width.toDp()
                        measuredTitleHeightDp = size.height.toDp()
                    }
                }
                .graphicsLayer {
                    scaleX = titleScale
                    scaleY = titleScale
                    transformOrigin = TransformOrigin.Center
                }
                .zIndex(8f),
            contentAlignment = if (progress <= -0.5f) Alignment.CenterStart else Alignment.Center
        ) {
            titleContent(expandFraction, avatarCollapse)
        }

        // 5. Action Buttons Row (visible in Hero & Resting, smoothly squishes & collapses in 0.42..1.0)
        if (actionsVisibleHeight > 0.5.dp) {
            val buttonsScaleY = androidx.compose.ui.util.lerp(1f, 0.25f, buttonsCollapse)
            val buttonsAlpha = (1f - buttonsCollapse * 1.45f).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .offset(y = actionsCurrentTop)
                    .fillMaxWidth()
                    .height(actionsVisibleHeight)
                    .clipToBounds()
                    .padding(horizontal = 16.dp)
                    .zIndex(5f)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { size ->
                            if (buttonsCollapse <= 0.02f && size.height > 0) {
                                with(density) {
                                    measuredActionsHeightDp = size.height.toDp()
                                }
                            }
                        }
                        .graphicsLayer {
                            scaleY = buttonsScaleY
                            alpha = buttonsAlpha
                            transformOrigin = TransformOrigin(0.5f, 0f)
                        }
                ) {
                    actionsContent()
                }
            }
        }

        // 6. Persistent Sticky Top Bar Controls (Back on Left, Actions / 3-dots on Right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(topBarContentHeight)
                .padding(horizontal = 8.dp)
                .zIndex(10f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            topBarNavigationIcon()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                topBarActions()
            }
        }
    }
}
