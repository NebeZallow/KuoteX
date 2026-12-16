package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import com.example.ui.vip.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.data.ecosystem.KuoteXEcosystemFirestoreManager
import com.example.ui.botapi.vipDate
import com.example.ui.botapi.vipPlans
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

private val sky = Color(0xFF111623)
private val panel = Color(0xFF1D2435)
private val secondaryText = Color(0xFFB3BDD5)
private val accent = Color(0xFFB9A5FF)
private val spectrum = Brush.horizontalGradient(listOf(Color(0xFF4969E7), Color(0xFF8751DB), Color(0xFFC240AA)))

@Composable
internal fun vipUser(): com.example.data.ecosystem.KuoteXUserDoc? {
    val account = LocalActiveAccount.current
    val profile by KuoteXEcosystemFirestoreManager.currentUserState.collectAsState()
    return profile?.takeIf { it.userId == account?.id }
}

@Composable
internal fun VipEntry(navController: NavController) {
    val user = vipUser()
    val active = user?.isVipActive() == true
    SettingsListItem(
        icon = {
            Box(Modifier.size(36.dp).background(spectrum, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Star, null, tint = Color.White, modifier = Modifier.size(23.dp))
            }
        },
        title = if (active) "KuoteX VIP  ✦" else "KuoteX VIP",
        subtitle = when {
            user == null || !active -> "Преимущества и тарифы · 200 ₽ в месяц"
            user.vipExpiration == 0L -> "Бессрочная подписка"
            else -> "Активна до ${vipDate(user.vipExpiration)}"
        },
        onClick = { navController.navigate("settings/vip") { launchSingleTop = true } }
    )
}

