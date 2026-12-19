package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.navigation.AppDestinations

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
    BoxWithConstraints(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        val scale = LocalDensity.current.fontScale
        val showLabels = maxWidth.value / scale >= 326f
        Surface(
            modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            color = colors.surface,
            shadowElevation = 5.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f))
        ) {
            Row(Modifier.padding(4.dp).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                sections.forEach { item ->
                    val selected = item.route == route
                    val count = if (item.route == AppDestinations.CHAT_LIST) unread else 0
                    val ink by animateColorAsState(
                        if (selected) colors.primary else colors.onSurfaceVariant, tween(170), label = "tab tint"
                    )
                    val fill by animateColorAsState(
                        colors.primary.copy(alpha = if (selected) 0.12f else 0f), tween(170), label = "tab fill"
                    )
                    val zoom by animateFloatAsState(if (selected) 1f else 0.93f, tween(170), label = "tab icon")
                    Column(
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp)
                            .clip(CircleShape).background(fill)
                            .selectable(selected, role = Role.Tab, onClick = { if (!selected) onSelect(item.route) })
                            .semantics {
                                contentDescription = item.label
                                if (count > 0) stateDescription = "Непрочитанных сообщений: $count"
                            }.testTag("main_tab_" + item.route).padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                            val glyph = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom }
                            if (item.route == AppDestinations.MY_PROFILE && avatar != null) {
                                Icon(item.active, null, glyph, tint = ink)
                                AsyncImage(avatar, null, glyph.clip(CircleShape), contentScale = ContentScale.Crop)
                            } else {
                                Icon(if (selected) item.active else item.icon, null, glyph, tint = ink)
                            }
                            if (count > 0) {
                                Box(
                                    Modifier.align(Alignment.TopEnd).offset(x = 12.dp, y = (-3).dp)
                                        .widthIn(max = 30.dp)
                                        .background(colors.primary, CircleShape).sizeIn(minWidth = 15.dp, minHeight = 15.dp)
                                        .padding(horizontal = 3.dp), contentAlignment = Alignment.Center
                                ) {
                                    Text(if (count > 99) "99+" else count.toString(),
                                        Modifier.clearAndSetSemantics { }, color = colors.onPrimary,
                                        fontSize = (10f / scale.coerceAtLeast(1f)).sp, lineHeight = (12f / scale.coerceAtLeast(1f)).sp,
                                        maxLines = 1, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        if (showLabels) {
                            Spacer(Modifier.height(2.dp))
                            Text(item.label, Modifier.clearAndSetSemantics { }, color = ink,
                                fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}
