package com.playflimer.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.net.URLEncoder

val Bg = Color(0xFF0B0F1A)
val Card = Color(0xFF171D2D)
val Accent = Color(0xFFE50914)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val store = Store(this)
        setContent {
            MaterialTheme(darkColorScheme(primary = Accent, onPrimary = Color.White, background = Bg,
                surface = Bg, surfaceContainer = Card, secondaryContainer = Color(0xFF3A1520))) {
                Surface(Modifier.fillMaxSize()) { App(store) }
            }
        }
    }
}

@Composable
fun App(store: Store) {
    var tab by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<Title?>(null) }
    var saved by remember { mutableStateOf(store.list("watchlist")) }
    var version by remember { mutableIntStateOf(0) }
    var local by remember { mutableStateOf<Source?>(null) }
    local?.let { source ->
        Player(store, source) { local = null }
        return
    }
    val current = open
    if (current != null) {
        BackHandler { open = null }
        Detail(store, current, saved.any { it.id == current.id }) {
            saved = if (saved.any { it.id == current.id }) saved.filter { it.id != current.id } else listOf(current) + saved
            store.save("watchlist", saved)
        }
        return
    }
    BackHandler(tab != 0) { tab = 0 }
    val tabs = listOf("Home" to Icons.Rounded.Home, "Movies" to Icons.Rounded.Movie, "Series" to Icons.Rounded.Tv,
        "Search" to Icons.Rounded.Search, "My List" to Icons.Rounded.Favorite, "Local" to Icons.Rounded.VideoLibrary)
    Scaffold(bottomBar = {
        NavigationBar {
            tabs.forEachIndexed { i, (label, icon) ->
                NavigationBarItem(tab == i, { tab = i }, { Icon(icon, label) }, label = { Text(label, maxLines = 1) },
                    alwaysShowLabel = false)
            }
        }
    }) { pad ->
        Crossfade(tab, Modifier.padding(pad), label = "tab") { t ->
            Box(Modifier.fillMaxSize()) {
            key(version) {
                when (t) {
                    0 -> Home(store) { open = it }
                    1 -> Catalog(store, "movies") { open = it }
                    2 -> Catalog(store, "tv-series") { open = it }
                    3 -> Search(store) { open = it }
                    4 -> if (saved.isEmpty()) Message("Tap the heart on any title to save it here.")
                         else Posters(saved, { open = it })
                    5 -> LocalVideos { local = it }
                    else -> Settings(store) { version++; tab = 0 }
                }
            }
            if (t == 0) IconButton({ tab = 6 }, Modifier.align(Alignment.TopEnd)) { Icon(Icons.Rounded.Settings, "Settings") }
            }
        }
    }
}

@Composable
fun Message(text: String, retry: (() -> Unit)? = null) = Column(Modifier.fillMaxSize().padding(32.dp),
    Arrangement.Center, Alignment.CenterHorizontally) {
    Text(text, color = Color.LightGray)
    if (retry != null) Button(retry, Modifier.padding(top = 16.dp)) { Text("Retry") }
}

@Composable
fun Loading() = Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }

@Composable
fun Poster(t: Title, modifier: Modifier, onOpen: (Title) -> Unit) = Column(modifier.clickable { onOpen(t) }) {
    AsyncImage(t.cover, t.name, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp))
        .background(Card), contentScale = ContentScale.Crop)
    Text(t.name, Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(listOf(t.year, if (t.rating.isBlank()) "" else "★ ${t.rating}").filter { it.isNotBlank() }.joinToString("  "),
        color = Color.Gray, style = MaterialTheme.typography.labelSmall)
}

@Composable
fun Posters(items: List<Title>, onOpen: (Title) -> Unit, footer: @Composable () -> Unit = {}) =
    LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items(items) { Poster(it, Modifier, onOpen) }
        item(span = { GridItemSpan(maxLineSpan) }) { footer() }
    }

