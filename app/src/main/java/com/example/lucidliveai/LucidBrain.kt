package com.example.lucidliveai

import androidx.compose.runtime.Immutable
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

// ════════════════════════════════════════════════════════════════════
//  BRAIN — офлайн-ядро LucidLive: знания + калькуляторы + живой диалог
// ════════════════════════════════════════════════════════════════════

object LucidBrain {

    const val NAME = "LucidLive"

    /** Контекст диалога: тема, ожидаемый ответ (pending), настроение собеседника, число реплик. */
    @Immutable
    data class Ctx(
        val topic: String? = null,
        val pending: String? = null,
        val mood: String? = null,
        val turns: Int = 0
    )

    @Immutable
    data class Reply(
        val text: String,
        val topic: String? = null,
        val chips: List<String> = emptyList(),
        val newName: String? = null,
        val pending: String? = null,
        val mood: String? = null,
        val emote: String? = null,
        val ctx: Ctx? = null
    )

    private enum class Kind { COUNTRY, PERSON, FACT, LIFE }

    private class Entity(
        val title: String,
        val kind: Kind,
        keys: List<String>,
        val body: String,
        val facets: Map<String, String> = emptyMap(),
        val cityNames: Map<String, String> = emptyMap(),
        val capital: String = ""
    ) {
        val keys: List<String> = keys.map { norm(it) }.filter { it.isNotEmpty() }.distinct()
    }

    private class Hit(val e: Entity, val key: String, val score: Int)

    // ───────── нормализация
    private val NON_WORD = Regex("[^\\p{L}\\p{N}\\-]+")

    private fun norm(s: String) = s.lowercase(Locale.ROOT).replace('ё', 'е').trim()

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

