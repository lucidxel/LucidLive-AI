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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

// --- ЭЛЕГАНТНАЯ DREAMY / AERO / GLASS ПАЛИТРА ---
private object AeroPalette {
    val LightTop = Color(0xFFEAF6FF)
    val LightMid = Color(0xFFEDFDF9)
    val LightBottom = Color(0xFFF9FCFF)

    val DarkTop = Color(0xFF0A1622)
    val DarkMid = Color(0xFF0E2233)
    val DarkBottom = Color(0xFF09131D)

    val GlassLight = Color(0xD9FFFFFF)
    val GlassLightSubtle = Color(0xA6FFFFFF)
    val BorderLight = Color(0xB8FFFFFF)

    val GlassDark = Color(0xB3132638)
    val GlassDarkSubtle = Color(0x80102030)
    val BorderDark = Color(0x388BE9FF)

    val AccentBlue = Color(0xFF1677FF)
    val AccentBlueDark = Color(0xFF3B9EFF)
    val AccentMint = Color(0xFF0EA58E)

    val TextLightPrimary = Color(0xFF0F2438)
    val TextLightSecondary = Color(0xFF557086)
    val TextDarkPrimary = Color(0xFFEBF6FF)
    val TextDarkSecondary = Color(0xFF93B3C9)
}

// --- МОДЕЛИ ДАННЫХ ---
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

// --- РАСШИРЕННАЯ ОФЛАЙН-БАЗА ЗНАНИЙ И ЛОГИКА ---
object LucidLiveOfflineAI {

    data class CountryInfo(
        val country: String,
        val capital: String,
        val continent: String,
        val majorCities: List<String>,
        val aliases: List<String>
    )

