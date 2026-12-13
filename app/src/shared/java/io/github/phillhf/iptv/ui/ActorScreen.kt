package io.github.phillhf.iptv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.phillhf.iptv.AppViewModel
import io.github.phillhf.iptv.Screen
import io.github.phillhf.iptv.data.Kind
import io.github.phillhf.iptv.data.Load
import io.github.phillhf.iptv.data.Person
import io.github.phillhf.iptv.t

/**
 * Alles, worin eine Person mitspielt oder Regie führt, aber nur, was der eigene Anbieter auch hat
 * und sich deshalb abspielen lässt. Die Liste der Rollen kommt von TMDB.
 */
@Composable
fun ActorScreen(vm: AppViewModel, person: Person) {
    val movies = vm.readyCatalog(Kind.MOVIE)
    val series = vm.readyCatalog(Kind.SERIES)
    LaunchedEffect(person.name) { Kind.entries.forEach { vm.ensureLoaded(it) } }
    LaunchedEffect(person.name, movies, series) { vm.loadActor(person) }
    val state = vm.actorTitles[person.name] ?: Load.Loading
    val first = remember { FocusRequester() }
    val ready = (state as? Load.Ready)?.value
    LaunchedEffect(ready?.isNotEmpty()) { if (ready?.isNotEmpty() == true) runCatching { first.requestFocus() } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val side = if (wide) 48.dp else 16.dp
        Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
            TitleBar(person.name) { vm.back() }
            Row(Modifier.padding(horizontal = side, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(if (wide) 96.dp else 72.dp).clip(CircleShape).background(Klar.SurfaceHigh), contentAlignment = Alignment.Center) {
                    if (person.photo != null) {
                        AsyncImage(person.photo, person.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        Text(person.name.take(1), style = MaterialTheme.typography.headlineSmall, color = Klar.TextDim)
                    }
                }
                Column(Modifier.padding(start = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(t("Bei deinem Anbieter"), style = MaterialTheme.typography.titleLarge)
                    Text(
                        when {
                            ready == null -> t("Suche Filme und Serien mit %1 …", person.name)
                            ready.isEmpty() -> t("Dein Anbieter hat nichts weiter mit %1.", person.name)
                            ready.size == 1 -> t("1 Film oder Serie zum Abspielen")
                            else -> t("%1 Filme und Serien zum Abspielen", ready.size)
                        },
                        color = Klar.TextDim,
                    )
                }
            }
            when (state) {
                is Load.Error -> ErrorBox(state.message, onSettings = null) { vm.actorTitles.remove(person.name); vm.loadActor(person) }
                is Load.Ready -> LazyVerticalGrid(
                    GridCells.Adaptive(if (wide) 124.dp else 108.dp),
                    Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = side, end = side, top = 8.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    itemsIndexed(state.value, key = { _, s -> s.key }) { i, s ->
                        val image = vm.cover(s)
                        val mark = vm.watchMark(s)
                        PosterCard(
                            title = s.name,
                            image = image,
                            modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                            rating = s.rating,
                            progress = vm.progress(s.key),
                            onFocused = { vm.focus(s) },
                            onImageError = { vm.coverFailed(s, image) },
                            watched = mark.first,
                            seen = mark.second,
                        ) {
                            vm.focus(s)
                            vm.open(if (s.kind == Kind.MOVIE) Screen.Movie(s) else Screen.Series(s))
                        }
                    }
                }
                else -> LoadingBox(t("Suche Filme und Serien mit %1 …", person.name))
            }
        }
    }
}
