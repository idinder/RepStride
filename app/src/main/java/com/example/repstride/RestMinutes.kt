package com.example.repstride

import java.math.BigDecimal
import java.math.RoundingMode

/** UI-only conversion. Persisted rest durations and timer state stay in seconds/milliseconds. */
object RestMinutes {
    const val ERROR = "Enter minutes (5 seconds to 10 minutes), e.g. 1.5."
    fun parse(raw: String): Int? {
        val text = raw.trim().replace(',', '.')
        if (text.length > 32 || !Regex("[0-9]*(\\.[0-9]+)?").matches(text)) return null
        val minutes = text.toBigDecimalOrNull() ?: return null
        if (minutes > BigDecimal.TEN || minutes.signum() <= 0) return null
        return minutes.multiply(BigDecimal.valueOf(60)).setScale(0, RoundingMode.HALF_UP).toInt().takeIf { it in 5..600 }
    }
    fun format(seconds: Int): String = BigDecimal.valueOf(seconds.toLong()).divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    fun optionalSeconds(raw: String): String = if (raw.isBlank()) "" else (parse(raw) ?: throw IllegalArgumentException(ERROR)).toString()
    fun resolve(preferred: Int?, configured: String): Int? = if (preferred != null) preferred.takeIf { it in 5..600 } else parse(configured)
    fun restore(raw: String?, alreadyMinutes: Boolean, durationSeconds: Int): String {
        if (raw == null) return format(durationSeconds)
        if (alreadyMinutes) return raw
        if (raw.isBlank()) return ""
        // Old bundles stored the input in seconds; don't reinterpret old values as minutes.
        return raw.trim().toIntOrNull()?.takeIf { it in 5..600 }?.let(::format) ?: format(durationSeconds)
    }
}