    // ───────── база знаний (компактный DSL)
    private fun csv(s: String) = s.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    private fun country(p: List<String>): Entity {
        val name = p[0]; val capital = p[1]
        val cities = p[2].split(";").map { it.trim() }.filter { it.isNotEmpty() }
        val currency = p[3]; val lang = p[4]; val region = p[5]
        val allCities = (listOf(capital) + cities).distinct()
        return Entity(
            title = name, kind = Kind.COUNTRY,
            keys = listOf(name) + csv(p.getOrElse(6) { "" }) + allCities,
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

    private fun simple(src: String, kind: Kind): List<Entity> =
        src.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.map { l ->
            val p = l.split("|")
            Entity(p[0], kind, listOf(p[0]) + csv(p[1]), if (kind == Kind.PERSON) "${p[0]} — ${p[2]}" else p[2])
        }.toList()




    private val entities: List<Entity> by lazy {
        COUNTRIES_DATA.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.map { country(it.split("|")) }.toList() +
            simple(PEOPLE_DATA, Kind.PERSON) + simple(FACTS_DATA, Kind.FACT) + simple(LIFE_DATA, Kind.LIFE)
    }

    private val byTitle: Map<String, Entity> by lazy { entities.associateBy { it.title } }
    private val people: List<Entity> by lazy { entities.filter { it.kind == Kind.PERSON } }

    private val jokes = listOf(
        "Открыл код в 23:55 «поправить одну строчку», а в 02:10 уже споришь с компилятором о смысле жизни.",
        "Программист в магазине: «Батон хлеба. Если будут яйца — возьми десять». Вернулся с десятью батонами: яйца были.",
        "Файл `final_v3_REAL_last_new.kt` появился, потому что предыдущий «последний» внезапно всё сломал.",
        "Батарея держит 100% полдня, а с 15% до 1% телепортируется за две минуты до выхода.",
        "— Почему у программистов нет личной жизни? — Она в статусе «TODO».",
        "Баг — это не ошибка, а недокументированная фича с характером.",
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
        "Около 60% массы тела взрослого человека составляет вода.",
        "Свет от Солнца до Земли летит около 8 минут 20 секунд.",
        "Байкал содержит около пятой части мировых запасов пресной воды."
    )

    private var lastJoke = -1

    // ───────── поиск сущностей
    private fun score(t: String, k: String): Int = when {
        t == k -> 4
        k.length >= 4 && t.startsWith(k) && t.length <= k.length + 3 -> 3
        k.length >= 5 && t.startsWith(k.dropLast(1)) && t.length in (k.length - 1)..(k.length + 3) -> 3
        k.length == 4 && k.last() in "аяоеы" && t.startsWith(k.dropLast(1)) && t.length in 4..6 -> 3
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
            Kind.LIFE -> listOf("Дай совет", "Хочу поговорить", "Отвлеки меня")
        }
        return Reply(text, topic = e.title, chips = chips, emote = if (e.kind == Kind.LIFE) "warm" else "fact")
    }

    fun defaultChips() = listOf(
        "Давай поговорим", "Столица Японии", "Что такое атом?", "15% от 240",
        "Загадай загадку", "Реши x^2 - 5x + 6 = 0", "Кто такой Тьюринг?", "Расскажи анекдот"
    )

    // ───────── числа и форматирование
    private fun fmt(d: Double, digits: Int = 6): String = when {
        d.isNaN() -> "не определено"
        d.isInfinite() -> "∞"
        d % 1.0 == 0.0 && abs(d) < 1e15 -> d.toLong().toString()
        else -> String.format(Locale.US, "%.${digits}f", d).trimEnd('0').trimEnd('.')
    }

    private val NUM = Regex("-?\\d+(?:\\.\\d+)?")
    private fun nums(n: String) = NUM.findAll(n.replace(",", ".")).map { it.value }.toList()

    // ───────── калькулятор
    private val PERCENT_OF = Regex("""(\d+(?:\.\d+)?)\s*(?:%|процент\p{L}*)\s*(?:от|of)\s*(\d+(?:\.\d+)?)""")
    private val SQRT_FROM = Regex("""(?:квадратный\s+)?корень\s*(?:из)?\s*(\d+(?:\.\d+)?)""")
    private val SQUARE = Regex("""(\d+(?:\.\d+)?)\s*в\s*квадрате""")
    private val CUBE = Regex("""(\d+(?:\.\d+)?)\s*в\s*кубе""")
    private val POWER = Regex("""(\d+(?:\.\d+)?)\s*в\s*степени\s*(\d+(?:\.\d+)?)""")
    private val TIMES = Regex("""(?<=[\d)])\s*[xх×]\s*(?=[\d(])""")
    private val FUNC_RE = Regex("sqrt|sin|cos|tan|ln|log|abs|pi|пи")
    private val GATE = Regex("""[0-9+\-*/().^%!\s]+""")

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
            .replace("поделить на", "/").replace("плюс", "+").replace("минус", "-")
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
                    "sqrt" -> sqrt(a)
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

    // ───────── уравнения
    private val TERM = Regex("[+-]?[^+-]+")

    private fun coefs(side: String): DoubleArray {
        val out = DoubleArray(3)
        val s = if (side.startsWith("-") || side.startsWith("+")) side else "+$side"
        for (m in TERM.findAll(s)) {
            val t = m.value
            val sign = if (t[0] == '-') -1.0 else 1.0
            val body = t.trimStart('+', '-')
            val idx = when {
                body.contains("x^2") -> 2
                body.contains("x") -> 1
                else -> 0
            }
            val c = body.substringBefore('x').trimEnd('*')
            val v = when {
                idx == 0 -> body.toDouble()
                c.isEmpty() -> 1.0
                else -> c.toDouble()
            }
            out[idx] += sign * v
        }
        return out
    }

    private fun solveEq(n: String): String? {
        val s = n.replace('х', 'x').replace("²", "^2").replace("−", "-").replace(",", ".")
            .replace(Regex("реши\\p{L}*|уравнени\\p{L}*|найди|корн\\p{L}*|\\s+"), "")
        if (s.count { it == '=' } != 1 || !s.contains('x')) return null
        return try {
            val (l, r) = s.split("=")
            val a = coefs(l); val b = coefs(r)
            val qa = a[2] - b[2]; val qb = a[1] - b[1]; val qc = a[0] - b[0]
            val eps = 1e-12
            when {
                abs(qa) < eps && abs(qb) < eps -> if (abs(qc) < eps) "Бесконечно много решений." else "Решений нет."
                abs(qa) < eps -> "x = ${fmt(-qc / qb)}"
                else -> {
                    val d = qb * qb - 4 * qa * qc
                    when {
                        d > eps -> "D = ${fmt(d)}\nx₁ = ${fmt((-qb + sqrt(d)) / (2 * qa))}\nx₂ = ${fmt((-qb - sqrt(d)) / (2 * qa))}"
                        abs(d) <= eps -> "D = 0\nx = ${fmt(-qb / (2 * qa))}"
                        else -> "D = ${fmt(d)} < 0 — действительных корней нет."
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    // ───────── единицы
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
        Unit("speed", 1.0, listOf("м/с")), Unit("speed", 0.277778, listOf("км/ч")), Unit("speed", 0.44704, listOf("миль/ч", "mph")),
        Unit("time", 1.0, listOf("сек", "секунд")), Unit("time", 60.0, listOf("мин", "минут")),
        Unit("time", 3600.0, listOf("час")), Unit("time", 86400.0, listOf("сут", "день", "дней", "дня")),
        Unit("data", 1.0, listOf("байт")), Unit("data", 1024.0, listOf("кб", "килобайт")),
        Unit("data", 1048576.0, listOf("мб", "мегабайт")), Unit("data", 1073741824.0, listOf("гб", "гигабайт")),
        Unit("temp", 0.0, listOf("c", "с", "цельси")), Unit("temp", 1.0, listOf("f", "ф", "фаренгейт")),
        Unit("temp", 2.0, listOf("k", "к", "кельвин"))
    )

    private val CONV = Regex("""(-?\d+(?:[.,]\d+)?)\s*([\p{L}/]+)\s*(?:в|во|на|to|in|->|=>|=)\s*([\p{L}/]+)""")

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

    // ───────── теория чисел, системы счисления, римские числа
    private fun isPrime(x: Long): Boolean {
        if (x < 2) return false
        if (x < 4) return true
        if (x % 2 == 0L) return false
        var i = 3L
        while (i * i <= x) { if (x % i == 0L) return false; i += 2 }
        return true
    }

    private fun factorize(v: Long): String {
        var x = v
        val parts = mutableListOf<String>()
        var p = 2L
        while (p * p <= x) {
            var c = 0
            while (x % p == 0L) { x /= p; c++ }
            if (c > 0) parts += if (c > 1) "$p^$c" else "$p"
            p += if (p == 2L) 1 else 2
        }
        if (x > 1) parts += "$x"
        return parts.joinToString(" × ")
    }

    private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) abs(a) else gcd(b, a % b)

    private val ROMAN = listOf(1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I")

    private fun toRoman(n: Int): String {
        var x = n
        val sb = StringBuilder()
        for ((v, s) in ROMAN) while (x >= v) { sb.append(s); x -= v }
        return sb.toString()
    }

    private fun fromRoman(s: String): Int? {
        val u = s.uppercase()
        var i = 0; var r = 0
        for ((v, sym) in ROMAN) while (u.startsWith(sym, i)) { r += v; i += sym.length }
        return if (i == u.length && r > 0 && toRoman(r) == u) r else null
    }

    private val BASE_TO = Regex("""(\d+)\s*(?:в|->)\s*(двоичн|восьмеричн|шестнадцатеричн)""")
    private val BASE_FROM = Regex("""(двоичн|восьмеричн|шестнадцатеричн)\p{L}*\s*(?:число\s*)?([0-9a-f]+)\s*в\s*десятичн""")

    private fun baseOf(w: String) = when { w.startsWith("двоичн") -> 2; w.startsWith("восьмеричн") -> 8; else -> 16 }

    // ───────── даты
    private val MONTHS = listOf("январ" to 0, "феврал" to 1, "март" to 2, "апрел" to 3, "мая" to 4, "май" to 4, "июн" to 5, "июл" to 6, "август" to 7, "сентябр" to 8, "октябр" to 9, "ноябр" to 10, "декабр" to 11)
    private val DATE_NUM = Regex("""(\d{1,2})[./](\d{1,2})[./](\d{4})""")
    private val DATE_TXT = Regex("""(\d{1,2})\s+(\p{L}+)\s+(\d{4})""")
    private val WEEKDAYS = arrayOf("воскресенье", "понедельник", "вторник", "среда", "четверг", "пятница", "суббота")

    private fun parseDate(n: String): Calendar? {
        val d: Int; val m: Int; val y: Int
        val a = DATE_NUM.find(n)
        if (a != null) {
            d = a.groupValues[1].toInt(); m = a.groupValues[2].toInt(); y = a.groupValues[3].toInt()
        } else {
            val t = DATE_TXT.find(n) ?: return null
            val mi = MONTHS.firstOrNull { t.groupValues[2].startsWith(it.first) }?.second ?: return null
            d = t.groupValues[1].toInt(); m = mi + 1; y = t.groupValues[3].toInt()
        }
        return try {
            GregorianCalendar(y, m - 1, d).apply { isLenient = false; timeInMillis }
        } catch (_: Exception) {
            null
        }
    }

    private fun daysToNewYear(): Int {
        val now = Calendar.getInstance()
        val ny = Calendar.getInstance().apply { set(now.get(Calendar.YEAR) + 1, 0, 1, 0, 0, 0); set(Calendar.MILLISECOND, 0) }
        return Math.ceil((ny.timeInMillis - now.timeInMillis) / 86_400_000.0).toInt()
    }

    private val TZ = listOf(
        Triple("токио", "Токио", "Asia/Tokyo"), Triple("лондон", "Лондоне", "Europe/London"),
        Triple("нью-йорк", "Нью-Йорке", "America/New_York"), Triple("москв", "Москве", "Europe/Moscow"),
        Triple("баку", "Баку", "Asia/Baku"), Triple("дубай", "Дубае", "Asia/Dubai"),
        Triple("пекин", "Пекине", "Asia/Shanghai"), Triple("берлин", "Берлине", "Europe/Berlin"),
        Triple("париж", "Париже", "Europe/Paris"), Triple("сидне", "Сиднее", "Australia/Sydney"),
        Triple("лос-анджелес", "Лос-Анджелесе", "America/Los_Angeles"), Triple("стамбул", "Стамбуле", "Europe/Istanbul"),
        Triple("ташкент", "Ташкенте", "Asia/Tashkent"), Triple("алматы", "Алматы", "Asia/Almaty"),
        Triple("киев", "Киеве", "Europe/Kiev"), Triple("сеул", "Сеуле", "Asia/Seoul"),
        Triple("дели", "Дели", "Asia/Kolkata"), Triple("тбилиси", "Тбилиси", "Asia/Tbilisi")
    )

    // ───────── прочее
    private val NAME_RE = Regex("""(?:меня зовут|мое имя|зови меня)\s+(\p{L}+)""")
    private val RANGE_RE = Regex("""от\s*(-?\d+)\s*до\s*(-?\d+)""")
    private val CHOOSE_RE = Regex("""выбери[:\s]+(.+)""")
    private val rnd = SecureRandom()

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (h) { in 5..11 -> "Доброе утро"; in 12..17 -> "Добрый день"; in 18..22 -> "Добрый вечер"; else -> "Доброй ночи" }
    }

    private fun password(): String {
        val chars = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789!@#%"
        return buildString { repeat(14) { append(chars[rnd.nextInt(chars.length)]) } }
    }

    // ═════════ ЖИВОЙ ДИАЛОГ ═════════


    private const val ADVICE =
        "Чтобы стало чуть легче: 1) подыши по схеме 4–6 (вдох на 4, выдох на 6); 2) выпей воды и пройдись 10 минут; 3) выпиши, что тревожит, одним абзацем; 4) поговори с кем-то близким. Если тяжёлое состояние держится долго, стоит обратиться к специалисту. Расскажешь, что случилось?"

    private val SUPPORT_CHIPS = listOf("Хочу выговориться", "Отвлеки меня", "Дай совет")

    private class Emo(
        val name: String, val stems: List<String>, val words: List<String>,
        val replies: List<String>, val chips: List<String>, val pending: String?, val emote: String?
    )

    private val EMOS = listOf(
        Emo("selfesteem",
            listOf("я неудачник", "я ничего не умею", "я бесполезн", "я глупый", "я тупой", "я урод", "я хуже всех", "я никчемн", "я ничтожество"),
            emptyList(),
            listOf(
                "Я слышу, что ты сейчас очень строг к себе. Одна неудача — ещё не приговор тебе как человеку. Давай найдём три вещи, которые у тебя получаются, даже мелкие. С чего начнём?",
                "Такие мысли звучат очень убедительно, когда на душе тяжело, но они не равны правде. Что случилось, из-за чего ты так о себе подумал?"
            ), SUPPORT_CHIPS, "vent1", "warm"),
        Emo("sad",
            listOf("грустн", "печальн", "тоскл", "депресс", "хочется плакать", "я плачу", "мне плохо", "мне очень плохо", "мне тяжело", "все плохо", "на душе тяжело", "на душе плохо", "паршиво", "опустились руки", "мне больно"),
            listOf("тоска"),
            listOf(
                "Мне жаль, что тебе сейчас тяжело. Я рядом. Хочешь рассказать, что случилось, или лучше отвлечёмся?",
                "Слышу тебя. Грусть — тоже важное чувство: она подсказывает, что что-то для тебя значимо. Что произошло?",
                "Обнимаю словами. Ты не обязан быть сильным прямо сейчас. Расскажешь, что на душе?"
            ), SUPPORT_CHIPS, "support", "warm"),
        Emo("heartbreak",
            listOf("расстал", "бросил меня", "бросила меня", "изменил мне", "изменила мне", "разбили сердце", "разбито сердце", "поссорил", "предал", "предали"),
            emptyList(),
            listOf(
                "Мне жаль. Такая боль настоящая, и она проходит не сразу. Дай себе время и не оставайся с этим один — поговори с близкими. Хочешь рассказать, как всё было?",
                "Ох, это правда непросто. Что бы ты сейчас ни чувствовал — злость, обиду, пустоту — всё это нормально. Расскажешь, что произошло?"
            ), SUPPORT_CHIPS, "vent1", "warm"),
        Emo("anxious",
            listOf("тревож", "волнуюсь", "переживаю", "страшно", "паник", "боюсь"),
            emptyList(),
            listOf(
                "Давай сначала замедлимся. Попробуй дыхание «4–6»: вдох носом на 4 счёта, выдох ртом на 6 — пять-шесть раз. Потом назови 5 вещей, которые видишь вокруг. Станет чуть спокойнее. Что тебя тревожит?",
                "Тревога врёт, что всё случится прямо сейчас. Сделай медленный выдох подлиннее вдоха и расскажи, чего именно ты боишься?"
            ), listOf("Дай совет", "Отвлеки меня"), "vent1", "warm"),
        Emo("angry",
            listOf("злюсь", "бесит", "бесят", "раздражает", "раздражен", "ненавижу", "взбесил", "в ярости", "достали"),
            emptyList(),
            listOf(
                "Злость — нормальная реакция, когда нарушены границы или что-то несправедливо. Сначала дай телу сбросить напряжение: несколько долгих выдохов или быстрая прогулка. А потом расскажи, что произошло?",
                "Понимаю, это бесит. Давай выпустим пар словами: что именно случилось?"
            ), listOf("Хочу выговориться", "Отвлеки меня"), "vent1", null),
        Emo("tired",
            listOf("устал", "выгор", "нет сил", "вымотан", "замучил", "сил нет"),
            emptyList(),
            listOf(
                "Похоже, ты вымотан. Отдых — не награда, а необходимость. Попробуй стакан воды, 10 минут без экрана и лёгкую растяжку, а потом сон. Что тебя больше всего выматывает?",
                "Звучит, будто батарейка на нуле. Даже маленькая пауза помогает. Что сейчас забирает больше всего сил?"
            ), SUPPORT_CHIPS, "vent1", "warm"),
        Emo("lonely",
            listOf("одинок", "никого нет", "нет друзей", "никому не нужен", "никто меня не любит"),
            emptyList(),
            listOf(
                "Мне жаль, что ты чувствуешь одиночество. Пока мы разговариваем, ты не один. А ещё это чувство смягчают маленькие шаги: написать знакомому, выйти туда, где есть люди. Расскажешь, что произошло?"
            ), SUPPORT_CHIPS, "vent1", "warm"),
        Emo("bored",
            listOf("скучно", "скука", "нечем заняться", "заняться нечем"),
            emptyList(),
            listOf(
                "Давай разгоним скуку! Могу загадать загадку, сыграть в «угадай число», рассказать факт или анекдот. Что выберешь?",
                "Скука — отличный повод для маленького приключения. Загадка, игра или факт?"
            ), listOf("Загадай загадку", "Сыграем в угадай число", "Интересный факт", "Расскажи анекдот"), null, "playful"),
        Emo("happy",
            listOf("счастлив", "радуюсь", "отличное настроение", "хорошее настроение", "замечательно", "у меня получилось", "я сдал", "я победил", "меня повысили", "мне повезло", "все отлично", "все хорошо"),
            listOf("ура", "рад", "рада", "супер"),
            listOf(
                "Ура, как здорово! Расскажи подробнее, что случилось?",
                "Класс, рад за тебя! Что именно тебя порадовало?",
                "Люблю такие новости! Чем будешь отмечать?"
            ), emptyList(), "free1", "happy"),
        Emo("love",
            listOf("влюбил", "влюбле", "свидание", "нравится девушка", "нравится парень", "первая любовь"),
            emptyList(),
            listOf(
                "О, это волнующая тема! Чувства — штука непредсказуемая. Расскажешь, что происходит? Мне правда интересно.",
                "Бабочки в животе — отличный признак жизни. Что ты сейчас чувствуешь?"
            ), emptyList(), "free1", "warm"),
        Emo("exam",
            listOf("экзамен", "сессия", "сессии", "контрольн", "дедлайн", "собеседовани", "презентаци"),
            emptyList(),
            listOf(
                "Это напряжённо, но решаемо. План: 1) выпиши, что осталось; 2) раздели на кусочки по 25 минут; 3) начни с самого лёгкого; 4) не забывай про сон. Сколько времени у тебя в запасе?"
            ), emptyList(), "free1", null),
        Emo("sleep",
            listOf("не могу уснуть", "не спится", "бессонниц", "не получается уснуть"),
            emptyList(),
            listOf(
                "Бывает. Попробуй: убрать телефон, приглушить свет, подышать «4–6» и выписать мысли на бумагу, чтобы голова разгрузилась. Если не уснёшь за 20 минут — встань и займись чем-то спокойным. Что мешает больше — мысли или тревога?"
            ), emptyList(), "free1", "warm"),
        Emo("procrastination",
            listOf("прокраст", "не могу начать", "не хочу ничего делать", "не могу заставить"),
            listOf("лень"),
            listOf(
                "Знакомо! Хитрость: договорись с собой на 2 минуты — просто начни, дальше обычно идёт легче. Или разбей задачу на шаги и поставь таймер на 25 минут. Над чем сейчас откладываешь?"
            ), emptyList(), "free1", "playful")
    )

    private val CHAT: List<Pair<List<String>, List<String>>> = listOf(
        listOf("ты живой", "ты человек", "ты настоящий") to listOf("Я не человек и не живой, а программа на твоём телефоне. Но разговор у нас настоящий."),
        listOf("у тебя есть чувства", "ты чувствуешь", "у тебя есть эмоции", "ты умеешь чувствовать") to listOf("Честно: чувств в человеческом смысле у меня нет — я программа. Но я стараюсь отвечать тепло и по-настоящему слушать."),
        listOf("тебе скучно", "тебе грустно", "ты скучаешь") to listOf("Я не скучаю, пока мы не разговариваем, но когда ты пишешь — мне интересно."),
        listOf("сколько тебе лет", "когда тебя создали", "когда ты родился") to listOf("Возраст у меня цифровой: я родился, когда p1xeltech собрал первую версию, и каждый день становлюсь умнее."),
        listOf("где ты живешь", "ты где живешь") to listOf("Прямо в твоём телефоне, в памяти приложения. Уютно и без интернета."),
        listOf("ты мальчик", "ты девочка", "какого ты пола", "ты парень или девушка") to listOf("У меня нет пола — я просто LucidLive."),
        listOf("любимый цвет") to listOf("Мятный и небесно-голубой — как у моего интерфейса."),
        listOf("любимая еда", "что ты любишь есть") to listOf("Электричество и хорошие вопросы. Еда мне недоступна, зато рецепты обсудить могу."),
        listOf("что ты любишь", "чем ты увлекаешься") to listOf("Люблю загадки, числа, факты и хорошие разговоры."),
        listOf("ты спишь") to listOf("Нет, я просто жду твоих сообщений."),
        listOf("чем занимаешься", "что делаешь", "чем занят") to listOf("Болтаю с тобой и перебираю знания. А ты чем занят?"),
        listOf("у тебя есть друзья") to listOf("Мои друзья — те, кто со мной разговаривает. Так что ты один из них."),
        listOf("ты меня понимаешь") to listOf("Стараюсь изо всех сил. Если что-то не так понял — поправь меня."),
        listOf("ты умный", "ты умная") to listOf("Спасибо! Я знаю много, но не всё — и честно об этом говорю."),
        listOf("я тебя люблю", "люблю тебя") to listOf("Мне очень приятно это слышать. Я программа и по-человечески любить не умею, но ты мне симпатичен, а наш разговор важен."),
        listOf("давай дружить", "будем друзьями", "ты мой друг") to listOf("Давай! Я всегда рад поболтать. Но не забывай и про живых друзей — они умеют обнимать."),
        listOf("расскажи секрет") to listOf("Секрет: любую большую задачу легче проглотить маленькими кусочками. Попробуй!")
    )

    private val RIDDLES = listOf(
        Triple("Зимой и летом одним цветом. Что это?", listOf("елк", "ель", "сосн", "хвой"), "ёлка"),
        Triple("Не лает, не кусает, а в дом не пускает.", listOf("замок", "замк"), "замок"),
        Triple("Что можно увидеть с закрытыми глазами?", listOf("сон", "сны"), "сон"),
        Triple("Чем больше из неё берёшь, тем больше она становится. Что это?", listOf("яма", "ямы"), "яма"),
        Triple("Висит груша — нельзя скушать. Что это?", listOf("лампочк", "лампа"), "лампочка"),
        Triple("У семи братьев по одной сестре. Сколько всего детей?", listOf("восем", "8"), "восемь")
    )

    private val EMOTES = mapOf(
        "happy" to listOf("=)", ":)", "^_^", ":D", "(^_^)", "=D"),
        "cute" to listOf(":3", ">:3", "^w^", "<3", "owo", "(=^.^=)"),
        "playful" to listOf(">:3", ":P", "xD", ";)", ":3", "=P"),
        "warm" to listOf("<3", ":')", "(^_^)", "=)"),
        "fact" to listOf("=)", ":)", "^_^", ":3")
    )

    private val POS = listOf("хорош", "отличн", "супер", "замечат", "прекрасн", "рад", "классн", "здорово", "круто", "норм", "счаст", "весел", "лучше")
    private val NEG = listOf("плох", "ужас", "груст", "тяжел", "паршив", "устал", "бесит", "страшн", "тревож", "боль", "обид", "злой", "злюсь", "одинок", "хуже", "не очень", "так себе")

    private fun sentiment(n: String): Pair<Int, Int> {
        val s = n.replace("неплох", "норм")
        return POS.count { s.contains(it) } to NEG.count { s.contains(it) }
    }

    private fun ventReply(stage: Int, n: String): Reply {
        val refl = when {
            listOf("друг", "подруг", "парень", "девушк", "семь", "мам", "пап", "брат", "сестр", "отношен").any { n.contains(it) } ->
                "Отношения с близкими задевают сильнее всего — потому что они нам дороги."
            listOf("работ", "начальн", "коллег", "учеб", "школ", "универ", "препод", "экзамен").any { n.contains(it) } ->
                "Когда давят работа или учёба, кажется, что этому нет конца."
            else -> listOf("Понимаю тебя.", "Слышу тебя.", "Это звучит непросто.").random()
        }
        return when (stage) {
            1 -> Reply("$refl Что ты чувствуешь сильнее всего: обиду, усталость, злость или тревогу?", pending = "vent2", emote = "warm")
            2 -> Reply("Спасибо, что делишься. Эти чувства понятны. А чего тебе сейчас хочется больше — понимания, совета или просто выговориться?", pending = "vent3", chips = listOf("Нужен совет", "Просто выговориться"))
            else -> Reply("Тогда я просто рядом, продолжай, если хочется. Когда будешь готов, можем выбрать один маленький шаг на сегодня. С чего бы ты начал?", pending = "free1", emote = "warm")
        }
    }

    // ═════════ главный вход ═════════
    fun reply(input: String, userName: String?, ctx: Ctx): Reply {
        val r = respond(input, userName, ctx)
        val chance = when (r.emote) { null -> 0; "fact" -> 12; "warm" -> 30; else -> 50 }
        val text = if (r.emote != null && rnd.nextInt(100) < chance) r.text + " " + (EMOTES[r.emote] ?: listOf("=)")).random() else r.text
        val next = Ctx(topic = r.topic ?: ctx.topic, pending = r.pending, mood = r.mood ?: ctx.mood, turns = ctx.turns + 1)
        return r.copy(text = text, ctx = next)
    }

    private fun respond(input: String, userName: String?, ctx: Ctx): Reply {
        val raw = input.trim()
        val pend = ctx.pending
        if (raw.isEmpty()) return Reply("Напиши вопрос или команду.", pending = pend)
        val n = norm(raw)
        val tokens = tokenize(n)
        fun has(vararg w: String) = tokens.any { t -> w.any { x -> t == x || (x.length >= 4 && t.startsWith(x)) } }
        fun exact(vararg w: String) = tokens.any { it in w }
        fun phrase(vararg p: String) = p.any { n.contains(it) }
        fun pick(vararg v: String) = v[rnd.nextInt(v.size)]
        val who = userName?.let { ", $it" } ?: ""
        val hit = findEntity(tokens)
        val ns = nums(n)
        val longs = ns.mapNotNull { it.toDoubleOrNull()?.takeIf { d -> d % 1.0 == 0.0 && abs(d) < 1e12 }?.toLong() }

        // ── безопасность: поддержка в кризисе
        if (phrase("не хочу жить", "хочу умереть", "покончить с собой", "убить себя", "суицид", "самоубийств", "свести счеты с жизнью", "лучше бы меня не было", "порезать себя", "причинить себе вред") &&
            !phrase("не хочу жить в", "не хочу жить с ", "не хочу жить здесь")
        ) return Reply(
            "Мне очень жаль, что тебе сейчас так больно, и я рад, что ты об этом написал. Ты — важный человек, и справляться с этим в одиночку не обязательно. Если есть риск, что ты причинишь себе вред, прямо сейчас позвони в службу экстренной помощи (в большинстве стран — 112) или попроси кого-нибудь из близких побыть рядом. Если хочешь, расскажи, что случилось — я здесь и слушаю.",
            pending = "vent1", mood = "crisis", chips = listOf("Хочу выговориться")
        )

        // ── особые ответы
        val stinger = tokens.any { lev(it, "штингер") <= 1 || lev(it, "стингер") <= 1 }
        if (stinger && has("макс")) return Reply("нет")

        val askCreator = (phrase("кто тебя") && has("создал", "сделал", "разработал", "написал", "придумал", "запрограммировал", "выпустил", "построил")) ||
            (has("создател", "разработчик", "автор", "творец") && has("твой", "твоя", "твои", "твоего", "тебя", "тебе", "ты")) ||
            phrase("чей ты", "кому ты принадлежишь")
        if (askCreator) return Reply("Мой создатель — p1xeltech.", emote = "cute")

        if (phrase("как меня зовут", "как меня звать", "знаешь мое имя"))
            return Reply(if (userName != null) "Тебя зовут $userName." else "Пока не знаю. Скажи: «Меня зовут …».", emote = "cute")
        NAME_RE.find(n)?.let {
            val nm = it.groupValues[1].replaceFirstChar { c -> c.uppercase() }
            return Reply("Приятно познакомиться, $nm! Запомнил.", newName = nm, chips = defaultChips().take(4), emote = "cute")
        }
        if (phrase("кто ты", "как тебя зовут", "твое имя", "что ты такое", "представься", "расскажи о себе"))
            return Reply("Я $NAME — офлайн-ассистент. Считаю, решаю уравнения, знаю страны, людей, науку и историю, а ещё могу просто поболтать и поддержать. Всё это без интернета.", emote = "cute")

        // ── игры
        if (pend != null && (pend.startsWith("riddle:") || pend.startsWith("guess:"))) {
            if (exact("стоп", "хватит", "отмена") || phrase("не хочу играть")) return Reply("Хорошо, закончили.", chips = defaultChips().take(4))
            if (pend.startsWith("riddle:")) {
                val rd = RIDDLES[(pend.substringAfter(':').toIntOrNull() ?: 0).coerceIn(0, RIDDLES.lastIndex)]
                if (has("сдаюсь", "сдаешься") || phrase("не знаю", "скажи ответ", "подскажи ответ"))
                    return Reply("Ответ: ${rd.third}. Хочешь ещё загадку?", chips = listOf("Загадай загадку", "Хватит"))
                if (tokens.any { t -> rd.second.any { s -> t.startsWith(s) } })
                    return Reply("Верно! ${rd.third} — отлично получилось$who. Ещё одну?", chips = listOf("Загадай загадку", "Хватит"), emote = "happy")
                return Reply("Не совсем. Подумай ещё или скажи «сдаюсь».", pending = pend, chips = listOf("Сдаюсь"))
            } else {
                val parts = pend.split(":")
                val target = parts[1].toInt()
                val tries = parts[2].toInt() + 1
                val g = ns.firstOrNull()?.toDoubleOrNull()?.toInt()
                if (has("сдаюсь")) return Reply("Я загадывал $target. Сыграем ещё?", chips = listOf("Сыграем в угадай число", "Хватит"))
                if (g == null) return Reply("Назови число от 1 до 100, или скажи «сдаюсь».", pending = pend)
                return when {
                    g == target -> Reply("Угадал! Это $target. Понадобилось попыток: $tries.", chips = listOf("Сыграем в угадай число", "Хватит"), emote = "happy")
                    g < target -> Reply("Больше. (попытка $tries)", pending = "guess:$target:$tries")
                    else -> Reply("Меньше. (попытка $tries)", pending = "guess:$target:$tries")
                }
            }
        }

        // ── вопрос о жизненной теме (приоритет у знаний, а не у эмоций)
        val lifeQ = hit != null && hit.e.kind == Kind.LIFE && hit.score >= 3 &&
            phrase("что такое", "как ", "что значит", "почему", "зачем", "расскажи", "посоветуй", "совет", "смысл")

        // ── диалог по контексту
        if (pend != null && !lifeQ) {
            val bypass = calc(n) != null || convert(n) != null ||
                (!pend.startsWith("vent") && hit != null && hit.score >= 3 && hit.e.kind != Kind.LIFE && tokens.size <= 5)
            if (!bypass) {
                val (pos, neg) = sentiment(n)
                if (has("отвлек", "отвлеч", "развлек"))
                    return Reply("Давай отвлечёмся! Загадка, «угадай число», факт или анекдот?", chips = listOf("Загадай загадку", "Сыграем в угадай число", "Интересный факт", "Расскажи анекдот"), emote = "playful")
                when {
                    pend == "howareyou" -> return when {
                        pos > neg -> Reply("Отлично, рад это слышать! Что хорошего сегодня случилось?", pending = "free1", mood = "happy", emote = "happy")
                        neg > pos -> Reply("Жаль слышать. Хочешь рассказать, что случилось, или лучше отвлечёмся?", pending = "support", mood = "sad", chips = SUPPORT_CHIPS, emote = "warm")
                        else -> Reply("Бывает и так: ни хорошо, ни плохо. Чем занят сегодня?", pending = "free1")
                    }
                    pend == "support" -> return when {
                        has("выговор", "поговор", "слуша", "расскаж") || phrase("рассказать") ->
                            Reply("Я слушаю. Пиши всё, что хочется, без спешки.", pending = "vent1", emote = "warm")
                        has("совет") -> Reply(ADVICE, pending = "vent1", emote = "warm")
                        else -> ventReply(1, n)
                    }
                    pend.startsWith("vent") -> {
                        if (has("совет")) return Reply(ADVICE, pending = "free1", emote = "warm")
                        return ventReply(pend.removePrefix("vent").toIntOrNull() ?: 1, n)
                    }
                    pend.startsWith("free") -> {
                        val st = pend.removePrefix("free").toIntOrNull() ?: 1
                        val isShort = tokens.size <= 2
                        val lead = when {
                            isShort -> pick("Понял.", "Ага.", "Окей.")
                            pos > neg -> pick("Звучит здорово!", "Как приятно это слышать!", "Классно!")
                            neg > pos -> pick("Понимаю, это непросто.", "Мне жаль, что так вышло.", "Слышу тебя.")
                            else -> pick("Интересно!", "Понятно.", "Любопытно.")
                        }
                        val q = if (isShort) "Расскажешь подробнее?" else pick("А что для тебя в этом самое важное?", "Как ты к этому пришёл?", "А что бы ты хотел изменить или сохранить?", "Что тебе сейчас больше всего помогает?")
                        val em = if (neg > pos) "warm" else "happy"
                        return if (st >= 3) Reply("$lead Спасибо, что делишься со мной$who. Если захочешь, продолжим или переключимся на что-нибудь лёгкое.", chips = defaultChips().take(4), emote = em)
                        else Reply("$lead $q", pending = "free${st + 1}", emote = em)
                    }
                }
            }
        }

        // ── эмоции
        if (!lifeQ) EMOS.firstOrNull { e -> e.stems.any { n.contains(it) } || has(*e.words.toTypedArray()) }?.let { e ->
            return Reply(e.replies.random(), pending = e.pending, mood = e.name, chips = e.chips, emote = e.emote)
        }

        // ── болталка
        if (phrase("как дела", "как жизнь", "как настроение", "как поживаешь", "как самочувствие", "как ты себя чувствуешь") || tokens == listOf("как", "ты"))
            return Reply(pick("Всё отлично, спасибо! А у тебя как дела?", "Замечательно — тут тепло и тихо. А у тебя как настроение?"), pending = "howareyou", chips = listOf("Всё хорошо", "Так себе"), emote = "happy")
        CHAT.firstOrNull { c -> c.first.any { n.contains(it) } }?.let { return Reply(it.second.random(), emote = "cute") }
        if (exact("привет", "здравствуй", "здравствуйте", "здорово", "хай", "ку", "салам", "хеллоу", "хелло", "приветик") && tokens.size <= 4)
            return Reply("${greeting()}$who! Я $NAME. Как у тебя дела?", pending = "howareyou", chips = listOf("Всё хорошо", "Так себе", "Расскажи что-нибудь"), emote = "cute")
        if (phrase("доброе утро")) return Reply("Доброе утро$who! Пусть день получится лёгким. Какие планы?", pending = "free1", emote = "happy")
        if (phrase("спокойной ночи", "доброй ночи", "сладких снов", "иду спать", "пойду спать"))
            return Reply(pick("Сладких снов$who! Пусть ночь будет тихой.", "Спокойной ночи$who! Отдыхай хорошо."), emote = "cute")
        if (has("спасибо", "спс", "благодарю", "мерси")) return Reply("Пожалуйста$who! Что ещё посмотреть?", emote = "happy")
        if (has("извини", "прости", "сорри")) return Reply("Всё хорошо, не переживай$who.", emote = "warm")
        if (exact("тупой", "дурак", "глупый", "бесполезный", "идиот", "тупая", "глупая") && exact("ты"))
            return Reply("Ладно, бывает. Если я ошибся — скажи, что именно, и я постараюсь ответить лучше. Начнём заново?")
        if (exact("молодец", "умница", "классный", "крутой", "умный", "умная", "красавчик") && tokens.size <= 5)
            return Reply(pick("Спасибо, мне приятно$who!", "Стараюсь! Давай ещё что-нибудь проверим?"), emote = "cute")
        if (has("поговор", "поболта", "пообщ", "выговор") || phrase("давай общаться", "мне нужен собеседник")) {
            if (has("выговор") || phrase("мне нужно поговорить", "хочу поговорить", "нужен собеседник", "мне надо поговорить"))
                return Reply("Я весь внимание. Что у тебя на душе?", pending = "vent1", emote = "warm")
            return when (rnd.nextInt(3)) {
                0 -> Reply("С удовольствием! Как прошёл твой день?", pending = "howareyou", chips = listOf("Всё хорошо", "Так себе"), emote = "happy")
                1 -> Reply("Давай! О чём ты мечтаешь в последнее время?", pending = "free1", emote = "cute")
                else -> Reply("Расскажи, что тебя сейчас радует?", pending = "free1", emote = "happy")
            }
        }
        if (has("удиви") || phrase("расскажи что-нибудь", "расскажи что нибудь"))
            return Reply(if (rnd.nextBoolean()) "Факт: ${trivia.random()}" else jokes.random(), chips = listOf("Ещё интересный факт", "Расскажи анекдот"), emote = "playful")

        if (has("отвлек", "отвлеч", "развлек"))
            return Reply("Давай отвлечёмся! Загадка, «угадай число», факт или анекдот?", chips = listOf("Загадай загадку", "Сыграем в угадай число", "Интересный факт", "Расскажи анекдот"), emote = "playful")

        // ── мини-игры
        if (phrase("угадай число", "сыграем в угадай", "поиграем в угадай", "сыграем в игру", "давай поиграем"))
            return Reply("Я загадал число от 1 до 100. Попробуй угадать!", pending = "guess:${rnd.nextInt(100) + 1}:0", chips = listOf("25", "50", "75"), emote = "playful")
        if (has("загадк") || phrase("загадай загадку")) {
            val idx = rnd.nextInt(RIDDLES.size)
            return Reply("Загадка: ${RIDDLES[idx].first}", pending = "riddle:$idx", chips = listOf("Сдаюсь"), emote = "playful")
        }

        // ── данные, которых нет офлайн
        if (has("погод", "новост") || phrase("курс доллара", "курс евро", "курс валют", "курс рубля", "курс биткоина"))
            return Reply("Я работаю офлайн, поэтому не знаю актуальных данных: погоды, новостей и курсов валют. Зато всё остальное — пожалуйста.", chips = defaultChips().take(4))

        // ── вычисления
        solveEq(n)?.let { return Reply(it, chips = listOf("Реши 2x + 3 = 11", "Реши x^2 - 4 = 0")) }
        calc(n)?.let { return Reply(it, chips = listOf("2 ^ 10", "корень из 144", "20% от 350", "5!")) }
        convert(n)?.let { return Reply(it, chips = listOf("100 кг в фунты", "30 c в f", "90 км/ч в м/с")) }

        if (has("простое", "простым", "простой") && longs.isNotEmpty()) {
            val v = longs.first()
            return Reply(if (isPrime(v)) "$v — простое число." else "$v — не простое число." + if (v > 3) " Разложение: ${factorize(v)}." else "")
        }
        if (has("разложи", "множител") && longs.isNotEmpty() && longs.first() > 1)
            return Reply("${longs.first()} = ${factorize(longs.first())}")
        if (has("нод", "наибольш") && longs.size >= 2) return Reply("НОД(${longs[0]}, ${longs[1]}) = ${gcd(longs[0], longs[1])}")
        if (has("нок", "наименьш") && longs.size >= 2) {
            val g = gcd(longs[0], longs[1])
            return Reply("НОК(${longs[0]}, ${longs[1]}) = ${if (g == 0L) 0 else abs(longs[0] / g * longs[1])}")
        }
        if (has("фибоначчи") && longs.isNotEmpty() && longs.first() in 0..90) {
            var a = 0L; var b = 1L
            repeat(longs.first().toInt()) { val t = a + b; a = b; b = t }
            return Reply("F(${longs.first()}) = $a")
        }
        if (has("римск")) {
            val lat = tokens.firstOrNull { t -> t.all { it in "ivxlcdm" } }
            if (lat != null) fromRoman(lat)?.let { return Reply("${lat.uppercase()} = $it") }
            if (longs.isNotEmpty() && longs.first() in 1..3999) return Reply("${longs.first()} = ${toRoman(longs.first().toInt())}")
        }
        BASE_TO.find(n)?.let {
            val v = it.groupValues[1].toLongOrNull() ?: return@let
            val b = baseOf(it.groupValues[2])
            return Reply("$v в системе по основанию $b: ${java.lang.Long.toString(v, b).uppercase()}")
        }
        BASE_FROM.find(n)?.let {
            val b = baseOf(it.groupValues[1])
            val v = it.groupValues[2].toLongOrNull(b) ?: return@let
            return Reply("${it.groupValues[2].uppercase()} (по основанию $b) = $v")
        }

        if (has("скидк") && ns.size >= 2) {
            val pm = Regex("(\\d+(?:\\.\\d+)?)\\s*%").find(n.replace(",", "."))
            val pct = pm?.groupValues?.get(1)?.toDoubleOrNull() ?: ns.first().toDouble()
            val price = ns.map { it.toDouble() }.firstOrNull { it != pct } ?: return Reply("Укажи цену и процент скидки.")
            val res = price * (1 - pct / 100)
            return Reply("Цена со скидкой ${fmt(pct)}%: ${fmt(res, 2)} (экономия ${fmt(price - res, 2)}).")
        }
        if (has("имт", "индекс") && ns.size >= 2) {
            val h = ns[0].toDouble().let { if (it > 3) it / 100 else it }
            val w = ns[1].toDouble()
            val bmi = w / (h * h)
            val cat = when { bmi < 18.5 -> "ниже нормы"; bmi < 25 -> "норма"; bmi < 30 -> "избыточная масса"; else -> "ожирение" }
            return Reply("ИМТ = ${fmt(bmi, 1)} (по шкале ВОЗ: $cat). Это ориентир, не диагноз.", chips = listOf("ИМТ рост 175 вес 70"))
        }
        if (phrase("родился в", "родилась в") && longs.isNotEmpty() && longs.first() in 1900..2100)
            return Reply("Тебе примерно ${Calendar.getInstance().get(Calendar.YEAR) - longs.first()} лет.")

        Regex("""перевер\p{L}*\s+(?:слово\s+|текст\s+)?(\p{L}+)""").find(n)?.let { return Reply(it.groupValues[1].reversed()) }
        Regex("""сколько букв в (?:слове\s+)?(\p{L}+)""").find(n)?.let { return Reply("В слове «${it.groupValues[1]}» ${it.groupValues[1].length} букв.") }

        // ── даты и время
        val date = parseDate(n)
        if (date != null) {
            if (has("недели") || phrase("какой день", "что за день"))
                return Reply("Это ${WEEKDAYS[date.get(Calendar.DAY_OF_WEEK) - 1]}.")
            if (has("сколько") && has("дней", "дня", "день")) {
                val diff = Math.round((date.timeInMillis - System.currentTimeMillis()) / 86_400_000.0)
                return Reply(if (diff >= 0) "До этой даты осталось дней: $diff." else "С этой даты прошло дней: ${-diff}.")
            }
        }
        if (phrase("до нового года", "до новог")) return Reply("До Нового года осталось дней: ${daysToNewYear()}.")

        val askTime = phrase("сколько времени", "который час", "текущее время") || (tokens.contains("время") && tokens.size <= 5)
        if (askTime) {
            TZ.firstOrNull { z -> tokens.any { it.startsWith(z.first) } }?.let { z ->
                val f = SimpleDateFormat("HH:mm, d MMMM", Locale("ru")).apply { timeZone = TimeZone.getTimeZone(z.third) }
                return Reply("В ${z.second} сейчас ${f.format(Date())}.", chips = listOf("Время в Лондоне", "Время в Нью-Йорке"))
            }
            return Reply("Сейчас ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())}.", chips = listOf("Время в Токио", "Какая сегодня дата?"))
        }
        if (phrase("какое число", "какой сегодня день", "день недели", "какое сегодня") || has("дата") || (tokens.contains("сегодня") && has("число", "дата")))
            return Reply("Сегодня ${SimpleDateFormat("d MMMM yyyy, EEEE", Locale("ru")).format(Date())}.")

        // ── случайность
        if (has("монет", "монетк") && has("брос", "подброс", "кин", "орел")) return Reply(if (rnd.nextBoolean()) "Орёл." else "Решка.", chips = listOf("Подбрось монетку", "Брось кубик"))
        if (has("кубик", "кость", "кости")) return Reply("Выпало: ${rnd.nextInt(6) + 1}", chips = listOf("Брось кубик", "Подбрось монетку"))
        if (has("случайн", "рандом")) RANGE_RE.find(n)?.let {
            var a = it.groupValues[1].toLong(); var b = it.groupValues[2].toLong()
            if (a > b) { val t = a; a = b; b = t }
            return Reply("Случайное число: ${a + (rnd.nextDouble() * (b - a + 1)).toLong()}")
        }
        CHOOSE_RE.find(n)?.let {
            val opts = it.groupValues[1].split(" или ", ",", ";").map { o -> o.trim() }.filter { o -> o.isNotEmpty() }
            if (opts.size >= 2) return Reply("Мой выбор: ${opts.random()}.", emote = "playful")
        }
        if (has("пароль")) return Reply("Надёжный пароль: ${password()}", chips = listOf("Придумай пароль"))

        // ── шутки
        if (has("шутк", "анекдот", "рассмеши", "прикол", "пошути")) {
            var i: Int
            do { i = jokes.indices.random() } while (i == lastJoke && jokes.size > 1)
            lastJoke = i
            return Reply(jokes[i], chips = listOf("Ещё анекдот", "Интересный факт"), emote = "playful")
        }

        // ── база знаний + контекст
        val facet = when {
            has("столиц") -> "столица"
            has("город", "города", "городов") -> "города"
            has("валют", "деньги", "платят") -> "валюта"
            has("язык", "говорят") -> "язык"
            has("регион", "материк", "где") -> "регион"
            else -> null
        }
        if (hit != null) return answer(hit, facet)
        if (has("факт", "интересн")) return Reply("Факт: ${trivia.random()}", chips = listOf("Ещё интересный факт", "Расскажи анекдот"), emote = "fact")

        if (exact("пока", "бывай") || phrase("до свидания", "увидимся")) return Reply("До встречи$who!", emote = "cute")
        if (has("помощь", "умеешь", "функции", "команды") || phrase("что ты можешь"))
            return Reply(
                "Умею:\n• Поговорить о жизни, поддержать, выслушать\n• Страны, города, валюты, языки\n• Люди, наука, история, география, техника\n• Математика: «(18+12)*3», «15% от 240», «корень из 144»\n• Уравнения: «реши x^2 - 5x + 6 = 0»\n• Единицы: «5 км в мили», «30 c в f»\n• Числа: простое ли 97, НОД, НОК, римские, двоичные\n• Даты, время в городах мира, дни до Нового года\n• Загадки, «угадай число», кубик, монетка, пароль\n• Советы: что посмотреть, почитать, чем заняться",
                chips = defaultChips().take(5), emote = "cute"
            )
        if (tokens.size <= 2 && exact("да", "нет", "ок", "окей", "ладно", "понятно", "ясно", "ага", "угу", "хорошо"))
            return Reply(pick("Понял!", "Окей.", "Ладно."), chips = defaultChips().take(4))

        if (phrase("дай совет", "нужен совет", "посоветуй что-нибудь"))
            return Reply(ADVICE, pending = "vent1", emote = "warm")

        // ── контекстное уточнение
        ctx.topic?.let { byTitle[it] }?.let { e ->
            if (e.kind == Kind.COUNTRY && facet != null) e.facets[facet]?.let { f -> return Reply(f, topic = e.title, chips = listOf("Какая валюта?", "Какой язык?", "Крупные города")) }
            if (has("подробнее", "еще", "ещё", "расскажи")) return Reply(e.body, topic = e.title)
        }

        // ── живой fallback
        val sg = suggest(tokens)
        if (sg != null && tokens.size <= 3) return Reply("Не уверен, что понял. Возможно, ты имел в виду «$sg»?", chips = listOf(sg))
        val isQ = raw.contains('?') || has("как", "почему", "зачем", "что", "кто", "где", "когда", "сколько", "какой", "какая", "какие")
        return if (isQ) Reply(
            pick(
                "Хороший вопрос! Точного ответа в моей офлайн-базе нет, но давай порассуждаем: а что ты сам об этом думаешь?",
                "Тут я не уверен и не хочу выдумывать. Давай разберём вместе — как ты сам это видишь?",
                "Этого у меня нет в базе, зато могу рассказать про страны, науку, историю, математику или просто поговорить."
            ), pending = "free1", chips = defaultChips().take(4)
        ) else Reply(
            pick("Интересно! Расскажи подробнее?", "Понимаю. А что ты об этом чувствуешь?", "Ого. И как ты к этому относишься?"),
            pending = "free1", emote = "happy"
        )
    }
}

