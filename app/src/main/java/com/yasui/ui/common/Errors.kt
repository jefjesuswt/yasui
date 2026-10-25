package com.yasui.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.yasui.R
import com.yasui.domain.ApiError

// Texto de cada error tipado (Ajustes, catálogo, chat).
@Composable
fun errorText(e: ApiError): String = when (e) {
    ApiError.InvalidCredentials -> stringResource(R.string.err_invalid)
    ApiError.NoFunds -> stringResource(R.string.err_no_funds)
    ApiError.NotConfigured -> stringResource(R.string.err_not_configured)
    is ApiError.RateLimited -> e.retryAfterSeconds?.let { stringResource(R.string.err_rate_after, it) }
        ?: stringResource(R.string.err_rate)
    is ApiError.Network -> stringResource(R.string.err_network)
    is ApiError.Http -> stringResource(R.string.err_http, e.code)
    is ApiError.Parse -> stringResource(R.string.err_parse)
}
