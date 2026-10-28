package com.yasui.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.yasui.R
import com.yasui.ui.setup.SetupScreen
import androidx.compose.runtime.LaunchedEffect
import com.yasui.ui.saved.HuntSettingsScreen
import com.yasui.ui.saved.SavedScreen
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.filled.Bookmarks
import com.yasui.ui.builds.BuildsScreen
import com.yasui.ui.builds.BuildDetailScreen
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material.icons.filled.RequestQuote
import com.yasui.ui.chat.ChatScreen
import com.yasui.ui.history.HistoryScreen
import com.yasui.ui.memory.MemoryScreen
import com.yasui.ui.results.ResultsScreen
import com.yasui.ui.search.SearchScreen
import com.yasui.ui.search.ListingScreen
import com.yasui.ui.settings.SettingsScreen
import kotlinx.serialization.Serializable

// Rutas tipadas. Los destinos de primer nivel salen en la navbar.
@Serializable data object SearchDest
// `link`: texto compartido desde la app de eBay (sin id todavía).
@Serializable data class ListingDest(val id: String = "", val link: String? = null)
@Serializable data object ChatGraph
@Serializable data object ChatDest
@Serializable data object HistoryDest
@Serializable data object ResultsDest
@Serializable data object BuildsGraph
@Serializable data object BuildsDest
@Serializable data class BuildDest(val id: String)
@Serializable data object SavedDest
@Serializable data class HuntDest(val id: String)
@Serializable data object SettingsGraph
@Serializable data object SettingsDest
@Serializable data object MemoryDest
@Serializable data object SetupDest

// Texto que llegó por "Compartir"; `n` distingue dos envíos iguales.
data class Shared(val text: String, val n: Int)

// Lo que pide un widget al abrir la app; `id` = el anuncio de LISTING.
enum class WidgetOpen { CHAT, CAMERA, GALLERY, LISTING }
data class Opened(val what: WidgetOpen, val id: String?, val n: Int)

// `on`/`off` null = el logo (pestaña Yasui).
private data class TopLevel(val route: Any, val label: Int, val on: ImageVector?, val off: ImageVector?)

private val TopLevels = listOf(
    TopLevel(ChatGraph, R.string.tab_yasui, null, null),
    TopLevel(SearchDest, R.string.tab_search, Icons.Filled.Search, Icons.Outlined.Search),
    TopLevel(BuildsGraph, R.string.tab_builds, Icons.Filled.RequestQuote, Icons.Outlined.RequestQuote),
    TopLevel(SavedDest, R.string.builds_saved, Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks),
    TopLevel(SettingsGraph, R.string.tab_more, Icons.Filled.MoreHoriz, Icons.Outlined.MoreHoriz),
)

