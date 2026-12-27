package com.voicequick

import java.time.Duration
import java.time.LocalDateTime

sealed class ParsedCommand {
    data class Alarm(val hour24: Int, val minute: Int, val label: String) : ParsedCommand()
    data class Timer(val seconds: Int, val label: String) : ParsedCommand()
    data class Reminder(val secondsFromNow: Int, val hour24: Int, val minute: Int, val message: String) : ParsedCommand()
    data class TooFar(val raw: String) : ParsedCommand()
    data class Unknown(val raw: String) : ParsedCommand()
}

object CommandParser {

    private const val MAX_TIMER_SECONDS = 86_400 // 24 hours (system Clock timer limit)

    private val ALARM_REGEX = Regex("\\b(alarm|wake me|wake up)\\b", RegexOption.IGNORE_CASE)
    private val TIMER_REGEX = Regex("\\b(timer|countdown)\\b", RegexOption.IGNORE_CASE)
    private val REMIND_REGEX = Regex("\\b(remind|reminder|remember)\\b", RegexOption.IGNORE_CASE)

    private val HALF_PAST_REGEX = Regex("\\bhalf past\\s+(\\d{1,2})\\b", RegexOption.IGNORE_CASE)
    private val QUARTER_TO_REGEX = Regex("\\bquarter to\\s+(\\d{1,2})\\b", RegexOption.IGNORE_CASE)
    private val QUARTER_PAST_REGEX = Regex("\\bquarter past\\s+(\\d{1,2})\\b", RegexOption.IGNORE_CASE)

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

    private val TOMORROW_REGEX = Regex("\\btomorrow\\b", RegexOption.IGNORE_CASE)
    private val TODAY_REGEX = Regex("\\btoday\\b", RegexOption.IGNORE_CASE)
    private val MORNING_REGEX = Regex("\\b(?:in the\\s+)?morning\\b", RegexOption.IGNORE_CASE)
    private val EVENING_NIGHT_REGEX = Regex("\\b(?:in the\\s+|at\\s+)?(evening|night|afternoon)\\b", RegexOption.IGNORE_CASE)

