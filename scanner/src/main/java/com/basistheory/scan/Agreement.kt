package com.basistheory.scan

import com.basistheory.elements.service.CardBrandEnricher
import com.basistheory.elements.view.validation.LuhnValidator
import java.time.YearMonth

internal data class Reading(val number: String, val expiry: String?, val code: String?) {
    val fields = listOfNotNull("number", expiry?.let { "expiry" }, code?.let { "cvc" })
}

// A labeled value replaces an unlabeled one. Once a labeled read is seen, no unlabeled value that differs
// from it can fill the field, whether it was confirmed before or after. Two values of the same strength that
// disagree leave the field empty, so a misread never settles a payment field once better evidence contradicts it.
private class Evidence {
    private val labeledReads = mutableSetOf<String>()
    private var last: String? = null
    private var lastLabeled = false
    private var lastAt = 0L
    private var disputedAt: Boolean? = null
    var value: String? = null
        private set
    var labeled = false
        private set

    fun forget() {
        last = null
    }

    fun observe(candidate: String?, candidateLabeled: Boolean, now: Long) {
        if (candidate == null) return
        if (candidateLabeled) {
            labeledReads.add(candidate)
            if (!labeled && value != null && value != candidate) value = null
        }
        if (candidate == last && now - lastAt <= 1800) agree(candidate, candidateLabeled && lastLabeled)
        last = candidate
        lastLabeled = candidateLabeled
        lastAt = now
    }

    private fun agree(candidate: String, candidateLabeled: Boolean) {
        if (!candidateLabeled && labeledReads.any { it != candidate }) return
        val dispute = disputedAt
        if (dispute != null) {
            if (candidateLabeled && !dispute) settle(candidate, true)
            return
        }
        val current = value
        when {
            current == null -> settle(candidate, candidateLabeled)
            current == candidate -> labeled = labeled || candidateLabeled
            candidateLabeled && !labeled -> settle(candidate, true)
            candidateLabeled == labeled -> {
                value = null
                labeled = false
                disputedAt = candidateLabeled
            }
        }
    }

    private fun settle(candidate: String, candidateLabeled: Boolean) {
        value = candidate
        labeled = candidateLabeled
        disputedAt = null
    }
}

// Keep candidates inside the scanner. A missed frame does not lose a good
// observation, but stale observations and observations of different cards do.
internal class Agreement {
    private val brands = CardBrandEnricher()
    private var prior = ""
    private var priorTime = 0L
    private val expiryEvidence = Evidence()
    private val codeEvidence = Evidence()
    private val startDates = mutableSetOf<String>()
    private val printedDates = mutableSetOf<String>()
    private var confirmed: Reading? = null
    private val dateLabel = Regex("^(?:EXP(?:IRES|IRY|IRATION)?(?: *DATE)?|(?:VALID |GOOD )?(?:THRU|THROUGH|UNTIL)|MM */ *YY(?:YY)?)[:. ]*")
    private val startLabel = Regex("^(?:VALID *FROM|MEMBER *SINCE|SINCE|FROM|ISSUED?(?: *ON)?)[:. ]*")
    private val codeLabel = Regex("^(?:CV[VC]2?|CID|CSC|SECURITY *CODE|CARD *ID)[:. ]*(?:[0-9]{4} +)?")
    private val datePattern = Regex("([0-9]{1,2}) *[/ .-] *((?:20)?[0-9]{2})(?: +([0-9]{3,4}))?")
    private val bareDate = Regex("[0-9]{2}(?:20)?[0-9]{2}")
    private val iso = Regex("(20[0-9]{2}) *[/.-] *([0-9]{1,2})")

    private class PrintedDate(val value: String, val expired: Boolean, val trailing: String)

