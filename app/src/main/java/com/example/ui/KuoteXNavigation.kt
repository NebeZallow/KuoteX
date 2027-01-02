package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.navigation.AppDestinations
import com.example.ui.navigation.resolveBottomBarSwipeTarget

private data class Section(val route: String, val label: String, val icon: ImageVector, val active: ImageVector)

private val sections = listOf(
    Section(AppDestinations.CHAT_LIST, "Чаты", Icons.Outlined.Forum, Icons.Filled.Forum),
    Section(AppDestinations.CONTACTS, "Контакты", Icons.Outlined.People, Icons.Filled.People),
    Section(AppDestinations.CALLS, "Звонки", Icons.Outlined.Call, Icons.Filled.Call),
    Section(AppDestinations.MY_PROFILE, "Профиль", Icons.Outlined.AccountCircle, Icons.Filled.AccountCircle),
    Section(AppDestinations.SETTINGS, "Настройки", Icons.Outlined.Settings, Icons.Filled.Settings)
)

internal fun isMainSection(route: String?) = sections.any { it.route == route }

@Composable
internal fun KuoteXNavigation(
    route: String,
    unread: Int,
    avatar: String?,
    onSelect: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scale = density.fontScale

    val activeIndex = remember(route) {
        sections.indexOfFirst { it.route == route }.coerceAtLeast(0)
    }

    var isDragging by remember { mutableStateOf(false) }
    var dragOffsetTabs by remember { mutableFloatStateOf(0f) }

    val targetIndicatorIndex = if (isDragging) {
        (activeIndex + dragOffsetTabs).coerceIn(0f, (sections.size - 1).toFloat())
    } else {
        activeIndex.toFloat()
    }

    val animatedIndicatorIndex by animateFloatAsState(
        targetValue = targetIndicatorIndex,
        animationSpec = if (isDragging) {
            spring(stiffness = Spring.StiffnessHigh, dampingRatio = Spring.DampingRatioNoBouncy)
        } else {
            spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
        },
        label = "bottom_bar_pill_indicator"
    )

    val previewSelectedIndex = remember(isDragging, activeIndex, dragOffsetTabs) {
        if (isDragging) {
            kotlin.math.round(activeIndex + dragOffsetTabs).toInt().coerceIn(0, sections.lastIndex)
        } else {
            activeIndex
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        val showLabels = maxWidth.value / scale >= 326f
        val barHorizontalPadding = 4.dp
        val maxBarWidth = maxWidth.coerceAtMost(540.dp)
        val innerWidthPx = with(density) { (maxBarWidth - barHorizontalPadding * 2).toPx().coerceAtLeast(1f) }
        val tabWidthPx = innerWidthPx / sections.size
        val tabWidthDp = with(density) { tabWidthPx.toDp() }

        Surface(
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .testTag("kuotex_bottom_nav_bar"),
            shape = RoundedCornerShape(32.dp),
            color = colors.surface.copy(alpha = 0.96f),
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(barHorizontalPadding)
                    .pointerInput(activeIndex, tabWidthPx) {
                        val velocityTracker = VelocityTracker()
                        var totalDragPx = 0f
                        var lastHapticTab = activeIndex
                        detectHorizontalDragGestures(
                            onDragStart = {
                                velocityTracker.resetTracking()
                                totalDragPx = 0f
                                lastHapticTab = activeIndex
                                isDragging = true
                                dragOffsetTabs = 0f
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                totalDragPx += dragAmount
                                val rawOffset = totalDragPx / tabWidthPx
                                val clampedOffset = rawOffset.coerceIn(
                                    -activeIndex.toFloat(),
                                    (sections.lastIndex - activeIndex).toFloat()
                                )
                                dragOffsetTabs = clampedOffset
                                val hovered = kotlin.math.round(activeIndex + clampedOffset)
                                    .toInt()
                                    .coerceIn(0, sections.lastIndex)
                                if (hovered != lastHapticTab) {
                                    lastHapticTab = hovered
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            },
                            onDragCancel = {
                                isDragging = false
                                dragOffsetTabs = 0f
                            },
                            onDragEnd = {
                                val velocityPxPerSec = velocityTracker.calculateVelocity().x
                                val velocityTabsPerSec = velocityPxPerSec / tabWidthPx
                                val target = resolveBottomBarSwipeTarget(
                                    currentIndex = activeIndex,
                                    dragOffsetTabs = dragOffsetTabs,
                                    velocityTabsPerSecond = velocityTabsPerSec,
                                    sectionCount = sections.size
                                )
                                isDragging = false
                                dragOffsetTabs = 0f
                                if (target != activeIndex) {
                                    onSelect(sections[target].route)
                                }
                            }
                        )
                    }
            ) {
                // Smooth GPU-translated active sliding glass pill indicator
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .align(Alignment.CenterStart)
                ) {
                    Box(
                        modifier = Modifier
                            .width(tabWidthDp)
                            .fillMaxHeight()
                            .graphicsLayer {
                                translationX = animatedIndicatorIndex * tabWidthPx
                                val stretch = if (isDragging) 1.04f else 1f
                                scaleX = stretch
                                scaleY = if (isDragging) 0.96f else 1f
                            }
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = if (isDragging) 0.16f else 0.12f))
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    sections.forEachIndexed { index, item ->
                        val selected = index == previewSelectedIndex
                        val isCommittedSelected = item.route == route
                        val count = if (item.route == AppDestinations.CHAT_LIST) unread else 0
                        val ink by animateColorAsState(
                            if (selected) colors.primary else colors.onSurfaceVariant,
                            tween(150),
                            label = "tab tint"
                        )
                        val zoom by animateFloatAsState(
                            targetValue = if (selected) 1.04f else 0.93f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "tab icon"
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .clip(CircleShape)
                                .selectable(
                                    selected = isCommittedSelected,
                                    role = Role.Tab,
                                    onClick = { if (!isCommittedSelected) onSelect(item.route) }
                                )
                                .semantics {
                                    contentDescription = item.label
                                    if (count > 0) stateDescription = "Непрочитанных сообщений: $count"
                                }
                                .testTag("main_tab_" + item.route)
                                .padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                val glyph = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = zoom
                                        scaleY = zoom
                                    }
                                if (item.route == AppDestinations.MY_PROFILE && avatar != null) {
                                    Icon(item.active, null, glyph, tint = ink)
                                    AsyncImage(
                                        model = avatar,
                                        contentDescription = null,
                                        modifier = glyph.clip(CircleShape),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Icon(if (selected) item.active else item.icon, null, glyph, tint = ink)
                                }
                                if (count > 0) {
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 12.dp, y = (-3).dp)
                                            .widthIn(max = 30.dp)
                                            .background(colors.primary, CircleShape)
                                            .sizeIn(minWidth = 15.dp, minHeight = 15.dp)
                                            .padding(horizontal = 3.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (count > 99) "99+" else count.toString(),
                                            modifier = Modifier.clearAndSetSemantics { },
                                            color = colors.onPrimary,
                                            fontSize = (10f / scale.coerceAtLeast(1f)).sp,
                                            lineHeight = (12f / scale.coerceAtLeast(1f)).sp,
                                            maxLines = 1,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            if (showLabels) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = item.label,
                                    modifier = Modifier.clearAndSetSemantics { },
                                    color = ink,
                                    fontSize = 10.sp,
                                    lineHeight = 13.sp,
                                    maxLines = 1,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
