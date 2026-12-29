package com.voicequick

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

sealed class ParsedCommand {
    data class Alarm(val hour24: Int, val minute: Int, val label: String) : ParsedCommand()
    data class Timer(val seconds: Int, val label: String) : ParsedCommand()
    data class Reminder(val secondsFromNow: Int, val hour24: Int, val minute: Int, val message: String) : ParsedCommand()
    data class CalendarEvent(
        val title: String,
        val startMillis: Long,
        val endMillis: Long,
        val displayTime: String
    ) : ParsedCommand()
    data class Note(val content: String) : ParsedCommand()
    data class Answer(val expression: String, val result: String) : ParsedCommand()
    data class TooFar(val raw: String) : ParsedCommand()
    data class Unknown(val raw: String) : ParsedCommand()
}

object CommandParser {

    private const val MAX_TIMER_SECONDS = 86_400 // 24 hours (system Clock timer limit)

    // --- Quick Note ---
    private val NOTE_PREFIX_REGEX = Regex(
        "^(?:please\\s+)?(?:take\\s+a\\s+note|new\\s+note|save\\s+a?\\s*note|add\\s+a?\\s*note|jot\\s+down|write\\s+down|note(?:\\s+down)?)\\s*[:,-]?\\s+(.+)$",
        RegexOption.IGNORE_CASE
    )

    // --- Math & Unit Conversions ---
    private val MATH_PREFIX_REGEX = Regex(
        "^(?:what\\s+is|what's|calculate|compute|convert|how\\s+much\\s+is|how\\s+many)\\s+",
        RegexOption.IGNORE_CASE
    )
    private val PERCENT_REGEX = Regex(
        "^([+-]?\\d+(?:\\.\\d+)?)\\s*(?:%|percent)\\s+of\\s+([+-]?\\d+(?:\\.\\d+)?)$",
        RegexOption.IGNORE_CASE
    )
    private val ARITHMETIC_REGEX = Regex(
        "^([+-]?\\d+(?:\\.\\d+)?)\\s*(\\+|-|\\*|x|×|/|÷|plus|minus|times|multiplied\\s+by|divided\\s+by|over)\\s*([+-]?\\d+(?:\\.\\d+)?)$",
        RegexOption.IGNORE_CASE
    )
    private val UNIT_REGEX = Regex(
        "^([+-]?\\d+(?:\\.\\d+)?)\\s*([a-zA-Z°]+(?:\\s+[a-zA-Z]+)?)\\s+(?:in|to|into|as)\\s+([a-zA-Z°]+(?:\\s+[a-zA-Z]+)?)$",
        RegexOption.IGNORE_CASE
    )

    // --- Alarm / Timer / Reminder / Calendar ---
    private val ALARM_REGEX = Regex("\\b(alarm|wake me|wake up)\\b", RegexOption.IGNORE_CASE)
    private val TIMER_REGEX = Regex("\\b(timer|countdown)\\b", RegexOption.IGNORE_CASE)
    private val REMIND_REGEX = Regex("\\b(remind|reminder|remember)\\b", RegexOption.IGNORE_CASE)
    private val CALENDAR_REGEX = Regex("\\b(schedule|calendar|add\\s+an?\\s+event|new\\s+event|event|meeting|appointment)\\b", RegexOption.IGNORE_CASE)

    private val DAY_AFTER_TOMORROW_REGEX = Regex("\\bday\\s+after\\s+tomorrow\\b", RegexOption.IGNORE_CASE)
    private val TOMORROW_REGEX = Regex("\\btomorrow\\b", RegexOption.IGNORE_CASE)
    private val TODAY_REGEX = Regex("\\btoday\\b", RegexOption.IGNORE_CASE)
    private val WEEKDAY_REGEX = Regex(
        "\\b(?:on\\s+)?(next\\s+)?(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b",
        RegexOption.IGNORE_CASE
    )
    private val DAYS_WEEKS_DURATION_REGEX = Regex(
        "\\b(?:(?:in|after)\\s+)?(\\d+|an?)\\s*(days?|weeks?)\\b",
        RegexOption.IGNORE_CASE
    )

    private val HALF_PAST_REGEX = Regex("\\bhalf past\\s+(\\d{1,2})\\b", RegexOption.IGNORE_CASE)
    private val QUARTER_TO_REGEX = Regex("\\bquarter to\\s+(\\d{1,2})\\b", RegexOption.IGNORE_CASE)
    private val QUARTER_PAST_REGEX = Regex("\\bquarter past\\s+(\\d{1,2})\\b", RegexOption.IGNORE_CASE)
    private val SPACE_TIME_REGEX = Regex("\\b(at|for)\\s+(\\d{1,2})\\s+([0-5]\\d)\\b", RegexOption.IGNORE_CASE)