    // Every printed date is remembered, past ones included, so its digits are never taken for a code.
    private fun date(value: String, bare: Boolean): PrintedDate? {
        var text = if (bare && value.matches(bareDate)) value.take(2) + "/" + value.drop(2) else value
        iso.matchEntire(text)?.groupValues?.let { text = it[2] + "/" + it[1] }
        val match = datePattern.matchEntire(text)?.groupValues ?: return null
        val month = match[1].toInt()
        val year = match[2].takeLast(2)
        if (month !in 1..12) return null
        val found = PrintedDate(match[1].padStart(2, '0') + year, YearMonth.of(2000 + year.toInt(), month) < YearMonth.now(), match[3])
        printedDates.add(found.value)
        return found
    }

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
            expiryEvidence.forget()
            codeEvidence.forget()
        }
        prior = pan
        priorTime = now
        val size = brands.evaluateCard(pan)!!.cvcMask.length
        val dates = mutableMapOf<String, Boolean>()
        val codes = mutableMapOf<String, Boolean>()
        fun code(value: String, labeled: Boolean = false) {
            if (value.length == size && value.all { it in '0'..'9' } && (labeled || !pan.contains(value)))
                codes[value] = codes[value] == true || labeled
        }
        val loneDateLabel = rows.map { it.isNotEmpty() && it.replaceFirst(dateLabel, "").isEmpty() }
        val loneStartLabel = rows.map { it.isNotEmpty() && it.replaceFirst(startLabel, "").isEmpty() }
        val loneCodeLabel = rows.map { it.isNotEmpty() && it.replaceFirst(codeLabel, "").isEmpty() }
        val looseValues = mutableListOf<String>()
        for ((index, row) in rows.withIndex()) {
            if (row.isEmpty()) continue
            val startText = when {
                startLabel.containsMatchIn(row) -> row.replaceFirst(startLabel, "")
                index > 0 && loneStartLabel[index - 1] -> row
                else -> null
            }
            if (startText != null) {
                date(startText, bare = true)?.let { startDates.add(it.value) }
                continue
            }
            if (index > 0 && loneCodeLabel[index - 1] && row.all { it in '0'..'9' || it == ' ' }) {
                code("CVV $row".replaceFirst(codeLabel, ""), labeled = true)
                continue
            }
            val afterDateLabel = index > 0 && loneDateLabel[index - 1]
            val raw = if (afterDateLabel && row.matches(bareDate)) "EXP $row" else row
            val text = raw.replaceFirst(dateLabel, "")
            val labeledDate = text != raw || afterDateLabel
            if (text == raw) {
                val labeled = codeLabel.containsMatchIn(raw)
                if (!labeled && raw.matches(bareDate)) looseValues.add(raw) else code(raw.replaceFirst(codeLabel, ""), labeled)
            }
            val found = date(text, bare = text != raw) ?: continue
            code(found.trailing)
            if (!found.expired) dates[found.value] = dates[found.value] == true || labeledDate
        }
        dates.keys.removeAll(startDates)
        if (loneStartLabel.any { it }) dates.values.removeAll { !it }
        if (loneDateLabel.none { it } || dates.isNotEmpty()) looseValues.forEach { code(it) }
        // A code label whose value could not be read means the printed code is unknown, so no loose value stands in for it.
        if (rows.any { codeLabel.containsMatchIn(it) } && codes.values.none { it }) codes.clear()
        fun <K> Map<K, Boolean>.pick(): Pair<K, Boolean>? =
            (filterValues { it }.keys.singleOrNull() ?: keys.singleOrNull())?.let { it to getValue(it) }
        val date = dates.pick()
        val candidate = codes.pick()
        expiryEvidence.observe(date?.first, date?.second == true, now)
        codeEvidence.observe(candidate?.first, candidate?.second == true, now)
        if (!same && confirmed == null) return null
        val expiry = expiryEvidence.value?.takeUnless { it in startDates }
        val cvc = codeEvidence.value?.takeUnless { !codeEvidence.labeled && (it == expiry || it in printedDates) }
        val result = Reading(pan, expiry, cvc)
        if (result == confirmed) return null
        confirmed = result
        return result
    }
}
