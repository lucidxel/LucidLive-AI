package com.example.lucidliveai

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// ════════════════════════════════════════════════════════════════════
//  PALETTE — dreamy: голубой / белый / мятный
// ════════════════════════════════════════════════════════════════════

private object Pal {
    val Sky = Color(0xFF4DAEFF)
    val Mint = Color(0xFF3FDCBC)
    val Ice = Color(0xFFCDEBFF)
    val Lav = Color(0xFFC3CCFF)

    val UserBubble = Color(0xFF3E9DF4)

    val LightText = Color(0xFF10304A)
    val LightSub = Color(0xFF6B8AA3)
    val DarkText = Color(0xFFEAF6FF)
    val DarkSub = Color(0xFF93B8D0)

    val LightBg = listOf(Color(0xFFFBFDFF), Color(0xFFF0F7FF), Color(0xFFEBFBF6))
    val DarkBg = listOf(Color(0xFF081521), Color(0xFF0A1D2B), Color(0xFF08181F))

    const val DefaultTitle = "Новый чат"
}

private val BubbleShape = RoundedCornerShape(20.dp)

// ════════════════════════════════════════════════════════════════════
//  UI — dreamy liquid glass
// ════════════════════════════════════════════════════════════════════

/** Жидкое стекло. При fx = false — простая плотная панель без прозрачности (для слабых телефонов). */
private fun Modifier.glass(shape: Shape, dark: Boolean, fx: Boolean): Modifier {
    if (!fx) {
        return this.clip(shape)
            .background(if (dark) Color(0xFF14293A) else Color.White)
            .border(0.75.dp, if (dark) Color(0x33FFFFFF) else Color(0x220D2236), shape)
    }
    val fill = if (dark) listOf(Color(0x3DFFFFFF), Color(0x14BFE9FF)) else listOf(Color(0xCCFFFFFF), Color(0x80E6F5FF))
    val edge = if (dark) listOf(Color(0x80FFFFFF), Color(0x1AFFFFFF), Color(0x5C6FFFE0)) else listOf(Color(0xFFFFFFFF), Color(0x99BFE6FF), Color(0xCC9FF0DB))
    val sheen = if (dark) 0.10f else 0.50f
    return this.clip(shape)
        .background(Brush.verticalGradient(fill))
        .drawBehind {
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = sheen), Color.Transparent), endY = size.height * 0.55f))
        }
        .border(1.dp, Brush.linearGradient(edge), shape)
}

/** Мягкое «пятно» света эллиптической формы. */
private fun DrawScope.softBlob(c: Color, cx: Float, cy: Float, rx: Float, ry: Float, alpha: Float) {
    withTransform({ translate(cx, cy); scale(1f, ry / rx, Offset.Zero) }) {
        drawCircle(
            Brush.radialGradient(listOf(c.copy(alpha = alpha), Color.Transparent), center = Offset.Zero, radius = rx),
            radius = rx, center = Offset.Zero
        )
    }
}

/**
 * Переливающийся mesh-градиент без границ: цветные пятна плавно проявляются из фона
 * и затухают к краям (рисуются за пределами пузыря, без clip).
 */
private fun DrawScope.drawGlow(phase: Float, dark: Boolean, strength: Float) {
    if (strength <= 0.01f) return
    val w = size.width
    val h = size.height
    val tau = (2 * Math.PI).toFloat()
    val a = (if (dark) 0.34f else 0.55f) * strength
    val rx = w * 0.62f + 28.dp.toPx()
    val ry = h * 0.75f + 24.dp.toPx()
    fun blob(c: Color, bx: Float, by: Float, k: Float, sp: Int) {
        val cx = w * (bx + 0.28f * sin(phase * tau * sp + k))
        val cy = h * (by + 0.30f * cos(phase * tau * sp + k * 1.3f))
        softBlob(c, cx, cy, rx, ry, a)
    }
    blob(Pal.Sky, 0.15f, 0.30f, 0f, 2)
    blob(Pal.Mint, 0.85f, 0.35f, 2f, 3)
    blob(Pal.Lav, 0.50f, 0.85f, 4f, 2)
    blob(if (dark) Pal.Ice else Pal.Sky, 0.65f, 0.15f, 1f, 3)
}

@Composable
private fun DreamBackground(dark: Boolean, fx: Boolean) {
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.verticalGradient(if (dark) Pal.DarkBg else Pal.LightBg))
            if (fx) {
                val w = size.width
                val h = size.height
                softBlob(Pal.Sky, w * 0.05f, h * 0.02f, w * 1.0f, w * 1.0f, if (dark) 0.20f else 0.28f)
                softBlob(Pal.Mint, w * 0.98f, h * 0.98f, w * 1.0f, w * 1.0f, if (dark) 0.16f else 0.22f)
            }
        }
    )
}

