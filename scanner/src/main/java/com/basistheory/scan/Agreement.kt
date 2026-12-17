package com.basistheory.scan

import com.basistheory.elements.service.CardBrandEnricher
import com.basistheory.elements.view.validation.LuhnValidator
import java.time.YearMonth

internal class Reading(val number: String, val expiry: String?, val code: String?) {
    val fields = listOfNotNull("number", expiry?.let { "expiry" }, code?.let { "cvc" })
}

// Keep candidates inside the scanner. A missed frame does not lose a good
// observation, but stale observations and observations of different cards do.
internal class Agreement {
    private val brands = CardBrandEnricher()
    private var prior = ""
    private var priorTime = 0L
    private var dateAt = 0L
    private var codeAt = 0L
    private var lastDate: String? = null
    private var lastCode: String? = null
    private var confirmed: Reading? = null
    private val dateLabel = Regex("^(?:EXP(?:IRES|IRY|IRATION)?(?: *DATE)?|(?:VALID |GOOD )?(?:THRU|THROUGH|UNTIL)|MM */ *YY(?:YY)?)[:. ]*")
    private val codeLabel = Regex("^(?:CV[VC]2?|CID|CSC|SECURITY *CODE|CARD *ID)[:. ]*(?:[0-9]{4} +)?")
    private val datePattern = Regex("([0-9]{1,2}) *[/ .-] *((?:20)?[0-9]{2})(?: +([0-9]{3,4}))?")
    private val bareDate = Regex("[0-9]{2}(?:20)?[0-9]{2}")
    private val iso = Regex("(20[0-9]{2}) *[/.-] *([0-9]{1,2})")

    private fun valid(pan: String): Boolean =
        pan.length in 12..19 && pan.all { it in '0'..'9' } && LuhnValidator().validate(pan) &&
            brands.evaluateCard(pan)?.validDigitCounts?.contains(pan.length) == true

    fun accept(number: String, rawDate: String) = observe(listOf(number, rawDate))

    fun observe(lines: List<String>, now: Long = System.nanoTime() / 1000000): Reading? {
        val rows = lines.map { it.trim().uppercase() }
        val numeric = rows.map { it.removePrefix("CARD NUMBER").replace(" ", "").replace("-", "") }
        val candidates = numeric.filter(::valid).toMutableSet()
        numeric.zipWithNext().forEach { (a, b) ->
            if (valid(a + b)) candidates.add(a + b)
        }
        val pan = candidates.singleOrNull() ?: return null
        check(confirmed == null || confirmed?.number == pan)
        val same = pan == prior && now - priorTime <= 1800
        if (!same) {
            lastDate = null
            lastCode = null
        }
        prior = pan
        priorTime = now
        val size = brands.evaluateCard(pan)!!.cvcMask.length
        val dates = mutableSetOf<String>()
        val codes = mutableSetOf<String>()
        fun code(value: String, labeled: Boolean = false) {
            if (value.length == size && value.all { it in '0'..'9' } && (labeled || !pan.contains(value))) codes.add(value)
        }
        val loneDateLabel = rows.map { it.isNotEmpty() && it.replaceFirst(dateLabel, "").isEmpty() }
        val looseValues = mutableListOf<String>()
        for ((index, row) in rows.withIndex()) {
            val raw = if (index > 0 && loneDateLabel[index - 1] && row.matches(bareDate)) "EXP $row" else row
            var text = raw.replaceFirst(dateLabel, "")
            if (text == raw) {
                val labeled = codeLabel.containsMatchIn(raw)
                if (!labeled && raw.matches(bareDate)) looseValues.add(raw) else code(raw.replaceFirst(codeLabel, ""), labeled)
            }
            else if (text.matches(bareDate)) text = text.take(2) + "/" + text.drop(2)
            iso.matchEntire(text)?.groupValues?.let { text = it[2] + "/" + it[1] }
            val match = datePattern.matchEntire(text)?.groupValues ?: continue
            val month = match[1].toInt()
            val year = match[2].takeLast(2)
            if (month !in 1..12 || YearMonth.of(2000 + year.toInt(), month) < YearMonth.now()) continue
            dates.add(match[1].padStart(2, '0') + year)
            code(match[3])
        }
        if (loneDateLabel.none { it } || dates.isNotEmpty()) looseValues.forEach { code(it) }
        val date = dates.singleOrNull()
        val candidate = codes.singleOrNull()
        val expiry = confirmed?.expiry ?: date?.takeIf { it == lastDate && now - dateAt <= 1800 }
        val cvc = confirmed?.code ?: candidate?.takeIf { it == lastCode && now - codeAt <= 1800 }
        if (date != null) { lastDate = date; dateAt = now }
        if (candidate != null) { lastCode = candidate; codeAt = now }
        if (!same && confirmed == null) return null
        val result = Reading(pan, expiry, cvc)
        if (result.fields == confirmed?.fields) return null
        confirmed = result
        return result
    }
}
