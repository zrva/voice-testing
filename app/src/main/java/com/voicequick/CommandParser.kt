package com.voicequick

import java.time.LocalDateTime
import java.time.ZoneId

sealed class ParsedCommand {
    data class Alarm(val hour24: Int, val minute: Int, val label: String) : ParsedCommand()
    data class Reminder(val triggerAtMillis: Long, val hour24: Int, val minute: Int, val message: String) : ParsedCommand()
    data class Unknown(val raw: String) : ParsedCommand()
}

object CommandParser {

    private val ALARM_REGEX = Regex("\\b(alarm|wake me|wake up)\\b", RegexOption.IGNORE_CASE)

    private val HALF_PAST_REGEX = Regex("\\bhalf past\\s+(\\d{1,2})\\b", RegexOption.IGNORE_CASE)
    private val QUARTER_TO_REGEX = Regex("\\bquarter to\\s+(\\d{1,2})\\b", RegexOption.IGNORE_CASE)
    private val QUARTER_PAST_REGEX = Regex("\\bquarter past\\s+(\\d{1,2})\\b", RegexOption.IGNORE_CASE)

    private val RELATIVE_REGEX = Regex(
        "\\b(?:in|after)\\s+(?:(\\d+|an?|one)\\s*(?:hours?|hrs?)\\s*(?:and\\s*)?)?(?:(\\d+|an?|one)\\s*(?:minutes?|mins?))?\\b",
        RegexOption.IGNORE_CASE
    )
    private val HALF_HOUR_REGEX = Regex("\\b(?:in|after)\\s+half\\s+an?\\s+hour\\b", RegexOption.IGNORE_CASE)
    private val HOUR_HALF_REGEX = Regex("\\b(?:in|after)\\s+(?:an?|one)\\s+hour\\s+and\\s+a\\s+half\\b", RegexOption.IGNORE_CASE)

    private val CLOCK_REGEX = Regex(
        "\\b(?:at\\s+|for\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?\\b",
        RegexOption.IGNORE_CASE
    )

    private val TOMORROW_REGEX = Regex("\\btomorrow\\b", RegexOption.IGNORE_CASE)
    private val TODAY_REGEX = Regex("\\btoday\\b", RegexOption.IGNORE_CASE)
    private val MORNING_REGEX = Regex("\\b(?:in the\\s+)?morning\\b", RegexOption.IGNORE_CASE)
    private val EVENING_NIGHT_REGEX = Regex("\\b(?:in the\\s+|at\\s+)?(evening|night|afternoon)\\b", RegexOption.IGNORE_CASE)

    private val TRIGGER_WORDS_REGEX = Regex(
        "\\b(set\\s+an?\\s+alarm|set\\s+alarm|alarm|wake\\s+me\\s+up|wake\\s+me|remind\\s+me|set\\s+a\\s+reminder|reminder|remind|remember)\\b",
        RegexOption.IGNORE_CASE
    )
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val LEADING_PREP_REGEX = Regex("^(to|for|at|on|about|that)\\s+", RegexOption.IGNORE_CASE)
    private val TRAILING_PREP_REGEX = Regex("\\s+(to|for|at|on)$", RegexOption.IGNORE_CASE)

    fun parse(rawInput: String, now: LocalDateTime = LocalDateTime.now()): ParsedCommand {
        val normalized = normalize(rawInput)
        val isAlarm = ALARM_REGEX.containsMatchIn(normalized)
        val isTomorrow = TOMORROW_REGEX.containsMatchIn(normalized)

        // 1. Relative time ("in 20 minutes", "in 1 hour 30 minutes", "in half an hour")
        val relResult = extractRelativeMinutes(normalized)
        if (relResult != null) {
            val (minutesToAdd, matchedSpan) = relResult
            val target = now.plusMinutes(minutesToAdd.toLong())
            val cleaned = cleanLabel(normalized, matchedSpan, isAlarm)
            return if (isAlarm) {
                ParsedCommand.Alarm(target.hour, target.minute, cleaned)
            } else {
                val millis = target.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                ParsedCommand.Reminder(millis, target.hour, target.minute, cleaned.ifBlank { "Reminder" })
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

        val cleaned = cleanLabel(normalized, clockMatch.range, isAlarm)
        return if (isAlarm) {
            ParsedCommand.Alarm(target.hour, target.minute, cleaned)
        } else {
            val millis = target.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            ParsedCommand.Reminder(millis, target.hour, target.minute, cleaned.ifBlank { "Reminder" })
        }
    }

    private fun normalize(text: String): String {
        var s = text.trim()
        s = HALF_PAST_REGEX.replace(s) { m -> "${m.groupValues[1]}:30" }
        s = QUARTER_PAST_REGEX.replace(s) { m -> "${m.groupValues[1]}:15" }
        s = QUARTER_TO_REGEX.replace(s) { m ->
            val h = m.groupValues[1].toIntOrNull() ?: 1
            val prev = if (h <= 1) 12 else h - 1
            "$prev:45"
        }
        return s
    }

    private fun extractRelativeMinutes(text: String): Pair<Int, IntRange>? {
        HOUR_HALF_REGEX.find(text)?.let { return 90 to it.range }
        HALF_HOUR_REGEX.find(text)?.let { return 30 to it.range }

        val m = RELATIVE_REGEX.find(text) ?: return null
        val hrStr = m.groupValues[1].lowercase()
        val minStr = m.groupValues[2].lowercase()
        if (hrStr.isEmpty() && minStr.isEmpty()) return null

        val hrs = parseSmallNum(hrStr)
        val mins = parseSmallNum(minStr)
        val total = hrs * 60 + mins
        if (total <= 0) return null
        return total to m.range
    }

    private fun parseSmallNum(token: String): Int = when (token) {
        "" -> 0
        "a", "an", "one" -> 1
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

    private fun cleanLabel(text: String, timeRange: IntRange, isAlarm: Boolean): String {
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
        return if (s.isNotEmpty()) s.replaceFirstChar { it.uppercase() } else if (isAlarm) "" else "Reminder"
    }
}