    private val HALF_HOUR_REGEX = Regex("\\b(?:(?:in|after|for)\\s+)?half\\s+an?\\s+hour\\b", RegexOption.IGNORE_CASE)
    private val HOUR_HALF_REGEX = Regex("\\b(?:(?:in|after|for)\\s+)?(?:an?|1)\\s+hour\\s+and\\s+a\\s+half\\b", RegexOption.IGNORE_CASE)
    private val DURATION_REGEX = Regex(
        "\\b(?:(?:in|after|for)\\s+)?(?:(\\d+|an?)\\s*(?:hours?|hrs?)\\s*(?:and\\s*)?)?(?:(\\d+|an?)\\s*(?:minutes?|mins?)\\s*(?:and\\s*)?)?(?:(\\d+|an?)\\s*(?:seconds?|secs?))?\\b",
        RegexOption.IGNORE_CASE
    )

    private val CLOCK_REGEX = Regex(
        "\\b(?:at\\s+|for\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?\\b",
        RegexOption.IGNORE_CASE
    )

    private val MORNING_REGEX = Regex("\\b(?:in the\\s+)?morning\\b", RegexOption.IGNORE_CASE)
    private val EVENING_NIGHT_REGEX = Regex("\\b(?:in the\\s+|at\\s+)?(evening|night|afternoon)\\b", RegexOption.IGNORE_CASE)

    private val TRIGGER_WORDS_REGEX = Regex(
        "\\b(set\\s+an?\\s+alarm|set\\s+alarm|alarm|wake\\s+me\\s+up|wake\\s+me|set\\s+a\\s+timer|set\\s+timer|timer|countdown|remind\\s+me|set\\s+a\\s+reminder|reminder|remind|remember|schedule\\s+an?|schedule|add\\s+an?\\s+event|new\\s+event|add\\s+to\\s+calendar|calendar)\\b",
        RegexOption.IGNORE_CASE
    )
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val LEADING_PREP_REGEX = Regex("^(to|for|at|on|about|that|a|an)\\s+", RegexOption.IGNORE_CASE)
    private val TRAILING_PREP_REGEX = Regex("\\s+(to|for|at|on|a|an)$", RegexOption.IGNORE_CASE)

    private val NUMBER_WORDS = mapOf(
        "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5",
        "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9", "ten" to "10",
        "eleven" to "11", "twelve" to "12", "fifteen" to "15", "twenty" to "20",
        "thirty" to "30", "forty" to "40", "forty five" to "45", "forty-five" to "45"
    )
    private val NUMBER_WORD_REGEX = Regex(
        "\\b(forty[\\s-]five|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fifteen|twenty|thirty|forty)\\b",
        RegexOption.IGNORE_CASE
    )

    private val EVENT_DATE_FMT = DateTimeFormatter.ofPattern("EEE, MMM d · HH:mm", Locale.getDefault())

