package com.example.lucidliveai

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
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
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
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
import kotlin.math.floor
import kotlin.math.pow

// ════════════════════════════════════════════════════════════════════
//  PALETTE
// ════════════════════════════════════════════════════════════════════

private object Pal {
    val Sky = Color(0xFF2898FF)
    val Mint = Color(0xFF14C9A4)
    val Iris = Color(0xFF6A8CFF)
    val Rose = Color(0xFFFF8FB8)

    val LightText = Color(0xFF0D2236)
    val LightSub = Color(0xFF4D6B82)
    val DarkText = Color(0xFFF0F8FF)
    val DarkSub = Color(0xFF9EC0D8)

    val LightBase = listOf(Color(0xFFDDF1FF), Color(0xFFE6FBF5), Color(0xFFF4F7FF))
    val DarkBase = listOf(Color(0xFF050F1A), Color(0xFF0A1C2E), Color(0xFF060D18))

    const val DefaultTitle = "Новый чат"
}

// ════════════════════════════════════════════════════════════════════
//  MODELS + STORAGE
// ════════════════════════════════════════════════════════════════════

@Immutable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

@Immutable
data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val messages: List<ChatMessage> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

class LucidStorage(context: Context) {
    private val prefs = context.getSharedPreferences("lucidlive_ai_prefs", Context.MODE_PRIVATE)

    var botName: String
        get() = prefs.getString("bot_name", "LucidLive AI") ?: "LucidLive AI"
        set(value) = prefs.edit().putString("bot_name", value).apply()

    var userName: String?
        get() = prefs.getString("user_name", null)
        set(value) = prefs.edit().putString("user_name", value).apply()

    var isDark: Boolean
        get() = prefs.getBoolean("dark_theme", false)
        set(value) = prefs.edit().putBoolean("dark_theme", value).apply()

    fun saveSessions(sessions: List<ChatSession>) {
        val arr = JSONArray()
        for (s in sessions) {
            val mArr = JSONArray()
            for (m in s.messages.takeLast(200)) {
                mArr.put(
                    JSONObject()
                        .put("id", m.id).put("text", m.text)
                        .put("isUser", m.isUser).put("timestamp", m.timestamp)
                )
            }
            arr.put(
                JSONObject().put("id", s.id).put("title", s.title)
                    .put("updatedAt", s.updatedAt).put("messages", mArr)
            )
        }
        prefs.edit().putString("chat_sessions", arr.toString()).apply()
    }