    private val countries = listOf(
        CountryInfo("Азербайджан", "Баку", "Евразия (Кавказ)", listOf("Баку", "Гянджа", "Сумгаит", "Ленкорань", "Шеки", "Мингечевир"), listOf("азербайджан", "баку", "гянджа", "сумгаит")),
        CountryInfo("Россия", "Москва", "Евразия", listOf("Москва", "Санкт-Петербург", "Новосибирск", "Екатеринбург", "Казань", "Нижний Новгород", "Сочи", "Владивосток"), listOf("россия", "рф", "москва", "санкт-петербург", "питер", "новосибирск", "екатеринбург", "казань", "сочи")),
        CountryInfo("Китай", "Пекин", "Азия", listOf("Пекин", "Шанхай", "Гуанчжоу", "Шэньчжэнь", "Чэнду", "Сиань", "Ханчжоу", "Гонконг"), listOf("китай", "кнр", "пекин", "шанхай", "гуанчжоу", "шэньчжэнь", "чэнду", "гонконг")),
        CountryInfo("США", "Вашингтон", "Северная Америка", listOf("Вашингтон", "Нью-Йорк", "Лос-Анджелес", "Чикаго", "Сан-Франциско", "Майами", "Сиэтл", "Хьюстон"), listOf("сша", "америка", "вашингтон", "нью-йорк", "лос-анджелес", "чикаго", "сан-франциско", "майами")),
        CountryInfo("Япония", "Токио", "Азия", listOf("Токио", "Осака", "Киото", "Иокогама", "Саппоро", "Нагоя", "Фукуока"), listOf("япония", "токио", "осака", "киото", "иокогама")),
        CountryInfo("Германия", "Берлин", "Европа", listOf("Берлин", "Мюнхен", "Гамбург", "Франкфурт-на-Майне", "Кёльн", "Штутгарт"), listOf("германия", "берлин", "мюнхен", "гамбург", "франкфурт", "кёльн")),
        CountryInfo("Франция", "Париж", "Европа", listOf("Париж", "Марсель", "Лион", "Тулуза", "Ницца", "Бордо"), listOf("франция", "париж", "марсель", "лион", "ницца")),
        CountryInfo("Великобритания", "Лондон", "Европа", listOf("Лондон", "Манчестер", "Бирмингем", "Ливерпуль", "Эдинбург", "Глазго"), listOf("великобритания", "англия", "лондон", "манчестер", "ливерпуль", "эдинбург")),
        CountryInfo("Италия", "Рим", "Европа", listOf("Рим", "Милан", "Неаполь", "Турин", "Флоренция", "Венеция"), listOf("италия", "рим", "милан", "неаполь", "флоренция", "венеция")),
        CountryInfo("Испания", "Мадрид", "Европа", listOf("Мадрид", "Барселона", "Валенсия", "Севилья", "Бильбао", "Малага"), listOf("испания", "мадрид", "барселона", "валенсия", "севилья")),
        CountryInfo("Турция", "Анкара", "Евразия", listOf("Анкара", "Стамбул", "Измир", "Анталья", "Бурса", "Адана"), listOf("турция", "анкара", "стамбул", "измир", "анталья")),
        CountryInfo("Южная Корея", "Сеул", "Азия", listOf("Сеул", "Пусан", "Инчхон", "Тэгу", "Тэджон", "Кванджу"), listOf("южная корея", "корея", "сеул", "пусан", "инчхон")),
        CountryInfo("Индия", "Нью-Дели", "Азия", listOf("Нью-Дели", "Мумбаи", "Бангалор", "Ченнаи", "Калькутта", "Хайдарабад"), listOf("индия", "нью-дели", "дели", "мумбаи", "бангалор")),
        CountryInfo("Канада", "Оттава", "Северная Америка", listOf("Оттава", "Торонто", "Ванкувер", "Монреаль", "Калгари"), listOf("канада", "оттава", "торонто", "ванкувер", "монреаль")),
        CountryInfo("Бразилия", "Бразилиа", "Южная Америка", listOf("Бразилиа", "Сан-Паулу", "Рио-де-Жанейро", "Салвадор", "Форталеза"), listOf("бразилия", "бразилиа", "сан-паулу", "рио-де-жанейро", "рио")),
        CountryInfo("Австралия", "Канберра", "Австралия и Океания", listOf("Канберра", "Сидней", "Мельбурн", "Брисбен", "Перт"), listOf("австралия", "канберра", "сидней", "мельбурн", "перт")),
        CountryInfo("Грузия", "Тбилиси", "Евразия (Кавказ)", listOf("Тбилиси", "Батуми", "Кутаиси", "Рустави", "Гори"), listOf("грузия", "тбилиси", "батуми", "кутаиси")),
        CountryInfo("Казахстан", "Астана", "Азия", listOf("Астана", "Алматы", "Шымкент", "Караганда", "Актобе"), listOf("казахстан", "астана", "алматы", "шымкент")),
        CountryInfo("Узбекистан", "Ташкент", "Азия", listOf("Ташкент", "Самарканд", "Бухара", "Хива", "Наманган"), listOf("узбекистан", "ташкент", "самарканд", "бухара")),
        CountryInfo("Украина", "Киев", "Европа", listOf("Киев", "Харьков", "Одесса", "Днепр", "Львов"), listOf("украина", "киев", "харьков", "одесса", "львов")),
        CountryInfo("Польша", "Варшава", "Европа", listOf("Варшава", "Краков", "Вроцлав", "Гданьск", "Познань"), listOf("польша", "варшава", "краков", "гданьск")),
        CountryInfo("Нидерланды", "Амстердам", "Европа", listOf("Амстердам", "Роттердам", "Гаага", "Утрехт", "Эйндховен"), listOf("нидерланды", "голландия", "амстердам", "роттердам", "гаага")),
        CountryInfo("Швейцария", "Берн", "Европа", listOf("Берн", "Цюрих", "Женева", "Базель", "Лозанна"), listOf("швейцария", "берн", "цюрих", "женева", "базель")),
        CountryInfo("Швеция", "Стокгольм", "Европа", listOf("Стокгольм", "Гётеборг", "Мальмё", "Уппсала"), listOf("швеция", "стокгольм", "гётеборг")),
        CountryInfo("Норвегия", "Осло", "Европа", listOf("Осло", "Берген", "Тронхейм", "Ставангер"), listOf("норвегия", "осло", "берген")),
        CountryInfo("Финляндия", "Хельсинки", "Европа", listOf("Хельсинки", "Эспоо", "Тампере", "Турку"), listOf("финляндия", "хельсинки", "тампере")),
        CountryInfo("Польша / Австрия", "Вена", "Европа", listOf("Вена", "Грац", "Линц", "Зальцбург", "Инсбрук"), listOf("австрия", "вена", "зальцбург", "грац")),
        CountryInfo("Греция", "Афины", "Европа", listOf("Афины", "Салоники", "Патры", "Ираклион"), listOf("греция", "афины", "салоники")),
        CountryInfo("Португалия", "Лиссабон", "Европа", listOf("Лиссабон", "Порту", "Брага", "Коимбра"), listOf("португалия", "лиссабон", "порту")),
        CountryInfo("Египет", "Каир", "Африка", listOf("Каир", "Александрия", "Гиза", "Луксор", "Шарм-эш-Шейх"), listOf("египет", "каир", "александрия", "луксор")),
        CountryInfo("ОАЭ", "Абу-Даби", "Азия", listOf("Абу-Даби", "Дубай", "Шарджа", "Аджман"), listOf("оаэ", "эмираты", "абу-даби", "дубай", "шарджа")),
        CountryInfo("Саудовская Аравия", "Эр-Рияд", "Азия", listOf("Эр-Рияд", "Джидда", "Мекка", "Медина", "Даммам"), listOf("саудовская аравия", "эр-рияд", "джидда", "мекка", "медина")),
        CountryInfo("Таиланд", "Бангкок", "Азия", listOf("Бангкок", "Пхукет", "Чиангмай", "Паттайя"), listOf("таиланд", "тайланд", "бангкок", "пхукет", "паттайя")),
        CountryInfo("Вьетнам", "Ханой", "Азия", listOf("Ханой", "Хошимин", "Дананг", "Нячанг", "Хайфон"), listOf("вьетнам", "ханой", "хошимин", "дананг", "нячанг")),
        CountryInfo("Индонезия", "Джакарта", "Азия", listOf("Джакарта", "Сурабая", "Бандунг", "Денпасар"), listOf("индонезия", "джакарта", "бали", "сурабая")),
        CountryInfo("Сингапур", "Сингапур", "Азия", listOf("Сингапур"), listOf("сингапур")),
        CountryInfo("Малайзия", "Куала-Лумпур", "Азия", listOf("Куала-Лумпур", "Джорджтаун", "Джохор-Бару"), listOf("малайзия", "куала-лумпур")),
        CountryInfo("Аргентина", "Буэнос-Айрес", "Южная Америка", listOf("Буэнос-Айрес", "Кордова", "Росарио", "Мендоса"), listOf("аргентина", "буэнос-айрес", "кордова")),
        CountryInfo("Мексика", "Мехико", "Северная Америка", listOf("Мехико", "Гвадалахара", "Монтеррей", "Пуэбла"), listOf("мексика", "мехико", "гвадалахара", "монтеррей")),
        CountryInfo("ЮАР", "Претория", "Африка", listOf("Претория", "Йоханнесбург", "Кейптаун", "Дурбан"), listOf("юар", "южная африка", "кейптаун", "йоханнесбург", "претория"))
    ).map {
        if (it.country == "Польша / Австрия") it.copy(country = "Австрия") else it
    }

