// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Bounded, deterministic contextual actions. All inputs are transient and returned actions are explicit. */
object BrContextActions {
    data class Action(val kind: Kind, val label: String, val insertion: String)
    enum class Kind { CALCULATION, CONVERSION, DOMAIN, DATE, LIST, BRACKET }
    private val math = MathContext(16, RoundingMode.HALF_UP)
    private val domainSuffixes = listOf(".com", ".in", ".org", ".net", ".io", ".co.in", ".edu", ".gov.in", ".gov", ".dev", ".app", ".me", ".uk", ".co")
    private val emailDomains = listOf("gmail.com", "outlook.com", "hotmail.com", "icloud.com", "proton.me", "protonmail.com", "yahoo.com")
    @JvmStatic fun domainPopupSuffixes(): List<String> = domainSuffixes
    private val unitSpecs = listOf(
        UnitSpec("mm", "length", BigDecimal("0.001")), UnitSpec("cm", "length", BigDecimal("0.01")),
        UnitSpec("m", "length", BigDecimal.ONE), UnitSpec("km", "length", BigDecimal("1000")),
        UnitSpec("in", "length", BigDecimal("0.0254")), UnitSpec("ft", "length", BigDecimal("0.3048")),
        UnitSpec("yd", "length", BigDecimal("0.9144")), UnitSpec("mi", "length", BigDecimal("1609.344")),
        UnitSpec("mg", "mass", BigDecimal("0.001")), UnitSpec("g", "mass", BigDecimal.ONE),
        UnitSpec("kg", "mass", BigDecimal("1000")), UnitSpec("oz", "mass", BigDecimal("28.349523125")),
        UnitSpec("lb", "mass", BigDecimal("453.59237")), UnitSpec("ml", "volume", BigDecimal.ONE),
        UnitSpec("l", "volume", BigDecimal("1000")), UnitSpec("s", "time", BigDecimal.ONE),
        UnitSpec("min", "time", BigDecimal("60")), UnitSpec("h", "time", BigDecimal("3600")),
        UnitSpec("day", "time", BigDecimal("86400"))
    )
    private data class UnitSpec(val short: String, val category: String, val baseFactor: BigDecimal)
    private val aliases = mapOf(
        "millimeter" to "mm", "millimeters" to "mm", "millimetre" to "mm", "millimetres" to "mm",
        "centimeter" to "cm", "centimeters" to "cm", "centimetre" to "cm", "centimetres" to "cm",
        "meter" to "m", "meters" to "m", "metre" to "m", "metres" to "m",
        "kilometer" to "km", "kilometers" to "km", "kilometre" to "km", "kilometres" to "km",
        "inch" to "in", "inches" to "in", "foot" to "ft", "feet" to "ft", "yard" to "yd", "yards" to "yd",
        "mile" to "mi", "miles" to "mi", "milligram" to "mg", "milligrams" to "mg", "gram" to "g", "grams" to "g",
        "kilogram" to "kg", "kilograms" to "kg", "ounce" to "oz", "ounces" to "oz", "pound" to "lb", "pounds" to "lb", "lbs" to "lb",
        "milliliter" to "ml", "milliliters" to "ml", "millilitre" to "ml", "millilitres" to "ml",
        "liter" to "l", "liters" to "l", "litre" to "l", "litres" to "l",
        "second" to "s", "seconds" to "s", "sec" to "s", "minute" to "min", "minutes" to "min", "mins" to "min",
        "hour" to "h", "hours" to "h", "hr" to "h", "hrs" to "h", "day" to "day", "days" to "day"
    )
    private val conversion = Regex("(?i)^\\s*(-?\\d{1,12}(?:\\.\\d{1,8})?)\\s*([a-z]+)\\s+(?:to|in)\\s+([a-z]+)\\s*$")
    private val explicitDateRequest = Regex("(?i)^date:\\s*(today|tomorrow|yesterday)$")
    private val dateLikeArithmetic = Regex("^\\d{1,4}[-/]\\d{1,2}[-/]\\d{1,4}$")
    private val longIntegerArithmetic = Regex("^[+\\d() .-]+$")
    private val phoneLikeArithmetic = Regex("^\\+?\\d{2,4}(?:[-. ]\\d{2,4}){1,2}$")
    private val temperatureConversion = Regex("(?i)^\\s*(-?\\d{1,6}(?:\\.\\d{1,6})?)\\s*(°?(?:c|f|k|celsius|fahrenheit|kelvin))\\s+(?:to|in)\\s+(°?(?:c|f|k|celsius|fahrenheit|kelvin))\\s*$")