@Composable
private fun TypingDots(color: Color, fx: Boolean) {
    val t = rememberInfiniteTransition(label = "dots")
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp)) {
        repeat(3) { i ->
            val a: State<Float> = if (fx) t.animateFloat(
                initialValue = 0.25f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse, initialStartOffset = StartOffset(i * 160)),
                label = "d$i"
            ) else remember { mutableStateOf(0.7f) }
            Box(
                Modifier.size(7.dp)
                    .graphicsLayer { alpha = a.value; scaleX = 0.7f + 0.3f * a.value; scaleY = 0.7f + 0.3f * a.value }
                    .background(color, CircleShape)
            )
        }
    }
}

@Composable
private fun SendButton(enabled: Boolean, fx: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && fx) 0.9f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "press")
    val btnAlpha by animateFloatAsState(if (enabled) 1f else 0.45f, tween(180), label = "a")
    val shift: State<Float> = if (fx) rememberInfiniteTransition(label = "send")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "shift")
    else remember { mutableStateOf(0f) }

    Box(
        modifier = Modifier
            .size(width = 80.dp, height = 36.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = btnAlpha }
            .clip(RoundedCornerShape(50))
            .drawBehind {
                val w = size.width
                val s = shift.value * w * 2f
                drawRect(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF3AA0F5), Color(0xFF2FD3B2), Color(0xFF8CC8FF), Color(0xFF3AA0F5)),
                        startX = s, endX = s + w * 2f, tileMode = TileMode.Repeated
                    )
                )
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), Color.Transparent), endY = size.height * 0.6f))
            }
            .border(0.75.dp, Color(0x99FFFFFF), RoundedCornerShape(50))
            .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Rounded.ArrowUpward, "Отправить", tint = Color.White, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun GlassIconButton(icon: ImageVector, desc: String, dark: Boolean, fx: Boolean, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).glass(CircleShape, dark, fx).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun StatusDot(active: Boolean, fx: Boolean) {
    val a: State<Float> = if (fx && active) rememberInfiniteTransition(label = "dot")
        .animateFloat(0.35f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "pulse")
    else remember { mutableStateOf(1f) }
    Box(Modifier.size(8.dp).graphicsLayer { alpha = a.value }.background(if (active) Pal.Sky else Pal.Mint, CircleShape))
}

@Composable
private fun TitlePill(title: String, typing: Boolean, dark: Boolean, fx: Boolean, fg: Color, sub: Color) {
    Row(
        Modifier.glass(RoundedCornerShape(50), dark, fx).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatusDot(typing, fx)
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
        if (fx) Crossfade(typing, animationSpec = tween(250), label = "status") { t ->
            Text(if (t) "печатает…" else "offline", style = MaterialTheme.typography.labelSmall, color = sub)
        } else Text(if (typing) "печатает…" else "offline", style = MaterialTheme.typography.labelSmall, color = sub)
    }
}

@Composable
private fun GlassChip(text: String, dark: Boolean, fx: Boolean, fg: Color, onClick: () -> Unit) {
    Text(
        text, color = fg, style = MaterialTheme.typography.labelMedium, maxLines = 1,
        modifier = Modifier.glass(RoundedCornerShape(50), dark, fx).clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 7.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    m: ChatMessage, dark: Boolean, fx: Boolean, fg: Color, sub: Color, time: String,
    phase: State<Float>, onCopy: () -> Unit
) {
    val fresh = fx && System.currentTimeMillis() - m.timestamp < 1500
    val appear = remember { Animatable(if (fresh) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (appear.value < 1f) {
            if (m.isUser) appear.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 420f))
            else appear.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = appear.value
                alpha = p.coerceIn(0f, 1f)
                if (m.isUser) {
                    transformOrigin = TransformOrigin(1f, 1f)
                    translationY = (1f - p) * 56f
                    scaleX = 0.82f + 0.18f * p
                    scaleY = 0.82f + 0.18f * p
                } else {
                    translationY = (1f - p) * 18f
                }
            },
        horizontalArrangement = if (m.isUser) Arrangement.End else Arrangement.Start
    ) {
        if (m.isUser) {
            Column(
                Modifier.widthIn(max = 300.dp).clip(BubbleShape).background(Pal.UserBubble)
                    .combinedClickable(onClick = {}, onLongClick = onCopy)
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Text(m.text, color = Color.White, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp))
                Text(time, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.End).padding(top = 2.dp))
            }
        } else {
            val base = Modifier.widthIn(max = 320.dp)
            val styled = if (fx) base.drawBehind { drawGlow(phase.value, dark, appear.value) }
            else base.clip(BubbleShape).background(if (dark) Color(0xFF16303F) else Color(0xFFE3F3FF))
            Column(styled.combinedClickable(onClick = {}, onLongClick = onCopy).padding(horizontal = 18.dp, vertical = 12.dp)) {
                Text(m.text, color = fg, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp))
                Text(time, color = sub, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.End).padding(top = 2.dp))
            }
        }
    }
}