// Navbar estilo Mihon (como Nimbo): Yasui · Buscar · Presupuestos · Guardados · Más, con back
// stack real: cada pestaña guarda y restaura su estado y "atrás" vuelve a Yasui antes de salir.
// En horizontal o pantalla ancha pasa a NavigationRail (umbrales de M3) para no comerse el alto.
// `openSaved` cambia cada vez que un aviso de oferta pide abrir Guardados.
@Composable
fun YasuiNavHost(openSaved: Int = 0, shared: Shared? = null, opened: Opened? = null) {
    val nav = rememberNavController()
    // Lo que el widget pidió y la pantalla aún no hizo (chat nuevo, foto).
    var ask by remember { mutableStateOf<WidgetOpen?>(null) }
    LaunchedEffect(opened) {
        when (opened?.what) {
            null -> Unit
            WidgetOpen.CHAT -> { ask = WidgetOpen.CHAT; nav.navigateTopLevel(ChatGraph) }
            WidgetOpen.CAMERA, WidgetOpen.GALLERY -> { ask = opened.what; nav.navigateTopLevel(SearchDest) }
            WidgetOpen.LISTING -> { nav.navigateTopLevel(SearchDest); nav.navigate(ListingDest(opened.id.orEmpty())) }
        }
    }
    LaunchedEffect(openSaved) { if (openSaved > 0) nav.navigateTopLevel(SavedDest) }
    // Un anuncio compartido desde eBay se abre sobre el catálogo.
    LaunchedEffect(shared) {
        if (shared != null) {
            nav.navigateTopLevel(SearchDest)
            nav.navigate(ListingDest(link = shared.text))
        }
    }
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination
    val size = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.let { DpSize(it.width.toDp(), it.height.toDp()) } }
    val rail = size.width >= 600.dp || size.height < 480.dp
    fun selected(t: TopLevel) = current?.hierarchy?.any { it.hasRoute(t.route::class) } == true
    Row(Modifier.fillMaxSize()) {
        if (rail) {
            NavigationRail {
                TopLevels.forEach { t ->
                    val sel = selected(t)
                    NavigationRailItem(
                        selected = sel,
                        onClick = { nav.navigateTopLevel(t.route) },
                        icon = { TabIcon(t, sel) },
                        label = { Text(stringResource(t.label)) }
                    )
                }
            }
        }
        Scaffold(
            // Con rail, el inicio lo cubre el rail y el fondo ya no lo cubre la navbar.
            contentWindowInsets = WindowInsets.safeDrawing.only(
                if (rail) WindowInsetsSides.Top + WindowInsetsSides.End + WindowInsetsSides.Bottom
                else WindowInsetsSides.Top + WindowInsetsSides.Horizontal
            ),
            bottomBar = {
                if (!rail) NavigationBar {
                    TopLevels.forEach { t ->
                        val sel = selected(t)
                        NavigationBarItem(
                            selected = sel,
                            onClick = { nav.navigateTopLevel(t.route) },
                            icon = { TabIcon(t, sel) },
                            label = { Text(stringResource(t.label)) }
                        )
                    }
                }
            }
        ) { pad ->
            NavHost(
                navController = nav,
                startDestination = ChatGraph,
                modifier = Modifier.padding(pad).consumeWindowInsets(pad),
            ) {
                composable<SearchDest> {
                    SearchScreen(
                        onOpenSettings = { nav.navigateTopLevel(SettingsGraph) },
                        onOpenChat = { nav.navigateTopLevel(ChatGraph) },
                        onOpenSaved = { nav.navigateTopLevel(SavedDest) },
                        onOpenBudgets = { nav.navigateTopLevel(BuildsGraph) },
                        onOpenBuild = { nav.navigate(BuildDest(it)) },
                        onOpenHunt = { nav.navigate(HuntDest(it)) },
                        onOpenListing = { nav.navigate(ListingDest(it)) },
                        photoAsk = ask.takeIf { it == WidgetOpen.CAMERA || it == WidgetOpen.GALLERY },
                        onPhotoAsked = { ask = null },
                    )
                }
                composable<ListingDest> {
                    ListingScreen(
                        onBack = { nav.popBackStack() },
                        onOpenListing = { nav.navigate(ListingDest(it)) },
                        onSimilar = { nav.popBackStack(SearchDest, inclusive = false) },
                        onOpenSettings = { nav.navigateTopLevel(SettingsGraph) },
                        onOpenChat = { nav.navigateTopLevel(ChatGraph) },
                        onOpenSaved = { nav.navigateTopLevel(SavedDest) },
                        onOpenBuild = { nav.navigate(BuildDest(it)) },
                        onOpenHunt = { nav.navigate(HuntDest(it)) },
                    )
                }
                // El historial vive dentro de la pestaña Chat: atrás vuelve al chat.
                navigation<ChatGraph>(startDestination = ChatDest) {
                    composable<ChatDest> {
                        ChatScreen(
                            onOpenSearch = { nav.navigateTopLevel(SearchDest) },
                            onOpenHistory = { nav.navigate(HistoryDest) },
                            onOpenResults = { nav.navigate(ResultsDest) },
                            onOpenBuild = { nav.navigate(BuildDest(it)) },
                            fresh = ask == WidgetOpen.CHAT,
                            onFresh = { ask = null },
                        )
                    }
                    composable<HistoryDest> { HistoryScreen(onBack = { nav.popBackStack() }, onOpened = { nav.popBackStack() }) }
                    composable<ResultsDest> { ResultsScreen(onBack = { nav.popBackStack() }, onAsk = { nav.popBackStack() }) }
                }
                // Presupuestos: lista y detalle; el chat también abre el detalle.
                navigation<BuildsGraph>(startDestination = BuildsDest) {
                    composable<BuildsDest> { BuildsScreen(onOpen = { nav.navigate(BuildDest(it)) }) }
                    composable<BuildDest> { BuildDetailScreen(onBack = { nav.popBackStack() }, onOpenChat = { nav.navigateTopLevel(ChatGraph) }) }
                }
                composable<SavedDest> { SavedScreen(onOpenHunt = { nav.navigate(HuntDest(it)) }) }
                composable<HuntDest> { HuntSettingsScreen(onBack = { nav.popBackStack() }) }
                // Memoria vive dentro de la pestaña Más: atrás vuelve a Ajustes.
                navigation<SettingsGraph>(startDestination = SettingsDest) {
                    composable<SettingsDest> { SettingsScreen(onOpenMemory = { nav.navigate(MemoryDest) }, onOpenSetup = { nav.navigate(SetupDest) }) }
                    composable<SetupDest> { SetupScreen(onDone = { nav.popBackStack() }) }
                    composable<MemoryDest> { MemoryScreen(onBack = { nav.popBackStack() }) }
                }
            }
        }
    }
}

@Composable
private fun TabIcon(t: TopLevel, selected: Boolean) {
    val v = if (selected) t.on else t.off
    if (v != null) Icon(v, contentDescription = null) else Icon(painterResource(R.drawable.ic_yasui), contentDescription = null)
}

// Cambio de pestaña: una sola copia de cada destino y su estado guardado.
private fun NavHostController.navigateTopLevel(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