    /** Returns null for incomplete, malformed, overlong, or non-arithmetic text. */
    @JvmStatic fun calculation(raw: String): Action? {
        if (raw.length !in 3..96 || raw.count { it.isDigit() } < 2 ||
            raw.any { it == '\n' || it == '\r' } || raw.count { it in "+-*/×÷−()" } !in 1..16) return null
        val trimmed = raw.trimEnd()
        val expression = if (trimmed.endsWith('=')) trimmed.dropLast(1).trimEnd() else trimmed
        if (trimmed.contains('=') && !trimmed.endsWith('=')) return null
        if (dateLikeArithmetic.matches(expression)) return null
        if (expression.count { it.isDigit() } >= 10 && longIntegerArithmetic.matches(expression)) return null
        if (expression.count { it.isDigit() } >= 7 && phoneLikeArithmetic.matches(expression)) return null
        val normalized = expression.replace('×', '*').replace('÷', '/').replace('−', '-')
        if (!normalized.any { it == '*' || it == '/' || it == '+' || it == '-' }) return null
        return try {
            val parser = ExpressionParser(normalized)
            val value = parser.parse()
            if (parser.operations !in 1..16 || parser.position != normalized.length) return null
            if (value.precision() > 18 || value.abs() > BigDecimal("1000000000000000000")) return null
            val result = value.stripTrailingZeros().toPlainString().takeIf { it.length <= 32 } ?: return null
            Action(Kind.CALCULATION, "= $result", result)
        } catch (_: ArithmeticException) { null } catch (_: IllegalArgumentException) { null }
    }

    private class ExpressionParser(private val text: String) {
        var position = 0
        var operations = 0
        private fun skip() { while (position < text.length && text[position].isWhitespace()) position++ }
        fun parse(): BigDecimal { val v = sum(0); skip(); if (position != text.length) throw IllegalArgumentException(); return v }
        private fun sum(depth: Int): BigDecimal {
            var value = product(depth)
            while (true) {
                skip(); if (position >= text.length || text[position] !in "+-") return value
                val op = text[position++]; operations++
                val rhs = product(depth); value = if (op == '+') value.add(rhs, math) else value.subtract(rhs, math)
            }
        }
        private fun product(depth: Int): BigDecimal {
            var value = atom(depth)
            while (true) {
                skip(); if (position >= text.length || text[position] !in "*/") return value
                val op = text[position++]; operations++
                val rhs = atom(depth); value = if (op == '*') value.multiply(rhs, math) else {
                    if (rhs.compareTo(BigDecimal.ZERO) == 0) throw ArithmeticException()
                    value.divide(rhs, 8, RoundingMode.HALF_UP).round(math)
                }
            }
        }
        private fun atom(depth: Int): BigDecimal {
            skip(); if (depth > 8 || position >= text.length) throw IllegalArgumentException()
            val sign = when (text[position]) { '+' -> { position++; 1 }; '-' -> { position++; -1 }; else -> 1 }
            skip()
            val value = if (position < text.length && text[position] == '(') {
                position++; val nested = sum(depth + 1); skip()
                if (position >= text.length || text[position++] != ')') throw IllegalArgumentException()
                operations++
                nested
            } else {
                val start = position
                var dot = false
                while (position < text.length && (text[position].isDigit() || text[position] == '.')) {
                    if (text[position] == '.') { if (dot) throw IllegalArgumentException(); dot = true }
                    position++
                }
                if (start == position || text.substring(start, position).all { it == '.' }) throw IllegalArgumentException()
                BigDecimal(text.substring(start, position), math)
            }
            return if (sign < 0) value.negate(math) else value
        }
    }