@Composable
fun Home(store: Store, onOpen: (Title) -> Unit) {
    var movies by remember { mutableStateOf<List<Title>?>(null) }
    var series by remember { mutableStateOf(emptyList<Title>()) }
    var error by remember { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        error = ""
        runCatching {
            val m = store.get("/movies?page=1&per_page=12").optJSONArray("items").objects().map { it.toTitle() }
            series = store.get("/tv-series?page=1&per_page=12").optJSONArray("items").objects().map { it.toTitle() }
            movies = m
        }.onFailure { error = it.message ?: "Could not connect" }
    }
    val list = movies
    if (error.isNotBlank()) return Message(error) { attempt++ }
    if (list == null) return Loading()
    val recent = remember { store.list("recent") }
    LazyColumn(Modifier.fillMaxSize()) {
        (list + series).firstOrNull()?.let { hero ->
            item {
                Box(Modifier.fillMaxWidth().height(420.dp).clickable { onOpen(hero) }) {
                    AsyncImage(hero.cover, hero.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Bg), startY = 300f)))
                    Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                        Text(hero.name, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
                        Button({ onOpen(hero) }) { Icon(Icons.Rounded.PlayArrow, null); Text("Watch now") }
                    }
                }
            }
        }
        listOf("Continue watching" to recent, "Trending movies" to list, "Trending series" to series).forEach { (name, row) ->
            if (row.isNotEmpty()) item {
                Text(name, Modifier.padding(16.dp, 20.dp, 16.dp, 10.dp), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(row) { Poster(it, Modifier.width(120.dp), onOpen) }
                }
            }
        }
    }
}

@Composable
fun Catalog(store: Store, path: String, onOpen: (Title) -> Unit) {
    var items by remember { mutableStateOf(emptyList<Title>()) }
    var page by remember { mutableIntStateOf(1) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    var more by remember { mutableStateOf(true) }
    LaunchedEffect(page, attempt) {
        busy = true; error = ""
        runCatching { store.get("/$path?page=$page&per_page=24").optJSONArray("items").objects().map { it.toTitle() } }
            .onSuccess { items = items + it; more = it.size >= 24 }
            .onFailure { error = it.message ?: "Could not connect" }
        busy = false
    }
    if (items.isEmpty()) return if (busy) Loading() else Message(error.ifBlank { "Nothing found." }) { attempt++ }
    Posters(items, onOpen) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (error.isNotBlank()) TextButton({ attempt++ }) { Text("Retry") }
        else if (more) LaunchedEffect(Unit) { page++ }
    }
}

@Composable
fun Search(store: Store, onOpen: (Title) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<Title>()) }
    var status by remember { mutableStateOf("Search movies and series") }
    LaunchedEffect(query) {
        results = emptyList()
        if (query.isBlank()) { status = "Search movies and series"; return@LaunchedEffect }
        delay(400)
        status = "Searching…"
        runCatching { store.get("/search?q=${URLEncoder.encode(query, "UTF-8")}&page=1&per_page=30")
            .optJSONArray("results").objects().map { it.toTitle() } }
            .onSuccess { results = it; status = "No results found." }
            .onFailure { status = it.message ?: "Search failed" }
    }
    Column {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true,
            shape = RoundedCornerShape(28.dp), placeholder = { Text("Titles…") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) })
        if (results.isEmpty()) Message(status) else Posters(results, onOpen)
    }
}

@Composable
fun Settings(store: Store, onSaved: () -> Unit) {
    var url by remember { mutableStateOf(store.base) }
    Column(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Content API URL") }, placeholder = { Text(DEFAULT_BASE) })
        Text("Connected by default. Change this only if you use your own backend.", color = Color.Gray)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ store.base = url; onSaved() }, Modifier.weight(1f)) { Text("Save and reload") }
            OutlinedButton({ store.base = DEFAULT_BASE; onSaved() }) { Text("Default") }
        }
    }
}
