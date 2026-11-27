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

// --- LIQUID GLASS / DREAMY / AERO ПАЛИТРА ---
private object LiquidGlassPalette {
    val LightTop = Color(0xFFE6F5FF)
    val LightMid = Color(0xFFEAFDF8)
    val LightBottom = Color(0xFFF8FCFF)

    val DarkTop = Color(0xFF07131F)
    val DarkMid = Color(0xFF0C2032)
    val DarkBottom = Color(0xFF071019)

    val GlassLight = Color(0xCCFFFFFF)
    val GlassLightSubtle = Color(0x9EFFFFFF)
    val BorderLightTop = Color(0xE6FFFFFF)
    val BorderLightBottom = Color(0x66B8ECFF)

    val GlassDark = Color(0xA612273B)
    val GlassDarkSubtle = Color(0x7A0E1E2E)
    val BorderDarkTop = Color(0x668CEBFF)
    val BorderDarkBottom = Color(0x223688B8)

    val DreamySky = Color(0xFF2898FF)
    val DreamyMint = Color(0xFF14C9A4)
    val DreamyPeriwinkle = Color(0xFF6A8CFF)

    val TextLightPrimary = Color(0xFF0D2236)
    val TextLightSecondary = Color(0xFF4D6B82)
    val TextDarkPrimary = Color(0xFFF0F8FF)
    val TextDarkSecondary = Color(0xFF9EC0D8)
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

// --- РАСШИРЕННАЯ ОФЛАЙН-БАЗА ЗНАНИЙ LUCIDLIVE AI ---
object LucidLiveOfflineAI {

    data class CountryInfo(
        val country: String,
        val capital: String,
        val continent: String,
        val majorCities: List<String>,
        val aliases: List<String>
    )

    data class PersonInfo(
        val name: String,
        val role: String,
        val summary: String,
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
        CountryInfo("Австрия", "Вена", "Европа", listOf("Вена", "Грац", "Линц", "Зальцбург", "Инсбрук"), listOf("австрия", "вена", "зальцбург", "грац")),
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
    )