    @JvmStatic fun unitConversion(raw: String): Action? {
        if (raw.length !in 5..96 || raw.none { it.isDigit() } || raw.any { it == '\n' || it == '\r' } ||
            !(raw.contains(" to ", ignoreCase = true) || raw.contains(" in ", ignoreCase = true))) return null
        temperature(raw)?.let { return it }
        val m = conversion.matchEntire(raw) ?: return temperature(raw)
        val quantity = try { BigDecimal(m.groupValues[1], math) } catch (_: NumberFormatException) { return null }
        val from = resolveUnit(m.groupValues[2]) ?: return null
        val to = resolveUnit(m.groupValues[3]) ?: return null
        if (from.category != to.category) return null
        val result = quantity.multiply(from.baseFactor, math).divide(to.baseFactor, 8, RoundingMode.HALF_UP)
            .round(MathContext(6, RoundingMode.HALF_UP)).stripTrailingZeros()
        val rounded = result.toPlainString().takeIf { it.length <= 28 } ?: return null
        return Action(Kind.CONVERSION, "≈ $rounded ${to.short}", "$rounded ${to.short}")
    }

    private fun resolveUnit(raw: String): UnitSpec? {
        val normalized = raw.lowercase(Locale.ROOT)
        val key = aliases[normalized] ?: normalized
        return unitSpecs.singleOrNull { it.short == key }
    }

    private fun temperature(raw: String): Action? {
        val m = temperatureConversion.matchEntire(raw) ?: return null
        val value = try { BigDecimal(m.groupValues[1], math) } catch (_: Exception) { return null }
        fun temperatureUnit(rawUnit: String) = when (rawUnit.replace("°", "").lowercase(Locale.ROOT)) {
            "c", "celsius" -> "C"; "f", "fahrenheit" -> "F"; "k", "kelvin" -> "K"; else -> ""
        }
        val from = temperatureUnit(m.groupValues[2])
        val to = temperatureUnit(m.groupValues[3])
        if (from.isEmpty() || to.isEmpty()) return null
        if (from == to) return null
        val celsius = when (from) {
            "C" -> value
            "F" -> value.subtract(BigDecimal("32")).multiply(BigDecimal("5")).divide(BigDecimal("9"), 8, RoundingMode.HALF_UP)
            else -> value.subtract(BigDecimal("273.15"))
        }
        if (from == "K" && value < BigDecimal.ZERO || from == "C" && value < BigDecimal("-273.15") || from == "F" && value < BigDecimal("-459.67")) return null
        val converted = when (to) {
            "C" -> celsius
            "F" -> celsius.multiply(BigDecimal("9")).divide(BigDecimal("5"), 8, RoundingMode.HALF_UP).add(BigDecimal("32"))
            else -> celsius.add(BigDecimal("273.15"))
        }.round(math).stripTrailingZeros().toPlainString()
        val unitLabel = if (to == "K") "K" else "°$to"
        return Action(Kind.CONVERSION, "≈ $converted $unitLabel", "$converted $unitLabel")
    }

    @JvmOverloads @JvmStatic fun domainCompletions(prefix: String, max: Int = 3): List<Action> {
        if (prefix.length !in 3..253 || prefix.any { it.isWhitespace() } || prefix.contains('/') || prefix.contains('?') || prefix.contains('#')) return emptyList()
        val dot = prefix.lastIndexOf('.')
        if (dot <= 0 || dot == prefix.lastIndex) return emptyList()
        val host = prefix.substringBefore('@', prefix)
        if (host.count { it == '.' } > 5 || !host.contains('.') && !host.contains('@')) return emptyList()
        // Include the previous label when the user is partway through a compound
        // suffix: example.co.i should match co.in and append only "n".
        val typedSuffix = prefix.substring(dot + 1).lowercase(Locale.ROOT)
        val priorDot = prefix.lastIndexOf('.', dot - 1)
        val compoundTypedSuffix = if (priorDot > 0)
            prefix.substring(priorDot + 1).lowercase(Locale.ROOT) else null
        return domainSuffixes.mapNotNull { suffix ->
            val candidate = suffix.drop(1)
            val compoundMatch = compoundTypedSuffix != null && candidate.startsWith(compoundTypedSuffix)
            val matchedLength = when {
                compoundMatch -> compoundTypedSuffix!!.length
                candidate.startsWith(typedSuffix) -> typedSuffix.length
                else -> return@mapNotNull null
            }
            if (candidate.length == matchedLength) return@mapNotNull null
            Action(Kind.DOMAIN, suffix, candidate.drop(matchedLength)) to compoundMatch
        }.sortedByDescending { it.second }.take(max.coerceIn(0, 3)).map { it.first }
    }

