package com.smarttoolspro.app.features.utilities

import java.security.SecureRandom
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class AgeBreakdown(
    val years: Int,
    val months: Int,
    val days: Int,
    val totalDays: Long,
    val totalWeeks: Long,
    val totalHours: Long,
    val nextBirthdayDays: Long,
    val birthDayOfWeek: String
)

data class DateDiffBreakdown(
    val years: Int,
    val months: Int,
    val days: Int,
    val totalDays: Long,
    val totalWeeks: Long,
    val weekdaysCount: Long
)

data class PasswordResult(
    val password: String,
    val entropyBits: Int,
    val strengthLabel: String
)

object MathAndDateEngine {

    fun evaluateExpression(rawExpression: String, isDegree: Boolean = true): String {
        val cleaned = rawExpression
            .replace(" ", "")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace("π", "pi")
        if (cleaned.isEmpty()) throw IllegalArgumentException("Enter an expression")

        val parser = ExpressionParser(cleaned, isDegree)
        val value = parser.parse()
        if (value.isNaN() || value.isInfinite()) {
            throw ArithmeticException("Invalid math operation")
        }
        return formatNumber(value)
    }

    fun formatNumber(value: Double): String {
        if (abs(value) < 1e-12) return "0"
        val rounded = value.roundToLong()
        if (abs(value - rounded.toDouble()) < 1e-9 && abs(value) < 1e14) {
            return rounded.toString()
        }
        return String.format(Locale.US, "%.8f", value)
            .trimEnd('0')
            .trimEnd('.')
    }

