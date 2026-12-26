package com.playflimer.app

import android.app.Activity
import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.json.JSONObject

data class Source(val url: String, val label: String, val key: String, val subs: List<Pair<String, String>>)

@Composable
fun Detail(store: Store, title: Title, saved: Boolean, onSave: () -> Unit) {
    var info by remember { mutableStateOf(JSONObject()) }
    var seasons by remember { mutableStateOf<List<JSONObject>?>(null) }
    var season by remember { mutableIntStateOf(0) }
    var sources by remember { mutableStateOf(emptyList<Source>()) }
    var playing by remember { mutableStateOf<Source?>(null) }
    var status by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val id = Uri.encode(title.id)
    LaunchedEffect(id) {
        runCatching { info = store.get("/detail/$id") }
        seasons = runCatching { store.get("/episodes/$id").optJSONArray("seasons").objects() }.getOrDefault(emptyList())
        season = seasons?.firstOrNull()?.optInt("season") ?: 0
    }
    fun load(se: Int, ep: Int) = scope.launch {
        status = "Finding streams…"; sources = emptyList()
        runCatching {
            val streams = store.get("/api/stream/$id?se=$se&ep=$ep").optJSONArray("streams").objects()
            val subs = runCatching { store.get("/api/stream/$id/captions?se=$se&ep=$ep").optJSONArray("captions").objects() }
                .getOrDefault(emptyList())
                .map { it.text("language", "lang_name") to store.absolute(it.text("url")) }
            sources = streams.map { Source(store.absolute(it.text("url")),
                listOf(it.text("quality"), it.text("format")).joinToString(" "), "${title.id}_${se}_$ep", subs) }
            status = if (sources.isEmpty()) "No streams available." else "Choose quality"
        }.onFailure { status = it.message ?: "Could not load streams" }
    }
    playing?.let { source ->
        Player(store, source) { playing = null }
        return
    }
    LazyColumn(Modifier.fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { AsyncImage(title.cover, title.name, Modifier.fillMaxWidth().height(360.dp), contentScale = ContentScale.Fit) }
        item { Text(title.name, style = MaterialTheme.typography.headlineMedium) }
        item { Text(listOf(title.year, info.text("genre"), title.rating).filter { it.isNotBlank() }.joinToString(" · "), color = Color.Gray) }
        item { Text(info.text("description"), color = Color.LightGray) }
        item {
            OutlinedButton(onSave) {
                Icon(if (saved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null)
                Text(if (saved) "  In My List" else "  Add to My List")
            }
        }
        val all = seasons
        if (all == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        else if (all.isEmpty()) item { Button({ load(0, 0) }, Modifier.fillMaxWidth()) { Text("Watch") } }
        else {
            item { LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(all) { s -> val n = s.optInt("season")
                    FilterChip(n == season, { season = n; sources = emptyList(); status = "" }, { Text("Season $n") }) }
            } }
            val count = all.firstOrNull { it.optInt("season") == season }?.optInt("episode_count") ?: 0
            item { LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(count) { i -> FilledTonalButton({ load(season, i + 1) }) { Text("E${i + 1}") } }
            } }
        }
        item { Text(status) }
        items(sources) { s ->
            Button({
                store.save("recent", (listOf(title) + store.list("recent").filter { it.id != title.id }).take(12))
                playing = s
            }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.PlayArrow, null); Text(s.label) }
        }
    }
}

@Composable
fun Player(store: Store, source: Source, onClose: () -> Unit) {
    val context = LocalContext.current
    val player = remember(source) {
        val subs = source.subs.map { (lang, url) ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(url)).setLanguage(lang).setLabel(lang)
                .setMimeType(if (url.substringBefore('?').endsWith(".srt")) MimeTypes.APPLICATION_SUBRIP else MimeTypes.TEXT_VTT)
                .build()
        }
        ExoPlayer.Builder(context).setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).build().apply {
            setMediaItem(MediaItem.Builder().setUri(source.url).setSubtitleConfigurations(subs).build(),
                store.position(source.key))
            prepare()
            play()
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(player) {
        val activity = context as Activity
        val bars = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
        activity.requestedOrientation = if (source.key.startsWith("local_")) ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) player.pause() }
        owner.lifecycle.addObserver(observer)
        onDispose {
            val done = player.duration > 0 && player.currentPosition > player.duration * 0.95
            store.setPosition(source.key, if (done) 0 else player.currentPosition)
            owner.lifecycle.removeObserver(observer)
            player.release()
            bars.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    BackHandler(onBack = onClose)
    AndroidView({ PlayerView(it).apply { this.player = player; keepScreenOn = true; setShowSubtitleButton(true) } },
        Modifier.fillMaxSize())
}