    private val quickFacts = mapOf(
        "земля" to "Земля — третья планета от Солнца, единственный известный мир с жидкой водой на поверхности и жизнью.",
        "марс" to "Марс — четвёртая планета от Солнца, известная красноватым оттенком из-за оксида железа в грунте.",
        "юпитер" to "Юпитер — крупнейшая планета Солнечной системы, газовый гигант с Большим красным пятном.",
        "солнце" to "Солнце — жёлтый карлик в центре Солнечной системы, источник света и тепла для Земли.",
        "луна" to "Луна — единственный естественный спутник Земли, вызывающий морские приливы и отливы.",
        "вода" to "Химическая формула воды — H2O. Она замерзает при 0°C и кипит при 100°C при нормальном давлении.",
        "золото" to "Золото (Au, атомный номер 79) — тяжёлый металл жёлтого цвета, устойчивый к коррозии.",
        "серебро" to "Серебро (Ag, атомный номер 47) — металл с самой высокой электропроводностью и теплопроводностью среди металлов.",
        "кислород" to "Кислород (O, атомный номер 8) — газ, составляющий около 21% атмосферы Земли и необходимый для дыхания.",
        "свет" to "Скорость света в вакууме составляет примерно 299 792 км/с.",
        "звук" to "Скорость звука в воздухе при комнатной температуре составляет около 343 м/с."
    )