@Composable
private fun VipStar() {
    val motion = rememberInfiniteTransition(label = "vip")
    val phase by motion.animateFloat(0f, 6.2831855f,
        infiniteRepeatable(tween(5400, easing = LinearEasing)), label = "orbit")
    Box(Modifier.fillMaxWidth().height(134.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Brush.radialGradient(listOf(Color(0x565B55FF), Color.Transparent), center, size.height * .58f),
                size.height * .58f)
            repeat(26) { i ->
                val t = i * 2.4f + phase
                val x = center.x + cos(t) * (size.width * (.19f + .026f * (i % 8)))
                val y = center.y + sin(t) * size.height * (.23f + .061f * (i % 5))
                drawCircle(if (i % 2 == 0) accent else Color.White,
                    (1.2f + sin(phase * 2 + i) * .75f).dp.toPx(), Offset(x, y), alpha = .74f)
            }
        }
        Canvas(Modifier.size(100.dp).graphicsLayer {
            rotationY = 42f * sin(phase)
            rotationZ = 9f * cos(phase)
            translationY = 4.dp.toPx() * sin(phase)
            cameraDistance = 12 * density
        }) {
            val star = Path()
            val points = List(10) { i ->
                val angle = i * Math.PI / 5 - Math.PI / 2
                val r = size.width * if (i % 2 == 0) .51f else .275f
                Offset(center.x + r * cos(angle).toFloat(), center.y + r * sin(angle).toFloat())
            }
            points.forEachIndexed { i, p ->
                val before = points[(i + 9) % 10]
                val after = points[(i + 1) % 10]
                val a = p * .79f + before * .21f
                val b = p * .79f + after * .21f
                if (i == 0) star.moveTo(a.x, a.y) else star.lineTo(a.x, a.y)
                star.quadraticTo(p.x, p.y, b.x, b.y)
            }
            star.close()
            drawPath(star, Brush.linearGradient(listOf(Color(0xFFBFF6FF), Color(0xFF8089FF),
                Color(0xFFBE7CFF), Color(0xFFFF9CE6))))
            val x = (sin(phase) + 1) * size.width * .5f
            drawPath(star, Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(.42f), Color.Transparent),
                Offset(x - 60f, 0f), Offset(x + 60f, 40f)))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun VipScreen(viewModel: AppViewModel, nav: NavController) {
    val account = LocalActiveAccount.current ?: return
    val profile = vipUser()
    var tool by rememberSaveable(account.id) { mutableStateOf<String?>(null) }
    VipContent(account.id, profile, onBack = { nav.popBackStack() }, onFeature = { tool = it.name }, onManage = { tool = "manage" }) { plan ->
        viewModel.prepareVipChat(plan)
        nav.navigate("chat/kuotex_vip_bot") { launchSingleTop = true }
    }
    if (tool == "manage") {
        VipManagement(account.id) { tool = null }
    } else if (profile?.isVipActive() == true) {
        VipFeature.entries.find { it.name == tool }?.let { feature ->
            VipFeatureAction(feature, viewModel, nav) { tool = null }
        }
    } else LaunchedEffect(account.id) { tool = null }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun VipContent(
    accountId: String,
    user: com.example.data.ecosystem.KuoteXUserDoc?,
    onBack: () -> Unit,
    onFeature: (VipFeature) -> Unit = {},
    onManage: (() -> Unit)? = null,
    onCheckout: suspend (com.example.ui.botapi.VipPlan) -> Unit
) {
    val active = user?.isVipActive() == true
    val lifetime = active && user?.vipExpiration == 0L
    var months by rememberSaveable(accountId) { mutableIntStateOf(1) }
    var preview by rememberSaveable(accountId) { mutableIntStateOf(-1) }
    val plan = vipPlans.first { it.months == months }
    val feedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val openBot: () -> Unit = {
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    onCheckout(plan)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = true
                } finally { busy = false }
            }
        }
    }
    val cta = if (active) "Продлить" else "Подключить"
    Scaffold(containerColor = sky, contentColor = Color.White, topBar = {
        Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Назад") }
            Text("KuoteX VIP", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
    }, bottomBar = {
        if (!lifetime) Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 10.dp)) {
            if (error) Text("Не удалось открыть бота. Попробуйте ещё раз.", color = Color(0xFFFFACAC))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(spectrum)
                .clickable(enabled = !busy, role = Role.Button, onClick = openBot).padding(15.dp),
                contentAlignment = Alignment.Center) {
                Text(if (busy) "Открываем бота…" else "✦  $cta за ${plan.price}", fontWeight = FontWeight.Bold)
            }
            Text("Оплата в KuoteX VIP Bot · Без автопродления", fontSize = 12.sp, color = secondaryText,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 7.dp))
        }
    }) { insets ->
        Column(Modifier.padding(insets).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            VipStar()
            Text("KuoteX VIP", fontWeight = FontWeight.Bold, fontSize = 28.sp)
            Text(when {
                lifetime -> "Бессрочный VIP"
                user != null && active -> "Активна до ${vipDate(user.vipExpiration)} · ${user.availableBoostVotes} голосов"
                else -> "Больше возможностей для общения,\nработы и творчества."
            }, color = secondaryText, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 10.dp))
            if (!lifetime) Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                vipPlans.filter { it.months in listOf(1, 12, 24) }.asReversed().forEach { option ->
                    val selected = plan == option
                    val background by animateColorAsState(if (selected) Color(0xFF302B50) else panel, label = "plan")
                    val shape = RoundedCornerShape(16.dp)
                    Row(Modifier.fillMaxWidth().clip(shape).background(background)
                        .border(1.5.dp, if (selected) accent else Color.Transparent, shape)
                        .selectable(selected, role = Role.RadioButton, onClick = {
                            months = option.months
                            feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected, onClick = null, colors = RadioButtonDefaults.colors(
                            selectedColor = accent, unselectedColor = secondaryText))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(option.label, fontWeight = FontWeight.SemiBold)
                            Text("${4 * option.months} голосов", fontSize = 12.sp, color = secondaryText)
                        }
                        Text(option.price, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text("Что входит в VIP", modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Column(Modifier.clip(RoundedCornerShape(18.dp)).background(panel)) {
                VipFeature.entries.forEachIndexed { index, benefit ->
                    Row(Modifier.fillMaxWidth().clickable { preview = index }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(benefit.icon, null, Modifier.size(36.dp).background(benefit.tint, RoundedCornerShape(11.dp))
                            .padding(7.dp), tint = Color.White)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(benefit.title, fontWeight = FontWeight.SemiBold)
                            Text(benefit.brief, color = secondaryText, fontSize = 13.sp)
                        }
                        Icon(Icons.Filled.ChevronRight, "Подробнее", tint = secondaryText)
                    }
                }
            }
            if (onManage != null) {
                TextButton(onClick = onManage) { Text("Управление публикацией и значком", color = secondaryText) }
            }
            Spacer(Modifier.height(22.dp))
        }
    }
    val feature = VipFeature.entries.getOrNull(preview)
    if (feature != null) {
        VipGallery(feature, active, lifetime, plan.price, busy,
            onDismiss = { preview = -1 },
            onPage = { preview = it.ordinal },
            onPay = { preview = -1; openBot() },
            onUse = { preview = -1; onFeature(it) })
    }
}
