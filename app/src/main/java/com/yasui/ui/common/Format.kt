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

fun formatPercent(p: Double): String =
    if (p % 1.0 == 0.0) "${p.toInt()}%" else String.format(Locale.US, "%.1f%%", p)