    fun generateReply(input: String, botName: String): String {
        val raw = input.trim()
        val text = raw.lowercase(Locale.getDefault())

        // 1. Математические вычисления (поддержка скобок, +, -, *, /, %, ^)
        val mathResult = evaluateMath(text)
        if (mathResult != null) {
            return mathResult
        }

        // 2. Поиск по странам, столицам и городам
        val matchedCountry = findCountryMatch(text)
        if (matchedCountry != null) {
            val isCapitalQuestion = text.contains("столиц")
            val isCitiesQuestion = text.contains("город") || text.contains("города")
            return when {
                isCapitalQuestion -> "Столица страны ${matchedCountry.country} — ${matchedCountry.capital} (${matchedCountry.continent})."
                isCitiesQuestion -> "Крупные города (${matchedCountry.country}): ${matchedCountry.majorCities.joinToString(", ")}. Столица — ${matchedCountry.capital}."
                else -> "${matchedCountry.country} (${matchedCountry.continent}): столица — ${matchedCountry.capital}. Крупные города: ${matchedCountry.majorCities.joinToString(", ")}."
            }
        }

        // 3. Базовые факты о природе, космосе и веществах
        for ((key, fact) in quickFacts) {
            if (Regex("""\b${Regex.escape(key)}\w*\b""").containsMatchIn(text)) {
                return fact
            }
        }

        // 4. Диалог, время, дата, утилиты
        return when {
            listOf("привет", "здравствуй", "хай", "ку", "добрый день", "доброе утро", "добрый вечер").any { text.contains(it) } ->
                "Привет. Я $botName. Могу подсказать столицы и крупные города стран, посчитать примеры, назвать время и дату или ответить на простые вопросы."

            listOf("как дела", "как ты", "что нового").any { text.contains(it) } ->
                "Работаю стабильно и полностью локально. Спрашивай про города, страны, расчёты или факты."

            listOf("кто ты", "как тебя зовут", "твое имя", "твоё имя").any { text.contains(it) } ->
                "Я $botName — локальный офлайн-ассистент. Моё имя можно поменять в настройках."

            listOf("время", "который час", "сколько времени").any { text.contains(it) } -> {
                val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                "Текущее время: $time."
            }

            listOf("дата", "какое число", "день недели", "сегодня").any { text.contains(it) } -> {
                val date = SimpleDateFormat("dd MMMM yyyy, EEEE", Locale("ru")).format(Date())
                "Сегодня: $date."
            }

            listOf("шутк", "анекдот", "рассмеши").any { text.contains(it) } -> listOf(
                "Код работает с первого раза только тогда, когда ты забыл подключить его к экрану.",
                "Самый надёжный способ не сломать продакшн — не трогать то, что уже работает.",
                "Иногда лучший рефакторинг — это удалить лишние 300 строк."
            ).random()

            listOf("помощь", "что ты умеешь", "функции", "команды").any { text.contains(it) } ->
                "Что я умею:\n• Называть столицы и крупные города стран (например: «города Японии», «столица Бразилии»)\n• Считать выражения (например: «(120 + 45) / 5», «2 ^ 8»)\n• Подсказывать время и дату\n• Отвечать на базовые вопросы о планетах, элементах и физике"

            listOf("спасибо", "благодарю", "спс").any { text.contains(it) } ->
                "Пожалуйста. Если нужно что-то ещё — пиши."

            listOf("пока", "до свидания", "спокойной ночи").any { text.contains(it) } ->
                "До связи. История чата сохранена."

            text.endsWith("?") ->
                "Прямого ответа на этот вопрос у меня в локальной базе пока нет. Попробуй спросить про страну или город, задать пример или написать «помощь»."

            else ->
                "Принято. Уточни вопрос, попроси посчитать пример или назови страну или город."
        }
    }