    private class ExpressionParser(
        private val input: String,
        private val isDegree: Boolean
    ) {
        private var pos = 0

        fun parse(): Double {
            val result = parseAddSub()
            if (pos < input.length) {
                throw IllegalArgumentException("Unexpected character: '${input[pos]}'")
            }
            return result
        }

        private fun parseAddSub(): Double {
            var left = parseMulDiv()
            while (pos < input.length) {
                when (input[pos]) {
                    '+' -> {
                        pos++
                        left += parseMulDiv()
                    }
                    '-' -> {
                        pos++
                        left -= parseMulDiv()
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parseMulDiv(): Double {
            var left = parsePower()
            while (pos < input.length) {
                when (input[pos]) {
                    '*' -> {
                        pos++
                        left *= parsePower()
                    }
                    '/' -> {
                        pos++
                        val right = parsePower()
                        if (abs(right) < 1e-15) throw ArithmeticException("Cannot divide by zero")
                        left /= right
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parsePower(): Double {
            val base = parseUnary()
            if (pos < input.length && input[pos] == '^') {
                pos++
                val exp = parsePower()
                return base.pow(exp)
            }
            return base
        }

        private fun parseUnary(): Double {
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
            return parsePostfix()
        }

        private fun parsePostfix(): Double {
            var value = parsePrimary()
            while (pos < input.length) {
                when (input[pos]) {
                    '!' -> {
                        pos++
                        value = factorial(value)
                    }
                    '%' -> {
                        pos++
                        value /= 100.0
                    }
                    else -> break
                }
            }
            return value
        }

        private fun parsePrimary(): Double {
            if (pos >= input.length) throw IllegalArgumentException("Incomplete expression")
            val ch = input[pos]
            if (ch == '(') {
                pos++
                val inner = parseAddSub()
                if (pos >= input.length || input[pos] != ')') {
                    throw IllegalArgumentException("Missing closing ')'")
                }
                pos++
                return inner
            }
            if (ch.isDigit() || ch == '.') {
                val start = pos
                while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) {
                    pos++
                }
                return input.substring(start, pos).toDoubleOrNull()
                    ?: throw IllegalArgumentException("Invalid number")
            }
            if (ch.isLetter()) {
                val start = pos
                while (pos < input.length && input[pos].isLetter()) {
                    pos++
                }
                val name = input.substring(start, pos).lowercase(Locale.US)
                if (name == "pi") return Math.PI
                if (name == "e") return Math.E

                if (pos >= input.length || input[pos] != '(') {
                    throw IllegalArgumentException("Expected '(' after $name")
                }
                pos++
                val arg = parseAddSub()
                if (pos >= input.length || input[pos] != ')') {
                    throw IllegalArgumentException("Missing ')' for $name")
                }
                pos++
                return applyFunction(name, arg)
            }
            throw IllegalArgumentException("Invalid token: '$ch'")
        }

        private fun applyFunction(name: String, x: Double): Double {
            return when (name) {
                "sin" -> if (isDegree) sin(Math.toRadians(x)) else sin(x)
                "cos" -> if (isDegree) cos(Math.toRadians(x)) else cos(x)
                "tan" -> if (isDegree) tan(Math.toRadians(x)) else tan(x)
                "asin" -> {
                    val r = asin(x)
                    if (isDegree) Math.toDegrees(r) else r
                }
                "acos" -> {
                    val r = acos(x)
                    if (isDegree) Math.toDegrees(r) else r
                }
                "atan" -> {
                    val r = atan(x)
                    if (isDegree) Math.toDegrees(r) else r
                }
                "sqrt" -> sqrt(x)
                "log" -> log10(x)
                "ln" -> ln(x)
                "abs" -> abs(x)
                else -> throw IllegalArgumentException("Unknown function: $name")
            }
        }

        private fun factorial(n: Double): Double {
            val intVal = n.roundToLong()
            if (abs(n - intVal.toDouble()) > 1e-9 || intVal < 0 || intVal > 170) {
                throw ArithmeticException("Factorial requires integer 0..170")
            }
            var acc = 1.0
            for (i in 2..intVal) acc *= i.toDouble()
            return acc
        }
    }

    fun millisToLocalDate(millis: Long): LocalDate {
        return Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    }

    fun localDateToMillis(date: LocalDate): Long {
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    fun formatDate(date: LocalDate): String {
        return date.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.US))
    }

    fun calculateAge(dob: LocalDate, targetDate: LocalDate = LocalDate.now()): AgeBreakdown {
        if (dob.isAfter(targetDate)) {
            throw IllegalArgumentException("Birth date cannot be in the future.")
        }
        val period = Period.between(dob, targetDate)
        val totalDays = ChronoUnit.DAYS.between(dob, targetDate)
        val totalWeeks = totalDays / 7L
        val totalHours = totalDays * 24L

        var nextBday = dob.withYear(targetDate.year)
        if (!nextBday.isAfter(targetDate)) {
            nextBday = nextBday.plusYears(1)
        }
        val daysToNext = ChronoUnit.DAYS.between(targetDate, nextBday)
        val dayName = dob.dayOfWeek.name.lowercase(Locale.US)
            .replaceFirstChar { it.uppercaseChar() }

        return AgeBreakdown(
            years = period.years,
            months = period.months,
            days = period.days,
            totalDays = totalDays,
            totalWeeks = totalWeeks,
            totalHours = totalHours,
            nextBirthdayDays = daysToNext,
            birthDayOfWeek = dayName
        )
    }

    fun calculateDateDifference(start: LocalDate, end: LocalDate): DateDiffBreakdown {
        val (first, second) = if (start.isAfter(end)) end to start else start to end
        val period = Period.between(first, second)
        val totalDays = ChronoUnit.DAYS.between(first, second)
        var weekdays = 0L
        var cursor = first
        while (cursor.isBefore(second)) {
            val dow = cursor.dayOfWeek
            if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY) {
                weekdays++
            }
            cursor = cursor.plusDays(1)
        }
        return DateDiffBreakdown(
            years = period.years,
            months = period.months,
            days = period.days,
            totalDays = totalDays,
            totalWeeks = totalDays / 7L,
            weekdaysCount = weekdays
        )
    }

    fun generatePassword(
        length: Int,
        includeUpper: Boolean,
        includeLower: Boolean,
        includeDigits: Boolean,
        includeSymbols: Boolean,
        excludeAmbiguous: Boolean
    ): PasswordResult {
        var upper = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        var lower = "abcdefghijklmnopqrstuvwxyz"
        var digits = "0123456789"
        val symbols = "!@#$%^&*()-_=+[]{}|;:,.<>?"

        if (excludeAmbiguous) {
            upper = upper.filterNot { it in "OI" }
            lower = lower.filterNot { it in "lo" }
            digits = digits.filterNot { it in "01" }
        }

        val pools = mutableListOf<String>()
        if (includeUpper) pools.add(upper)
        if (includeLower) pools.add(lower)
        if (includeDigits) pools.add(digits)
        if (includeSymbols) pools.add(symbols)

        if (pools.isEmpty()) {
            throw IllegalArgumentException("Select at least one character type.")
        }

        val safeLen = length.coerceIn(6, 64)
        val random = SecureRandom()
        val combined = pools.joinToString("")
        val chars = mutableListOf<Char>()

        for (pool in pools) {
            if (chars.size < safeLen) {
                chars.add(pool[random.nextInt(pool.length)])
            }
        }
        while (chars.size < safeLen) {
            chars.add(combined[random.nextInt(combined.length)])
        }
        chars.shuffle(random)

        val entropy = (safeLen * (ln(combined.length.toDouble()) / ln(2.0))).toInt()
        val label = when {
            entropy < 45 -> "Weak"
            entropy < 65 -> "Fair"
            entropy < 85 -> "Strong"
            else -> "Very Strong"
        }
        return PasswordResult(chars.joinToString(""), entropy, label)
    }
}