// ════════════════════════════════════════════════════════════════════
//  ACTIVITY
// ════════════════════════════════════════════════════════════════════

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = LucidStorage(this)

        setContent {
            var isDark by remember { mutableStateOf(storage.isDark) }
            var fx by remember { mutableStateOf(storage.fxEnabled) }

            DisposableEffect(isDark) {
                val clear = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(clear, clear, detectDarkMode = { _ -> isDark }),
                    navigationBarStyle = SystemBarStyle.auto(clear, clear, detectDarkMode = { _ -> isDark })
                )
                onDispose { }
            }

            val scheme = if (isDark) {
                darkColorScheme(
                    primary = Pal.Sky, onPrimary = Color.White, background = Color(0xFF081521),
                    surface = Color(0xFF12273B), onSurface = Pal.DarkText, onSurfaceVariant = Pal.DarkSub
                )
            } else {
                lightColorScheme(
                    primary = Pal.Sky, onPrimary = Color.White, background = Color(0xFFF0F7FF),
                    surface = Color.White, onSurface = Pal.LightText, onSurfaceVariant = Pal.LightSub
                )
            }

            MaterialTheme(colorScheme = scheme) {
                LucidApp(
                    storage = storage,
                    isDark = isDark,
                    onThemeChange = { isDark = it; storage.isDark = it },
                    fx = fx,
                    onFxChange = { fx = it; storage.fxEnabled = it }
                )
            }
        }
    }
}

private fun newSession(greeting: String) =
    ChatSession(title = Pal.DefaultTitle, messages = listOf(ChatMessage(text = greeting, isUser = false)))