    private fun findCountryMatch(text: String): CountryInfo? {
        for (info in countries) {
            if (info.aliases.any { alias -> text.contains(alias) }) {
                return info
            }
        }
        return null
    }

    private fun evaluateMath(text: String): String? {
        val cleaned = text
            .replace("сколько будет", "")
            .replace("посчитай", "")
            .replace("вычисли", "")
            .replace("х", "*")
            .replace("x", "*")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace("–", "-")
            .replace(",", ".")
            .trim()

        val exprRegex = Regex("""^[0-9+\-*/().^\s%]+$""")
        val hasOperator = cleaned.any { it in listOf('+', '-', '*', '/', '^', '%') }
        val hasDigit = cleaned.any { it.isDigit() }
        if (!hasOperator || !hasDigit || !exprRegex.matches(cleaned)) return null

        return try {
            val parser = MathParser(cleaned)
            val result = parser.parse()
            val formatted = if (result.isNaN() || result.isInfinite()) {
                return "Ошибка: деление на ноль или некорректное значение."
            } else if (result % 1.0 == 0.0 && kotlin.math.abs(result) < 1e15) {
                result.toLong().toString()
            } else {
                String.format(Locale.US, "%.4f", result).trimEnd('0').trimEnd('.')
            }
            "Ответ: $formatted"
        } catch (_: Exception) {
            null
        }
    }

    private class MathParser(private val input: String) {
        private var pos = 0