    private val famousPeople = listOf(
        PersonInfo("Альберт Эйнштейн", "Физик-теоретик", "Создатель теорий относительности (СТО и ОТО) и автор знаменитого уравнения E = mc². Лауреат Нобелевской премии по физике за объяснение фотоэффекта.", listOf("эйнштейн", "альберт эйнштейн")),
        PersonInfo("Исаак Ньютон", "Физик и математик", "Сформулировал закон всемирного тяготения и три закона механики, заложил основы классической физики и математического анализа.", listOf("ньютон", "исаак ньютон")),
        PersonInfo("Никола Тесла", "Изобретатель и инженер", "Внёс ключевой вклад в развитие систем переменного тока, многофазных машин и радиотехники.", listOf("тесла", "никола тесла")),
        PersonInfo("Мария Кюри", "Физик и химик", "Первооткрыватель полония и радия, первая женщина — лауреат Нобелевской премии и единственный человек с Нобелевскими премиями в двух разных науках.", listOf("кюри", "мария кюри", "склодовская")),
        PersonInfo("Леонардо да Винчи", "Художник, учёный и изобретатель эпохи Возрождения", "Автор «Моны Лизы» и «Тайной вечери», оставил сотни чертежей и заметок по анатомии, оптике и инженерии.", listOf("да винчи", "леонардо да винчи", "леонардо")),
        PersonInfo("Уильям Шекспир", "Драматург и поэт", "Английский классик театра, автор пьес «Гамлет», «Ромео и Джульетта», «Макбет» и «Отелло».", listOf("шекспир", "уильям шекспир")),
        PersonInfo("Алан Тьюринг", "Математик и криптограф", "Один из основоположников информатики и искусственного интеллекта, предложил тест Тьюринга.", listOf("тьюринг", "алан тьюринг")),
        PersonInfo("Ада Лавлейс", "Математик", "Считается первым программистом в истории за написание алгоритма для аналитической машины Чарльза Бэббиджа.", listOf("лавлейс", "ада лавлейс")),
        PersonInfo("Стив Джобс", "Предприниматель и визионер", "Сооснователь Apple, сыграл ключевую роль в популяризации персональных компьютеров, смартфонов и цифрового контента.", listOf("джобс", "стив джобс")),
        PersonInfo("Билл Гейтс", "Предприниматель и филантроп", "Сооснователь Microsoft, один из людей, сформировавших индустрию массового программного обеспечения для ПК.", listOf("гейтс", "билл гейтс")),
        PersonInfo("Илон Маск", "Предприниматель и инженер", "Руководитель SpaceX и Tesla, известен развитием многоразовых ракет, электромобилей и нейротехнологий.", listOf("маск", "илон маск")),
        PersonInfo("Чарльз Дарвин", "Натуралист", "Автор теории естественного отбора и эволюции видов, изложенной в книге «Происхождение видов» (1859).", listOf("дарвин", "чарльз дарвин")),
        PersonInfo("Галилео Галилей", "Астроном, физик и механик", "Одним из первых направил телескоп в небо, открыл четыре крупных спутника Юпитера и поддержал гелиоцентрическую систему мира.", listOf("галилей", "галилео галилей")),
        PersonInfo("Михаил Ломоносов", "Учёный-энциклопедист", "Внёс вклад в химию, физику, астрономию, геологию, литературу и развитие науки и образования.", listOf("ломоносов", "михаил ломоносов")),
        PersonInfo("Фёдор Достоевский", "Писатель и мыслитель", "Классик мировой литературы, автор романов «Преступление и наказание», «Идиот» и «Братья Карамазовы».", listOf("достоевский", "фёдор достоевский", "федор достоевский")),
        PersonInfo("Лев Толстой", "Писатель и мыслитель", "Автор романов-эпопей «Война и мир» и «Анна Каренина».", listOf("толстой", "лев толстой")),
        PersonInfo("Низами Гянджеви", "Поэт и мыслитель", "Классик персидской поэзии, родом из Гянджи; автор поэмы «Лейли и Меджнун» и цикла «Хамсе».", listOf("низами", "низами гянджеви")),
        PersonInfo("Вольфганг Амадей Моцарт", "Композитор", "Один из самых влиятельных композиторов классической музыки, автор опер «Дон Жуан», «Волшебная флейта» и симфоний.", listOf("моцарт", "вольганг моцарт", "амадей моцарт")),
        PersonInfo("Людвиг ван Бетховен", "Композитор и пианист", "Связующее звено между классицизмом и романтизмом в музыке, автор девяти симфоний и «Лунной сонаты».", listOf("бетховен", "людвиг ван бетховен")),
        PersonInfo("Фрида Кало", "Художница", "Мексиканская художница, прославившаяся яркими автопортретами с элементами символизма и народной культуры.", listOf("фрида кало", "фрида"))
    )