    fun parse(
        rawInput: String,
        now: LocalDateTime = LocalDateTime.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): ParsedCommand {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ParsedCommand.Unknown(rawInput)

        // 1. Quick Note (preserve raw wording before number normalization)
        NOTE_PREFIX_REGEX.matchEntire(trimmed)?.let { m ->
            val body = m.groupValues[1].trim()
            if (body.isNotEmpty()) {
                return ParsedCommand.Note(body.replaceFirstChar { it.uppercase() })
            }
        }

        val normalized = normalize(trimmed)
        val isAlarm = ALARM_REGEX.containsMatchIn(normalized)
        val isTimer = TIMER_REGEX.containsMatchIn(normalized)
        val isRemind = REMIND_REGEX.containsMatchIn(normalized)
        val isCalendar = CALENDAR_REGEX.containsMatchIn(normalized)

        // 2. Quick Math & Unit Conversions (only when not an alarm/timer/reminder/calendar command)
        if (!isAlarm && !isTimer && !isRemind && !isCalendar) {
            tryParseMathOrUnit(normalized)?.let { return it }
        }

        // 3. Multi-day relative duration ("in 2 days", "in 1 week") -> Calendar Event
        DAYS_WEEKS_DURATION_REGEX.find(normalized)?.let { m ->
            val count = parseUnitNum(m.groupValues[1].lowercase())
            val unit = m.groupValues[2].lowercase()
            if (count > 0 && !isTimer) {
                val daysToAdd = if (unit.startsWith("week")) count * 7L else count.toLong()
                var target = now.plusDays(daysToAdd).withSecond(0).withNano(0)
                val withoutDays = normalized.removeRange(m.range)
                val clockMatch = findExplicitClockMatch(withoutDays)
                val title: String
                if (clockMatch != null) {
                    val h = clockMatch.groupValues[1].toIntOrNull() ?: 9
                    val min = clockMatch.groupValues[2].toIntOrNull() ?: 0
                    val mer = clockMatch.groupValues[3].replace(".", "").lowercase()
                    if (h <= 23 && min <= 59) {
                        val hour24 = resolveHour24(
                            h, min, mer,
                            MORNING_REGEX.containsMatchIn(normalized),
                            EVENING_NIGHT_REGEX.containsMatchIn(normalized),
                            isFutureDate = true,
                            now = now
                        )
                        target = target.withHour(hour24).withMinute(min)
                    }
                    title = cleanLabel(withoutDays, clockMatch.range)
                } else {
                    target = target.withHour(9).withMinute(0)
                    title = cleanLabel(normalized, m.range)
                }
                return buildCalendarEvent(title.ifBlank { "Reminder" }, target, zone)
            }
        }

        val isDayAfterTomorrow = DAY_AFTER_TOMORROW_REGEX.containsMatchIn(normalized)
        val isTomorrow = !isDayAfterTomorrow && TOMORROW_REGEX.containsMatchIn(normalized)
        val weekdayMatch = WEEKDAY_REGEX.find(normalized)
        val hasExplicitFutureDate = isDayAfterTomorrow || weekdayMatch != null
        val explicitClock = findExplicitClockMatch(normalized)

        // 4. Short Duration ("15 minutes", "90 seconds", "in 1 hour 30 minutes", "half an hour")
        val durResult = extractDurationSeconds(normalized)
        val durText = durResult?.let { normalized.substring(it.second) } ?: ""
        val durStartsInOrAfter = durText.startsWith("in ", ignoreCase = true) ||
            durText.startsWith("after ", ignoreCase = true)
        if (durResult != null && (explicitClock == null || isTimer || durStartsInOrAfter) && !hasExplicitFutureDate) {
            val (seconds, matchedSpan) = durResult
            val cleaned = cleanLabel(normalized, matchedSpan)
            return when {
                isAlarm -> {
                    val target = now.plusSeconds(seconds.toLong())
                    ParsedCommand.Alarm(target.hour, target.minute, cleaned)
                }
                isTimer || (!isRemind && !isCalendar && cleaned.isBlank()) -> {
                    if (seconds > MAX_TIMER_SECONDS) ParsedCommand.TooFar(rawInput)
                    else ParsedCommand.Timer(seconds, cleaned)
                }
                isCalendar || seconds > MAX_TIMER_SECONDS -> {
                    val target = now.plusSeconds(seconds.toLong()).withSecond(0).withNano(0)
                    buildCalendarEvent(cleaned.ifBlank { "Event" }, target, zone)
                }
                else -> {
                    val target = now.plusSeconds(seconds.toLong())
                    ParsedCommand.Reminder(seconds, target.hour, target.minute, cleaned.ifBlank { "Reminder" })
                }
            }
        }

        // 5. Clock time & Calendar Date resolution
        val clockMatch = findBestClockMatch(normalized)
        if (clockMatch == null) {
            // Allow calendar/reminder with a weekday or future day even if no clock time was spoken (defaults to 09:00)
            if ((isCalendar || isRemind) && (hasExplicitFutureDate || isTomorrow)) {
                val target = resolveTargetDate(now, isDayAfterTomorrow, isTomorrow, weekdayMatch)
                    .withHour(9).withMinute(0).withSecond(0).withNano(0)
                val title = cleanLabel(normalized, null)
                return buildCalendarEvent(title.ifBlank { "Event" }, target, zone)
            }
            return ParsedCommand.Unknown(rawInput)
        }

        val rawHour = clockMatch.groupValues[1].toIntOrNull() ?: return ParsedCommand.Unknown(rawInput)
        val rawMin = clockMatch.groupValues[2].toIntOrNull() ?: 0
        val meridiem = clockMatch.groupValues[3].replace(".", "").lowercase()
        if (rawHour > 23 || rawMin > 59) return ParsedCommand.Unknown(rawInput)

        val isFutureDate = isTomorrow || hasExplicitFutureDate
        val hour24 = resolveHour24(
            rawHour = rawHour,
            rawMin = rawMin,
            meridiem = meridiem,
            isMorning = MORNING_REGEX.containsMatchIn(normalized),
            isEveningOrNight = EVENING_NIGHT_REGEX.containsMatchIn(normalized),
            isFutureDate = isFutureDate,
            now = now
        )

        var target = resolveTargetDate(now, isDayAfterTomorrow, isTomorrow, weekdayMatch)
            .withHour(hour24).withMinute(rawMin).withSecond(0).withNano(0)
        if (!isFutureDate && !target.isAfter(now)) {
            target = target.plusDays(1)
        }

        val cleaned = cleanLabel(normalized, clockMatch.range)
        if (isAlarm) {
            return ParsedCommand.Alarm(target.hour, target.minute, cleaned)
        }

        val diffSeconds = Duration.between(now, target).seconds
        if (diffSeconds <= 0) return ParsedCommand.Unknown(rawInput)

        // Explicit calendar events OR any reminder >24h away go to Calendar
        if (isCalendar || hasExplicitFutureDate || diffSeconds > MAX_TIMER_SECONDS) {
            return buildCalendarEvent(cleaned.ifBlank { "Event" }, target, zone)
        }

        return if (isTimer && !isRemind) {
            ParsedCommand.Timer(diffSeconds.toInt(), cleaned)
        } else {
            ParsedCommand.Reminder(diffSeconds.toInt(), target.hour, target.minute, cleaned.ifBlank { "Reminder" })
        }
    }