    private val TRIGGER_WORDS_REGEX = Regex(
        "\\b(set\\s+an?\\s+alarm|set\\s+alarm|alarm|wake\\s+me\\s+up|wake\\s+me|set\\s+a\\s+timer|set\\s+timer|timer|countdown|remind\\s+me|set\\s+a\\s+reminder|reminder|remind|remember)\\b",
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

    fun parse(rawInput: String, now: LocalDateTime = LocalDateTime.now()): ParsedCommand {
        val normalized = normalize(rawInput)
        val isAlarm = ALARM_REGEX.containsMatchIn(normalized)
        val isTimer = TIMER_REGEX.containsMatchIn(normalized)
        val isRemind = REMIND_REGEX.containsMatchIn(normalized)
        val isTomorrow = TOMORROW_REGEX.containsMatchIn(normalized)

        // 1. Duration ("15 minutes", "90 seconds", "in 1 hour 30 minutes", "half an hour")
        val durResult = extractDurationSeconds(normalized)
        if (durResult != null) {
            val (seconds, matchedSpan) = durResult
            val cleaned = cleanLabel(normalized, matchedSpan)
            return when {
                isAlarm -> {
                    val target = now.plusSeconds(seconds.toLong())
                    ParsedCommand.Alarm(target.hour, target.minute, cleaned)
                }
                isTimer || (!isRemind && cleaned.isBlank()) -> {
                    if (seconds > MAX_TIMER_SECONDS) ParsedCommand.TooFar(rawInput)
                    else ParsedCommand.Timer(seconds, cleaned)
                }
                else -> {
                    if (seconds > MAX_TIMER_SECONDS) ParsedCommand.TooFar(rawInput)
                    else {
                        val target = now.plusSeconds(seconds.toLong())
                        ParsedCommand.Reminder(seconds, target.hour, target.minute, cleaned.ifBlank { "Reminder" })
                    }
                }
            }
        }

        // 2. Clock time ("6:45", "7 am", "at 8", "quarter to 7" -> "6:45")
        val clockMatch = findBestClockMatch(normalized) ?: return ParsedCommand.Unknown(rawInput)
        val rawHour = clockMatch.groupValues[1].toIntOrNull() ?: return ParsedCommand.Unknown(rawInput)
        val rawMin = clockMatch.groupValues[2].toIntOrNull() ?: 0
        val meridiem = clockMatch.groupValues[3].replace(".", "").lowercase()

        if (rawHour > 23 || rawMin > 59) return ParsedCommand.Unknown(rawInput)

        val hour24 = resolveHour24(
            rawHour = rawHour,
            rawMin = rawMin,
            meridiem = meridiem,
            isMorning = MORNING_REGEX.containsMatchIn(normalized),
            isEveningOrNight = EVENING_NIGHT_REGEX.containsMatchIn(normalized),
            isTomorrow = isTomorrow,
            now = now
        )

        var target = now.withHour(hour24).withMinute(rawMin).withSecond(0).withNano(0)
        if (isTomorrow) {
            target = target.plusDays(1)
        } else if (!target.isAfter(now)) {
            target = target.plusDays(1)
        }

        val cleaned = cleanLabel(normalized, clockMatch.range)
        if (isAlarm) {
            return ParsedCommand.Alarm(target.hour, target.minute, cleaned)
        }

        val diffSeconds = Duration.between(now, target).seconds
        if (diffSeconds <= 0) return ParsedCommand.Unknown(rawInput)
        if (diffSeconds > MAX_TIMER_SECONDS) return ParsedCommand.TooFar(rawInput)

        return if (isTimer && !isRemind) {
            ParsedCommand.Timer(diffSeconds.toInt(), cleaned)
        } else {
            ParsedCommand.Reminder(diffSeconds.toInt(), target.hour, target.minute, cleaned.ifBlank { "Reminder" })
        }
    }

    private fun normalize(text: String): String {
        var s = text.trim()
        s = NUMBER_WORD_REGEX.replace(s) { m ->
            NUMBER_WORDS[m.value.lowercase().replace("-", " ")] ?: m.value
        }
        s = HALF_PAST_REGEX.replace(s) { m -> "${m.groupValues[1]}:30" }
        s = QUARTER_PAST_REGEX.replace(s) { m -> "${m.groupValues[1]}:15" }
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

    private fun findBestClockMatch(text: String): MatchResult? {
        val matches = CLOCK_REGEX.findAll(text).toList()
        if (matches.isEmpty()) return null
        return matches.firstOrNull {
            it.groupValues[2].isNotEmpty() ||
                it.groupValues[3].isNotEmpty() ||
                it.value.startsWith("at ", ignoreCase = true) ||
                it.value.startsWith("for ", ignoreCase = true)
        } ?: matches.first()
    }

    private fun resolveHour24(
        rawHour: Int,
        rawMin: Int,
        meridiem: String,
        isMorning: Boolean,
        isEveningOrNight: Boolean,
        isTomorrow: Boolean,
        now: LocalDateTime
    ): Int {
        if (rawHour >= 13) return rawHour
        if (meridiem == "am") return if (rawHour == 12) 0 else rawHour
        if (meridiem == "pm") return if (rawHour == 12) 12 else rawHour + 12
        if (isMorning) return if (rawHour == 12) 0 else rawHour
        if (isEveningOrNight) return if (rawHour == 12) 12 else rawHour + 12

        if (isTomorrow) {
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

    private fun cleanLabel(text: String, timeRange: IntRange): String {
        var s = text.removeRange(timeRange)
        s = TOMORROW_REGEX.replace(s, "")
        s = TODAY_REGEX.replace(s, "")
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