    private val encyclopediaFacts = listOf(
        FactEntry(listOf("земля", "планета земля"), "Земля — третья планета от Солнца, единственный известный мир с жидкой водой на поверхности и жизнью. Один оборот вокруг Солнца занимает около 365.25 суток."),
        FactEntry(listOf("марс"), "Марс — четвёртая планета от Солнца. Красноватый оттенок поверхности связан с оксидом железа, а год там длится около 687 земных суток."),
        FactEntry(listOf("юпитер"), "Юпитер — крупнейшая планета Солнечной системы, газовый гигант с массой более чем в 2.5 раза больше массы всех остальных планет вместе взятых."),
        FactEntry(listOf("сатурн"), "Сатурн известен своей яркой системой колец, состоящей в основном из частиц водяного льда, камня и космической пыли."),
        FactEntry(listOf("нептун"), "Нептун — самая дальняя от Солнца крупная планета Солнечной системы, где дуют сверхзвуковые ветры."),
        FactEntry(listOf("солнце"), "Солнце — звезда типа жёлтый карлик в центре Солнечной системы. Свет от него доходит до Земли примерно за 8 минут 20 секунд."),
        FactEntry(listOf("луна"), "Луна — единственный естественный спутник Земли; её гравитация вызывает морские приливы и стабилизирует наклон земной оси."),
        FactEntry(listOf("чёрная дыра", "черная дыра", "черные дыры", "чёрные дыры"), "Чёрная дыра — область пространства-времени с настолько сильным притяжением, что её не может покинуть даже свет, пересекая горизонт событий."),
        FactEntry(listOf("вода", "h2o", "h₂o"), "Молекула воды состоит из двух атомов водорода и одного атома кислорода (H₂O). Вода имеет высокую теплоёмкость и при замерзании расширяется."),
        FactEntry(listOf("кислород"), "Кислород (O, №8) составляет около 21% земной атмосферы по объёму и играет ключевую роль в дыхании и процессах горения."),
        FactEntry(listOf("золото"), "Золото (Au, №79) — плотный ковкий металл, который почти не окисляется на воздухе и не тускнеет со временем."),
        FactEntry(listOf("серебро"), "Серебро (Ag, №47) обладает самой высокой электропроводностью и теплопроводностью среди всех чистых металлов."),
        FactEntry(listOf("свет", "скорость света"), "В вакууме свет распространяется со скоростью около 299 792 км/с — это предельная скорость передачи сигналов в теории относительности."),
        FactEntry(listOf("звук", "скорость звука"), "В сухом воздухе при ~20°C звук распространяется со скоростью около 343 м/с, а в воде — примерно в 4 раза быстрее."),
        FactEntry(listOf("днк"), "ДНК (дезоксирибонуклеиновая кислота) хранит генетическую инструкцию развития и работы всех известных живых организмов."),
        FactEntry(listOf("океан", "тихий океан"), "Самый большой океан на Земле — Тихий; он занимает почти треть поверхности всей планеты и глубже остальных (Марианский жёлоб — около 11 км).")
    )

    private val modernJokesAndAnecdotes = listOf(
        "Современный анекдот: открыл редактор кода в 23:55 с мыслью «просто поправлю одну мелочь», а в 02:10 уже переписываешь половину проекта и споришь с самим собой.",
        "Шутка: ИИ спрашивает пользователя: «Ты правда хочешь, чтобы я объяснил это проще?» Пользователь отвечает: «Да». ИИ: «Короче: нажми кнопку, и оно заработает. Наверное».",
        "Анекдот: приходит разработчик в магазин и говорит: «Мне килограмм яблок». Продавец: «А если будут помидоры — возьмёшь десять?» Разработчик: «Взял десять помидоров, яблок не было».",
        "Шутка: батарея телефона на 100% держится до обеда, а с 15% до 1% умеет телепортироваться за три минуты до выхода из дома.",
        "Современный анекдот: «Почему у тебя в папке с проектом файл называется `final_v2_new_REAL_last.kt`?» — «Потому что `final_v2_new_REAL.kt` оказался не последним».",
        "Шутка: мой офлайн-мозг работает без интернета, зато иногда требует перезагрузки после трёх часов подряд."
    )

    private val randomTrivia = listOf(
        "Осьминоги имеют три сердца и голубую кровь на основе меди (гемоцианин), а не железа.",
        "Венера вращается вокруг своей оси в сторону, противоположную большинству планет, причём один оборот вокруг оси у неё длится дольше, чем оборот вокруг Солнца.",
        "Мёд при правильном хранении в герметичной таре может оставаться пригодным в пищу тысячи лет благодаря низкой влажности и кислой среде.",
        "У большинства жирафов в шее ровно семь шейных позвонков — столько же, сколько и у человека, просто каждый позвонок сильно вытянут.",
        "Молния нагревает воздух вдоль своего канала до температур порядка 20 000–30 000 °C — это горячее поверхности Солнца.",
        "Бананы с точки зрения ботаники являются ягодами, а вот клубника — нет."
    )

    data class FactEntry(val keywords: List<String>, val text: String)

