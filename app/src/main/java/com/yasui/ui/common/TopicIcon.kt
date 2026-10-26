package com.yasui.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.ui.graphics.vector.ImageVector
import com.yasui.domain.ChatTopic

// Icono por tema del chat (historial y bienvenida).
val ChatTopic.icon: ImageVector
    get() = when (this) {
        ChatTopic.GPU -> Icons.Outlined.Memory
        ChatTopic.MINI_PC -> Icons.Outlined.Computer
        ChatTopic.LAPTOP -> Icons.Outlined.Laptop
        ChatTopic.MONITOR -> Icons.Outlined.Monitor
        ChatTopic.PHONE -> Icons.Outlined.Smartphone
        ChatTopic.AUDIO -> Icons.Outlined.Headphones
        ChatTopic.OTHER -> Icons.Outlined.Category
    }
