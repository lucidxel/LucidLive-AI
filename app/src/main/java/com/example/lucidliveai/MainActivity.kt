package com.example.lucidliveai

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

// --- DREAMY / FRUTIGER AERO / LIQUID GLASS ПАЛИТРА ---
private object DreamyPalette {
    val SkyTop = Color(0xFFD8F3FF)
    val MintMid = Color(0xFFE7FFF8)
    val CloudBottom = Color(0xFFF7FCFF)

    val GlassSurface = Color(0xCCFFFFFF)
    val GlassSurfaceStrong = Color(0xE6FFFFFF)
    val GlassBorder = Color(0x99FFFFFF)

    val AquaPrimary = Color(0xFF0A84FF)
    val MintAccent = Color(0xFF12B89A)
    val DeepSkyText = Color(0xFF0B2545)
    val SoftSlateText = Color(0xFF47647A)

    val DarkTop = Color(0xFF081C2E)
    val DarkMid = Color(0xFF0D2B3E)
    val DarkBottom = Color(0xFF091724)
    val DarkGlass = Color(0x88142C40)
    val DarkGlassBorder = Color(0x447CE8FF)
}

// --- МОДЕЛИ ДАННЫХ (неизменяемые списки для мгновенного обновления Compose) ---
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val messages: List<ChatMessage> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

// --- ХРАНИЛИЩЕ ---
class LucidStorageManager(context: Context) {
    private val prefs = context.getSharedPreferences("lucidlive_ai_prefs", Context.MODE_PRIVATE)

    var botName: String
        get() = prefs.getString("bot_name", "LucidLive AI") ?: "LucidLive AI"
        set(value) = prefs.edit().putString("bot_name", value).apply()

    var isDarkTheme: Boolean
        get() = prefs.getBoolean("dark_theme", false)
        set(value) = prefs.edit().putBoolean("dark_theme", value).apply()

    fun saveSessions(sessions: List<ChatSession>) {
        val jsonArray = JSONArray()
        for (session in sessions) {
            val sObj = JSONObject()
            sObj.put("id", session.id)
            sObj.put("title", session.title)
            sObj.put("updatedAt", session.updatedAt)

            val mArray = JSONArray()
            for (msg in session.messages) {
                val mObj = JSONObject()
                mObj.put("id", msg.id)
                mObj.put("text", msg.text)
                mObj.put("isUser", msg.isUser)
                mObj.put("timestamp", msg.timestamp)
                mArray.put(mObj)
            }
            sObj.put("messages", mArray)
            jsonArray.put(sObj)
        }
        prefs.edit().putString("chat_sessions", jsonArray.toString()).apply()
    }