    fun generateReply(input: String, botName: String): String {
        val raw = input.trim()
        val text = raw.lowercase(Locale.getDefault())

        // 1. Математические примеры и выражения
        evaluateMath(text)?.let { return it }

        // 2. Явный запрос анекдота или шутки
        if (listOf("шутк", "анекдот", "рассмеши", "прикол").any { text.contains(it) }) {
            return modernJokesAndAnecdotes.random()
        }

        // 3. Явный запрос случайного факта
        if (listOf("случайный факт", "дай факт", "интересный факт", "факт дня", "скажи факт").any { text.contains(it) }) {
            return "Факт: ${randomTrivia.random()}"
        }

        // 4. Поиск известных людей (по имени/фамилии или по запросу «кто такой...»)
        findPersonMatch(text)?.let { person ->
            return "${person.name} — ${person.role}. ${person.summary}"
        }

        // 5. Поиск стран, столиц и городов
        findCountryMatch(text)?.let { country ->
            val isCapitalQuestion = text.contains("столиц")
            val isCitiesQuestion = text.contains("город") || text.contains("города")
            return when {
                isCapitalQuestion -> "Столица страны ${country.country} — ${country.capital} (${country.continent})."
                isCitiesQuestion -> "Крупные города (${country.country}): ${country.majorCities.joinToString(", ")}. Столица — ${country.capital}."
                else -> "${country.country} (${country.continent}): столица — ${country.capital}. Крупные города: ${country.majorCities.joinToString(", ")}."
            }
        }

        // 6. Поиск фактов из энциклопедии по ключевым словам
        for (entry in encyclopediaFacts) {
            if (entry.keywords.any { kw -> containsWordOrPrefix(text, kw) }) {
                return entry.text
            }
        }

        // 7. Диалог, дата, время и помощь
        return when {
            listOf("привет", "здравствуй", "хай", "ку", "добрый день", "доброе утро", "добрый вечер").any { text.contains(it) } ->
                "Привет. Я $botName. Могу рассказать про известных людей, страны и города, дать научный или случайный факт, посчитать пример, назвать время и дату или рассказать анекдот."

            listOf("как дела", "как ты", "что нового").any { text.contains(it) } ->
                "Работаю локально и бодро. Спроси про известного человека, страну, планету, попроси анекдот или пример."

            listOf("кто ты", "как тебя зовут", "твое имя", "твоё имя").any { text.contains(it) } ->
                "Я $botName — офлайн-ассистент с локальной базой знаний. Имя можно изменить в настройках."

            listOf("время", "который час", "сколько времени").any { text.contains(it) } -> {
                val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                "Сейчас $time."
            }

            listOf("дата", "какое число", "день недели", "сегодня").any { text.contains(it) } -> {
                val date = SimpleDateFormat("dd MMMM yyyy, EEEE", Locale("ru")).format(Date())
                "Сегодня: $date."
            }

            listOf("помощь", "что ты умеешь", "функции", "команды").any { text.contains(it) } ->
                "Что я умею:\n• Рассказывать об известных людях (например: «кто такой Никола Тесла», «Фрида Кало»)\n• Называть столицы и города стран (например: «города Японии»)\n• Объяснять базовые понятия и давать факты (например: «что такое ДНК», «случайный факт»)\n• Считать выражения (например: «(120 + 45) / 5», «2 ^ 10»)\n• Рассказывать шутки и анекдоты («анекдот»)"

            listOf("спасибо", "благодарю", "спс").any { text.contains(it) } ->
                "Всегда рад помочь. Задавай следующий вопрос."

            listOf("пока", "до свидания", "спокойной ночи").any { text.contains(it) } ->
                "До встречи. Все переписки сохранены."

            text.startsWith("кто такой") || text.startsWith("кто такая") ->
                "В моей локальной базе пока нет биографии этого человека. Попробуй спросить про Эйнштейна, Теслу, Тьюринга, да Винчи, Шекспира, Низами, Маска или других известных людей из моей памяти."

            text.endsWith("?") ->
                "Прямого ответа на этот вопрос у меня в офлайн-базе пока нет. Попробуй спросить про известного человека, страну, город, планету, задать пример или написать «помощь»."

            else ->
                "Понял тебя. Уточни вопрос, назови имя известного человека, страну или город, попроси факт, анекдот или пример."
        }
    }

