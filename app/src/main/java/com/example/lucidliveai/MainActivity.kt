package com.example.lucidliveai

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

// --- МОДЕЛИ ДАННЫХ ---
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    var title: String,
    val messages: MutableList<ChatMessage> = mutableListOf(),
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
                "У меня всё отлично, работаю прямо на твоём смартфоне без интернета! А как твои дела?"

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
                "Я работаю полностью офлайн, поэтому не могу заглянуть в интернет за прогнозом, но надеюсь, за окном солнечно!"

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

            MaterialTheme(
                colorScheme = if (isDarkTheme) darkColorScheme() else lightColorScheme()
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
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
                        messages = mutableListOf(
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

    val currentSession = sessions.getOrNull(currentSessionIndex)
    val listState = rememberLazyListState()

    LaunchedEffect(currentSession?.messages?.size, isTyping) {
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
                        messages = mutableListOf(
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
        drawerContent = {
            ModalDrawerSheet {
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
                            messages = mutableListOf(
                                ChatMessage(text = "Привет! Я $botName. Задай свой вопрос.", isUser = false)
                            )
                        )
                        sessions.add(0, newChat)
                        currentSessionIndex = 0
                        storage.saveSessions(sessions)
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Новый чат")
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider()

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
                            selected = index == currentSessionIndex,
                            onClick = {
                                currentSessionIndex = index
                                scope.launch { drawerState.close() }
                            },
                            badge = {
                                if (sessions.size > 1) {
                                    IconButton(
                                        onClick = {
                                            sessions.removeAt(index)
                                            if (currentSessionIndex >= sessions.size) {
                                                currentSessionIndex = sessions.size - 1
                                            }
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
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                        )
                    }
                }

                HorizontalDivider()
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Настройки") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        showSettings = true
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(botName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (isTyping) "печатает..." else "в сети (офлайн ИИ)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Меню")
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Настройки")
                        }
                    }
                )
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    val messages = currentSession?.messages ?: emptyList()
                    items(messages, key = { it.id }) { msg ->
                        LucidMessageBubble(message = msg)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("Напишите сообщение...") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(24.dp),
                        maxLines = 3
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = {
                            val trimmed = inputText.trim()
                            if (trimmed.isNotEmpty() && currentSession != null && !isTyping) {
                                inputText = ""
                                if (currentSession.title == "Новый чат") {
                                    currentSession.title = trimmed.take(25)
                                }
                                currentSession.messages.add(ChatMessage(text = trimmed, isUser = true))
                                storage.saveSessions(sessions)

                                scope.launch {
                                    isTyping = true
                                    delay(450)
                                    val reply = LucidLiveOfflineAI.generateReply(trimmed, botName)
                                    currentSession.messages.add(ChatMessage(text = reply, isUser = false))
                                    val updated = currentSession.copy(messages = currentSession.messages.toMutableList())
                                    sessions[currentSessionIndex] = updated
                                    storage.saveSessions(sessions)
                                    isTyping = false
                                }
                            }
                        },
                        modifier = Modifier.size(50.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Отправить")
                    }
                }
            }
        }
    }
}

@Composable
fun LucidMessageBubble(message: ChatMessage) {
    val timeStr = remember(message.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (message.isUser) 16.dp else 4.dp,
                        bottomEnd = if (message.isUser) 4.dp else 16.dp
                    )
                )
                .background(
                    if (message.isUser) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.secondaryContainer
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                text = message.text,
                color = if (message.isUser) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = timeStr,
                color = (if (message.isUser) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSecondaryContainer).copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.End)
            )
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Настройки LucidLive AI") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Назад")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column {
                Text("Имя чат-бота", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tempName,
                    onValueChange = {
                        tempName = it
                        if (it.isNotBlank()) onBotNameChange(it.trim())
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onThemeChange(!isDarkTheme) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Тёмная тема", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Переключить оформление LucidLive AI",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = isDarkTheme, onCheckedChange = onThemeChange)
            }

            HorizontalDivider()

            Button(
                onClick = {
                    onClearAllHistory()
                    showClearedDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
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