@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun LucidApp(
    storage: LucidStorage,
    isDark: Boolean,
    onThemeChange: (Boolean) -> Unit,
    fx: Boolean,
    onFxChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val clipboard = LocalClipboardManager.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val name = LucidBrain.NAME

    val fg = if (isDark) Pal.DarkText else Pal.LightText
    val sub = if (isDark) Pal.DarkSub else Pal.LightSub

    // общая фаза mesh-анимации (быстрый перелив); в лёгком режиме — статична
    val phase: State<Float> = if (fx) rememberInfiniteTransition(label = "mesh")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "phase")
    else remember { mutableStateOf(0f) }

    val sessions = remember {
        mutableStateListOf<ChatSession>().apply {
            addAll(storage.loadSessions().ifEmpty { listOf(newSession("Привет! Я $name. Можем поболтать, поискать ответы или что-нибудь посчитать. Напиши «помощь», чтобы увидеть всё, что я умею.")) })
        }
    }
    var currentId by remember { mutableStateOf(sessions.first().id) }
    var inSettings by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var typing by remember { mutableStateOf(false) }
    var userName by remember { mutableStateOf(storage.userName) }
    var chips by remember { mutableStateOf(LucidBrain.defaultChips()) }
    var bottomH by remember { mutableStateOf(120.dp) }
    val ctxs = remember { HashMap<String, LucidBrain.Ctx>() }

    val current = sessions.firstOrNull { it.id == currentId } ?: sessions.first()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val imeBottom = WindowInsets.ime.getBottom(density)

    LaunchedEffect(Unit) {
        snapshotFlow { sessions.toList() }.debounce(500).collect { list ->
            withContext(Dispatchers.IO) { storage.saveSessions(list) }
        }
    }

    LaunchedEffect(current.messages.size, typing, current.id, imeBottom > 0) {
        val n = current.messages.size + if (typing) 1 else 0
        if (n > 0) { if (fx) listState.animateScrollToItem(n - 1) else listState.scrollToItem(n - 1) }
    }

    BackHandler(enabled = inSettings) { inSettings = false }
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }

    fun append(id: String, msg: ChatMessage) {
        val i = sessions.indexOfFirst { it.id == id }
        if (i < 0) return
        val s = sessions[i]
        val title = if (s.title == Pal.DefaultTitle && msg.isUser) msg.text.take(28) else s.title
        sessions[i] = s.copy(title = title, messages = (s.messages + msg).takeLast(300), updatedAt = System.currentTimeMillis())
    }

    fun send(q: String) {
        val text = q.trim()
        if (text.isEmpty() || typing) return
        val id = current.id
        input = ""
        append(id, ChatMessage(text = text, isUser = true))
        scope.launch {
            typing = true
            val r = withContext(Dispatchers.Default) { LucidBrain.reply(text, userName, ctxs[id] ?: LucidBrain.Ctx()) }
            delay(if (fx) (350L + r.text.length * 5L).coerceAtMost(1100L) else 120L)
            r.newName?.let { userName = it; storage.userName = it }
            ctxs[id] = r.ctx ?: LucidBrain.Ctx()
            chips = r.chips.ifEmpty { LucidBrain.defaultChips() }
            append(id, ChatMessage(text = r.text, isUser = false))
            typing = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        DreamBackground(isDark, fx)

        ModalNavigationDrawer(
            drawerState = drawerState,
            scrimColor = Color(0x33081A2B),
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = if (isDark) Color(0xF00B1F30) else Color(0xF5F2FAFF),
                    drawerContentColor = fg,
                    drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)
                ) {
                    Spacer(Modifier.height(14.dp))
                    Text("История чатов", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = fg, modifier = Modifier.padding(horizontal = 20.dp))
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val s = newSession("Новый чат с $name.")
                            sessions.add(0, s)
                            currentId = s.id
                            scope.launch { drawerState.close() }
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    ) {
                        Icon(Icons.Rounded.AddComment, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Новый чат")
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = fg.copy(alpha = 0.12f))

                    LazyColumn(Modifier.weight(1f)) {
                        items(sessions, key = { it.id }) { s ->
                            NavigationDrawerItem(
                                label = { Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = fg) },
                                selected = s.id == current.id,
                                onClick = { currentId = s.id; scope.launch { drawerState.close() } },
                                shape = RoundedCornerShape(16.dp),
                                colors = NavigationDrawerItemDefaults.colors(
                                    selectedContainerColor = Pal.Sky.copy(alpha = 0.20f),
                                    unselectedContainerColor = Color.Transparent
                                ),
                                badge = {
                                    if (sessions.size > 1) IconButton(
                                        onClick = {
                                            val wasCurrent = s.id == currentId
                                            sessions.remove(s)
                                            ctxs.remove(s.id)
                                            if (wasCurrent) currentId = sessions.first().id
                                        },
                                        modifier = Modifier.size(26.dp)
                                    ) { Icon(Icons.Rounded.DeleteOutline, "Удалить", tint = sub, modifier = Modifier.size(18.dp)) }
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = fg.copy(alpha = 0.12f))
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Rounded.Tune, null, tint = fg, modifier = Modifier.size(20.dp)) },
                        label = { Text("Настройки", color = fg) },
                        selected = false,
                        shape = RoundedCornerShape(16.dp),
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
                        onClick = { scope.launch { drawerState.close() }; inSettings = true },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    Spacer(Modifier.navigationBarsPadding())
                }
            }
        ) {
            Box(Modifier.fillMaxSize().imePadding()) {

                // сообщения скроллятся под плавающими панелями
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topInset + 68.dp, bottom = bottomH + 8.dp)
                ) {
                    items(current.messages, key = { it.id }) { m ->
                        MessageBubble(
                            m = m, dark = isDark, fx = fx, fg = fg, sub = sub,
                            time = remember(m.timestamp) { timeFmt.format(Date(m.timestamp)) },
                            phase = phase,
                            onCopy = {
                                clipboard.setText(AnnotatedString(m.text))
                                Toast.makeText(context, "Скопировано", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    if (typing) item(key = "typing") {
                        Row(Modifier.fillMaxWidth()) {
                            val box = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                            Box(
                                (if (fx) Modifier.drawBehind { drawGlow(phase.value, isDark, 1f) }
                                else Modifier.clip(BubbleShape).background(if (isDark) Color(0xFF16303F) else Color(0xFFE3F3FF))).then(box)
                            ) { TypingDots(sub, fx) }
                        }
                    }
                }

                // плавающая верхняя панель
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIconButton(Icons.Rounded.MenuOpen, "Меню", isDark, fx, fg) { scope.launch { drawerState.open() } }
                    TitlePill(name, typing, isDark, fx, fg, sub)
                    GlassIconButton(Icons.Rounded.Tune, "Настройки", isDark, fx, fg) { inSettings = true }
                }

                // плавающая нижняя панель
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                        .onSizeChanged { bottomH = with(density) { it.height.toDp() } }
                        .padding(bottom = 8.dp)
                ) {
                    if (fx) Crossfade(chips, animationSpec = tween(280), label = "chips") { c ->
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        ) { items(c) { t -> GlassChip(t, isDark, fx, fg) { send(t) } } }
                    } else LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) { items(chips) { t -> GlassChip(t, isDark, fx, fg) { send(t) } } }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .glass(RoundedCornerShape(50), isDark, fx)
                            .padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicTextField(
                            value = input,
                            onValueChange = { input = it },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = fg, lineHeight = 18.sp),
                            cursorBrush = SolidColor(Pal.Mint),
                            maxLines = 3,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { send(input) }),
                            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                            decorationBox = { innerField ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (input.isEmpty()) Text("Напиши что-нибудь…", style = MaterialTheme.typography.bodyMedium, color = sub)
                                    innerField()
                                }
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        SendButton(enabled = input.isNotBlank() && !typing, fx = fx) { send(input) }
                    }
                }
            }
        }

        // настройки поверх чата (плавный выезд)
        AnimatedVisibility(
            visible = inSettings,
            enter = if (fx) fadeIn(tween(220)) + slideInHorizontally(tween(280)) { it / 5 } else EnterTransition.None,
            exit = if (fx) fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { it / 5 } else ExitTransition.None
        ) {
            Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}) {
                DreamBackground(isDark, fx)
                SettingsView(
                    userName = userName,
                    onUserNameChange = { userName = it.ifBlank { null }; storage.userName = it.ifBlank { null } },
                    isDark = isDark, onThemeChange = onThemeChange,
                    fx = fx, onFxChange = onFxChange,
                    onClear = {
                        sessions.clear()
                        val s = newSession("История очищена.")
                        sessions.add(s)
                        currentId = s.id
                        ctxs.clear()
                    },
                    onBack = { inSettings = false }
                )
            }
        }
    }
}

