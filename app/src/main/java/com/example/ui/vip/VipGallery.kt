package com.example.ui.vip

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.*

private val surface = Color(0xFF1C2232)
private val dim = Color(0xFFCAD0E6)
private val gradient = Brush.horizontalGradient(listOf(Color(0xFF586FED), Color(0xFF8F53DF), Color(0xFFC4349D)))
private val ink = Color(0xFF20314A)
private val blue = Color(0xFF3369BE)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun VipGallery(
    initial: VipFeature, subscribed: Boolean, lifetime: Boolean, price: String, busy: Boolean,
    onDismiss: () -> Unit, onPage: (VipFeature) -> Unit, onPay: () -> Unit, onUse: (VipFeature) -> Unit
) {
    val features = VipFeature.entries
    val pager = rememberPagerState(initial.ordinal) { features.size }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val selected = features[pager.currentPage]
    LaunchedEffect(pager.settledPage) { onPage(features[pager.settledPage]) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = surface,
        contentColor = Color.White, dragHandle = null, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val maxBody = (maxHeight - 156.dp).coerceAtLeast(100.dp)
            val height = (maxHeight * .40f).coerceIn(215.dp, 355.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                    HorizontalPager(pager, modifier = Modifier.fillMaxWidth().heightIn(max = maxBody).testTag("vip-pages"),
                        key = { features[it].name }, verticalAlignment = Alignment.Top) { page ->
                        val feature = features[page]
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            when (feature) {
                                VipFeature.Limits, VipFeature.Business, VipFeature.Stories -> DetailPage(feature, height)
                                else -> {
                                    DemoStage(feature, pager.settledPage == page, Modifier.fillMaxWidth().height(height))
                                    Text(feature.title, fontWeight = FontWeight.Bold, fontSize = 20.sp, textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 6.dp))
                                }
                            }
                            Text(feature.instructions, color = dim, fontSize = 14.sp, lineHeight = 19.sp, textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp))
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                        Icon(Icons.Filled.Close, "Закрыть", Modifier.size(29.dp).background(Color.Black.copy(.27f), CircleShape).padding(6.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 5.dp)) {
                    fun jump(index: Int) { scope.launch { pager.animateScrollToPage(index) } }
                    IconButton(enabled = pager.currentPage > 0, onClick = { jump(pager.currentPage - 1) }) {
                        Icon(Icons.Filled.ChevronLeft, "Предыдущая возможность")
                    }
                    Row(Modifier.weight(1f).semantics { contentDescription = "${pager.currentPage + 1} из ${features.size}" },
                        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        features.forEach { f ->
                            val chosen = f == selected
                            Box(Modifier.width(if (chosen) 11.dp else 4.dp).height(4.dp)
                                .background(if (chosen) Color(0xFFBB9CFF) else Color(0xFF565D73), CircleShape))
                        }
                    }
                    IconButton(enabled = pager.currentPage < features.lastIndex, onClick = { jump(pager.currentPage + 1) }) {
                        Icon(Icons.Filled.ChevronRight, "Следующая возможность")
                    }
                }
                val locked = !subscribed
                Box(Modifier.testTag("vip-action").fillMaxWidth().padding(horizontal = 16.dp).clip(CircleShape).background(gradient)
                    .clickable(enabled = !busy && !pager.isScrollInProgress, role = Role.Button) {
                        if (locked) onPay() else onUse(selected)
                    }.padding(14.dp), contentAlignment = Alignment.Center) {
                    Text(if (locked) "✦  Подключить за $price" else selected.action, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
                TextButton(onClick = onDismiss) {
                    Text(if (lifetime) "Закрыть" else "Вернуться к тарифам", color = dim)
                }
            }
        }
    }
}

