package com.example.lucidliveai

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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

private object GlassColors {
    val LightBg = Brush.verticalGradient(listOf(Color(0xFFE6F5FF), Color(0xFFEAFDF8), Color(0xFFF8FCFF)))
    val DarkBg = Brush.verticalGradient(listOf(Color(0xFF07131F), Color(0xFF0C2032), Color(0xFF071019)))

    val GlassLight = Color(0xCCFFFFFF)
    val GlassLightSubtle = Color(0x9EFFFFFF)
    val GlassDark = Color(0xA612273B)
    val GlassDarkSubtle = Color(0x7A0E1E2E)

    val Sky = Color(0xFF2898FF)
    val Mint = Color(0xFF14C9A4)
    val Iris = Color(0xFF6A8CFF)

    val LightText = Color(0xFF0D2236)
    val LightSub = Color(0xFF4D6B82)
    val DarkText = Color(0xFFF0F8FF)
    val DarkSub = Color(0xFF9EC0D8)
}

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

class LucidStorage(context: Context) {
    private val prefs = context.getSharedPreferences("lucidlive_ai_prefs", Context.MODE_PRIVATE)

    var botName: String
        get() = prefs.getString("bot_name", "LucidLive AI") ?: "LucidLive AI"
        set(value) = prefs.edit().putString("bot_name", value).apply()

    var isDark: Boolean
        get() = prefs.getBoolean("dark_theme", false)
        set(value) = prefs.edit().putBoolean("dark_theme", value).apply()

    fun saveSessions(sessions: List<ChatSession>) {
        val arr = JSONArray()
        for (s in sessions) {
            val sObj = JSONObject().apply {
                put("id", s.id)
                put("title", s.title)
                put("updatedAt", s.updatedAt)
                val mArr = JSONArray()
                for (m in s.messages) {
                    mArr.put(JSONObject().apply {
                        put("id", m.id)
                        put("text", m.text)
                        put("isUser", m.isUser)
                        put("timestamp", m.timestamp)
                    })
                }
                put("messages", mArr)
            }
            arr.put(sObj)
        }
        prefs.edit().putString("chat_sessions", arr.toString()).apply()
    }

