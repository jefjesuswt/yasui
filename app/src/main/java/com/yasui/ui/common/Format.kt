package com.yasui.ui.common

import com.yasui.domain.Money
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

// Precios en el formato del idioma del teléfono, con la moneda del anuncio.
fun formatMoney(m: Money, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        currency = runCatching { Currency.getInstance(m.currency) }.getOrDefault(Currency.getInstance("USD"))
    }.format(m.amount)

// Sin centavos, para miniaturas ("$250").
fun formatMoneyShort(m: Money, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        currency = runCatching { Currency.getInstance(m.currency) }.getOrDefault(Currency.getInstance("USD"))
        maximumFractionDigits = 0
    }.format(m.amount)

// Tiempo que le queda a una subasta: "2d 4h", "5h 10m", "12m"; "" si terminó.
fun timeLeft(ms: Long): String {
    if (ms <= 0) return ""
    val m = (ms + 59_999) / 60_000
    val d = m / 1440
    val h = m % 1440 / 60
    return when {
        d > 0 -> if (h > 0) "${d}d ${h}h" else "${d}d"
        h > 0 -> if (m % 60 > 0) "${h}h ${m % 60}m" else "${h}h"
        else -> "${m}m"
    }
}

fun formatPercent(p: Double): String =
    if (p % 1.0 == 0.0) "${p.toInt()}%" else String.format(Locale.US, "%.1f%%", p)