    fun loadSessions(): MutableList<ChatSession> {
        val raw = prefs.getString("chat_sessions", null) ?: return mutableListOf()
        val list = mutableListOf<ChatSession>()
        try {
            val jsonArray = JSONArray(raw)
            for (i in 0 until jsonArray.length()) {
                val sObj = jsonArray.getJSONObject(i)
                val messages = mutableListOf<ChatMessage>()
                val mArray = sObj.getJSONArray("messages")
                for (j in 0 until mArray.length()) {
                    val mObj = mArray.getJSONObject(j)
                    messages.add(
                        ChatMessage(
                            id = mObj.getString("id"),
                            text = mObj.getString("text"),
                            isUser = mObj.getBoolean("isUser"),
                            timestamp = mObj.getLong("timestamp")
                        )
                    )
                }
                list.add(
                    ChatSession(
                        id = sObj.getString("id"),
                        title = sObj.getString("title"),
                        messages = messages,
                        updatedAt = sObj.getLong("updatedAt")
                    )
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return list
    }
}

// --- ПРОСТОЙ ВСТРОЕННЫЙ ИИ LUCIDLIVE AI ---
object LucidLiveOfflineAI {
    fun generateReply(input: String, botName: String): String {
        val text = input.trim().lowercase(Locale.getDefault())

        val mathRegex = Regex("""(-?\d+(?:\.\d+)?)\s*([+\-*/xх:])\s*(-?\d+(?:\.\d+)?)""")
        val mathMatch = mathRegex.find(text)
        if (mathMatch != null) {
            val a = mathMatch.groupValues[1].toDoubleOrNull()
            val op = mathMatch.groupValues[2]
            val b = mathMatch.groupValues[3].toDoubleOrNull()
            if (a != null && b != null) {
                val res = when (op) {
                    "+" -> a + b
                    "-" -> a - b
                    "*", "x", "х" -> a * b
                    "/", ":" -> if (b != 0.0) a / b else return "На ноль делить нельзя!"
                    else -> null
                }
                if (res != null) {
                    val formatted = if (res % 1.0 == 0.0) res.toLong().toString() else String.format(Locale.US, "%.2f", res)
                    return "Результат: $formatted"
                }
            }
        }

        return when {
            listOf("привет", "здравствуй", "хай", "ку", "добрый день", "доброе утро").any { text.contains(it) } ->
                "Привет! Я $botName. Чем могу помочь? Могу подсказать время, решить простой пример или поболтать."

            listOf("как дела", "как ты", "что нового").any { text.contains(it) } ->
                "У меня всё отлично, плыву по облакам прямо на твоём смартфоне без интернета! А как твои дела?"

            listOf("кто ты", "как тебя зовут", "твое имя", "твоё имя").any { text.contains(it) } ->
                "Меня зовут $botName. Я локальный мини-бот. Моё имя можно изменить в настройках!"

            listOf("время", "который час", "сколько времени").any { text.contains(it) } -> {
                val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                "Сейчас ровно $time."
            }

            listOf("дата", "какое число", "день недели", "сегодня").any { text.contains(it) } -> {
                val date = SimpleDateFormat("dd MMMM yyyy, EEEE", Locale("ru")).format(Date())
                "Сегодня: $date."
            }

            listOf("шутк", "анекдот", "рассмеши").any { text.contains(it) } -> listOf(
                "Программист ставит на тумбочку два стакана: полный — если захочет пить, и пустой — если не захочет.",
                "— Алло, это техподдержка? У меня компьютер не работает!\n— А в розетку включен?\n— Не знаю, сейчас фонариком посвечу, у нас свет отключили.",
                "Искусственный интеллект не сравнится с естественной глупостью."
            ).random()

            listOf("погода").any { text.contains(it) } ->
                "Я работаю полностью офлайн, поэтому не могу заглянуть в интернет за прогнозом, но небо в моих мыслях чистое и мятное!"

            listOf("спасибо", "благодарю", "спс").any { text.contains(it) } ->
                "Всегда пожалуйста! Обращайся в любое время."

            listOf("пока", "до свидания", "спокойной ночи").any { text.contains(it) } ->
                "До встречи! Все наши сообщения сохранены в истории."

            listOf("помощь", "что ты умеешь", "функции").any { text.contains(it) } ->
                "Я умею:\n• Отвечать на приветствия и простые вопросы\n• Считать примеры (например: 25 * 4)\n• Подсказывать точное время и дату\n• Рассказывать шутки\n• Сохранять историю переписок"

            text.endsWith("?") -> listOf(
                "Интересный вопрос! Думаю, ответ зависит от ситуации.",
                "Хм, дай подумать... Скорее всего, да!",
                "Я ещё учусь и не знаю всего, но звучит любопытно."
            ).random()

            else -> listOf(
                "Понял тебя! Расскажи подробнее.",
                "Интересная мысль. Спроси меня о времени, попроси решить пример или рассказать шутку.",
                "Записал! Чем ещё я могу помочь?"
            ).random()
        }
    }
}

// --- ТОЧКА ВХОДА ---
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = LucidStorageManager(this)

        setContent {
            var isDarkTheme by remember { mutableStateOf(storage.isDarkTheme) }
            var botName by remember { mutableStateOf(storage.botName) }

            val colorScheme = if (isDarkTheme) {
                darkColorScheme(
                    primary = Color(0xFF4CC9F0),
                    onPrimary = Color(0xFF041A24),
                    secondaryContainer = Color(0xFF14364B),
                    onSecondaryContainer = Color(0xFFD8F7FF),
                    background = DreamyPalette.DarkTop,
                    surface = DreamyPalette.DarkGlass,
                    onSurface = Color(0xFFEAF9FF),
                    onSurfaceVariant = Color(0xFF9EC5D8)
                )
            } else {
                lightColorScheme(
                    primary = DreamyPalette.AquaPrimary,
                    onPrimary = Color.White,
                    secondaryContainer = Color(0xE6E4FFF8),
                    onSecondaryContainer = DreamyPalette.DeepSkyText,
                    background = DreamyPalette.SkyTop,
                    surface = DreamyPalette.GlassSurface,
                    onSurface = DreamyPalette.DeepSkyText,
                    onSurfaceVariant = DreamyPalette.SoftSlateText
                )
            }

            MaterialTheme(colorScheme = colorScheme) {
                LucidLiveMainScreen(
                    storage = storage,
                    botName = botName,
                    onBotNameChange = {
                        botName = it
                        storage.botName = it
                    },
                    isDarkTheme = isDarkTheme,
                    onThemeChange = {
                        isDarkTheme = it
                        storage.isDarkTheme = it
                    }
                )
            }
        }
    }
}

// --- DREAMY / AERO ФОН ---
@Composable
fun AeroDreamyBackground(
    isDarkTheme: Boolean,
    content: @Composable BoxScope.() -> Unit
) {
    val bgBrush = if (isDarkTheme) {
        Brush.verticalGradient(
            listOf(DreamyPalette.DarkTop, DreamyPalette.DarkMid, DreamyPalette.DarkBottom)
        )
    } else {
        Brush.verticalGradient(
            listOf(DreamyPalette.SkyTop, DreamyPalette.MintMid, DreamyPalette.CloudBottom)
        )
    }

    val topOrbColor = if (isDarkTheme) Color(0x3322D3EE) else Color(0x667CE8FF)
    val bottomOrbColor = if (isDarkTheme) Color(0x3334D399) else Color(0x667CF4CE)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
    ) {
        // Мягкие световые пятна в духе Aero / dreamy
        Box(
            modifier = Modifier
                .size(280.dp)
                .offset(x = (-60).dp, y = (-40).dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(topOrbColor, Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .size(320.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 80.dp, y = 70.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(bottomOrbColor, Color.Transparent)))
        )
        content()
    }
}

// --- СТЕКЛЯННЫЙ МОДИФИКАТОР (LIQUID GLASS) ---
@Composable
fun Modifier.liquidGlass(
    shape: RoundedCornerShape,
    isDarkTheme: Boolean,
    strong: Boolean = false
): Modifier {
    val fill = if (isDarkTheme) {
        DreamyPalette.DarkGlass
    } else if (strong) {
        DreamyPalette.GlassSurfaceStrong
    } else {
        DreamyPalette.GlassSurface
    }
    val border = if (isDarkTheme) DreamyPalette.DarkGlassBorder else DreamyPalette.GlassBorder

    return this
        .clip(shape)
        .background(fill)
        .border(width = 1.dp, color = border, shape = shape)
}

// --- ГЛАВНЫЙ ЭКРАН ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LucidLiveMainScreen(
    storage: LucidStorageManager,
    botName: String,
    onBotNameChange: (String) -> Unit,
    isDarkTheme: Boolean,
    onThemeChange: (Boolean) -> Unit
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val sessions = remember {
        mutableStateListOf<ChatSession>().apply {
            val saved = storage.loadSessions()
            if (saved.isEmpty()) {
                add(
                    ChatSession(
                        title = "Новый чат",
                        messages = listOf(
                            ChatMessage(text = "Привет! Я $botName. Напиши мне что-нибудь!", isUser = false)
                        )
                    )
                )
            } else {
                addAll(saved)
            }
        }
    }

