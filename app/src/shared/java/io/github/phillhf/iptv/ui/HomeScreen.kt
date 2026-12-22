package io.github.phillhf.iptv.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarViewDay
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.phillhf.iptv.AppViewModel
import io.github.phillhf.iptv.Screen
import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.data.Catalog
import io.github.phillhf.iptv.data.Category
import io.github.phillhf.iptv.data.Kind
import io.github.phillhf.iptv.data.Load
import io.github.phillhf.iptv.data.Genres
import io.github.phillhf.iptv.data.Recommend
import io.github.phillhf.iptv.platform.BackHandler
import io.github.phillhf.iptv.platform.ListScrollbar
import io.github.phillhf.iptv.data.SpokenSearch
import io.github.phillhf.iptv.platform.appIcon
import io.github.phillhf.iptv.platform.mouseDriven
import io.github.phillhf.iptv.t

enum class Tab(val label: String, val icon: ImageVector) {
    START("Start", Icons.Filled.Home),
    LIVE("Live-TV", Icons.Filled.LiveTv),
    GUIDE("Programm", Icons.Filled.CalendarViewDay),
    MOVIES("Filme", Icons.Filled.Movie),
    SERIES("Serien", Icons.Filled.VideoLibrary),
    FAVORITES("Favoriten", Icons.Filled.Star),
    MEDIA("Mediathek", Icons.Filled.Folder),
    SEARCH("Suche", Icons.Filled.Search),
    SETTINGS("Einstellungen", Icons.Filled.Settings),
}

/** Auf dem Handy passen nicht alle Bereiche in die Leiste; die übrigen sind oben auf „Start“. */
private val PhoneTabs = listOf(Tab.START, Tab.LIVE, Tab.MOVIES, Tab.SERIES, Tab.SEARCH)

private val NavCollapsed = 84.dp