    fun loadSessions(): List<ChatSession> {
        val raw = prefs.getString("chat_sessions", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val ma = o.getJSONArray("messages")
                ChatSession(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    updatedAt = o.getLong("updatedAt"),
                    messages = List(ma.length()) { j ->
                        val m = ma.getJSONObject(j)
                        ChatMessage(m.getString("id"), m.getString("text"), m.getBoolean("isUser"), m.getLong("timestamp"))
                    }
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

// ════════════════════════════════════════════════════════════════════
//  BRAIN — офлайн-ядро: нормализация, нечёткий поиск, контекст, математика,
//  конвертер единиц, случайные команды, память имени
// ════════════════════════════════════════════════════════════════════

object LucidBrain {

    @Immutable
    data class Reply(
        val text: String,
        val topic: String? = null,
        val chips: List<String> = emptyList(),
        val newName: String? = null
    )

    private enum class Kind { COUNTRY, PERSON, FACT }

    private class Entity(
        val title: String,
        val kind: Kind,
        keys: List<String>,
        val body: String,
        val facets: Map<String, String> = emptyMap(),
        val cityNames: Map<String, String> = emptyMap(),
        val capital: String = ""
    ) {
        val keys: List<String> = keys.map { norm(it) }.distinct()
    }

    private class Hit(val e: Entity, val key: String, val score: Int)

    // ───────── нормализация
    private val NON_WORD = Regex("[^\\p{L}\\p{N}\\-]+")

    private fun norm(s: String) = s.lowercase(Locale.ROOT).replace('ё', 'е')

    private fun tokenize(n: String): List<String> =
        n.replace(NON_WORD, " ").split(' ').map { it.trim('-') }.filter { it.isNotEmpty() }

    private fun lev(a: String, b: String): Int {
        if (a == b) return 0
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val c = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + c)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    // ───────── база знаний
    private fun country(
        name: String, capital: String, cities: List<String>,
        currency: String, lang: String, region: String, vararg extra: String
    ): Entity {
        val allCities = (listOf(capital) + cities).distinct()
        return Entity(
            title = name,
            kind = Kind.COUNTRY,
            keys = listOf(name) + extra + allCities,
            body = "$name\nСтолица: $capital\nКрупные города: ${cities.joinToString(", ")}\nВалюта: $currency\nЯзык: $lang\nРегион: $region",
            facets = mapOf(
                "столица" to "Столица страны $name — $capital.",
                "города" to "Крупные города ($name): ${cities.joinToString(", ")}.",
                "валюта" to "Валюта ($name): $currency.",
                "язык" to "Язык ($name): $lang.",
                "регион" to "$name — $region."
            ),
            cityNames = allCities.associateBy { norm(it) },
            capital = capital
        )
    }

    private fun person(name: String, bio: String, vararg keys: String) =
        Entity(name, Kind.PERSON, listOf(name) + keys, "$name — $bio")

    private fun fact(title: String, info: String, vararg keys: String) =
        Entity(title, Kind.FACT, listOf(title) + keys, info)

    private val entities: List<Entity> by lazy {
        listOf(
            country("Азербайджан", "Баку", listOf("Гянджа", "Сумгаит", "Ленкорань", "Шеки", "Мингечевир"), "азербайджанский манат", "азербайджанский", "Кавказ, Евразия"),
            country("Россия", "Москва", listOf("Санкт-Петербург", "Новосибирск", "Екатеринбург", "Казань", "Нижний Новгород", "Сочи", "Владивосток"), "рубль", "русский", "Восточная Европа и Северная Азия", "рф", "питер"),
            country("Китай", "Пекин", listOf("Шанхай", "Гуанчжоу", "Шэньчжэнь", "Чэнду", "Сиань", "Ханчжоу", "Гонконг"), "юань (женьминьби)", "китайский (путунхуа)", "Восточная Азия", "кнр"),
            country("США", "Вашингтон", listOf("Нью-Йорк", "Лос-Анджелес", "Чикаго", "Сан-Франциско", "Майами", "Сиэтл"), "доллар США", "английский (де-факто)", "Северная Америка", "америка", "штаты"),
            country("Япония", "Токио", listOf("Осака", "Киото", "Иокогама", "Саппоро", "Нагоя"), "иена", "японский", "Восточная Азия"),
            country("Германия", "Берлин", listOf("Мюнхен", "Гамбург", "Франкфурт", "Кёльн", "Штутгарт"), "евро", "немецкий", "Центральная Европа"),
            country("Франция", "Париж", listOf("Марсель", "Лион", "Тулуза", "Ницца"), "евро", "французский", "Западная Европа"),
            country("Великобритания", "Лондон", listOf("Манчестер", "Бирмингем", "Ливерпуль", "Эдинбург"), "фунт стерлингов", "английский", "Западная Европа", "англия"),
            country("Италия", "Рим", listOf("Милан", "Неаполь", "Турин", "Флоренция", "Венеция"), "евро", "итальянский", "Южная Европа"),
            country("Испания", "Мадрид", listOf("Барселона", "Валенсия", "Севилья", "Малага"), "евро", "испанский", "Южная Европа"),
            country("Турция", "Анкара", listOf("Стамбул", "Измир", "Анталья", "Бурса"), "турецкая лира", "турецкий", "Западная Азия и Юго-Восточная Европа"),
            country("Южная Корея", "Сеул", listOf("Пусан", "Инчхон", "Тэгу", "Кванджу"), "вона", "корейский", "Восточная Азия", "корея"),
            country("Индия", "Нью-Дели", listOf("Мумбаи", "Бангалор", "Ченнаи", "Калькутта"), "индийская рупия", "хинди и английский (плюс множество региональных)", "Южная Азия", "дели"),
            country("Канада", "Оттава", listOf("Торонто", "Ванкувер", "Монреаль", "Калгари"), "канадский доллар", "английский и французский", "Северная Америка"),
            country("Бразилия", "Бразилиа", listOf("Сан-Паулу", "Рио-де-Жанейро", "Салвадор"), "реал", "португальский", "Южная Америка", "рио"),
            country("Австралия", "Канберра", listOf("Сидней", "Мельбурн", "Брисбен", "Перт"), "австралийский доллар", "английский", "Океания"),
            country("Грузия", "Тбилиси", listOf("Батуми", "Кутаиси", "Рустави"), "лари", "грузинский", "Кавказ"),
            country("Армения", "Ереван", listOf("Гюмри", "Ванадзор"), "драм", "армянский", "Кавказ"),
            country("Казахстан", "Астана", listOf("Алматы", "Шымкент", "Караганда"), "тенге", "казахский и русский", "Центральная Азия"),
            country("Узбекистан", "Ташкент", listOf("Самарканд", "Бухара", "Хива"), "узбекский сум", "узбекский", "Центральная Азия"),
            country("Украина", "Киев", listOf("Харьков", "Одесса", "Днепр", "Львов"), "гривна", "украинский", "Восточная Европа"),
            country("ОАЭ", "Абу-Даби", listOf("Дубай", "Шарджа"), "дирхам ОАЭ", "арабский", "Ближний Восток", "эмираты"),
            country("Египет", "Каир", listOf("Александрия", "Гиза", "Луксор"), "египетский фунт", "арабский", "Северная Африка"),
            country("Таиланд", "Бангкок", listOf("Пхукет", "Чиангмай", "Паттайя"), "бат", "тайский", "Юго-Восточная Азия", "тайланд"),
            country("Вьетнам", "Ханой", listOf("Хошимин", "Дананг", "Нячанг"), "донг", "вьетнамский", "Юго-Восточная Азия"),
            country("Швейцария", "Берн", listOf("Цюрих", "Женева", "Базель"), "швейцарский франк", "немецкий, французский, итальянский, ретороманский", "Центральная Европа"),
            country("Нидерланды", "Амстердам", listOf("Роттердам", "Гаага", "Утрехт"), "евро", "нидерландский", "Западная Европа", "голландия"),
            country("Швеция", "Стокгольм", listOf("Гётеборг", "Мальмё"), "шведская крона", "шведский", "Северная Европа"),
            country("Норвегия", "Осло", listOf("Берген", "Тронхейм"), "норвежская крона", "норвежский", "Северная Европа"),
            country("Финляндия", "Хельсинки", listOf("Эспоо", "Тампере"), "евро", "финский и шведский", "Северная Европа"),
            country("Австрия", "Вена", listOf("Грац", "Линц", "Зальцбург"), "евро", "немецкий", "Центральная Европа"),
            country("Польша", "Варшава", listOf("Краков", "Вроцлав", "Гданьск"), "злотый", "польский", "Центральная Европа"),
            country("Португалия", "Лиссабон", listOf("Порту", "Брага"), "евро", "португальский", "Южная Европа"),
            country("Греция", "Афины", listOf("Салоники", "Патры"), "евро", "греческий", "Южная Европа"),
            country("Аргентина", "Буэнос-Айрес", listOf("Кордова", "Росарио"), "аргентинское песо", "испанский", "Южная Америка"),
            country("Мексика", "Мехико", listOf("Гвадалахара", "Монтеррей"), "мексиканское песо", "испанский", "Северная Америка"),
            country("ЮАР", "Претория", listOf("Йоханнесбург", "Кейптаун", "Дурбан"), "ранд", "12 официальных языков (в т.ч. зулу, коса, африкаанс, английский)", "юг Африки", "южная африка"),

            person("Альберт Эйнштейн", "физик-теоретик, автор теорий относительности (СТО и ОТО) и формулы E = mc², лауреат Нобелевской премии по физике (1921).", "эйнштейн"),
            person("Исаак Ньютон", "физик и математик, сформулировал закон всемирного тяготения и три закона механики, один из создателей матанализа.", "ньютон"),
            person("Никола Тесла", "изобретатель и инженер, внёс ключевой вклад в развитие систем переменного тока.", "тесла"),
            person("Мария Кюри", "физик и химик, открыла полоний и радий; первая женщина — лауреат Нобелевской премии и единственный лауреат в двух разных науках.", "кюри", "склодовская"),
            person("Леонардо да Винчи", "художник, учёный и изобретатель эпохи Возрождения, автор «Моны Лизы» и «Тайной вечери».", "да винчи", "леонардо"),
            person("Уильям Шекспир", "драматург и поэт, автор «Гамлета», «Ромео и Джульетты», «Макбета» и «Отелло».", "шекспир"),
            person("Алан Тьюринг", "математик и криптограф, один из основоположников информатики и ИИ, автор теста Тьюринга.", "тьюринг"),
            person("Ада Лавлейс", "математик, написавшая первый алгоритм для аналитической машины Чарльза Бэббиджа.", "лавлейс"),
            person("Стив Джобс", "предприниматель, сооснователь Apple, сыгравший ключевую роль в популяризации персональных компьютеров и смартфонов.", "джобс"),
            person("Билл Гейтс", "предприниматель, сооснователь Microsoft.", "гейтс"),
            person("Илон Маск", "предприниматель и инженер, руководитель SpaceX и Tesla.", "маск"),
            person("Чарльз Дарвин", "натуралист, автор теории естественного отбора («Происхождение видов», 1859).", "дарвин"),
            person("Галилео Галилей", "астроном и физик, открыл четыре крупных спутника Юпитера, поддержал гелиоцентрическую систему.", "галилей"),
            person("Михаил Ломоносов", "учёный-энциклопедист: химия, физика, астрономия, литература, образование; основатель Московского университета.", "ломоносов"),
            person("Дмитрий Менделеев", "химик, создатель периодической системы химических элементов (1869).", "менделеев"),
            person("Александр Пушкин", "русский поэт, автор «Евгения Онегина», «Руслана и Людмилы», «Капитанской дочки».", "пушкин"),
            person("Фёдор Достоевский", "писатель, автор «Преступления и наказания», «Идиота» и «Братьев Карамазовых».", "достоевский"),
            person("Лев Толстой", "писатель, автор «Войны и мира» и «Анны Карениной».", "толстой"),
            person("Низами Гянджеви", "поэт и мыслитель из Гянджи, автор «Лейли и Меджнун» и цикла «Хамсе».", "низами"),
            person("Юрий Гагарин", "первый человек в космосе: 12 апреля 1961 года на корабле «Восток-1».", "гагарин"),
            person("Нил Армстронг", "астронавт NASA, первый человек на Луне (20 июля 1969, «Аполлон-11»).", "армстронг"),
            person("Вольфганг Амадей Моцарт", "композитор классической эпохи, автор «Дон Жуана», «Волшебной флейты» и десятков симфоний.", "моцарт"),
            person("Людвиг ван Бетховен", "композитор на стыке классицизма и романтизма, автор девяти симфоний и «Лунной сонаты».", "бетховен"),
            person("Пабло Пикассо", "испанский художник, сооснователь кубизма, автор «Герники».", "пикассо"),
            person("Фрида Кало", "мексиканская художница, известная символическими автопортретами.", "фрида"),

            fact("Земля", "Земля — 3-я планета от Солнца, единственный известный мир с жидкой водой на поверхности и жизнью; год длится ~365,25 суток.", "земли", "землю", "планета земля"),
            fact("Меркурий", "Меркурий — ближайшая к Солнцу и самая маленькая планета системы; год длится ~88 земных суток."),
            fact("Венера", "Венера — 2-я планета, самая горячая (~465 °C) из-за парникового эффекта; сутки на ней длиннее года, а вращение обратное."),
            fact("Марс", "Марс — 4-я планета, красноватая из-за оксида железа; год длится ~687 земных суток.", "марса", "марсе"),
            fact("Юпитер", "Юпитер — крупнейшая планета Солнечной системы, газовый гигант с Большим красным пятном."),
            fact("Сатурн", "Сатурн известен системой колец из водяного льда, камня и пыли."),
            fact("Уран", "Уран — 7-я планета, вращается «лёжа на боку» (наклон оси ~98°).", "урана"),
            fact("Нептун", "Нептун — самая дальняя планета Солнечной системы, на ней дуют сверхзвуковые ветры."),
            fact("Солнце", "Солнце — жёлтый карлик в центре системы; свет летит до Земли около 8 минут 20 секунд.", "солнца", "солнцу"),
            fact("Луна", "Луна — единственный естественный спутник Земли, вызывает морские приливы.", "луны", "луну", "луне"),
            fact("Млечный Путь", "Млечный Путь — спиральная галактика с перемычкой, в которой находится Солнечная система.", "галактика"),
            fact("Чёрная дыра", "Чёрная дыра — область пространства-времени с такой сильной гравитацией, что за горизонтом событий её не покидает даже свет.", "черные дыры", "черной дыры", "черную дыру"),
            fact("Вода", "Вода (H₂O) состоит из двух атомов водорода и одного кислорода; при замерзании расширяется.", "воды", "воду", "h2o"),
            fact("Кислород", "Кислород (O, №8) составляет около 21% атмосферы Земли, нужен для дыхания и горения."),
            fact("Золото", "Золото (Au, №79) — плотный ковкий металл, почти не окисляется на воздухе."),
            fact("Серебро", "Серебро (Ag, №47) имеет самую высокую электро- и теплопроводность среди металлов."),
            fact("Скорость света", "Скорость света в вакууме — 299 792 458 м/с (≈300 000 км/с).", "света"),
            fact("Скорость звука", "Скорость звука в сухом воздухе при 20 °C — около 343 м/с; в воде примерно в 4 раза выше.", "звука"),
            fact("Гравитация", "Гравитация — притяжение между массами; на поверхности Земли ускорение свободного падения ≈ 9,81 м/с².", "тяготение"),
            fact("Фотосинтез", "Фотосинтез — процесс, при котором растения за счёт света превращают CO₂ и воду в органику и кислород."),
            fact("ДНК", "ДНК хранит генетическую информацию о развитии и функционировании всех известных живых организмов."),
            fact("Число Пи", "π ≈ 3,14159265 — отношение длины окружности к её диаметру; число иррациональное.", "пи"),
            fact("Kotlin", "Kotlin — язык программирования от JetBrains, основной язык Android-разработки.", "котлин"),
            fact("Android", "Android — мобильная ОС на ядре Linux; Android Inc. была куплена Google в 2005 году.", "андроид"),
            fact("Python", "Python — язык программирования общего назначения, создан Гвидо ван Россумом (1991).", "питон"),
            fact("Искусственный интеллект", "Искусственный интеллект — область информатики о системах, решающих задачи, требующие интеллекта: распознавание, обучение, генерация.", "ии", "нейросеть", "нейросети")
        )
    }

    private val byTitle: Map<String, Entity> by lazy { entities.associateBy { it.title } }
    private val people: List<Entity> by lazy { entities.filter { it.kind == Kind.PERSON } }

    private val jokes = listOf(
        "Открыл код в 23:55 «поправить одну строчку», а в 02:10 уже споришь с компилятором о смысле жизни.",
        "Программист в магазине: «Батон хлеба. Если будут яйца — возьми десять». Вернулся с десятью батонами: яйца были.",
        "Файл `final_v3_REAL_last_new.kt` появился, потому что предыдущий «последний» внезапно всё сломал.",
        "Батарея держит 100% полдня, а с 15% до 1% телепортируется за две минуты до выхода.",
        "— Почему у программистов нет личной жизни? — Потому что она в статусе «TODO».",
        "Баг — это не ошибка, это недокументированная фича с характером.",
        "Работает? Не трогай. Не работает? Тоже не трогай, пока не сделаешь коммит."
    )

    private val trivia = listOf(
        "У осьминога три сердца и голубая кровь на основе меди.",
        "Сутки на Венере (≈243 земных) длиннее её года (≈225 земных суток), а вращается она в обратную сторону.",
        "Натуральный мёд при герметичном хранении может не портиться тысячи лет.",
        "У жирафа 7 шейных позвонков — как и у человека, просто каждый сильно вытянут.",
        "Молния нагревает воздух в канале примерно до 30 000 °C.",
        "С ботанической точки зрения банан — ягода, а клубника — нет.",
        "Летом из-за теплового расширения металла Эйфелева башня становится выше на 10–15 см.",
        "Около 60% массы тела взрослого человека составляет вода."
    )

    private var lastJoke = -1

    // ───────── поиск сущностей (точный / по основе / с опечатками)
    private fun score(t: String, k: String): Int = when {
        t == k -> 4
        k.length >= 5 && t.length in (k.length - 1)..(k.length + 3) && t.startsWith(k.dropLast(1)) -> 3
        k.length >= 5 && t.length >= 5 && lev(t, k) <= 1 -> 2
        else -> 0
    }

    private fun findEntity(tokens: List<String>): Hit? {
        val padded = " ${tokens.joinToString(" ")} "
        var best: Hit? = null
        for (e in entities) for (k in e.keys) {
            val sc = if (' ' in k) {
                if (padded.contains(" $k ")) 4 else 0
            } else {
                var m = 0
                for (t in tokens) { val s = score(t, k); if (s > m) m = s }
                m
            }
            val b = best
            if (sc > 0 && (b == null || sc > b.score || (sc == b.score && k.length > b.key.length))) best = Hit(e, k, sc)
        }
        return best
    }

    private fun suggest(tokens: List<String>): String? {
        var bestTitle: String? = null
        var bestD = 3
        for (t in tokens) if (t.length >= 4) for (e in entities) for (k in e.keys) {
            if (' ' in k || k.length < 4) continue
            val d = lev(t, k)
            if (d < bestD) { bestD = d; bestTitle = e.title }
        }
        return bestTitle
    }

    private fun answer(h: Hit, facet: String?): Reply {
        val e = h.e
        val text = when (e.kind) {
            Kind.COUNTRY -> {
                val f = facet?.let { e.facets[it] }
                val city = e.cityNames[h.key]
                when {
                    f != null -> f
                    city != null && h.key != norm(e.title) ->
                        if (city == e.capital) "$city — столица страны ${e.title}."
                        else "$city — город. Страна: ${e.title}, столица — ${e.capital}."
                    else -> e.body
                }
            }
            else -> e.body
        }
        val chips = when (e.kind) {
            Kind.COUNTRY -> listOf("Какая валюта?", "Какой язык?", "Крупные города")
            Kind.PERSON -> people.filter { it !== e }.shuffled().take(2).map { "Кто такой ${it.title}?" }
            Kind.FACT -> listOf("Ещё интересный факт", "Расскажи анекдот")
        }
        return Reply(text, topic = e.title, chips = chips)
    }

    fun defaultChips() = listOf(
        "Столица Японии", "Интересный факт", "15% от 240", "5 км в мили",
        "Брось кубик", "Расскажи анекдот", "Кто такой Тьюринг?", "Сколько дней до Нового года?"
    )

    // ───────── математика
    private val PERCENT_OF = Regex("""(\d+(?:\.\d+)?)\s*(?:%|процент\p{L}*)\s*(?:от|of)\s*(\d+(?:\.\d+)?)""")
    private val SQRT_FROM = Regex("""(?:квадратный\s+)?корень\s*(?:из)?\s*(\d+(?:\.\d+)?)""")
    private val SQUARE = Regex("""(\d+(?:\.\d+)?)\s*в\s*квадрате""")
    private val CUBE = Regex("""(\d+(?:\.\d+)?)\s*в\s*кубе""")
    private val POWER = Regex("""(\d+(?:\.\d+)?)\s*в\s*степени\s*(\d+(?:\.\d+)?)""")
    private val TIMES = Regex("""(?<=[\d)])\s*[xх×]\s*(?=[\d(])""")
    private val FUNC_RE = Regex("sqrt|sin|cos|tan|ln|log|abs|pi|пи")
    private val GATE = Regex("""[0-9+\-*/().^%!\s]+""")

    private fun fmt(d: Double, digits: Int = 6): String = when {
        d.isNaN() -> "не определено"
        d.isInfinite() -> "∞"
        d % 1.0 == 0.0 && abs(d) < 1e15 -> d.toLong().toString()
        else -> String.format(Locale.US, "%.${digits}f", d).trimEnd('0').trimEnd('.')
    }

    private fun calc(n: String): String? {
        var s = n.replace(",", ".")
        s = PERCENT_OF.replace(s) { "(${it.groupValues[2]}*${it.groupValues[1]}/100)" }
        s = SQRT_FROM.replace(s) { "sqrt(${it.groupValues[1]})" }
        s = SQUARE.replace(s) { "(${it.groupValues[1]})^2" }
        s = CUBE.replace(s) { "(${it.groupValues[1]})^3" }
        s = POWER.replace(s) { "(${it.groupValues[1]})^(${it.groupValues[2]})" }
        s = s.replace("сколько будет", " ").replace("сколько", " ").replace("посчитай", " ")
            .replace("вычисли", " ").replace("равно", " ").replace("чему", " ")
            .replace("умножить на", "*").replace("разделить на", "/").replace("делить на", "/")
            .replace("плюс", "+").replace("минус", "-").replace("поделить на", "/")
            .replace("**", "^").replace("÷", "/").replace("−", "-").replace("–", "-")
            .replace("?", " ").replace("=", " ")
        s = TIMES.replace(s, "*").trim()
        val stripped = FUNC_RE.replace(s, "")
        if (!GATE.matches(stripped) || s.none { it.isDigit() }) return null
        if (stripped.trim().drop(1).none { it in "+-*/^%!" } && !FUNC_RE.containsMatchIn(s)) return null
        return try {
            val r = Calc(s).run()
            when {
                r.isNaN() -> "Не получилось вычислить это выражение."
                r.isInfinite() -> "Делить на ноль нельзя."
                else -> "= ${fmt(r, 6)}"
            }
        } catch (_: Exception) {
            null
        }
    }

    private class Calc(private val s: String) {
        private var i = 0
        fun run(): Double {
            val v = expr()
            if (peek() != '\u0000') throw IllegalArgumentException()
            return v
        }
        private fun peek(): Char {
            while (i < s.length && s[i].isWhitespace()) i++
            return if (i < s.length) s[i] else '\u0000'
        }
        private fun expr(): Double {
            var r = term()
            while (true) when (peek()) {
                '+' -> { i++; r += term() }
                '-' -> { i++; r -= term() }
                else -> return r
            }
        }
        private fun term(): Double {
            var r = unary()
            while (true) when (peek()) {
                '*' -> { i++; r *= unary() }
                '/' -> { i++; r /= unary() }
                '%' -> { i++; r %= unary() }
                else -> return r
            }
        }
        private fun unary(): Double = when (peek()) {
            '-' -> { i++; -unary() }
            '+' -> { i++; unary() }
            else -> pow()
        }
        private fun pow(): Double {
            val b = postfix()
            if (peek() == '^') { i++; return b.pow(unary()) }
            return b
        }
        private fun postfix(): Double {
            var v = primary()
            while (peek() == '!') { i++; v = factorial(v) }
            return v
        }
        private fun factorial(v: Double): Double {
            if (v < 0 || v != floor(v) || v > 170) return Double.NaN
            var r = 1.0
            for (k in 2..v.toInt()) r *= k
            return r
        }
        private fun paren(): Double {
            val v = expr()
            if (peek() != ')') throw IllegalArgumentException()
            i++
            return v
        }
        private fun primary(): Double {
            val c = peek()
            if (c == '(') { i++; return paren() }
            if (c.isDigit() || c == '.') {
                val st = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                return s.substring(st, i).toDouble()
            }
            if (c.isLetter()) {
                val st = i
                while (i < s.length && s[i].isLetter()) i++
                val name = s.substring(st, i)
                if (name == "pi" || name == "пи") return Math.PI
                val a = if (peek() == '(') { i++; paren() } else primary()
                return when (name) {
                    "sqrt" -> Math.sqrt(a)
                    "sin" -> Math.sin(Math.toRadians(a))
                    "cos" -> Math.cos(Math.toRadians(a))
                    "tan" -> Math.tan(Math.toRadians(a))
                    "ln" -> Math.log(a)
                    "log" -> Math.log10(a)
                    "abs" -> abs(a)
                    else -> throw IllegalArgumentException()
                }
            }
            throw IllegalArgumentException()
        }
    }

    // ───────── конвертер единиц
    private class Unit(val group: String, val factor: Double, val aliases: List<String>)

    private val units = listOf(
        Unit("len", 1000.0, listOf("км", "километр")), Unit("len", 1.0, listOf("м", "метр")),
        Unit("len", 0.01, listOf("см", "сантиметр")), Unit("len", 0.001, listOf("мм", "миллиметр")),
        Unit("len", 1609.344, listOf("миль", "мили", "миля", "милю", "mile")),
        Unit("len", 0.3048, listOf("фут", "ft")), Unit("len", 0.0254, listOf("дюйм", "inch")),
        Unit("len", 0.9144, listOf("ярд")),
        Unit("mass", 1.0, listOf("кг", "килограмм")), Unit("mass", 0.001, listOf("г", "грамм")),
        Unit("mass", 1000.0, listOf("т", "тонн")), Unit("mass", 0.45359237, listOf("фунт", "lb")),
        Unit("mass", 0.0283495, listOf("унци")),
        Unit("vol", 1.0, listOf("л", "литр")), Unit("vol", 0.001, listOf("мл", "миллилитр")),
        Unit("vol", 3.78541, listOf("галлон")),
        Unit("temp", 0.0, listOf("c", "с", "цельси")), Unit("temp", 1.0, listOf("f", "ф", "фаренгейт")),
        Unit("temp", 2.0, listOf("k", "к", "кельвин"))
    )

    private val CONV = Regex("""(-?\d+(?:[.,]\d+)?)\s*(\p{L}+)\s*(?:в|во|на|to|in|->|=>|=)\s*(\p{L}+)""")

    private fun unitOf(w: String) = units.firstOrNull { u ->
        u.aliases.any { a -> w == a || (a.length >= 4 && w.startsWith(a)) }
    }

    private fun convert(n: String): String? {
        val s = n.replace("°", "").replace(Regex("градус\\p{L}*"), "")
        val m = CONV.find(s) ?: return null
        val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val a = unitOf(m.groupValues[2]) ?: return null
        val b = unitOf(m.groupValues[3]) ?: return null
        if (a.group != b.group) return null
        val out = if (a.group == "temp") {
            val c = when (a.factor.toInt()) { 0 -> v; 1 -> (v - 32) * 5 / 9; else -> v - 273.15 }
            when (b.factor.toInt()) { 0 -> c; 1 -> c * 9 / 5 + 32; else -> c + 273.15 }
        } else v * a.factor / b.factor
        return "${fmt(v, 4)} ${m.groupValues[2]} = ${fmt(out, 4)} ${m.groupValues[3]}"
    }

    // ───────── прочее
    private val NAME_RE = Regex("""(?:меня зовут|мое имя|я -)\s+(\p{L}+)""")
    private val RANGE_RE = Regex("""от\s*(-?\d+)\s*до\s*(-?\d+)""")
    private val CHOOSE_RE = Regex("""выбери[:\s]+(.+)""")
    private val rnd = SecureRandom()

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (h) { in 5..11 -> "Доброе утро"; in 12..17 -> "Добрый день"; in 18..22 -> "Добрый вечер"; else -> "Доброй ночи" }
    }

    private fun daysToNewYear(): Int {
        val now = Calendar.getInstance()
        val ny = Calendar.getInstance().apply { set(now.get(Calendar.YEAR) + 1, 0, 1, 0, 0, 0); set(Calendar.MILLISECOND, 0) }
        return Math.ceil((ny.timeInMillis - now.timeInMillis) / 86_400_000.0).toInt()
    }

    private fun password(): String {
        val chars = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789!@#$%"
        return buildString { repeat(14) { append(chars[rnd.nextInt(chars.length)]) } }
    }

    // ═════════ главный вход
    fun reply(input: String, botName: String, userName: String?, topic: String?): Reply {
        val raw = input.trim()
        if (raw.isEmpty()) return Reply("Напиши вопрос или команду.")
        val n = norm(raw)
        val tokens = tokenize(n)
        fun has(vararg w: String) = tokens.any { t -> w.any { x -> t == x || (x.length >= 4 && t.startsWith(x)) } }
        fun phrase(vararg p: String) = p.any { n.contains(it) }
        val who = userName?.let { ", $it" } ?: ""

        // имя пользователя
        if (phrase("как меня зовут", "как меня звать", "знаешь мое имя"))
            return Reply(if (userName != null) "Тебя зовут $userName." else "Пока не знаю. Скажи: «Меня зовут …».")
        NAME_RE.find(n)?.let {
            val nm = it.groupValues[1].replaceFirstChar { c -> c.uppercase() }
            return Reply("Приятно познакомиться, $nm! Запомнил.", newName = nm, chips = defaultChips().take(4))
        }

        // вычисления / единицы
        calc(n)?.let { return Reply(it, chips = listOf("2 ^ 10", "корень из 144", "20% от 350", "5!")) }
        convert(n)?.let { return Reply(it, chips = listOf("100 кг в фунты", "30 c в f", "10 миль в км")) }

        // случайность
        if (has("монет", "монетк") && has("брос", "подброс", "кин", "орел")) return Reply(if (rnd.nextBoolean()) "Орёл." else "Решка.", chips = listOf("Подбрось монетку", "Брось кубик"))
        if (has("кубик", "кость", "кости")) return Reply("Выпало: ${rnd.nextInt(6) + 1}", chips = listOf("Брось кубик", "Подбрось монетку"))
        if (has("случайн", "рандом")) RANGE_RE.find(n)?.let {
            var a = it.groupValues[1].toLong(); var b = it.groupValues[2].toLong()
            if (a > b) { val t = a; a = b; b = t }
            return Reply("Случайное число: ${a + (rnd.nextDouble() * (b - a + 1)).toLong()}")
        }
        CHOOSE_RE.find(n)?.let {
            val opts = it.groupValues[1].split(" или ", ",", ";").map { o -> o.trim() }.filter { o -> o.isNotEmpty() }
            if (opts.size >= 2) return Reply("Мой выбор: ${opts.random()}.")
        }
        if (has("пароль")) return Reply("Надёжный пароль: ${password()}", chips = listOf("Придумай пароль"))

        // дата и время
        if (phrase("до нового года", "до новог")) return Reply("До Нового года осталось дней: ${daysToNewYear()}.")
        if (phrase("сколько времени", "который час", "текущее время") || "время" in tokens)
            return Reply("Сейчас ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())}.")
        if (phrase("какое число", "какой сегодня день", "день недели", "какое сегодня") || has("дата") || "сегодня" in tokens && has("число", "дата"))
            return Reply("Сегодня ${SimpleDateFormat("d MMMM yyyy, EEEE", Locale("ru")).format(Date())}.")

        // шутки
        if (has("шутк", "анекдот", "рассмеши", "прикол", "пошути")) {
            var i: Int
            do { i = jokes.indices.random() } while (i == lastJoke && jokes.size > 1)
            lastJoke = i
            return Reply(jokes[i], chips = listOf("Ещё анекдот", "Интересный факт"))
        }

        // сущности + контекст
        val facet = when {
            has("столиц") -> "столица"
            has("город", "города", "городов") -> "города"
            has("валют", "деньги", "платят") -> "валюта"
            has("язык", "говорят") -> "язык"
            has("регион", "материк", "где") -> "регион"
            else -> null
        }
        val hit = findEntity(tokens)
        if (hit != null) return answer(hit, facet)
        if (has("факт", "интересн")) return Reply("Факт: ${trivia.random()}", chips = listOf("Ещё интересный факт", "Расскажи анекдот"))

        // small talk
        when {
            has("привет", "здравствуй", "здорово", "хай", "ку", "салам", "здравствуйте") && tokens.size <= 4 ->
                return Reply("${greeting()}$who! Я $botName. Спроси про страну, человека, посчитай что-нибудь или попроси анекдот.", chips = defaultChips().take(4))
            phrase("как дела", "как ты", "как жизнь") ->
                return Reply("Отлично, работаю офлайн и без задержек. Чем займёмся$who?")
            phrase("кто ты", "как тебя зовут", "твое имя", "что ты такое") ->
                return Reply("Я $botName — офлайн-ассистент: считаю, конвертирую единицы, знаю страны, людей и факты. Имя можно сменить в настройках.")
            has("помощь", "умеешь", "функции", "команды") || phrase("что ты можешь") ->
                return Reply(
                    "Умею:\n• Страны и города: «валюта Японии»\n• Люди и факты: «кто такой Ньютон»\n• Математика: «(18+12)*3», «15% от 240», «корень из 144», «5!», «sin 30»\n• Единицы: «5 км в мили», «30 c в f»\n• Случайное: кубик, монетка, «число от 1 до 50», пароль\n• Дата, время, дни до Нового года\n• Запоминаю имя: «меня зовут …»",
                    chips = defaultChips().take(5)
                )
            has("спасибо", "спс", "благодарю", "мерси") -> return Reply("Пожалуйста$who! Что ещё посмотреть?")
            has("молодец", "умный", "умница", "круто", "класс") -> return Reply("Спасибо! Стараюсь. Давай ещё что-нибудь проверим?")
            has("пока", "до свидания", "увидимся") -> return Reply("До встречи$who!")
        }

        // уточнение в контексте («а валюта?», «а язык?»)
        topic?.let { byTitle[it] }?.let { e ->
            if (e.kind == Kind.COUNTRY && facet != null) e.facets[facet]?.let { f -> return Reply(f, topic = e.title, chips = listOf("Какая валюта?", "Какой язык?", "Крупные города")) }
            if (has("подробнее", "еще", "ещё", "расскажи")) return Reply(e.body, topic = e.title)
        }

        // fallback
        val sg = suggest(tokens)
        return if (sg != null) Reply("Не уверен, что понял. Возможно, ты имел в виду «$sg»?", chips = listOf(sg))
        else Reply("Пока не знаю ответа на это. Могу посчитать, перевести единицы, рассказать о странах, людях и фактах — напиши «помощь».", chips = defaultChips().take(5))
    }
}

// ════════════════════════════════════════════════════════════════════
//  LIQUID GLASS UI
// ════════════════════════════════════════════════════════════════════

private fun Modifier.glass(shape: Shape, dark: Boolean, subtle: Boolean = false): Modifier {
    val fill = if (dark) {
        if (subtle) listOf(Color(0x2EFFFFFF), Color(0x0FFFFFFF)) else listOf(Color(0x3DFFFFFF), Color(0x14FFFFFF))
    } else {
        if (subtle) listOf(Color(0x99FFFFFF), Color(0x52FFFFFF)) else listOf(Color(0xB8FFFFFF), Color(0x66FFFFFF))
    }
    val edge = if (dark) listOf(Color(0x80FFFFFF), Color(0x0DFFFFFF), Color(0x4D8CEBFF))
    else listOf(Color(0xF2FFFFFF), Color(0x33FFFFFF), Color(0xCCFFFFFF))
    val gloss = if (dark) 0.10f else 0.35f
    return this
        .clip(shape)
        .background(Brush.verticalGradient(fill))
        .drawBehind {
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = gloss), Color.Transparent),
                    endY = size.height * 0.55f
                )
            )
        }
        .border(1.dp, Brush.linearGradient(edge), shape)
}