    var currentSessionIndex by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }
    var isTyping by remember { mutableStateOf(false) }

    val safeIndex = currentSessionIndex.coerceIn(0, (sessions.size - 1).coerceAtLeast(0))
    val currentSession = sessions.getOrNull(safeIndex)
    val listState = rememberLazyListState()

    LaunchedEffect(currentSession?.messages?.size, isTyping, safeIndex) {
        val count = currentSession?.messages?.size ?: 0
        if (count > 0) {
            listState.animateScrollToItem(count - 1)
        }
    }

    if (showSettings) {
        LucidSettingsScreen(
            botName = botName,
            onBotNameChange = onBotNameChange,
            isDarkTheme = isDarkTheme,
            onThemeChange = onThemeChange,
            onClearAllHistory = {
                sessions.clear()
                sessions.add(
                    ChatSession(
                        title = "Новый чат",
                        messages = listOf(
                            ChatMessage(text = "История очищена. Привет!", isUser = false)
                        )
                    )
                )
                currentSessionIndex = 0
                storage.saveSessions(sessions)
            },
            onBack = { showSettings = false }
        )
        return
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        scrimColor = Color(0x330B2545),
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = if (isDarkTheme) Color(0xE60B2236) else Color(0xEBF4FCFF)
            ) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "История чатов",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = {
                        val newChat = ChatSession(
                            title = "Новый чат",
                            messages = listOf(
                                ChatMessage(text = "Привет! Я $botName. Задай свой вопрос.", isUser = false)
                            )
                        )
                        sessions.add(0, newChat)
                        currentSessionIndex = 0
                        storage.saveSessions(sessions)
                        scope.launch { drawerState.close() }
                    },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Новый чат")
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(sessions.size) { index ->
                        val session = sessions[index]
                        NavigationDrawerItem(
                            label = {
                                Text(
                                    text = session.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            selected = index == safeIndex,
                            onClick = {
                                currentSessionIndex = index
                                scope.launch { drawerState.close() }
                            },
                            shape = RoundedCornerShape(16.dp),
                            badge = {
                                if (sessions.size > 1) {
                                    IconButton(
                                        onClick = {
                                            sessions.removeAt(index)
                                            currentSessionIndex = currentSessionIndex.coerceAtMost(
                                                (sessions.size - 1).coerceAtLeast(0)
                                            )
                                            storage.saveSessions(sessions)
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Удалить",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Настройки") },
                    selected = false,
                    shape = RoundedCornerShape(16.dp),
                    onClick = {
                        scope.launch { drawerState.close() }
                        showSettings = true
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    ) {
        AeroDreamyBackground(isDarkTheme = isDarkTheme) {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .liquidGlass(RoundedCornerShape(24.dp), isDarkTheme, strong = true)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Default.Menu, contentDescription = "Меню")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = botName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isTyping) "печатает в облаке..." else "в сети · dreamy offline AI",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { showSettings = true }) {
                                Icon(Icons.Default.Settings, contentDescription = "Настройки")
                            }
                        }
                    }
                }
            ) { paddingValues ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                        .imePadding()
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        val messages = currentSession?.messages ?: emptyList()
                        items(messages, key = { it.id }) { msg ->
                            LucidMessageBubble(message = msg, isDarkTheme = isDarkTheme)
                        }
                    }

                    // Стеклянная панель ввода над клавиатурой
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .liquidGlass(RoundedCornerShape(28.dp), isDarkTheme, strong = true)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = {
                                Text(
                                    "Напишите сообщение...",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            modifier = Modifier.weight(1f),
                            maxLines = 3,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            )
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(DreamyPalette.AquaPrimary, DreamyPalette.MintAccent)
                                    )
                                )
                                .clickable {
                                    val trimmed = inputText.trim()
                                    val session = sessions.getOrNull(safeIndex)
                                    if (trimmed.isNotEmpty() && session != null && !isTyping) {
                                        inputText = ""
                                        val nextTitle = if (session.title == "Новый чат") {
                                            trimmed.take(25)
                                        } else {
                                            session.title
                                        }
                                        val userMsg = ChatMessage(text = trimmed, isUser = true)
                                        val sessionWithUser = session.copy(
                                            title = nextTitle,
                                            messages = session.messages + userMsg,
                                            updatedAt = System.currentTimeMillis()
                                        )
                                        sessions[safeIndex] = sessionWithUser
                                        storage.saveSessions(sessions)

                                        scope.launch {
                                            isTyping = true
                                            delay(350)
                                            val replyText = LucidLiveOfflineAI.generateReply(trimmed, botName)
                                            val botMsg = ChatMessage(text = replyText, isUser = false)
                                            val latest = sessions.getOrNull(safeIndex) ?: sessionWithUser
                                            sessions[safeIndex] = latest.copy(
                                                messages = latest.messages + botMsg,
                                                updatedAt = System.currentTimeMillis()
                                            )
                                            storage.saveSessions(sessions)
                                            isTyping = false
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Отправить",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LucidMessageBubble(message: ChatMessage, isDarkTheme: Boolean) {
    val timeStr = remember(message.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }

    val bubbleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (message.isUser) 20.dp else 6.dp,
        bottomEnd = if (message.isUser) 6.dp else 20.dp
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
    ) {
        if (message.isUser) {
            Column(
                modifier = Modifier
                    .widthIn(max = 290.dp)
                    .clip(bubbleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(DreamyPalette.AquaPrimary, DreamyPalette.MintAccent)
                        )
                    )
                    .border(1.dp, Color(0x88FFFFFF), bubbleShape)
                    .padding(horizontal = 15.dp, vertical = 10.dp)
            ) {
                Text(
                    text = message.text,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = timeStr,
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .widthIn(max = 290.dp)
                    .liquidGlass(bubbleShape, isDarkTheme, strong = false)
                    .padding(horizontal = 15.dp, vertical = 10.dp)
            ) {
                Text(
                    text = message.text,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = timeStr,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}

// --- ЭКРАН НАСТРОЕК ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LucidSettingsScreen(
    botName: String,
    onBotNameChange: (String) -> Unit,
    isDarkTheme: Boolean,
    onThemeChange: (Boolean) -> Unit,
    onClearAllHistory: () -> Unit,
    onBack: () -> Unit
) {
    var tempName by remember { mutableStateOf(botName) }
    var showClearedDialog by remember { mutableStateOf(false) }

    AeroDreamyBackground(isDarkTheme = isDarkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .liquidGlass(RoundedCornerShape(24.dp), isDarkTheme, strong = true)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Назад")
                        }
                        Text(
                            text = "Настройки LucidLive AI",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(RoundedCornerShape(22.dp), isDarkTheme, strong = true)
                        .padding(16.dp)
                ) {
                    Text("Имя чат-бота", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = tempName,
                        onValueChange = {
                            tempName = it
                            if (it.isNotBlank()) onBotNameChange(it.trim())
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(RoundedCornerShape(22.dp), isDarkTheme, strong = true)
                        .clickable { onThemeChange(!isDarkTheme) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Тёмная тема", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Ночной небесно-мятный режим",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = isDarkTheme, onCheckedChange = onThemeChange)
                }

                Button(
                    onClick = {
                        onClearAllHistory()
                        showClearedDialog = true
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Удалить всю историю чатов")
                }
            }
        }

        if (showClearedDialog) {
            AlertDialog(
                onDismissRequest = { showClearedDialog = false },
                confirmButton = {
                    TextButton(onClick = { showClearedDialog = false }) { Text("ОК") }
                },
                title = { Text("Готово") },
                text = { Text("Вся история переписок была успешно удалена.") }
            )
        }
    }
}