    private fun containsWordOrPrefix(text: String, keyword: String): Boolean {
        val pattern = """(?:^|[^а-яёa-z0-9])${Regex.escape(keyword)}[а-яёa-z]*"""
        return Regex(pattern).containsMatchIn(text)
    }

    private fun findPersonMatch(text: String): PersonInfo? {
        for (person in famousPeople) {
            if (person.aliases.any { alias -> text.contains(alias) }) {
                return person
            }
        }
        return null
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
                    primary = LiquidGlassPalette.DreamySky,
                    onPrimary = Color.White,
                    secondaryContainer = LiquidGlassPalette.GlassDark,
                    onSecondaryContainer = LiquidGlassPalette.TextDarkPrimary,
                    background = LiquidGlassPalette.DarkTop,
                    surface = LiquidGlassPalette.GlassDark,
                    onSurface = LiquidGlassPalette.TextDarkPrimary,
                    onSurfaceVariant = LiquidGlassPalette.TextDarkSecondary
                )
            } else {
                lightColorScheme(
                    primary = LiquidGlassPalette.DreamySky,
                    onPrimary = Color.White,
                    secondaryContainer = LiquidGlassPalette.GlassLight,
                    onSecondaryContainer = LiquidGlassPalette.TextLightPrimary,
                    background = LiquidGlassPalette.LightTop,
                    surface = LiquidGlassPalette.GlassLight,
                    onSurface = LiquidGlassPalette.TextLightPrimary,
                    onSurfaceVariant = LiquidGlassPalette.TextLightSecondary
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

// --- LIQUID GLASS / DREAMY ФОН ---
@Composable
fun LiquidGlassBackdrop(
    isDarkTheme: Boolean,
    content: @Composable BoxScope.() -> Unit
) {
    val gradient = if (isDarkTheme) {
        Brush.verticalGradient(
            listOf(LiquidGlassPalette.DarkTop, LiquidGlassPalette.DarkMid, LiquidGlassPalette.DarkBottom)
        )
    } else {
        Brush.verticalGradient(
            listOf(LiquidGlassPalette.LightTop, LiquidGlassPalette.LightMid, LiquidGlassPalette.LightBottom)
        )
    }

    val topGlow = if (isDarkTheme) Color(0x2B2898FF) else Color(0x5973CEFF)
    val bottomGlow = if (isDarkTheme) Color(0x2614C9A4) else Color(0x5275F2D6)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(gradient)
    ) {
        Box(
            modifier = Modifier
                .size(260.dp)
                .offset(x = (-55).dp, y = (-35).dp)
                .background(Brush.radialGradient(listOf(topGlow, Color.Transparent)), RoundedCornerShape(999.dp))
        )
        Box(
            modifier = Modifier
                .size(310.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 75.dp, y = 65.dp)
                .background(Brush.radialGradient(listOf(bottomGlow, Color.Transparent)), RoundedCornerShape(999.dp))
        )
        content()
    }
}

// --- ПЕРЕЛИВАЮЩИЙСЯ DREAMY ГРАДИЕНТ ---
@Composable
fun rememberDreamyAnimatedBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "dreamySend")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 420f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dreamyShift"
    )
    return Brush.linearGradient(
        colors = listOf(
            LiquidGlassPalette.DreamySky,
            LiquidGlassPalette.DreamyMint,
            LiquidGlassPalette.DreamyPeriwinkle
        ),
        start = Offset(shift * 0.25f, shift * 0.15f),
        end = Offset(180f + shift, 120f + shift * 0.6f)
    )
}

// --- LIQUID GLASS ПОВЕРХНОСТЬ ---
fun Modifier.liquidGlassSurface(
    shape: RoundedCornerShape,
    isDarkTheme: Boolean,
    subtle: Boolean = false
): Modifier {
    val fill = when {
        isDarkTheme && subtle -> LiquidGlassPalette.GlassDarkSubtle
        isDarkTheme -> LiquidGlassPalette.GlassDark
        subtle -> LiquidGlassPalette.GlassLightSubtle
        else -> LiquidGlassPalette.GlassLight
    }
    val borderBrush = if (isDarkTheme) {
        Brush.verticalGradient(
            listOf(LiquidGlassPalette.BorderDarkTop, LiquidGlassPalette.BorderDarkBottom)
        )
    } else {
        Brush.verticalGradient(
            listOf(LiquidGlassPalette.BorderLightTop, LiquidGlassPalette.BorderLightBottom)
        )
    }

    return this
        .clip(shape)
        .background(fill)
        .border(width = 1.dp, brush = borderBrush, shape = shape)
}