@Composable
private fun LiquidBackground(dark: Boolean) {
    val t = rememberInfiniteTransition(label = "bg")
    val p1 by t.animateFloat(0f, 1f, infiniteRepeatable(tween(15000, easing = LinearEasing), RepeatMode.Reverse), label = "p1")
    val p2 by t.animateFloat(0f, 1f, infiniteRepeatable(tween(21000, easing = LinearEasing), RepeatMode.Reverse), label = "p2")
    val p3 by t.animateFloat(0f, 1f, infiniteRepeatable(tween(27000, easing = LinearEasing), RepeatMode.Reverse), label = "p3")
    val a = if (dark) 0.55f else 0.60f

    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(if (dark) Pal.DarkBase else Pal.LightBase))
        val w = size.width
        val h = size.height
        fun blob(c: Color, x: Float, y: Float, r: Float) {
            drawCircle(
                Brush.radialGradient(listOf(c.copy(alpha = a), Color.Transparent), center = Offset(x, y), radius = r),
                radius = r, center = Offset(x, y)
            )
        }
        blob(Pal.Sky, w * (0.15f + 0.55f * p1), h * (0.12f + 0.20f * p2), w * 0.80f)
        blob(Pal.Mint, w * (0.90f - 0.55f * p2), h * (0.45f + 0.15f * p3), w * 0.75f)
        blob(Pal.Iris, w * (0.20f + 0.50f * p3), h * (0.85f - 0.20f * p1), w * 0.85f)
        blob(Pal.Rose, w * (0.75f - 0.4f * p1), h * (0.75f + 0.1f * p2), w * 0.45f)
    }
}

