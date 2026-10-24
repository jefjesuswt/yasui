package com.yasui.ui.search

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.yasui.R
import com.yasui.ui.common.EmptyState
import com.yasui.ui.common.YasuiScaffold

// ponytail: solo el estado vacío. El chat, las tarjetas y su ViewModel
// llegan en la etapa 5 (cuando existan eBay, OpenCode y el scorer).
@Composable
fun SearchScreen() {
    YasuiScaffold(title = stringResource(R.string.app_name)) {
        EmptyState(
            icon = Icons.Outlined.Search,
            title = stringResource(R.string.search_empty_title),
            body = stringResource(R.string.search_empty_body),
            modifier = Modifier.align(Alignment.Center)
        )
    }
}