@Composable
private fun glassTextFieldColors(isDarkTheme: Boolean): TextFieldColors {
    val textColor = if (isDarkTheme) LiquidGlassPalette.TextDarkPrimary else LiquidGlassPalette.TextLightPrimary
    val placeholderColor = if (isDarkTheme) LiquidGlassPalette.TextDarkSecondary else LiquidGlassPalette.TextLightSecondary
    val borderColor = if (isDarkTheme) Color(0x558CEBFF) else Color(0x88FFFFFF)

    return TextFieldDefaults.colors(
        focusedTextColor = textColor,
        unfocusedTextColor = textColor,
        disabledTextColor = placeholderColor,
        focusedPlaceholderColor = placeholderColor,
        unfocusedPlaceholderColor = placeholderColor,
        cursorColor = LiquidGlassPalette.DreamyMint,
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        focusedBorderColor = borderColor,
        unfocusedBorderColor = borderColor
    )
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
    val dreamyBrush = rememberDreamyAnimatedBrush()

    val sessions = remember {
        mutableStateListOf<ChatSession>().apply {
            val saved = storage.loadSessions()
            if (saved.isEmpty()) {
                add(
                    ChatSession(
                        title = "Новый чат",
                        messages = listOf(
                            ChatMessage(
                                text = "Привет. Я $botName. Спроси про известных людей, страны и города, факт, анекдот или пример.",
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

    val contentColor = if (isDarkTheme) LiquidGlassPalette.TextDarkPrimary else LiquidGlassPalette.TextLightPrimary
    val secondaryColor = if (isDarkTheme) LiquidGlassPalette.TextDarkSecondary else LiquidGlassPalette.TextLightSecondary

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
        scrimColor = Color(0x36081A2B),
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = if (isDarkTheme) Color(0xF00B1F30) else Color(0xF2F4FBFF),
                drawerContentColor = contentColor
            ) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "История чатов",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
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
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Icon(Icons.Rounded.AddComment, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Новый чат")
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = contentColor.copy(alpha = 0.12f))

                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(sessions.size) { index ->
                        val session = sessions[index]
                        val selected = index == safeIndex
                        NavigationDrawerItem(
                            label = {
                                Text(
                                    text = session.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = contentColor
                                )
                            },
                            selected = selected,
                            onClick = {
                                currentSessionIndex = index
                                scope.launch { drawerState.close() }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = LiquidGlassPalette.DreamySky.copy(alpha = 0.22f),
                                unselectedContainerColor = Color.Transparent,
                                selectedTextColor = contentColor,
                                unselectedTextColor = contentColor
                            ),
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
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Удалить",
                                            tint = secondaryColor,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )
                    }
                }

                HorizontalDivider(color = contentColor.copy(alpha = 0.12f))
                NavigationDrawerItem(
                    icon = {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    label = { Text("Настройки", style = MaterialTheme.typography.bodyMedium, color = contentColor) },
                    selected = false,
                    shape = RoundedCornerShape(14.dp),
                    colors = NavigationDrawerItemDefaults.colors(
                        unselectedContainerColor = Color.Transparent,
                        unselectedTextColor = contentColor
                    ),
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
        LiquidGlassBackdrop(isDarkTheme = isDarkTheme) {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .liquidGlassSurface(RoundedCornerShape(20.dp), isDarkTheme, subtle = false)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(
                                    Icons.Rounded.MenuOpen,
                                    contentDescription = "Меню",
                                    tint = contentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = botName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = contentColor
                                )
                                Text(
                                    text = if (isTyping) "typing..." else "offline mode",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = secondaryColor
                                )
                            }
                            IconButton(onClick = { showSettings = true }) {
                                Icon(
                                    Icons.Rounded.Tune,
                                    contentDescription = "Настройки",
                                    tint = contentColor,
                                    modifier = Modifier.size(22.dp)
                                )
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

                    // Тонкая закруглённая Liquid Glass панель ввода
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .liquidGlassSurface(RoundedCornerShape(999.dp), isDarkTheme, subtle = false)
                            .padding(start = 12.dp, end = 5.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = {
                                Text(
                                    "Напиши вопрос...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = secondaryColor
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = contentColor,
                                lineHeight = 17.sp
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 36.dp, max = 80.dp),
                            maxLines = 3,
                            colors = glassTextFieldColors(isDarkTheme)
                        )
                        Spacer(Modifier.width(6.dp))
                        // Продолговатая овальная / pill-кнопка отправки с переливающимся dreamy градиентом
                        Box(
                            modifier = Modifier
                                .width(52.dp)
                                .height(34.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(dreamyBrush)
                                .border(1.dp, Color(0x88FFFFFF), RoundedCornerShape(999.dp))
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
                                            delay(220)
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
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Отправить",
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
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
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (message.isUser) 18.dp else 5.dp,
        bottomEnd = if (message.isUser) 5.dp else 18.dp
    )

    val textColor = if (isDarkTheme) LiquidGlassPalette.TextDarkPrimary else LiquidGlassPalette.TextLightPrimary
    val timeColor = if (isDarkTheme) LiquidGlassPalette.TextDarkSecondary else LiquidGlassPalette.TextLightSecondary

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
    ) {
        if (message.isUser) {
            Column(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(bubbleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(LiquidGlassPalette.DreamySky, LiquidGlassPalette.DreamyMint)
                        )
                    )
                    .border(1.dp, Color(0x77FFFFFF), bubbleShape)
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
                    color = Color.White.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .liquidGlassSurface(bubbleShape, isDarkTheme, subtle = true)
                    .padding(horizontal = 13.dp, vertical = 9.dp)
            ) {
                Text(
                    text = message.text,
                    color = textColor,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp)
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = timeStr,
                    color = timeColor,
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

    val contentColor = if (isDarkTheme) LiquidGlassPalette.TextDarkPrimary else LiquidGlassPalette.TextLightPrimary
    val secondaryColor = if (isDarkTheme) LiquidGlassPalette.TextDarkSecondary else LiquidGlassPalette.TextLightSecondary

    LiquidGlassBackdrop(isDarkTheme = isDarkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .liquidGlassSurface(RoundedCornerShape(20.dp), isDarkTheme, subtle = false)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Назад",
                                tint = contentColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Text(
                            text = "Настройки",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor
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
                        .liquidGlassSurface(RoundedCornerShape(18.dp), isDarkTheme, subtle = false)
                        .padding(14.dp)
                ) {
                    Text(
                        "Имя ассистента",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = tempName,
                        onValueChange = {
                            tempName = it
                            if (it.isNotBlank()) onBotNameChange(it.trim())
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = contentColor),
                        modifier = Modifier.fillMaxWidth(),
                        colors = glassTextFieldColors(isDarkTheme)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassSurface(RoundedCornerShape(18.dp), isDarkTheme, subtle = false)
                        .clickable { onThemeChange(!isDarkTheme) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Тёмная тема",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor
                        )
                        Text(
                            "Тёмное стекло и глубокий ночной фон",
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryColor
                        )
                    }
                    Switch(checked = isDarkTheme, onCheckedChange = onThemeChange)
                }

                Button(
                    onClick = {
                        onClearAllHistory()
                        showClearedDialog = true
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Удалить всю историю чатов")
                }
            }
        }

        if (showClearedDialog) {
            AlertDialog(
                onDismissRequest = { showClearedDialog = false },
                containerColor = if (isDarkTheme) Color(0xFF102538) else Color(0xFFF5FBFF),
                titleContentColor = contentColor,
                textContentColor = contentColor,
                confirmButton = {
                    TextButton(onClick = { showClearedDialog = false }) { Text("ОК") }
                },
                title = { Text("Готово") },
                text = { Text("История чатов очищена.") }
            )
        }
    }
}
