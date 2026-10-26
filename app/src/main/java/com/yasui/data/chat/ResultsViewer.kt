package com.yasui.data.chat

import com.yasui.domain.ChatBlock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Los resultados que abre la pantalla Resultados (el chat los pone al tocar
// la entrada). `pricesAt` = cuándo se consultaron sus anuncios en eBay.
data class OpenResults(val block: ChatBlock.Results, val pricesAt: Long?)

@Singleton
class ResultsViewer @Inject constructor() {
    private val _current = MutableStateFlow<OpenResults?>(null)
    val current: StateFlow<OpenResults?> = _current.asStateFlow()

    fun show(r: OpenResults) {
        _current.value = r
    }
}
