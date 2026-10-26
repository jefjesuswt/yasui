package com.yasui.data.history

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

// Del historial al chat: abrir uno, empezar otro o avisar que se borró el
// abierto (para no volver a guardarlo).
sealed interface ChatRequest {
    data class Open(val id: String) : ChatRequest
    data object New : ChatRequest
    data class Deleted(val id: String) : ChatRequest
}

@Singleton
class ChatRequests @Inject constructor() {
    private val channel = Channel<ChatRequest>(Channel.BUFFERED)
    val requests: Flow<ChatRequest> = channel.receiveAsFlow()

    fun send(r: ChatRequest) {
        channel.trySend(r)
    }
}