    private fun buildCalendarEvent(title: String, start: LocalDateTime, zone: ZoneId): ParsedCommand.CalendarEvent {
        val startMillis = start.atZone(zone).toInstant().toEpochMilli()
        val endMillis = start.plusHours(1).atZone(zone).toInstant().toEpochMilli()
        return ParsedCommand.CalendarEvent(
            title = title,
            startMillis = startMillis,
            endMillis = endMillis,
            displayTime = start.format(EVENT_DATE_FMT)
        )
    }

    private fun resolveTargetDate(
        now: LocalDateTime,
        isDayAfterTomorrow: Boolean,
        isTomorrow: Boolean,
        weekdayMatch: MatchResult?
    ): LocalDateTime {
        if (isDayAfterTomorrow) return now.plusDays(2)
        if (isTomorrow) return now.plusDays(1)
        if (weekdayMatch != null) {
            val isNext = weekdayMatch.groupValues[1].isNotBlank()
            val targetDow = parseDayOfWeek(weekdayMatch.groupValues[2].lowercase())
            var daysAhead = (targetDow.value - now.dayOfWeek.value + 7) % 7
            if (daysAhead == 0 || isNext) {
                daysAhead = if (daysAhead == 0) 7 else daysAhead
            }
            return now.plusDays(daysAhead.toLong())
        }
        return now
    }

    private fun parseDayOfWeek(name: String): DayOfWeek = when (name) {
        "monday" -> DayOfWeek.MONDAY
        "tuesday" -> DayOfWeek.TUESDAY
        "wednesday" -> DayOfWeek.WEDNESDAY
        "thursday" -> DayOfWeek.THURSDAY
        "friday" -> DayOfWeek.FRIDAY
        "saturday" -> DayOfWeek.SATURDAY
        else -> DayOfWeek.SUNDAY
    }