    fun loadSessions(): MutableList<ChatSession> {
        val raw = prefs.getString("chat_sessions", null) ?: return mutableListOf()
        val result = mutableListOf<ChatSession>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val sObj = arr.getJSONObject(i)
                val msgs = mutableListOf<ChatMessage>()
                val mArr = sObj.getJSONArray("messages")
                for (j in 0 until mArr.length()) {
                    val mObj = mArr.getJSONObject(j)
                    msgs.add(
                        ChatMessage(
                            id = mObj.getString("id"),
                            text = mObj.getString("text"),
                            isUser = mObj.getBoolean("isUser"),
                            timestamp = mObj.getLong("timestamp")
                        )
                    )
                }
                result.add(
                    ChatSession(
                        id = sObj.getString("id"),
                        title = sObj.getString("title"),
                        messages = msgs,
                        updatedAt = sObj.getLong("updatedAt")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return result
    }
}

object LucidBrain {
    data class Country(val name: String, val capital: String, val cities: List<String>, val keys: List<String>)
    data class Person(val name: String, val bio: String, val keys: List<String>)
    data class FactItem(val info: String, val keys: List<String>)

    private val countries = listOf(
        Country("Азербайджан", "Баку", listOf("Баку", "Гянджа", "Сумгаит", "Ленкорань", "Шеки", "Мингечевир"), listOf("азербайджан", "баку", "гянджа", "сумгаит")),
        Country("Россия", "Москва", listOf("Москва", "Санкт-Петербург", "Новосибирск", "Екатеринбург", "Казань", "Нижний Новгород", "Сочи", "Владивосток"), listOf("россия", "рф", "москва", "петербург", "питер", "новосибирск", "казань", "сочи")),
        Country("Китай", "Пекин", listOf("Пекин", "Шанхай", "Гуанчжоу", "Шэньчжэнь", "Чэнду", "Сиань", "Ханчжоу", "Гонконг"), listOf("китай", "кнр", "пекин", "шанхай", "гуанчжоу", "шэньчжэнь", "чэнду", "гонконг")),
        Country("США", "Вашингтон", listOf("Вашингтон", "Нью-Йорк", "Лос-Анджелес", "Чикаго", "Сан-Франциско", "Майами", "Сиэтл"), listOf("сша", "америка", "вашингтон", "нью-йорк", "лос-анджелес", "чикаго", "майами")),
        Country("Япония", "Токио", listOf("Токио", "Осака", "Киото", "Иокогама", "Саппоро", "Нагоя"), listOf("япония", "токио", "осака", "киото", "иокогама")),
        Country("Германия", "Берлин", listOf("Берлин", "Мюнхен", "Гамбург", "Франкфурт", "Кёльн", "Штутгарт"), listOf("германия", "берлин", "мюнхен", "гамбург", "франкфурт")),
        Country("Франция", "Париж", listOf("Париж", "Марсель", "Лион", "Тулуза", "Ницца"), listOf("франция", "париж", "марсель", "лион", "ницца")),
        Country("Великобритания", "Лондон", listOf("Лондон", "Манчестер", "Бирмингем", "Ливерпуль", "Эдинбург"), listOf("великобритания", "англия", "лондон", "манчестер", "эдинбург")),
        Country("Италия", "Рим", listOf("Рим", "Милан", "Неаполь", "Турин", "Флоренция", "Венеция"), listOf("италия", "рим", "милан", "неаполь", "флоренция", "венеция")),
        Country("Испания", "Мадрид", listOf("Мадрид", "Барселона", "Валенсия", "Севилья", "Малага"), listOf("испания", "мадрид", "барселона", "валенсия")),
        Country("Турция", "Анкара", listOf("Анкара", "Стамбул", "Измир", "Анталья", "Бурса"), listOf("турция", "анкара", "стамбул", "измир", "анталья")),
        Country("Южная Корея", "Сеул", listOf("Сеул", "Пусан", "Инчхон", "Тэгу", "Кванджу"), listOf("южная корея", "корея", "сеул", "пусан", "инчхон")),
        Country("Индия", "Нью-Дели", listOf("Нью-Дели", "Мумбаи", "Бангалор", "Ченнаи", "Калькутта"), listOf("индия", "дели", "мумбаи", "бангалор")),
        Country("Канада", "Оттава", listOf("Оттава", "Торонто", "Ванкувер", "Монреаль", "Калгари"), listOf("канада", "оттава", "торонто", "ванкувер", "монреаль")),
        Country("Бразилия", "Бразилиа", listOf("Бразилиа", "Сан-Паулу", "Рио-де-Жанейро", "Салвадор"), listOf("бразилия", "бразилиа", "сан-паулу", "рио")),
        Country("Австралия", "Канберра", listOf("Канберра", "Сидней", "Мельбурн", "Брисбен", "Перт"), listOf("австралия", "канберра", "сидней", "мельбурн")),
        Country("Грузия", "Тбилиси", listOf("Тбилиси", "Батуми", "Кутаиси", "Рустави"), listOf("грузия", "тбилиси", "батуми", "кутаиси")),
        Country("Казахстан", "Астана", listOf("Астана", "Алматы", "Шымкент", "Караганда"), listOf("казахстан", "астана", "алматы", "шымкент")),
        Country("Узбекистан", "Ташкент", listOf("Ташкент", "Самарканд", "Бухара", "Хива"), listOf("узбекистан", "ташкент", "самарканд", "бухара")),
        Country("ОАЭ", "Абу-Даби", listOf("Абу-Даби", "Дубай", "Шарджа"), listOf("оаэ", "эмираты", "абу-даби", "дубай", "шарджа")),
        Country("Египет", "Каир", listOf("Каир", "Александрия", "Гиза", "Луксор"), listOf("египет", "каир", "александрия", "луксор")),
        Country("Таиланд", "Бангкок", listOf("Бангкок", "Пхукет", "Чиангмай", "Паттайя"), listOf("таиланд", "тайланд", "бангкок", "пхукет")),
        Country("Вьетнам", "Ханой", listOf("Ханой", "Хошимин", "Дананг", "Нячанг"), listOf("вьетнам", "ханой", "хошимин", "дананг", "нячанг")),
        Country("Швейцария", "Берн", listOf("Берн", "Цюрих", "Женева", "Базель"), listOf("швейцария", "берн", "цюрих", "женева")),
        Country("Нидерланды", "Амстердам", listOf("Амстердам", "Роттердам", "Гаага", "Утрехт"), listOf("нидерланды", "голландия", "амстердам", "роттердам", "гаага")),
        Country("Швеция", "Стокгольм", listOf("Стокгольм", "Гётеборг", "Мальмё"), listOf("швеция", "стокгольм", "гётеборг")),
        Country("Норвегия", "Осло", listOf("Осло", "Берген", "Тронхейм"), listOf("норвегия", "осло", "берген")),
        Country("Финляндия", "Хельсинки", listOf("Хельсинки", "Эспоо", "Тампере"), listOf("финляндия", "хельсинки", "тампере")),
        Country("Австрия", "Вена", listOf("Вена", "Грац", "Линц", "Зальцбург"), listOf("австрия", "вена", "зальцбург")),
        Country("Польша", "Варшава", listOf("Варшава", "Краков", "Вроцлав", "Гданьск"), listOf("польша", "варшава", "краков", "гданьск")),
        Country("Аргентина", "Буэнос-Айрес", listOf("Буэнос-Айрес", "Кордова", "Росарио"), listOf("аргентина", "буэнос-айрес")),
        Country("Мексика", "Мехико", listOf("Мехико", "Гвадалахара", "Монтеррей"), listOf("мексика", "мехико", "гвадалахара")),
        Country("ЮАР", "Претория", listOf("Претория", "Йоханнесбург", "Кейптаун", "Дурбан"), listOf("юар", "южная африка", "кейптаун", "йоханнесбург"))
    )

    private val people = listOf(
        Person("Альберт Эйнштейн", "Физик-теоретик, автор теорий относительности (СТО и ОТО) и уравнения E = mc², лауреат Нобелевской премии по физике.", listOf("эйнштейн", "альберт эйнштейн")),
        Person("Исаак Ньютон", "Физик и математик, сформулировавший закон всемирного тяготения и три закона механики, один из создателей матанализа.", listOf("ньютон", "исаак ньютон")),
        Person("Никола Тесла", "Изобретатель и инженер, внёсший ключевой вклад в развитие систем переменного тока и электротехники.", listOf("тесла", "никола тесла")),
        Person("Мария Кюри", "Физик и химик, первооткрыватель полония и радия, первая женщина — лауреат Нобелевской премии и единственный лауреат в двух разных науках.", listOf("кюри", "мария кюри", "склодовская")),
        Person("Леонардо да Винчи", "Художник, учёный и изобретатель эпохи Возрождения, автор «Моны Лизы» и «Тайной вечери».", listOf("да винчи", "леонардо да винчи", "леонардо")),
        Person("Уильям Шекспир", "Драматург и поэт, автор «Гамлета», «Ромео и Джульетты», «Макбета» и «Отелло».", listOf("шекспир", "уильям шекспир")),
        Person("Алан Тьюринг", "Математик и криптограф, один из основоположников информатики и искусственного интеллекта, автор теста Тьюринга.", listOf("тьюринг", "алан тьюринг")),
        Person("Ада Лавлейс", "Математик, написавшая первый алгоритм для аналитической машины Чарльза Бэббиджа.", listOf("лавлейс", "ада лавлейс")),
        Person("Стив Джобс", "Предприниматель и сооснователь Apple, сыгравший ключевую роль в популяризации персональных компьютеров и смартфонов.", listOf("джобс", "стив джобс")),
        Person("Билл Гейтс", "Предприниматель и сооснователь Microsoft, один из создателей массового рынка ПО для ПК.", listOf("гейтс", "билл гейтс")),
        Person("Илон Маск", "Предприниматель и инженер, руководитель SpaceX и Tesla.", listOf("маск", "илон маск")),
        Person("Чарльз Дарвин", "Натуралист, автор теории естественного отбора и эволюции видов («Происхождение видов», 1859).", listOf("дарвин", "чарльз дарвин")),
        Person("Галилео Галилей", "Астроном и физик, открывший четыре крупных спутника Юпитера и поддержавший гелиоцентрическую систему.", listOf("галилей", "галилео галилей")),
        Person("Михаил Ломоносов", "Учёный-энциклопедист с вкладом в химию, физику, астрономию, литературу и развитие образования.", listOf("ломоносов", "михаил ломоносов")),
        Person("Фёдор Достоевский", "Писатель и мыслитель, автор романов «Преступление и наказание», «Идиот» и «Братья Карамазовы».", listOf("достоевский", "фёдор достоевский", "федор достоевский")),
        Person("Лев Толстой", "Писатель, автор романов-эпопей «Война и мир» и «Анна Каренина».", listOf("толстой", "лев толстой")),
        Person("Низами Гянджеви", "Поэт и мыслитель из Гянджи, автор поэмы «Лейли и Меджнун» и цикла «Хамсе».", listOf("низами", "низами гянджеви")),
        Person("Вольфганг Амадей Моцарт", "Композитор классической эпохи, автор опер «Дон Жуан», «Волшебная флейта» и десятков симфоний.", listOf("моцарт", "амадей моцарт")),
        Person("Людвиг ван Бетховен", "Композитор и пианист на стыке классицизма и романтизма, автор девяти симфоний и «Лунной сонаты».", listOf("бетховен", "людвиг ван бетховен")),
        Person("Фрида Кало", "Мексиканская художница, известная яркими символическими автопортретами.", listOf("фрида кало", "фрида"))
    )

    private val facts = listOf(
        FactItem("Земля — 3-я планета от Солнца, единственный известный мир с жидкой водой на поверхности и жизнью; год длится ~365.25 суток.", listOf("земля", "планета земля")),
        FactItem("Марс — 4-я планета от Солнца с красноватым грунтом из-за оксида железа; год длится ~687 земных суток.", listOf("марс")),
        FactItem("Юпитер — крупнейшая планета Солнечной системы, газовый гигант с Большим красным пятном.", listOf("юпитер")),
        FactItem("Сатурн известен яркой системой колец из водяного льда, камня и космической пыли.", listOf("сатурн")),
        FactItem("Нептун — самая дальняя крупная планета Солнечной системы, где дуют сверхзвуковые ветры.", listOf("нептун")),
        FactItem("Солнце — жёлтый карлик в центре системы; свет от него летит до Земли около 8 минут 20 секунд.", listOf("солнце")),
        FactItem("Луна — единственный естественный спутник Земли, вызывающий морские приливы.", listOf("луна")),
        FactItem("Чёрная дыра — область пространства-времени с гравитацией настолько сильной, что её не покидает даже свет за горизонтом событий.", listOf("чёрная дыра", "черная дыра", "черные дыры", "чёрные дыры")),
        FactItem("Вода (H₂O) состоит из двух атомов водорода и одного кислорода; при замерзании расширяется.", listOf("вода", "h2o", "h₂o")),
        FactItem("Кислород (O, №8) составляет около 21% атмосферы Земли и необходим для дыхания и горения.", listOf("кислород")),
        FactItem("Золото (Au, №79) — плотный ковкий металл, который почти не окисляется и не тускнеет на воздухе.", listOf("золото")),
        FactItem("Серебро (Ag, №47) обладает самой высокой электро- и теплопроводностью среди чистых металлов.", listOf("серебро")),
        FactItem("Скорость света в вакууме — около 299 792 км/с.", listOf("свет", "скорость света")),
        FactItem("Скорость звука в сухом воздухе при ~20°C — около 343 м/с, в воде — примерно в 4 раза выше.", listOf("звук", "скорость звука")),
        FactItem("ДНК хранит генетическую инструкцию развития и работы всех известных живых организмов.", listOf("днк"))
    )

    private val jokes = listOf(
        "Современный анекдот: открыл код в 23:55 с мыслью «поправлю одну строчку», а в 02:10 уже споришь с компилятором о смысле жизни.",
        "Шутка: ИИ спрашивает: «Объяснить проще?» Пользователь: «Да». ИИ: «Нажми кнопку и не трогай».",
        "Анекдот: разработчик заходит в магазин: «Килограмм яблок. Если будут помидоры — возьми десять». Взял десять помидоров, потому что яблок не было.",
        "Шутка: батарея на 100% держится полдня, а с 15% до 1% умеет телепортироваться за две минуты до выхода.",
        "Современный анекдот: файл `final_v3_REAL_last_new.kt` появился только потому, что предыдущий «последний» внезапно всё сломал."
    )

    private val trivia = listOf(
        "У осьминога три сердца и голубая кровь на основе меди.",
        "Венера вращается вокруг своей оси в обратную сторону медленнее, чем делает оборот вокруг Солнца.",
        "Натуральный мёд при герметичном хранении может не портиться тысячи лет.",
        "У большинства жирафов в шее 7 шейных позвонков — как и у человека, просто каждый очень вытянут.",
        "Молния нагревает воздух вдоль канала до 20 000–30 000 °C."
    )

    fun reply(input: String, botName: String): String {
        val text = input.trim().lowercase(Locale.getDefault())
        if (text.isEmpty()) return "Напиши вопрос или команду."

        evalMath(text)?.let { return it }

        if (listOf("шутк", "анекдот", "рассмеши", "прикол").any { text.contains(it) }) {
            return jokes.random()
        }
        if (listOf("факт", "интересно").any { text.contains(it) }) {
            facts.firstOrNull { f -> f.keys.any { text.contains(it) } }?.let { return it.info }
            return "Факт: ${trivia.random()}"
        }

        people.firstOrNull { p -> p.keys.any { text.contains(it) } }?.let {
            return "${it.name} — ${it.bio}"
        }

        countries.firstOrNull { c -> c.keys.any { text.contains(it) } }?.let { c ->
            return when {
                text.contains("столиц") -> "Столица страны ${c.name} — ${c.capital}."
                text.contains("город") -> "Крупные города (${c.name}): ${c.cities.joinToString(", ")}. Столица — ${c.capital}."
                else -> "${c.name}: столица — ${c.capital}. Крупные города: ${c.cities.joinToString(", ")}."
            }
        }

        facts.firstOrNull { f -> f.keys.any { text.contains(it) } }?.let { return it.info }

        return when {
            listOf("привет", "здравствуй", "хай", "ку", "добрый").any { text.contains(it) } ->
                "Привет. Я $botName. Спроси про страны и города, известных людей, факты, примеры, время/дату или анекдот."
            listOf("как дела", "как ты").any { text.contains(it) } ->
                "Работаю в offline mode. Задавай вопрос или пример."
            listOf("кто ты", "как тебя зовут", "имя").any { text.contains(it) } ->
                "Я $botName — локальный офлайн-ассистент. Имя можно сменить в настройках."
            listOf("время", "который час", "сколько времени").any { text.contains(it) } ->
                "Время: ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())}."
            listOf("дата", "какое число", "день недели", "сегодня").any { text.contains(it) } ->
                "Сегодня: ${SimpleDateFormat("dd MMMM yyyy, EEEE", Locale("ru")).format(Date())}."
            listOf("помощь", "что ты умеешь", "функции").any { text.contains(it) } ->
                "Умею: страны и города, известные люди, факты, анекдоты, дата/время и вычисления вроде «(18 + 12) * 3» или «2 ^ 8»."
            listOf("спасибо", "спс", "благодарю").any { text.contains(it) } ->
                "Пожалуйста. Что ещё проверить?"
            else ->
                "В офлайн-базе прямого ответа пока нет. Попробуй спросить про страну, город, известного человека, факт, анекдот или пример."
        }
    }

    private fun evalMath(text: String): String? {
        val cleaned = text
            .replace("сколько будет", "")
            .replace("посчитай", "")
            .replace("вычисли", "")
            .replace("х", "*").replace("x", "*").replace("×", "*")
            .replace("÷", "/").replace("−", "-").replace("–", "-")
            .replace(",", ".").trim()

        if (!cleaned.matches(Regex("""^[0-9+\-*/().^\s%]+$"""))) return null
        if (!cleaned.any { it.isDigit() } || !cleaned.any { it in listOf('+', '-', '*', '/', '^', '%') }) return null

        return try {
            val res = ExprParser(cleaned).parse()
            if (res.isNaN() || res.isInfinite()) "Ошибка вычисления."
            else if (res % 1.0 == 0.0 && kotlin.math.abs(res) < 1e15) "Ответ: ${res.toLong()}"
            else "Ответ: ${String.format(Locale.US, "%.4f", res).trimEnd('0').trimEnd('.')}"
        } catch (_: Exception) {
            null
        }
    }

    private class ExprParser(private val s: String) {
        private var i = 0
        fun parse(): Double {
            val v = expr()
            skip()
            if (i != s.length) throw IllegalArgumentException()
            return v
        }
        private fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun expr(): Double {
            var r = term()
            while (true) {
                skip()
                if (i >= s.length) break
                when (s[i]) {
                    '+' -> { i++; r += term() }
                    '-' -> { i++; r -= term() }
                    else -> break
                }
            }
            return r
        }
        private fun term(): Double {
            var r = pow()
            while (true) {
                skip()
                if (i >= s.length) break
                when (s[i]) {
                    '*' -> { i++; r *= pow() }
                    '/' -> { i++; val d = pow(); r = if (d == 0.0) Double.NaN else r / d }
                    '%' -> { i++; val d = pow(); r = if (d == 0.0) Double.NaN else r % d }
                    else -> break
                }
            }
            return r
        }
        private fun pow(): Double {
            var b = unary()
            skip()
            if (i < s.length && s[i] == '^') { i++; b = Math.pow(b, pow()) }
            return b
        }
        private fun unary(): Double {
            skip()
            if (i < s.length && s[i] == '+') { i++; return unary() }
            if (i < s.length && s[i] == '-') { i++; return -unary() }
            return primary()
        }
        private fun primary(): Double {
            skip()
            if (i < s.length && s[i] == '(') {
                i++
                val v = expr()
                skip()
                if (i >= s.length || s[i] != ')') throw IllegalArgumentException()
                i++
                return v
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (start == i) throw IllegalArgumentException()
            return s.substring(start, i).toDouble()
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = LucidStorage(this)

        setContent {
            var isDark by remember { mutableStateOf(storage.isDark) }
            var botName by remember { mutableStateOf(storage.botName) }

            val scheme = if (isDark) {
                darkColorScheme(
                    primary = GlassColors.Sky,
                    onPrimary = Color.White,
                    background = Color(0xFF07131F),
                    surface = GlassColors.GlassDark,
                    onSurface = GlassColors.DarkText,
                    onSurfaceVariant = GlassColors.DarkSub
                )
            } else {
                lightColorScheme(
                    primary = GlassColors.Sky,
                    onPrimary = Color.White,
                    background = Color(0xFFE6F5FF),
                    surface = GlassColors.GlassLight,
                    onSurface = GlassColors.LightText,
                    onSurfaceVariant = GlassColors.LightSub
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

private fun Modifier.glassBox(shape: RoundedCornerShape, isDark: Boolean, subtle: Boolean = false): Modifier {
    val fill = when {
        isDark && subtle -> GlassColors.GlassDarkSubtle
        isDark -> GlassColors.GlassDark
        subtle -> GlassColors.GlassLightSubtle
        else -> GlassColors.GlassLight
    }
    val border = if (isDark) Color(0x4D8CEBFF) else Color(0xC8FFFFFF)
    return this.clip(shape).background(fill).border(1.dp, border, shape)
}

@Composable
private fun fieldColors(isDark: Boolean): TextFieldColors {
    val fg = if (isDark) GlassColors.DarkText else GlassColors.LightText
    val sub = if (isDark) GlassColors.DarkSub else GlassColors.LightSub
    return TextFieldDefaults.colors(
        focusedTextColor = fg,
        unfocusedTextColor = fg,
        focusedPlaceholderColor = sub,
        unfocusedPlaceholderColor = sub,
        cursorColor = GlassColors.Mint,
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        focusedBorderColor = Color.Transparent,
        unfocusedBorderColor = Color.Transparent
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LucidApp(
    storage: LucidStorage,
    botName: String,
    onBotNameChange: (String) -> Unit,
    isDark: Boolean,
    onThemeChange: (Boolean) -> Unit
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val anim = rememberInfiniteTransition(label = "send")
    val shift by anim.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "shift"
    )
    val sendBrush = Brush.linearGradient(
        colors = listOf(GlassColors.Sky, GlassColors.Mint, GlassColors.Iris),
        start = Offset(shift * 0.2f, 0f),
        end = Offset(160f + shift, 90f)
    )

    val sessions = remember {
        mutableStateListOf<ChatSession>().apply {
            val saved = storage.loadSessions()
            if (saved.isEmpty()) {
                add(ChatSession(title = "Новый чат", messages = listOf(ChatMessage("Привет. Я $botName.", false))))
            } else {
                addAll(saved)
            }
        }
    }

    var sessionIdx by remember { mutableIntStateOf(0) }
    var inSettings by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var typing by remember { mutableStateOf(false) }

    val idx = sessionIdx.coerceIn(0, (sessions.size - 1).coerceAtLeast(0))
    val current = sessions.getOrNull(idx)
    val listState = rememberLazyListState()

    val fg = if (isDark) GlassColors.DarkText else GlassColors.LightText
    val sub = if (isDark) GlassColors.DarkSub else GlassColors.LightSub

    LaunchedEffect(current?.messages?.size, typing, idx) {
        val n = current?.messages?.size ?: 0
        if (n > 0) listState.animateScrollToItem(n - 1)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) GlassColors.DarkBg else GlassColors.LightBg)
    ) {
        if (inSettings) {
            SettingsView(
                botName = botName,
                onBotNameChange = onBotNameChange,
                isDark = isDark,
                onThemeChange = onThemeChange,
                onClear = {
                    sessions.clear()
                    sessions.add(ChatSession(title = "Новый чат", messages = listOf(ChatMessage("История очищена.", false))))
                    sessionIdx = 0
                    storage.saveSessions(sessions)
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
                    drawerContentColor = fg
                ) {
                    Spacer(Modifier.height(14.dp))
                    Text("История чатов", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = fg, modifier = Modifier.padding(horizontal = 16.dp))
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            sessions.add(0, ChatSession(title = "Новый чат", messages = listOf(ChatMessage("Новый чат с $botName.", false))))
                            sessionIdx = 0
                            storage.saveSessions(sessions)
                            scope.launch { drawerState.close() }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    ) {
                        Icon(Icons.Rounded.AddComment, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Новый чат")
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = fg.copy(alpha = 0.12f))

                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(sessions.size) { i ->
                            val s = sessions[i]
                            NavigationDrawerItem(
                                label = { Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = fg) },
                                selected = i == idx,
                                onClick = { sessionIdx = i; scope.launch { drawerState.close() } },
                                shape = RoundedCornerShape(14.dp),
                                colors = NavigationDrawerItemDefaults.colors(
                                    selectedContainerColor = GlassColors.Sky.copy(alpha = 0.22f),
                                    unselectedContainerColor = Color.Transparent,
                                    selectedTextColor = fg,
                                    unselectedTextColor = fg
                                ),
                                badge = {
                                    if (sessions.size > 1) {
                                        IconButton(
                                            onClick = {
                                                sessions.removeAt(i)
                                                sessionIdx = sessionIdx.coerceAtMost((sessions.size - 1).coerceAtLeast(0))
                                                storage.saveSessions(sessions)
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, "Удалить", tint = sub, modifier = Modifier.size(17.dp))
                                        }
                                    }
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
                        shape = RoundedCornerShape(14.dp),
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent, unselectedTextColor = fg),
                        onClick = { scope.launch { drawerState.close() }; inSettings = true },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .glassBox(RoundedCornerShape(20.dp), isDark)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Rounded.MenuOpen, "Меню", tint = fg, modifier = Modifier.size(22.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(botName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = fg)
                            Text(if (typing) "typing..." else "offline mode", style = MaterialTheme.typography.labelSmall, color = sub)
                        }
                        IconButton(onClick = { inSettings = true }) {
                            Icon(Icons.Rounded.Tune, "Настройки", tint = fg, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            ) { pad ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(pad)
                        .imePadding()
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        val msgs = current?.messages ?: emptyList()
                        items(msgs, key = { it.id }) { m ->
                            val shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (m.isUser) 18.dp else 5.dp,
                                bottomEnd = if (m.isUser) 5.dp else 18.dp
                            )
                            val time = remember(m.timestamp) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(m.timestamp)) }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (m.isUser) Arrangement.End else Arrangement.Start
                            ) {
                                val bubbleMod = if (m.isUser) {
                                    Modifier
                                        .widthIn(max = 300.dp)
                                        .clip(shape)
                                        .background(Brush.linearGradient(listOf(GlassColors.Sky, GlassColors.Mint)))
                                        .border(1.dp, Color(0x77FFFFFF), shape)
                                } else {
                                    Modifier
                                        .widthIn(max = 300.dp)
                                        .glassBox(shape, isDark, subtle = true)
                                }

                                Column(modifier = bubbleMod.padding(horizontal = 13.dp, vertical = 9.dp)) {
                                    Text(
                                        text = m.text,
                                        color = if (m.isUser) Color.White else fg,
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp)
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = time,
                                        color = if (m.isUser) Color.White.copy(alpha = 0.8f) else sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.align(Alignment.End)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .glassBox(RoundedCornerShape(999.dp), isDark)
                            .padding(start = 12.dp, end = 5.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = { Text("Напиши вопрос...", style = MaterialTheme.typography.bodyMedium, color = sub) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = fg, lineHeight = 17.sp),
                            modifier = Modifier.weight(1f).heightIn(min = 36.dp, max = 80.dp),
                            maxLines = 3,
                            colors = fieldColors(isDark)
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .width(52.dp)
                                .height(34.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(sendBrush)
                                .border(1.dp, Color(0x88FFFFFF), RoundedCornerShape(999.dp))
                                .clickable {
                                    val q = input.trim()
                                    val s = sessions.getOrNull(idx)
                                    if (q.isNotEmpty() && s != null && !typing) {
                                        input = ""
                                        val title = if (s.title == "Новый чат") q.take(25) else s.title
                                        val withUser = s.copy(title = title, messages = s.messages + ChatMessage(q, true))
                                        sessions[idx] = withUser
                                        storage.saveSessions(sessions)

                                        scope.launch {
                                            typing = true
                                            delay(200)
                                            val ans = LucidBrain.reply(q, botName)
                                            val latest = sessions.getOrNull(idx) ?: withUser
                                            sessions[idx] = latest.copy(messages = latest.messages + ChatMessage(ans, false))
                                            storage.saveSessions(sessions)
                                            typing = false
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, "Отправить", tint = Color.White, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsView(
    botName: String,
    onBotNameChange: (String) -> Unit,
    isDark: Boolean,
    onThemeChange: (Boolean) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    var tempName by remember { mutableStateOf(botName) }
    var cleared by remember { mutableStateOf(false) }
    val fg = if (isDark) GlassColors.DarkText else GlassColors.LightText
    val sub = if (isDark) GlassColors.DarkSub else GlassColors.LightSub

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .glassBox(RoundedCornerShape(20.dp), isDark)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", tint = fg, modifier = Modifier.size(22.dp))
                }
                Text("Настройки", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = fg)
            }
        }
    ) { pad ->
        Column(
            modifier = Modifier.fillMaxSize().padding(pad).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().glassBox(RoundedCornerShape(18.dp), isDark).padding(14.dp)
            ) {
                Text("Имя ассистента", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = fg)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tempName,
                    onValueChange = { tempName = it; if (it.isNotBlank()) onBotNameChange(it.trim()) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = fg),
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors(isDark)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassBox(RoundedCornerShape(18.dp), isDark)
                    .clickable { onThemeChange(!isDark) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Тёмная тема", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = fg)
                    Text("Тёмное стекло и ночной фон", style = MaterialTheme.typography.bodySmall, color = sub)
                }
                Switch(checked = isDark, onCheckedChange = onThemeChange)
            }

            Button(
                onClick = { onClear(); cleared = true },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Icon(Icons.Rounded.DeleteSweep, null, Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text("Удалить всю историю чатов")
            }
        }

        if (cleared) {
            AlertDialog(
                onDismissRequest = { cleared = false },
                containerColor = if (isDark) Color(0xFF102538) else Color(0xFFF5FBFF),
                titleContentColor = fg,
                textContentColor = fg,
                confirmButton = { TextButton(onClick = { cleared = false }) { Text("ОК") } },
                title = { Text("Готово") },
                text = { Text("История чатов очищена.") }
            )
        }
    }
}