@Composable
private fun DetailPage(feature: VipFeature, height: androidx.compose.ui.unit.Dp) {
    val limits = feature == VipFeature.Limits
    val stories = feature == VipFeature.Stories
    Column(Modifier.heightIn(max = height + 100.dp).verticalScroll(rememberScrollState()).padding(20.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Icon(feature.icon, null, Modifier.size(64.dp).background(gradient, CircleShape).padding(14.dp))
        }
        Text(feature.title, fontSize = 21.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
        if (limits) {
            VipLimits.all.forEachIndexed { i, limit ->
                Text(limit.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(8.dp))) {
                    listOf(false, true).forEach { vip ->
                        Row(Modifier.weight(1f).background(if (vip) Color.hsv(210f + 15f * i, .60f, .82f) else Color(0xFF101521))
                            .padding(9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (vip) "KuoteX VIP" else "Бесплатно", fontSize = 12.sp)
                            Text(limit.value(vip).toString(), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        } else {
            val rows = if (stories) listOf(
                Icons.Filled.Schedule to ("Срок показа" to "6, 12, 24 или 48 часов"),
                Icons.Filled.VisibilityOff to ("Режим инкогнито" to "Смотрите истории без записи в списке зрителей"),
                Icons.Filled.History to ("История просмотров" to "Проверяйте, кто смотрел ваши публикации"),
                Icons.Filled.TextFields to ("Длинные подписи" to "Добавьте к истории до 2 048 знаков"),
                Icons.Filled.Link to ("Ссылки" to "Поделитесь ссылкой вместе с историей")
            ) else listOf(
                Icons.Filled.Place to ("Адрес" to "Добавьте адрес в профиль"),
                Icons.Filled.AccessTime to ("Часы работы" to "Укажите часы приёма клиентов"),
                Icons.Filled.FlashOn to ("Быстрые ответы" to "Вставляйте шаблон в одно касание"),
                Icons.Filled.WavingHand to ("Приветствия" to "Подготовьте первое сообщение клиенту"),
                Icons.Filled.NightsStay to ("Нет на месте" to "Отдельный ответ вне рабочего времени"),
                Icons.Filled.Link to ("Ссылка на чат" to "Предоставьте клиентам короткую ссылку")
            )
            var expanded by rememberSaveable(feature) { mutableIntStateOf(-1) }
            val samples = if (stories) listOf("Сегодня, 14:00 → завтра, 14:00", "Просмотр скрыт  ✓",
                "Смотрели · Алиса, Дима и ещё 5", "День у моря 🌊  ·  13 из 2 048", "↗  https://kuotex.me")
            else listOf("Садовая, 8  ·  2 этаж", "Пн–пт  09:00–18:00", "Заказ готов к выдаче!",
                "Здравствуйте! Чем можем помочь?", "Ответим завтра после 9:00.", "kuotex.me/studio")
            rows.forEachIndexed { i, (icon, copy) ->
                Row(Modifier.fillMaxWidth().clickable { expanded = if (expanded == i) -1 else i }
                    .padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, Modifier.size(25.dp), tint = Color.hsv(223f + i * 19, .42f, 1f))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(copy.first, fontWeight = FontWeight.Bold)
                        Text(copy.second, color = dim, fontSize = 13.sp, lineHeight = 17.sp)
                        androidx.compose.animation.AnimatedVisibility(visible = expanded == i) {
                            Text(samples[i], color = Color.White, fontSize = 13.sp,
                                modifier = Modifier.padding(top = 6.dp).background(Color(0xFF4C4180), RoundedCornerShape(10.dp)).padding(9.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DemoStage(feature: VipFeature, playing: Boolean, modifier: Modifier) {
    var step by rememberSaveable(feature) { mutableIntStateOf(0) }
    var manual by rememberSaveable(feature) { mutableStateOf(false) }
    var replay by rememberSaveable(feature) { mutableIntStateOf(0) }
    val transition = rememberInfiniteTransition(label = "vip-preview")
    val phase by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "sample")
    LaunchedEffect(playing, manual) {
        if (playing && !manual) while (true) {
            delay(2400)
            step = (step + 1) % 6
        }
    }
    val next = { manual = true; step = (step + 1) % 6 }
    val tint = feature.tint
    BoxWithConstraints(modifier.background(Brush.linearGradient(listOf(Color(0xFF8277D8),
        Color(0xFFBD99EF), tint.copy(alpha = .83f)))).testTag("vip-demo-${feature.name}")
        .clickable(onClickLabel = "Следующий шаг примера", onClick = next), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            repeat(55) { i ->
                val p = Offset(size.width * ((i * 31 % 57) / 57f), size.height * ((i * 19 % 58) / 58f))
                drawCircle(Color.White.copy(.23f), (1.7f + sin(phase * 6.283f + i)).dp.toPx(), p)
            }
        }
        Text("ПРИМЕР", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp).background(Color.Black.copy(.19f), CircleShape).padding(7.dp, 3.dp))
        val scale = min(maxHeight.value / 302f, maxWidth.value / 260f).coerceAtMost(1.12f)
        if (feature == VipFeature.Stickers || feature == VipFeature.IconsStyle) {
            if (feature == VipFeature.Stickers) {
                VipBurst(vipStickers[step], phase, true)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    KxIcon(step % 3, Modifier.size(90.dp))
                    Spacer(Modifier.height(22.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        repeat(3) { index ->
                            KxIcon(index, Modifier.size(54.dp).clickable { step = index; manual = true })
                        }
                    }
                }
            }
        } else {
            Box(Modifier.requiredSize(205.dp, 288.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                .shadow(14.dp, RoundedCornerShape(24.dp)).background(Color(0xFF11131E), RoundedCornerShape(24.dp))
                .padding(5.dp).clip(RoundedCornerShape(20.dp))) {
                key(replay) { MiniPhone(feature, step, phase, next) { index ->
                    manual = true
                    step = index
                } }
            }
        }
        if (manual) IconButton({ manual = false; step = 0; replay++ }, Modifier.align(Alignment.BottomEnd)) {
            Icon(Icons.Filled.Replay, "Повторить демонстрацию")
        }
    }
}

@Composable
internal fun KxIcon(index: Int, modifier: Modifier) {
    if (index in 1..2) {
        val drawable = if (index == 1) com.example.R.drawable.vip_night else com.example.R.drawable.vip_violet
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(drawable), null, modifier.clip(RoundedCornerShape(25)))
        return
    }
    val color = Color(0xFF4E79EE)
    Box(modifier.background(Brush.linearGradient(listOf(color, color.copy(.8f))), RoundedCornerShape(25)),
        contentAlignment = Alignment.Center) {
        Text("K✦", fontSize = 23.sp, fontWeight = FontWeight.Black, color = Color.White)
    }
}

@Composable
private fun MiniPhone(f: VipFeature, step: Int, phase: Float, next: () -> Unit, select: (Int) -> Unit) {
    var taskMask by rememberSaveable { mutableIntStateOf(-1) }
    val active = step % 2 != 0
    val choice = Color(vipColors[step])
    val wall by animateColorAsState(if (f == VipFeature.Wallpaper) choice else Color(0xFF91D0BD), label = "wall")
    val isProfile = f in listOf(VipFeature.Status, VipFeature.Badge, VipFeature.Colors, VipFeature.Avatar)
    val name = when (f) {
        VipFeature.Tags, VipFeature.Files -> "Избранное"
        VipFeature.Pins, VipFeature.Folders -> "Мои чаты"
        VipFeature.Boost, VipFeature.Ads -> "Город и люди"
        VipFeature.Assistant -> "Редактор ИИ"
        VipFeature.Presence -> "Приватность"
        else -> "Алиса"
    }
    Column(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(wall, Color(0xFFFBE0BA))))) {
        Row(Modifier.fillMaxWidth().background(if (isProfile) choice else blue).padding(8.dp, 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("‹  ", color = Color.White, fontSize = 20.sp)
            Box(Modifier.size(26.dp).background(Color.White.copy(.25f), CircleShape), contentAlignment = Alignment.Center) {
                Tiny(if (name == "Избранное") "★" else name.take(1), true, Color.White)
            }
            Column(Modifier.padding(start = 6.dp).weight(1f)) {
                Tiny(name + if (isProfile) "  ✦" else "", true, Color.White)
                Tiny(if (isProfile) "@alice" else "KuoteX", false, Color.White.copy(.85f))
            }
            Tiny("⋮", true, Color.White)
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (f) {
                VipFeature.Pins, VipFeature.Folders -> {
                    Tiny(if (f == VipFeature.Pins) "Закреплено  ${5 + step} из 10" else if (active) "Работа  •  2" else "Все  •  Работа", true)
                    val chats = if (f == VipFeature.Folders && active) listOf("Проект К", "Макеты") else listOf("Алиса", "Проект К", "Макеты", "Клуб")
                    chats.forEachIndexed { i, title -> Bubble("${vipEmoji[i]}  $title " + if (f == VipFeature.Pins && i < step) "  📌" else "") }
                }
                VipFeature.Presence, VipFeature.Voice -> {
                    Bubble(if (f == VipFeature.Presence) "Время захода" else "Голосовые")
                    listOf("Все", "Контакты", "Никто").forEachIndexed { i, title ->
                        Bubble((if (i == step % 3) "● " else "○ ") + title, i == step % 3) { select(i) }
                    }
                }
                VipFeature.Colors, VipFeature.Status, VipFeature.Badge, VipFeature.Avatar -> {
                    Box(Modifier.fillMaxWidth().height(85.dp).background(choice, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center) {
                        Text(if (f == VipFeature.Avatar) listOf("😊","😉","🥰")[step % 3] else "👩🏻‍💻",
                            fontSize = 38.sp, modifier = Modifier.graphicsLayer {
                                rotationZ = if (f == VipFeature.Avatar) 14f * sin(phase * 6.28f) else 0f
                            })
                    }
                    Bubble("Алиса  " + when (f) {
                        VipFeature.Status -> vipEmoji[step]
                        VipFeature.Badge -> if (active) "" else "✦ VIP"
                        else -> "@alice"
                    })
                    when (f) {
                        VipFeature.Colors -> DemoChoices(step, null, select)
                        VipFeature.Status -> DemoChoices(step, vipEmoji, select)
                        VipFeature.Badge -> Bubble(if (active) "Показать значок" else "Скрыть значок", true, next)
                        else -> Bubble("▶  Видео профиля", true, next)
                    }
                }
                VipFeature.Tasks -> {
                    val mask = if (taskMask == -1) (1 shl (step % 4)) - 1 else taskMask
                    Tiny("К поездке  ·  ${Integer.bitCount(mask)}/3", true)
                    listOf("Билеты", "Собрать вещи", "Зарядить телефон").forEachIndexed { i, t ->
                        val checked = mask and (1 shl i) != 0
                        Bubble((if (checked) "☑  " else "☐  ") + t, checked) {
                            taskMask = mask xor (1 shl i)
                            select(step)
                        }
                    }
                }
                VipFeature.Transcript -> {
                    Bubble("▶  ▏▂▆▃▅▇▅▃▂  0:06")
                    if (active) Bubble("Увидимся в парке\nв семь вечера?")
                    Bubble(if (active) "Хорошо! 🌿" else "А → Т", true)
                }
                VipFeature.Translate -> {
                    Bubble(if (active) "Показать оригинал" else "Перевести на русский", true)
                    Bubble(if (active) "Встретимся в кафе?" else "Meet at the café?")
                    Bubble(if (active) "Я уже в пути!" else "I'm on my way!", true)
                }
                VipFeature.Files, VipFeature.Download -> {
                    Bubble(if (f == VipFeature.Files) "☁  Архив.zip  •  4 ГБ" else "↓  Концерт.mp4")
                    LinearProgressIndicator(progress = { (phase * 1.4f).coerceAtMost(1f) }, color = blue, modifier = Modifier.fillMaxWidth())
                    Bubble(if (phase > .71f) "✓  Готово" else "${(phase * 140).toInt()} %", true)
                }
                VipFeature.Tags -> {
                    Bubble(vipTags[step % vipTags.size], true)
                    Bubble(listOf("Встреча у реки", "Название проекта", "Врач в среду", "Отчёт до 18:00", "Новый альбом")[step % 5])
                }
                VipFeature.Wallpaper -> {
                    Bubble("Как тебе этот фон?")
                    Bubble("Очень нравится! 🤍", true)
                    DemoChoices(step, null, select)
                }
                VipFeature.Protect -> {
                    Bubble("Частная переписка")
                    Bubble(if (active) "🔒  Копирование\nнедоступно" else "Копировать\nПереслать\nСохранить")
                }
                VipFeature.Paid -> {
                    Bubble("Первое сообщение")
                    Bubble(if (active) "✓  Отправлено" else "Отправить за 10 ⭐", true)
                }
                VipFeature.Ads -> {
                    Bubble("Городские новости")
                    if (!active) Bubble("Реклама  •  Кофейня")
                    Bubble("Открытие выставки")
                }
                VipFeature.Assistant -> {
                    Bubble("Пришли мне отчёт")
                    Bubble(if (active) "Пришлите, пожалуйста,\nотчёт до вечера." else "✦  Деловой стиль", true)
                }
                VipFeature.Format -> {
                    Bubble(if (active) "ПЛАН НА МАЙ\n\nДень  │  Встреча\nПн      │  Дизайн\nВт       │  Проект" else "Заголовок   B   I\n+ Таблица\n+ Медиа")
                    Bubble(if (active) "Опубликовать" else "Оформить", true)
                }
                VipFeature.Boost -> {
                    Bubble("До нового уровня")
                    LinearProgressIndicator(progress = { (step + 1) / 6f }, color = blue)
                    Bubble("⚡  ${step + 1} из 6", true)
                }
                VipFeature.Emoji, VipFeature.Reactions, VipFeature.Effects -> {
                    Bubble(if (f == VipFeature.Effects) "С днём рождения!" else "Идём на концерт?")
                    if (f == VipFeature.Reactions) Bubble((0..step % 3).map { vipEffects[step - it] }.joinToString(" "), true)
                    else Box(Modifier.height(96.dp).fillMaxWidth()) { VipBurst(vipEffects[step], phase, false) }
                    DemoChoices(step, vipEffects, select)
                }
                VipFeature.Stories, VipFeature.Business, VipFeature.Limits, VipFeature.IconsStyle, VipFeature.Stickers -> Unit
            }
        }
        Row(Modifier.fillMaxWidth().background(Color.White).clickable {
            taskMask = -1
            next()
        }.padding(9.dp)) {
            Tiny("Следующий шаг  →", true, blue)
        }
    }
}

@Composable
private fun DemoChoices(step: Int, symbols: List<String>?, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Color.White, CircleShape).padding(3.dp),
        horizontalArrangement = Arrangement.SpaceEvenly) {
        vipColors.forEachIndexed { index, color ->
            Box(Modifier.size(23.dp).clip(CircleShape)
                .background(if (symbols == null) Color(color) else if (step == index) Color(0xFFE4D7FF) else Color.Transparent)
                .semantics { contentDescription = "Вариант ${index + 1}" }
                .clickable { select(index) }, contentAlignment = Alignment.Center) {
                if (symbols != null) Tiny(symbols[index])
                else if (index == step) Tiny("✓", true, Color.White)
            }
        }
    }
}

@Composable
private fun ColumnScope.Bubble(label: String, mine: Boolean = false, tap: (() -> Unit)? = null) {
    Box(Modifier.align(if (mine) Alignment.End else Alignment.Start)
        .then(if (tap == null) Modifier else Modifier.clickable(onClick = tap))
        .background(if (mine) Color(0xFFDFFFCA) else Color.White, RoundedCornerShape(10.dp)).padding(9.dp, 7.dp)) {
        Tiny(label)
    }
}

@Composable
private fun Tiny(text: String, bold: Boolean = false, color: Color = ink) {
    Text(text, fontSize = 11.sp, color = color, lineHeight = 14.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        maxLines = 6, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun VipBurst(symbol: String, phase: Float, big: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        repeat(12) { i ->
            Text(if (i % 3 == 0) symbol else "✦", fontSize = (if (big) 21 else 12).sp, color = Color.White,
                modifier = Modifier.graphicsLayer {
                    val angle = i * PI / 6 + .5 * phase
                    val r = (if (big) 128.dp else 50.dp).toPx() * phase
                    translationX = cos(angle).toFloat() * r
                    translationY = sin(angle).toFloat() * r
                    rotationZ = phase * 130f
                    alpha = sin(phase * PI).toFloat().coerceIn(0f, 1f)
                })
        }
        if (big && symbol in vipStickers) VipSticker(symbol, phase)
        else Text(symbol, fontSize = 34.sp, modifier = Modifier.graphicsLayer {
            scaleX = 1f + .2f * sin(phase * PI * 4).toFloat()
            scaleY = scaleX
            rotationZ = 10f * sin(phase * PI * 2).toFloat()
        })
    }
}