@Composable
fun HomeScreen(vm: AppViewModel) {
    val movies = vm.readyCatalog(Kind.MOVIE)
    val series = vm.readyCatalog(Kind.SERIES)
    LaunchedEffect(movies, series, vm.favorites, vm.recent, vm.watched, vm.continueList, AppSettings.tmdbKey) { vm.updateSuggestions() }
    SuggestHint(vm)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        if (wide) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().padding(start = NavCollapsed)) {
                    OfflineBar(vm, wide = true)
                    Box(Modifier.weight(1f).fillMaxWidth()) { TabContent(vm, wide = true) }
                }
                SideNav(vm, vm.tab, { vm.tab = it }, Modifier.align(Alignment.CenterStart))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                OfflineBar(vm, wide = false)
                Box(Modifier.weight(1f).fillMaxWidth()) { TabContent(vm, wide = false) }
                NavigationBar(containerColor = Klar.Surface) {
                    PhoneTabs.forEach { item ->
                        NavigationBarItem(
                            selected = vm.tab == item,
                            onClick = { vm.tab = item },
                            icon = { Icon(item.icon, contentDescription = t(item.label)) },
                            label = { Text(t(item.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Klar.OnAccent,
                                indicatorColor = Klar.Accent,
                                unselectedIconColor = Klar.TextDim,
                                unselectedTextColor = Klar.TextDim,
                                selectedTextColor = Klar.Text,
                            ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Seitenleiste für TV und Tablet: schmal mit Symbolen, klappt mit Beschriftung auf, sobald die
 * Fernbedienung sie ansteuert, und legt sich dabei über den Inhalt.
 */
@Composable
private fun SideNav(vm: AppViewModel, selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier) {
    var focusInside by remember { mutableStateOf(false) }
    val mouse = remember { MutableInteractionSource() }
    val hovered by mouse.collectIsHoveredAsState()
    val expanded = if (mouseDriven) hovered else focusInside
    val width by animateDpAsState(if (expanded) 250.dp else NavCollapsed, label = "Seitenleiste")
    Column(
        modifier
            .fillMaxHeight()
            .width(width)
            .background(
                if (expanded) {
                    Brush.horizontalGradient(listOf(Klar.Bg, Klar.Bg.copy(alpha = 0.97f), Klar.Bg.copy(alpha = 0.9f)))
                } else {
                    Brush.horizontalGradient(listOf(Klar.Bg, Klar.Bg.copy(alpha = 0.85f)))
                },
            )
            .onFocusChanged { focusInside = it.hasFocus }
            .hoverable(mouse)
            // Handy quer: Die Leiste ist höher als der Bildschirm
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(Modifier.padding(start = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(appIcon(), contentDescription = null, modifier = Modifier.size(44.dp))
            AnimatedVisibility(expanded, enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.padding(start = 6.dp)) {
                    Text("Klar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    Text(" TV", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = Klar.Accent)
                }
            }
        }
        if (vm.profiles.size > 1) {
            Row(Modifier.padding(start = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ProfileButton(vm, size = 36.dp)
                if (expanded) Text(profileName(vm.profile), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
            }
        }
        Tab.entries.forEach { item ->
            if (item == Tab.SETTINGS) Spacer(Modifier.height(8.dp))
            NavItem(item, item == selected, expanded) { onSelect(item) }
        }
    }
}

@Composable
private fun NavItem(tab: Tab, selected: Boolean, expanded: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        focused -> Klar.Accent
        selected -> Klar.Accent.copy(alpha = 0.16f)
        else -> Color.Transparent
    }
    val fg = when {
        focused -> Klar.OnAccent
        selected -> Klar.Accent
        else -> Klar.TextDim
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(Pill)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(tab.icon, contentDescription = t(tab.label), tint = fg)
        if (expanded) {
            Text(
                t(tab.label),
                color = if (focused) fg else Klar.Text,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

/** Ohne Internet: Hinweis, dass die gespeicherten Listen zu sehen sind, und der Weg zum Heruntergeladenen. */
@Composable
private fun OfflineBar(vm: AppViewModel, wide: Boolean) {
    val since = vm.offlineLists.values.minOrNull() ?: return
    val date = remember(since) { java.text.SimpleDateFormat("dd.MM., HH:mm", java.util.Locale.getDefault()).format(java.util.Date(since)) }
    Row(
        Modifier.fillMaxWidth().background(Klar.SurfaceHigh).padding(horizontal = if (wide) 24.dp else 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.CloudOff, contentDescription = null, tint = Klar.TextDim, modifier = Modifier.size(20.dp))
        Text(
            t("Kein Internet: gespeicherte Listen vom %1. Abspielen geht nur mit Heruntergeladenem.", date),
            style = MaterialTheme.typography.bodySmall,
            color = Klar.TextDim,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        if (vm.tab != Tab.MEDIA) TextButton(onClick = { vm.tab = Tab.MEDIA }, modifier = Modifier.focusRing(Pill)) { Text(t("Mediathek")) }
        TextButton(onClick = { vm.retryOnline() }, modifier = Modifier.focusRing(Pill)) { Text(t("Erneut versuchen")) }
    }
}

@Composable
private fun TabContent(vm: AppViewModel, wide: Boolean) {
    Crossfade(targetState = vm.tab, animationSpec = tween(220), label = "Bereich") { tab ->
        when (tab) {
            Tab.START -> StartScreen(vm, wide)
            Tab.LIVE -> LiveScreen(vm, wide)
            Tab.GUIDE -> GuideScreen(vm, wide)
            Tab.MEDIA -> MediaLibraryScreen(vm, wide)
            Tab.MOVIES -> MediaScreen(vm, Kind.MOVIE, wide)
            Tab.SERIES -> MediaScreen(vm, Kind.SERIES, wide)
            Tab.FAVORITES -> FavoritesScreen(vm, wide)
            Tab.SEARCH -> SearchScreen(vm, wide)
            Tab.SETTINGS -> SettingsScreen(vm)
        }
    }
}

@Composable
private fun MediaScreen(vm: AppViewModel, kind: Kind, wide: Boolean) {
    LaunchedEffect(kind, vm.active?.id) { vm.ensureLoaded(kind) }
    when (val state = vm.catalog(kind)) {
        Load.Idle, Load.Loading -> LoadingBox(if (kind == Kind.MOVIE) t("Lade Filme …") else t("Lade Serien …"))
        is Load.Error -> ErrorBox(state.message) { vm.ensureLoaded(kind, force = true) }
        is Load.Ready -> when {
            state.value.streams.isEmpty() -> Centered { Text(t("Dein Anbieter hat hier keine Inhalte.")) }
            wide -> MediaWide(vm, kind, state.value)
            else -> MediaPhone(vm, kind, state.value)
        }
    }
}

/**
 * Die Gruppen links bzw. oben: entweder die Kategorien des Anbieters mit „Für dich“ davor, oder
 * (Einstellung „Nach Genre ordnen“) die persönlichen Gruppen und danach die Genres.
 */
private class Groups(
    val categories: List<Category>,
    val items: (String) -> List<io.github.phillhf.iptv.data.Stream>,
    /** Kategorien des Anbieters, nur die haben ein Menü (umbenennen, ausblenden …). */
    val providerIds: Set<String>,
    val fallback: String,
)

@Composable
private fun rememberGroups(vm: AppViewModel, kind: Kind, catalog: Catalog): Groups {
    val tips = vm.suggestions
    val genre = AppSettings.genreView
    return remember(catalog, tips, genre) {
        val forYou = tips.forYou[kind].orEmpty()
        val forYouName = if (tips.basedOnHistory) t("Für dich") else t("Gut bewertet")
        val providerIds = catalog.categories.mapTo(HashSet()) { it.id }.apply { remove(Catalog.ALL) }
        val view = if (genre) {
            val inHere = { s: io.github.phillhf.iptv.data.Stream -> s.kind == kind && catalog.byKey.containsKey(s.key) }
            Genres.build(
                catalog.streams,
                listOf(
                    Genres.Personal(Recommend.FOR_YOU, forYouName, forYou),
                    Genres.Personal(Genres.SIMILAR, tips.seed?.let { t("Weil du „%1“ geschaut hast", it.name) }.orEmpty(), tips.similar.filter(inHere)),
                    Genres.Personal(Genres.PERSON, tips.person?.let { t("Mehr mit %1", it) }.orEmpty(), tips.withPerson.filter(inHere)),
                ),
                allName = "Alle",
                otherName = t("Weitere"),
                categoryNames = catalog.categories.associate { it.id to it.name },
            ).takeIf { it.hasGenres }
        } else {
            null
        }
        if (view != null) {
            Groups(view.categories, view::items, emptySet(), view.categories.first().id)
        } else {
            val categories = if (forYou.isEmpty()) catalog.categories else listOf(Category(Recommend.FOR_YOU, forYouName)) + catalog.categories
            Groups(categories, { id -> if (id == Recommend.FOR_YOU) forYou else catalog.inCategory(id) }, providerIds, Catalog.ALL)
        }
    }
}

/** Gewählte Gruppe, sofern es sie in dieser Ansicht gibt; sonst die erste sinnvolle. */
private fun currentGroup(vm: AppViewModel, kind: Kind, groups: Groups): String =
    vm.lastCategory[kind]?.takeIf { id -> groups.categories.any { it.id == id } && (id == Catalog.ALL || groups.items(id).isNotEmpty() || id in groups.providerIds) }
        ?: groups.fallback

private fun openScreen(kind: Kind, s: io.github.phillhf.iptv.data.Stream) =
    if (kind == Kind.MOVIE) Screen.Movie(s) else Screen.Series(s)

/**
 * Mediacenter-Ansicht: Hintergrundbild und Infobereich zum Titel unter dem Fokus, darunter das
 * Cover-Raster, links die Kategorien.
 */
@Composable
private fun MediaWide(vm: AppViewModel, kind: Kind, catalog: Catalog) {
    val groups = rememberGroups(vm, kind, catalog)
    val categories = groups.categories
    val current = currentGroup(vm, kind, groups)
    val list = remember(groups, current) { groups.items(current) }
    val item = vm.focused?.takeIf { it.kind == kind } ?: list.firstOrNull()
    val spot = item?.let { spotFor(vm, it) }
    var groupMenu by remember { mutableStateOf<Category?>(null) }
    groupMenu?.let { c -> GroupMenu(vm, kind, c, onDismiss = { groupMenu = null }) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val infoHeight = (maxHeight * 0.36f).coerceAtLeast(170.dp)
        Crossfade(targetState = spot?.backdrop to (spot?.isCover == true), animationSpec = tween(450), label = "Hintergrund") { (url, cover) ->
            Backdrop(url, isCover = cover)
        }
        Row(Modifier.fillMaxSize()) {
            CategoryRail(
                categories,
                current,
                { groups.items(it).size },
                Modifier.width(240.dp).fillMaxHeight().background(Klar.Bg.copy(alpha = 0.6f)),
                locked = catalog.lockedIds,
                onMenu = { id -> catalog.categories.firstOrNull { it.id == id && id in groups.providerIds }?.let { groupMenu = it } },
            ) { vm.chooseCategory(kind, it) }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Crossfade(targetState = spot, animationSpec = tween(250), label = "Info") { s ->
                    if (s != null) {
                        HeroInfo(
                            s.title,
                            s.meta,
                            s.plot,
                            Modifier.fillMaxWidth().height(infoHeight).padding(start = 32.dp, end = 48.dp, top = 32.dp).widthIn(max = 760.dp),
                            plotLines = 3,
                        )
                    } else {
                        Spacer(Modifier.height(infoHeight))
                    }
                }
                val grid = rememberLazyGridState()
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    LazyVerticalGrid(
                        GridCells.Adaptive(112.dp),
                        Modifier.weight(1f).fillMaxHeight(),
                        state = grid,
                        contentPadding = PaddingValues(start = 28.dp, end = 32.dp, top = 8.dp, bottom = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        items(list) { s ->
                            val image = vm.cover(s)
                            PosterCard(
                                title = s.name,
                                image = image,
                                rating = s.rating,
                                progress = vm.progress(s.key),
                                onFocused = { vm.focus(s) },
                                onImageError = { vm.coverFailed(s, image) },
                                watched = vm.watchMark(s).first,
                                seen = vm.watchMark(s).second,
                            ) {
                                vm.focus(s)
                                vm.open(openScreen(kind, s))
                            }
                        }
                    }
                    ListScrollbar(grid)
                }
            }
        }
    }
}

@Composable
private fun MediaPhone(vm: AppViewModel, kind: Kind, catalog: Catalog) {
    val groups = rememberGroups(vm, kind, catalog)
    val categories = groups.categories
    val current = currentGroup(vm, kind, groups)
    val list = remember(groups, current) { groups.items(current) }
    var groupMenu by remember { mutableStateOf<Category?>(null) }
    groupMenu?.let { c -> GroupMenu(vm, kind, c, onDismiss = { groupMenu = null }) }
    Column(Modifier.fillMaxSize()) {
        Text(
            if (kind == Kind.MOVIE) t("Filme") else t("Serien"),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp),
        )
        CategoryChips(
            categories, current, { vm.chooseCategory(kind, it) }, locked = catalog.lockedIds,
            onMenu = { id -> catalog.categories.firstOrNull { it.id == id && id in groups.providerIds }?.let { groupMenu = it } },
        )
        LazyVerticalGrid(
            GridCells.Adaptive(108.dp),
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(list) { s ->
                val image = vm.cover(s)
                val mark = vm.watchMark(s)
                PosterCard(
                    title = s.name, image = image, rating = s.rating, progress = vm.progress(s.key), onImageError = { vm.coverFailed(s, image) },
                    watched = mark.first, seen = mark.second,
                ) {
                    vm.focus(s)
                    vm.open(openScreen(kind, s))
                }
            }
        }
    }
}

@Composable
private fun FavoritesScreen(vm: AppViewModel, wide: Boolean) {
    LaunchedEffect(vm.active?.id) { Kind.entries.forEach { vm.ensureLoaded(it) } }
    val loading = Kind.entries.any { vm.catalog(it) is Load.Loading }
    var sorting by rememberSaveable { mutableStateOf(false) }
    if (sorting) {
        SortFavorites(vm, wide) { sorting = false }
        return
    }
    val shelves = buildList {
        val resume = vm.shownContinue
        if (resume.isNotEmpty()) add(ShelfData(t("Weiterschauen"), ShelfStyle.WIDE, resume.map { Tile.Resume(it) }))
        fun favs(kind: Kind) = vm.favoriteStreams(kind).map { Tile.Item(it) }
        favs(Kind.LIVE).takeIf { it.isNotEmpty() }?.let { add(ShelfData(t("Sender"), ShelfStyle.CHANNEL, it)) }
        favs(Kind.MOVIE).takeIf { it.isNotEmpty() }?.let { add(ShelfData(t("Filme"), ShelfStyle.POSTER, it)) }
        favs(Kind.SERIES).takeIf { it.isNotEmpty() }?.let { add(ShelfData(t("Serien"), ShelfStyle.POSTER, it)) }
    }
    val side = if (wide) 48.dp else 16.dp
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 24.dp, bottom = 32.dp)) {
        item {
            Row(Modifier.padding(start = side, end = side, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t("Favoriten"), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                if (vm.favorites.size > 1) LabelButton(Icons.Filled.SwapVert, t("Sortieren")) { sorting = true }
            }
        }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = side), color = Klar.Accent) }
        items(shelves) { ShelfView(vm, it, side, wide) {} }
        if (!loading && shelves.isEmpty()) {
            item {
                Text(
                    t("Noch nichts gemerkt. Markiere Sender mit dem Stern oder wähle bei Filmen und Serien „Zu Favoriten“."),
                    modifier = Modifier.padding(horizontal = side, vertical = 24.dp),
                    color = Klar.TextDim,
                )
            }
        }
    }
}

/** Reihenfolge der Favoriten mit Hoch/Runter, das geht mit Fernbedienung und Touch. */
@Composable
private fun SortFavorites(vm: AppViewModel, wide: Boolean, onDone: () -> Unit) {
    BackHandler { onDone() }
    val side = if (wide) 48.dp else 16.dp
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = side, end = side, top = 16.dp, bottom = 32.dp)) {
        item { TitleBar(t("Favoriten sortieren"), onBack = onDone) }
        Kind.entries.forEach { kind ->
            val list = vm.favoriteStreams(kind)
            if (list.size > 1) {
                item { Text(kindPlural(kind), style = MaterialTheme.typography.titleLarge, color = Klar.Accent, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)) }
                items(list, key = { it.key }) { s ->
                    Row(Modifier.animateItem().fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Logo(s.logo, s.name, 44.dp)
                        Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 12.dp))
                        RoundButton(Icons.Filled.KeyboardArrowUp, t("Nach oben")) { vm.moveFavorite(s, up = true) }
                        RoundButton(Icons.Filled.KeyboardArrowDown, t("Nach unten")) { vm.moveFavorite(s, up = false) }
                        RoundButton(Icons.Filled.Delete, t("Entfernen")) { vm.toggleFavorite(s) }
                    }
                }
            }
        }
    }
}

private fun kindPlural(kind: Kind) = when (kind) {
    Kind.LIVE -> t("Sender")
    Kind.MOVIE -> t("Filme")
    Kind.SERIES -> t("Serien")
}

@Composable
private fun SearchScreen(vm: AppViewModel, wide: Boolean) {
    LaunchedEffect(vm.active?.id) { Kind.entries.forEach { vm.ensureLoaded(it) } }
    // Suchbegriff, Position und gewählter Treffer liegen im ViewModel: Nach dem Zurückkommen aus
    // einem Treffer ist alles wieder so wie vorher
    val query = vm.searchQuery
    val catalogs = Kind.entries.map { vm.readyCatalog(it) }
    val q = query.trim()
    val spoken = vm.searchSpoken
    val voice = rememberVoiceSearch { vm.search(it, spoken = true) }
    val results = remember(q, catalogs, spoken) {
        if (q.length < 2) {
            emptyList()
        } else {
            Kind.entries.mapNotNull { kind ->
                val all = vm.readyCatalog(kind)?.streams.orEmpty()
                val hits = if (spoken) SpokenSearch.filter(all, q, 60) else all.filter { it.name.contains(q, ignoreCase = true) }.take(60)
                if (hits.isEmpty()) {
                    null
                } else {
                    ShelfData(
                        when (kind) {
                            Kind.LIVE -> t("Sender")
                            Kind.MOVIE -> t("Filme")
                            Kind.SERIES -> t("Serien")
                        },
                        if (kind == Kind.LIVE) ShelfStyle.CHANNEL else ShelfStyle.POSTER,
                        hits.map { Tile.Item(it) },
                    )
                }
            }
        }
    }
    val side = if (wide) 48.dp else 16.dp
    LazyColumn(Modifier.fillMaxSize(), state = vm.searchList, contentPadding = PaddingValues(top = 24.dp, bottom = 32.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = side), verticalAlignment = Alignment.CenterVertically) {
                // Mikrofon vor dem Feld: am Fernseher so ohne Tippen erreichbar
                voice?.let { listen ->
                    RoundButton(Icons.Filled.Mic, t("Sprachsuche"), Modifier.padding(end = 10.dp), size = 52.dp) { listen() }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { vm.search(it) },
                    placeholder = { Text(t("Sender, Filme oder Serien suchen")) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = Pill,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Klar.Accent,
                        unfocusedBorderColor = Klar.SurfaceHigh,
                        focusedContainerColor = Klar.Surface,
                        unfocusedContainerColor = Klar.Surface,
                    ),
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth().widthIn(max = 720.dp).leaveWithArrows(),
                )
            }
        }
        if (Kind.entries.any { vm.catalog(it) is Load.Loading }) {
            item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 8.dp), color = Klar.Accent) }
        }
        item { Spacer(Modifier.height(20.dp)) }
        items(results, key = { it.title }) { shelf ->
            ShelfView(
                vm, shelf, side, wide,
                rowState = vm.searchRows.getOrPut(shelf.title) { LazyListState() },
                focusKey = vm.searchPick,
            ) { tile -> (tile as? Tile.Item)?.let { vm.searchPick = it.stream.key } }
        }
        if (q.length >= 2 && results.isEmpty()) {
            item { Text(t("Nichts gefunden für „%1“.", q), modifier = Modifier.padding(horizontal = side), color = Klar.TextDim) }
        }
    }
}