    // --- Math & Unit Conversion Engine ---
    private fun tryParseMathOrUnit(text: String): ParsedCommand.Answer? {
        val stripped = Regex("(?<=\\d),(?=\\d)").replace(
            MATH_PREFIX_REGEX.replace(text, "").trim().trimEnd('?', '.'),
            ""
        )

        // Percentage: "18 percent of 2400" / "15% of 850"
        PERCENT_REGEX.matchEntire(stripped)?.let { m ->
            val pct = m.groupValues[1].toDoubleOrNull() ?: return null
            val base = m.groupValues[2].toDoubleOrNull() ?: return null
            val res = (pct / 100.0) * base
            return ParsedCommand.Answer(
                expression = "${fmtNum(pct)}% of ${fmtNum(base)}",
                result = fmtNum(res)
            )
        }

        // Arithmetic: "45 times 12", "144 / 12", "350 plus 125"
        ARITHMETIC_REGEX.matchEntire(stripped)?.let { m ->
            val a = m.groupValues[1].toDoubleOrNull() ?: return null
            val opRaw = m.groupValues[2].lowercase().replace(MULTI_SPACE_REGEX, " ")
            val b = m.groupValues[3].toDoubleOrNull() ?: return null
            val (sym, res) = when (opRaw) {
                "+", "plus" -> "+" to (a + b)
                "-", "minus" -> "−" to (a - b)
                "*", "x", "×", "times", "multiplied by" -> "×" to (a * b)
                "/", "÷", "divided by", "over" -> {
                    if (abs(b) < 1e-12) return null
                    "÷" to (a / b)
                }
                else -> return null
            }
            return ParsedCommand.Answer(
                expression = "${fmtNum(a)} $sym ${fmtNum(b)}",
                result = fmtNum(res)
            )
        }

        // Unit conversion: "72 fahrenheit in celsius", "5 km to miles"
        UNIT_REGEX.matchEntire(stripped)?.let { m ->
            val value = m.groupValues[1].toDoubleOrNull() ?: return null
            val from = canonicalUnit(m.groupValues[2]) ?: return null
            val to = canonicalUnit(m.groupValues[3]) ?: return null
            if (from == to) return null
            val converted = convertUnit(value, from, to) ?: return null
            return ParsedCommand.Answer(
                expression = "${fmtNum(value)} $from → $to",
                result = "${fmtNum(converted)} $to"
            )
        }

        return null
    }

    private fun canonicalUnit(raw: String): String? {
        return when (raw.lowercase().replace(".", "").replace(MULTI_SPACE_REGEX, " ").replace("° ", "°").trim()) {
            "c", "°c", "celsius", "centigrade", "degrees celsius", "degree celsius" -> "°C"
            "f", "°f", "fahrenheit", "degrees fahrenheit", "degree fahrenheit" -> "°F"
            "km", "kilometer", "kilometers", "kilometre", "kilometres" -> "km"
            "mi", "mile", "miles" -> "mi"
            "m", "meter", "meters", "metre", "metres" -> "m"
            "ft", "foot", "feet" -> "ft"
            "cm", "centimeter", "centimeters", "centimetre", "centimetres" -> "cm"
            "in", "inch", "inches" -> "in"
            "kg", "kilo", "kilos", "kilogram", "kilograms" -> "kg"
            "lb", "lbs", "pound", "pounds" -> "lb"
            "g", "gram", "grams" -> "g"
            "oz", "ounce", "ounces" -> "oz"
            "l", "liter", "liters", "litre", "litres" -> "L"
            "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> "mL"
            "gal", "gallon", "gallons" -> "gal"
            else -> null
        }
    }

    private fun convertUnit(value: Double, from: String, to: String): Double? {
        // Temperature
        if (from == "°C" && to == "°F") return value * 9.0 / 5.0 + 32.0
        if (from == "°F" && to == "°C") return (value - 32.0) * 5.0 / 9.0

        // Length (base: meters)
        val lengthToMeters = mapOf(
            "m" to 1.0,
            "km" to 1000.0,
            "cm" to 0.01,
            "mi" to 1609.344,
            "ft" to 0.3048,
            "in" to 0.0254
        )
        if (from in lengthToMeters && to in lengthToMeters) {
            return value * lengthToMeters[from]!! / lengthToMeters[to]!!
        }

        // Weight (base: grams)
        val weightToGrams = mapOf(
            "g" to 1.0,
            "kg" to 1000.0,
            "lb" to 453.59237,
            "oz" to 28.349523125
        )
        if (from in weightToGrams && to in weightToGrams) {
            return value * weightToGrams[from]!! / weightToGrams[to]!!
        }

        // Volume (base: liters)
        val volToLiters = mapOf(
            "L" to 1.0,
            "mL" to 0.001,
            "gal" to 3.785411784
        )
        if (from in volToLiters && to in volToLiters) {
            return value * volToLiters[from]!! / volToLiters[to]!!
        }

        return null
    }