@Composable
private fun TypingDots(color: Color) {
    val t = rememberInfiniteTransition(label = "dots")
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp)) {
        repeat(3) { i ->
            val a by t.animateFloat(
                initialValue = 0.25f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse, initialStartOffset = StartOffset(i * 160)),
                label = "d$i"
            )
            Box(
                Modifier.size(7.dp)
                    .graphicsLayer { alpha = a; scaleX = 0.7f + 0.3f * a; scaleY = 0.7f + 0.3f * a }
                    .background(color, CircleShape)
            )
        }
    }
}

@Composable
private fun SendButton(enabled: Boolean, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "send")
    val shift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "shift")
    Box(
        modifier = Modifier
            .size(width = 50.dp, height = 36.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(CircleShape)
            .drawBehind {
                drawRect(
                    Brush.linearGradient(
                        listOf(Pal.Sky, Pal.Mint, Pal.Iris, Pal.Sky),
                        start = Offset(size.width * shift, 0f),
                        end = Offset(size.width * (shift + 1f), size.height),
                        tileMode = TileMode.Mirror
                    )
                )
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent), endY = size.height * 0.6f))
            }
            .border(1.dp, Color(0x99FFFFFF), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.AutoMirrored.Rounded.Send, "Отправить", tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun GlassChip(text: String, dark: Boolean, fg: Color, onClick: () -> Unit) {
    Text(
        text, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1,
        modifier = Modifier
            .glass(RoundedCornerShape(50), dark, subtle = true)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
private fun GlassTopBar(title: String, subtitle: String?, dark: Boolean, fg: Color, sub: Color, leading: @Composable () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .glass(RoundedCornerShape(24.dp), dark)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = sub)
        }
        trailing()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(m: ChatMessage, dark: Boolean, fg: Color, sub: Color, time: String, onCopy: () -> Unit) {
    val appear = remember { Animatable(if (System.currentTimeMillis() - m.timestamp < 1500) 0f else 1f) }
    LaunchedEffect(Unit) { if (appear.value < 1f) appear.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 380f)) }

    val shape = RoundedCornerShape(
        topStart = 22.dp, topEnd = 22.dp,
        bottomStart = if (m.isUser) 22.dp else 6.dp,
        bottomEnd = if (m.isUser) 6.dp else 22.dp
    )
    val base = Modifier.widthIn(max = 310.dp)
    val bubble = if (m.isUser) {
        base.clip(shape)
            .background(Brush.linearGradient(listOf(Pal.Sky, Pal.Mint)))
            .drawBehind { drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.32f), Color.Transparent), endY = size.height * 0.55f)) }
            .border(1.dp, Color(0x99FFFFFF), shape)
    } else base.glass(shape, dark, subtle = true)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = appear.value
                translationY = (1f - appear.value) * 28f
                scaleX = 0.94f + 0.06f * appear.value
                scaleY = 0.94f + 0.06f * appear.value
            },
        horizontalArrangement = if (m.isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(bubble.combinedClickable(onClick = {}, onLongClick = onCopy).padding(horizontal = 14.dp, vertical = 9.dp)) {
            Text(m.text, color = if (m.isUser) Color.White else fg, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp))
            Text(
                time, color = if (m.isUser) Color.White.copy(alpha = 0.8f) else sub,
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.End).padding(top = 2.dp)
            )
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
            var botName by remember { mutableStateOf(storage.botName) }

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
                    primary = Pal.Sky, onPrimary = Color.White, background = Color(0xFF07131F),
                    surface = Color(0xFF12273B), onSurface = Pal.DarkText, onSurfaceVariant = Pal.DarkSub
                )
            } else {
                lightColorScheme(
                    primary = Pal.Sky, onPrimary = Color.White, background = Color(0xFFE6F5FF),
                    surface = Color.White, onSurface = Pal.LightText, onSurfaceVariant = Pal.LightSub
                )
            }

            MaterialTheme(colorScheme = scheme) {
                LucidApp(
                    storage = storage,
                    botName = botName,
                    onBotNameChange = { botName = it; storage.botName = it },
                    isDark = isDark,
                    onThemeChange = { isDark = it; storage.isDark = it }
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
    botName: String,
    onBotNameChange: (String) -> Unit,
    isDark: Boolean,
    onThemeChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    val fg = if (isDark) Pal.DarkText else Pal.LightText
    val sub = if (isDark) Pal.DarkSub else Pal.LightSub

    val sessions = remember {
        mutableStateListOf<ChatSession>().apply {
            addAll(storage.loadSessions().ifEmpty { listOf(newSession("Привет! Я $botName. Напиши «помощь», чтобы увидеть, что я умею.")) })
        }
    }
    var currentId by remember { mutableStateOf(sessions.first().id) }
    var inSettings by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var typing by remember { mutableStateOf(false) }
    var userName by remember { mutableStateOf(storage.userName) }
    var chips by remember { mutableStateOf(LucidBrain.defaultChips()) }
    val topics = remember { HashMap<String, String?>() }

    val current = sessions.firstOrNull { it.id == currentId } ?: sessions.first()

    // запись на диск — вне главного потока и с дебаунсом
    LaunchedEffect(Unit) {
        snapshotFlow { sessions.toList() }.debounce(500).collect { list ->
            withContext(Dispatchers.IO) { storage.saveSessions(list) }
        }
    }

    LaunchedEffect(current.messages.size, typing, current.id) {
        val n = current.messages.size + if (typing) 1 else 0
        if (n > 0) listState.animateScrollToItem(n - 1)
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
            val r = withContext(Dispatchers.Default) { LucidBrain.reply(text, botName, userName, topics[id]) }
            delay((300L + r.text.length * 5L).coerceAtMost(1100L))
            r.newName?.let { userName = it; storage.userName = it }
            if (r.topic != null) topics[id] = r.topic
            chips = r.chips.ifEmpty { LucidBrain.defaultChips() }
            append(id, ChatMessage(text = r.text, isUser = false))
            typing = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        LiquidBackground(isDark)

        if (inSettings) {
            SettingsView(
                botName = botName, onBotNameChange = onBotNameChange,
                userName = userName, onUserNameChange = { userName = it.ifBlank { null }; storage.userName = it.ifBlank { null } },
                isDark = isDark, onThemeChange = onThemeChange,
                onClear = {
                    sessions.clear()
                    val s = newSession("История очищена.")
                    sessions.add(s)
                    currentId = s.id
                    topics.clear()
                },
                onBack = { inSettings = false }
            )
            return@Box
        }

        ModalNavigationDrawer(
            drawerState = drawerState,
            scrimColor = Color(0x33081A2B),
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = if (isDark) Color(0xF00B1F30) else Color(0xF2F4FBFF),
                    drawerContentColor = fg,
                    drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)
                ) {
                    Spacer(Modifier.height(14.dp))
                    Text("История чатов", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = fg, modifier = Modifier.padding(horizontal = 20.dp))
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val s = newSession("Новый чат с $botName.")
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
                                    selectedContainerColor = Pal.Sky.copy(alpha = 0.22f),
                                    unselectedContainerColor = Color.Transparent
                                ),
                                badge = {
                                    if (sessions.size > 1) IconButton(
                                        onClick = {
                                            val wasCurrent = s.id == currentId
                                            sessions.remove(s)
                                            topics.remove(s.id)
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
            Column(Modifier.fillMaxSize().imePadding()) {
                GlassTopBar(
                    title = botName,
                    subtitle = if (typing) "печатает…" else "offline",
                    dark = isDark, fg = fg, sub = sub,
                    leading = { IconButton(onClick = { scope.launch { drawerState.open() } }) { Icon(Icons.Rounded.MenuOpen, "Меню", tint = fg, modifier = Modifier.size(22.dp)) } },
                    trailing = { IconButton(onClick = { inSettings = true }) { Icon(Icons.Rounded.Tune, "Настройки", tint = fg, modifier = Modifier.size(22.dp)) } }
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(current.messages, key = { it.id }) { m ->
                        MessageBubble(
                            m = m, dark = isDark, fg = fg, sub = sub,
                            time = remember(m.timestamp) { timeFmt.format(Date(m.timestamp)) },
                            onCopy = {
                                clipboard.setText(AnnotatedString(m.text))
                                Toast.makeText(context, "Скопировано", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    if (typing) item(key = "typing") {
                        Row(Modifier.fillMaxWidth()) {
                            Box(Modifier.glass(RoundedCornerShape(22.dp), isDark, subtle = true).padding(horizontal = 14.dp, vertical = 8.dp)) {
                                TypingDots(sub)
                            }
                        }
                    }
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                ) {
                    items(chips) { c -> GlassChip(c, isDark, fg) { send(c) } }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .glass(RoundedCornerShape(999.dp), isDark)
                        .padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text("Напиши вопрос…", style = MaterialTheme.typography.bodyMedium, color = sub) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = fg, lineHeight = 18.sp),
                        modifier = Modifier.weight(1f).heightIn(min = 40.dp, max = 90.dp),
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { send(input) }),
                        colors = glassFieldColors(fg, sub)
                    )
                    Spacer(Modifier.width(6.dp))
                    SendButton(enabled = input.isNotBlank() && !typing) { send(input) }
                }
                Spacer(Modifier.navigationBarsPadding().height(6.dp))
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
private fun SettingsView(
    botName: String,
    onBotNameChange: (String) -> Unit,
    userName: String?,
    onUserNameChange: (String) -> Unit,
    isDark: Boolean,
    onThemeChange: (Boolean) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    var tempName by remember { mutableStateOf(botName) }
    var tempUser by remember { mutableStateOf(userName ?: "") }
    var confirm by remember { mutableStateOf(false) }
    val fg = if (isDark) Pal.DarkText else Pal.LightText
    val sub = if (isDark) Pal.DarkSub else Pal.LightSub
    val card = Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp), isDark)

    Column(Modifier.fillMaxSize()) {
        GlassTopBar(
            title = "Настройки", subtitle = null, dark = isDark, fg = fg, sub = sub,
            leading = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", tint = fg, modifier = Modifier.size(22.dp)) } }
        )
        Column(
            Modifier.fillMaxSize().padding(14.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(card.padding(14.dp)) {
                Text("Имя ассистента", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = fg)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tempName,
                    onValueChange = { tempName = it; if (it.isNotBlank()) onBotNameChange(it.trim()) },
                    singleLine = true, shape = RoundedCornerShape(16.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = fg),
                    modifier = Modifier.fillMaxWidth(), colors = glassFieldColors(fg, sub)
                )
            }
            Column(card.padding(14.dp)) {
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
            Row(
                card.clickable { onThemeChange(!isDark) }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Тёмная тема", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = fg)
                    Text("Тёмное стекло и ночной фон", style = MaterialTheme.typography.bodySmall, color = sub)
                }
                Switch(checked = isDark, onCheckedChange = onThemeChange)
            }
            Button(
                onClick = { confirm = true },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(48.dp)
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