        fun parse(): Double {
            val value = parseExpression()
            skipWhitespace()
            if (pos != input.length) throw IllegalArgumentException("Unexpected char")
            return value
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        private fun parseExpression(): Double {
            var result = parseTerm()
            while (true) {
                skipWhitespace()
                if (pos >= input.length) break
                val op = input[pos]
                if (op == '+' || op == '-') {
                    pos++
                    val next = parseTerm()
                    result = if (op == '+') result + next else result - next
                } else {
                    break
                }
            }
            return result
        }

        private fun parseTerm(): Double {
            var result = parsePower()
            while (true) {
                skipWhitespace()
                if (pos >= input.length) break
                val op = input[pos]
                if (op == '*' || op == '/' || op == '%') {
                    pos++
                    val next = parsePower()
                    result = when (op) {
                        '*' -> result * next
                        '/' -> if (next == 0.0) Double.NaN else result / next
                        '%' -> if (next == 0.0) Double.NaN else result % next
                        else -> result
                    }
                } else {
                    break
                }
            }
            return result
        }

        private fun parsePower(): Double {
            var base = parseUnary()
            skipWhitespace()
            if (pos < input.length && input[pos] == '^') {
                pos++
                val exp = parsePower()
                base = Math.pow(base, exp)
            }
            return base
        }

        private fun parseUnary(): Double {
            skipWhitespace()
            if (pos < input.length) {
                if (input[pos] == '+') {
                    pos++
                    return parseUnary()
                }
                if (input[pos] == '-') {
                    pos++
                    return -parseUnary()
                }
            }
            return parsePrimary()
        }

        private fun parsePrimary(): Double {
            skipWhitespace()
            if (pos < input.length && input[pos] == '(') {
                pos++
                val value = parseExpression()
                skipWhitespace()
                if (pos >= input.length || input[pos] != ')') throw IllegalArgumentException("Missing )")
                pos++
                return value
            }
            val start = pos
            while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) {
                pos++
            }
            if (start == pos) throw IllegalArgumentException("Number expected")
            return input.substring(start, pos).toDouble()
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
                    primary = AeroPalette.AccentBlueDark,
                    onPrimary = Color.White,
                    secondaryContainer = AeroPalette.GlassDark,
                    onSecondaryContainer = AeroPalette.TextDarkPrimary,
                    background = AeroPalette.DarkTop,
                    surface = AeroPalette.GlassDark,
                    onSurface = AeroPalette.TextDarkPrimary,
                    onSurfaceVariant = AeroPalette.TextDarkSecondary
                )
            } else {
                lightColorScheme(
                    primary = AeroPalette.AccentBlue,
                    onPrimary = Color.White,
                    secondaryContainer = AeroPalette.GlassLight,
                    onSecondaryContainer = AeroPalette.TextLightPrimary,
                    background = AeroPalette.LightTop,
                    surface = AeroPalette.GlassLight,
                    onSurface = AeroPalette.TextLightPrimary,
                    onSurfaceVariant = AeroPalette.TextLightSecondary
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
fun AeroDreamyBackdrop(
    isDarkTheme: Boolean,
    content: @Composable BoxScope.() -> Unit
) {
    val gradient = if (isDarkTheme) {
        Brush.verticalGradient(listOf(AeroPalette.DarkTop, AeroPalette.DarkMid, AeroPalette.DarkBottom))
    } else {
        Brush.verticalGradient(listOf(AeroPalette.LightTop, AeroPalette.LightMid, AeroPalette.LightBottom))
    }

    val skyGlow = if (isDarkTheme) Color(0x2629B6F6) else Color(0x5280D8FF)
    val mintGlow = if (isDarkTheme) Color(0x221DE9B6) else Color(0x4D80F5D2)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(gradient)
    ) {
        Box(
            modifier = Modifier
                .size(260.dp)
                .offset(x = (-50).dp, y = (-30).dp)
                .background(Brush.radialGradient(listOf(skyGlow, Color.Transparent)), RoundedCornerShape(999.dp))
        )
        Box(
            modifier = Modifier
                .size(300.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 70.dp, y = 60.dp)
                .background(Brush.radialGradient(listOf(mintGlow, Color.Transparent)), RoundedCornerShape(999.dp))
        )
        content()
    }
}

// --- СТЕКЛЯННАЯ ПОВЕРХНОСТЬ ---
fun Modifier.glassPanel(
    shape: RoundedCornerShape,
    isDarkTheme: Boolean,
    subtle: Boolean = false
): Modifier {
    val fill = when {
        isDarkTheme && subtle -> AeroPalette.GlassDarkSubtle
        isDarkTheme -> AeroPalette.GlassDark
        subtle -> AeroPalette.GlassLightSubtle
        else -> AeroPalette.GlassLight
    }
    val border = if (isDarkTheme) AeroPalette.BorderDark else AeroPalette.BorderLight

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
                            ChatMessage(
                                text = "Привет. Я $botName. Спроси про страны и города, вычисли пример или напиши «помощь».",
                                isUser = false
                            )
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
                            ChatMessage(text = "История очищена.", isUser = false)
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
        scrimColor = Color(0x2E0B2239),
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = if (isDarkTheme) Color(0xEB0C2032) else Color(0xF0F5FBFF)
            ) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "История чатов",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = {
                        val newChat = ChatSession(
                            title = "Новый чат",
                            messages = listOf(
                                ChatMessage(text = "Новый диалог с $botName.", isUser = false)
                            )
                        )
                        sessions.add(0, newChat)
                        currentSessionIndex = 0
                        storage.saveSessions(sessions)
                        scope.launch { drawerState.close() }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Новый чат")
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))

                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(sessions.size) { index ->
                        val session = sessions[index]
                        NavigationDrawerItem(
                            label = {
                                Text(
                                    text = session.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            selected = index == safeIndex,
                            onClick = {
                                currentSessionIndex = index
                                scope.launch { drawerState.close() }
                            },
                            shape = RoundedCornerShape(12.dp),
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
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(20.dp)) },
                    label = { Text("Настройки", style = MaterialTheme.typography.bodyMedium) },
                    selected = false,
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        scope.launch { drawerState.close() }
                        showSettings = true
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    ) {
        AeroDreamyBackdrop(isDarkTheme = isDarkTheme) {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .glassPanel(RoundedCornerShape(16.dp), isDarkTheme, subtle = false)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Default.Menu, contentDescription = "Меню", modifier = Modifier.size(22.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = botName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isTyping) "печатает..." else "офлайн база знаний",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { showSettings = true }) {
                                Icon(Icons.Default.Settings, contentDescription = "Настройки", modifier = Modifier.size(22.dp))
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
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        val messages = currentSession?.messages ?: emptyList()
                        items(messages, key = { it.id }) { msg ->
                            LucidMessageBubble(message = msg, isDarkTheme = isDarkTheme)
                        }
                    }

                    // Тонкая нижняя панель с квадратной кнопкой отправки без градиента
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .glassPanel(RoundedCornerShape(14.dp), isDarkTheme, subtle = false)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = {
                                Text(
                                    "Сообщение...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(lineHeight = 18.sp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp, max = 96.dp),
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
                        val sendColor = if (isDarkTheme) AeroPalette.AccentBlueDark else AeroPalette.AccentBlue
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(sendColor)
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
                                            delay(250)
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
                                modifier = Modifier.size(18.dp)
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
        topStart = 16.dp,
        topEnd = 16.dp,
        bottomStart = if (message.isUser) 16.dp else 4.dp,
        bottomEnd = if (message.isUser) 4.dp else 16.dp
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
    ) {
        if (message.isUser) {
            val userBubbleColor = if (isDarkTheme) AeroPalette.AccentBlueDark else AeroPalette.AccentBlue
            Column(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(bubbleShape)
                    .background(userBubbleColor)
                    .padding(horizontal = 13.dp, vertical = 9.dp)
            ) {
                Text(
                    text = message.text,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp)
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = timeStr,
                    color = Color.White.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .glassPanel(bubbleShape, isDarkTheme, subtle = true)
                    .padding(horizontal = 13.dp, vertical = 9.dp)
            ) {
                Text(
                    text = message.text,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp)
                )
                Spacer(Modifier.height(3.dp))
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

    AeroDreamyBackdrop(isDarkTheme = isDarkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .glassPanel(RoundedCornerShape(16.dp), isDarkTheme, subtle = false)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", modifier = Modifier.size(22.dp))
                        }
                        Text(
                            text = "Настройки",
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
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(16.dp), isDarkTheme, subtle = false)
                        .padding(14.dp)
                ) {
                    Text("Имя ассистента", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = tempName,
                        onValueChange = {
                            tempName = it
                            if (it.isNotBlank()) onBotNameChange(it.trim())
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(16.dp), isDarkTheme, subtle = false)
                        .clickable { onThemeChange(!isDarkTheme) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Тёмная тема", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Тёмное стекло и глубокий синий фон",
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
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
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
                text = { Text("История чатов очищена.") }
            )
        }
    }
}