    private fun fmtNum(v: Double): String {
        val rounded = kotlin.math.round(v * 100.0) / 100.0
        return if (abs(rounded - rounded.toLong().toDouble()) < 1e-9) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
        }
    }

    // --- Normalization & Time Helpers ---
    private fun normalize(text: String): String {
        var s = text.trim()
        s = NUMBER_WORD_REGEX.replace(s) { m ->
            NUMBER_WORDS[m.value.lowercase().replace("-", " ")] ?: m.value
        }
        s = HALF_PAST_REGEX.replace(s) { m -> "${m.groupValues[1]}:30" }
        s = QUARTER_PAST_REGEX.replace(s) { m -> "${m.groupValues[1]}:15" }
        s = SPACE_TIME_REGEX.replace(s) { m -> "${m.groupValues[1]} ${m.groupValues[2]}:${m.groupValues[3]}" }
        s = QUARTER_TO_REGEX.replace(s) { m ->
            val h = m.groupValues[1].toIntOrNull() ?: 1
            val prev = if (h <= 1) 12 else h - 1
            "$prev:45"
        }
        return s
    }

    private fun extractDurationSeconds(text: String): Pair<Int, IntRange>? {
        HOUR_HALF_REGEX.find(text)?.let { return 5400 to it.range }
        HALF_HOUR_REGEX.find(text)?.let { return 1800 to it.range }

        for (m in DURATION_REGEX.findAll(text)) {
            val hrStr = m.groupValues[1].lowercase()
            val minStr = m.groupValues[2].lowercase()
            val secStr = m.groupValues[3].lowercase()
            if (hrStr.isEmpty() && minStr.isEmpty() && secStr.isEmpty()) continue

            val hrs = parseUnitNum(hrStr)
            val mins = parseUnitNum(minStr)
            val secs = parseUnitNum(secStr)
            val total = hrs * 3600 + mins * 60 + secs
            if (total > 0) return total to m.range
        }
        return null
    }

    private fun parseUnitNum(token: String): Int = when (token) {
        "" -> 0
        "a", "an" -> 1
        else -> token.toIntOrNull() ?: 0
    }

    private fun findExplicitClockMatch(text: String): MatchResult? {
        return CLOCK_REGEX.findAll(text).firstOrNull {
            it.groupValues[2].isNotEmpty() ||
                it.groupValues[3].isNotEmpty() ||
                it.value.startsWith("at ", ignoreCase = true)
        }
    }

    private fun findBestClockMatch(text: String): MatchResult? {
        val matches = CLOCK_REGEX.findAll(text).toList()
        if (matches.isEmpty()) return null
        return findExplicitClockMatch(text)
            ?: matches.firstOrNull { it.value.startsWith("for ", ignoreCase = true) }
            ?: matches.first()
    }

    private fun resolveHour24(
        rawHour: Int,
        rawMin: Int,
        meridiem: String,
        isMorning: Boolean,
        isEveningOrNight: Boolean,
        isFutureDate: Boolean,
        now: LocalDateTime
    ): Int {
        if (rawHour >= 13) return rawHour
        if (meridiem == "am") return if (rawHour == 12) 0 else rawHour
        if (meridiem == "pm") return if (rawHour == 12) 12 else rawHour + 12
        if (isMorning) return if (rawHour == 12) 0 else rawHour
        if (isEveningOrNight) return if (rawHour == 12) 12 else rawHour + 12

        if (isFutureDate) {
            return if (rawHour == 12) 12 else rawHour
        }
        val amHour = if (rawHour == 12) 0 else rawHour
        val pmHour = if (rawHour == 12) 12 else rawHour + 12
        val amCandidate = now.withHour(amHour).withMinute(rawMin).withSecond(0).withNano(0)
        val pmCandidate = now.withHour(pmHour).withMinute(rawMin).withSecond(0).withNano(0)

        return when {
            amCandidate.isAfter(now) -> amHour
            pmCandidate.isAfter(now) -> pmHour
            else -> amHour
        }
    }

    private fun cleanLabel(text: String, timeRange: IntRange?): String {
        var s = if (timeRange != null) text.removeRange(timeRange) else text
        s = DAY_AFTER_TOMORROW_REGEX.replace(s, "")
        s = TOMORROW_REGEX.replace(s, "")
        s = TODAY_REGEX.replace(s, "")
        s = WEEKDAY_REGEX.replace(s, "")
        s = MORNING_REGEX.replace(s, "")
        s = EVENING_NIGHT_REGEX.replace(s, "")
        s = TRIGGER_WORDS_REGEX.replace(s, "")
        s = MULTI_SPACE_REGEX.replace(s, " ").trim()
        s = LEADING_PREP_REGEX.replace(s, "")
        s = TRAILING_PREP_REGEX.replace(s, "")
        s = s.trim(' ', '.', ',', '-', ':')
        return if (s.isNotEmpty()) s.replaceFirstChar { it.uppercase() } else ""
    }
}