    /** Generic provider hints only; preserves the typed local part and custom domains. */
    @JvmOverloads @JvmStatic fun emailDomainCompletions(prefix: String, max: Int = 3): List<Action> {
        if (prefix.length !in 4..254 || prefix.count { it == '@' } != 1 || prefix.any { it.isWhitespace() }) return emptyList()
        val at = prefix.lastIndexOf('@')
        val local = prefix.substring(0, at)
        val domainPrefix = prefix.substring(at + 1).lowercase(Locale.ROOT)
        if (local.isEmpty() || domainPrefix.isEmpty() || domainPrefix.contains('.') ||
            local.any { it in "<>(),;:\\\"[]" }) return emptyList()
        return emailDomains.filter { it.startsWith(domainPrefix) && it != domainPrefix }
            .take(max.coerceIn(0, 3)).map { full ->
                val completion = full.drop(domainPrefix.length)
                Action(Kind.DOMAIN, full, completion)
            }
    }

    /** Appends only the untyped equation tail; never replaces the user's expression. */
    @JvmStatic fun calculationInsertion(expression: String): String? {
        val result = calculation(expression)?.insertion ?: return null
        return if (expression.trimEnd().endsWith('=')) " $result" else " = $result"
    }

    @JvmStatic fun dateCompletion(phrase: String, today: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): Action? {
        val date = when (phrase.trim().lowercase(locale)) {
            "today" -> today
            "tomorrow" -> today.plusDays(1)
            "yesterday" -> today.minusDays(1)
            else -> return null
        }
        val format = DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(locale)
        return Action(Kind.DATE, date.format(format), date.format(format))
    }

    /** Date replacement is offered only for an explicit, whole-line date request. */
    @JvmStatic fun explicitDateCompletion(line: String, today: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): Action? {
        if (line.length > 48) return null
        val match = explicitDateRequest.matchEntire(line) ?: return null
        return dateCompletion(match.groupValues[1], today, locale)
    }

    data class ListContinuation(val marker: String, val removeEmptyItem: Boolean)
    private val listPattern = Regex("^(\\s*)(?:(\\((\\d+)\\))|(\\d+)([.)])|([-*•]))\\s+(.*)$")
    @JvmStatic fun listContinuation(line: String, singleLine: Boolean, protectedField: Boolean, hostOwnsLists: Boolean): ListContinuation? {
        if (singleLine || protectedField || hostOwnsLists || line.length > 512) return null
        val m = listPattern.matchEntire(line) ?: return null
        val content = m.groupValues[7]
        if (content.isEmpty()) return ListContinuation("", true)
        val indent = m.groupValues[1]
        val parenthesizedNumber = m.groupValues[3]
        val number = m.groupValues[4]
        val suffix = m.groupValues[5]
        val bullet = m.groupValues[6]
        val marker = when {
            parenthesizedNumber.isNotEmpty() -> "$indent(${(parenthesizedNumber.toLongOrNull()?.plus(1) ?: return null)}) "
            number.isNotEmpty() -> "$indent${(number.toLongOrNull()?.plus(1) ?: return null)}$suffix "
            else -> "$indent$bullet "
        }
        return ListContinuation(marker, false)
    }

    @JvmStatic fun bracketPair(open: Char, next: Char?, hostAlreadyPairs: Boolean, protectedField: Boolean, searchField: Boolean): Action? {
        if (hostAlreadyPairs || protectedField || searchField) return null
        val close = when (open) {
            '(' -> ')'; '[' -> ']'; '{' -> '}'; '"' -> '"'
            '“' -> '”'; '‘' -> '’'; '«' -> '»'
            else -> return null
        }
        if (next == close) return null
        return Action(Kind.BRACKET, "$open$close", "$close")
    }
}