@Composable
private fun glassFieldColors(fg: Color, sub: Color): TextFieldColors = TextFieldDefaults.colors(
    focusedTextColor = fg, unfocusedTextColor = fg,
    focusedPlaceholderColor = sub, unfocusedPlaceholderColor = sub,
    cursorColor = Pal.Mint,
    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
)

@Composable
private fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, dark: Boolean, fx: Boolean, fg: Color, sub: Color, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp), dark, fx)
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = fg)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = sub)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingsView(
    userName: String?,
    onUserNameChange: (String) -> Unit,
    isDark: Boolean,
    onThemeChange: (Boolean) -> Unit,
    fx: Boolean,
    onFxChange: (Boolean) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    var tempUser by remember { mutableStateOf(userName ?: "") }
    var confirm by remember { mutableStateOf(false) }
    val fg = if (isDark) Pal.DarkText else Pal.LightText
    val sub = if (isDark) Pal.DarkSub else Pal.LightSub

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", isDark, fx, fg, onBack)
            Row(Modifier.glass(RoundedCornerShape(50), isDark, fx).padding(horizontal = 18.dp, vertical = 10.dp)) {
                Text("Настройки", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = fg)
            }
        }
        Column(
            Modifier.fillMaxSize().padding(14.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp), isDark, fx).padding(16.dp)) {
                Text("Как к тебе обращаться", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = fg)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tempUser,
                    onValueChange = { tempUser = it; onUserNameChange(it.trim()) },
                    singleLine = true, shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("Имя", color = sub) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = fg),
                    modifier = Modifier.fillMaxWidth(), colors = glassFieldColors(fg, sub)
                )
            }
            SettingSwitchRow(
                "Прозрачность и анимации", "Отключи на слабом телефоне: интерфейс станет плотным, без переливов и анимаций — работает быстрее",
                fx, isDark, fx, fg, sub, onFxChange
            )
            SettingSwitchRow("Тёмная тема", "Тёмный фон и стекло", isDark, isDark, fx, fg, sub, onThemeChange)
            Button(
                onClick = { confirm = true },
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Icon(Icons.Rounded.DeleteSweep, null, Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text("Удалить всю историю чатов")
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = if (isDark) Color(0xFF102538) else Color(0xFFF5FBFF),
            titleContentColor = fg, textContentColor = fg,
            title = { Text("Удалить историю?") },
            text = { Text("Все чаты будут удалены без возможности восстановления.") },
            confirmButton = { TextButton(onClick = { onClear(); confirm = false }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } }
        )
    }
}
