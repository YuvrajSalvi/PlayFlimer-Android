package com.playflimer.app

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Video(val id: Long, val name: String, val uri: Uri, val duration: Long)

private val permissions = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT == 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun allowed(c: Context) = permissions.any { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

private fun query(c: Context): List<Video> {
    val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    val columns = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION)
    val out = mutableListOf<Video>()
    c.contentResolver.query(base, columns, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use {
        while (it.moveToNext()) {
            val id = it.getLong(0)
            out += Video(id, it.getString(1) ?: "Video", ContentUris.withAppendedId(base, id), it.getLong(2))
        }
    }
    return out
}

private fun time(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable
fun LocalVideos(onPlay: (Source) -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(allowed(context)) }
    var videos by remember { mutableStateOf<List<Video>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = allowed(context); refresh++
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPlay(Source(uri.toString(), "Video", "local_$uri", emptyList()))
    }
    LifecycleResumeEffect(Unit) {
        granted = allowed(context); refresh++
        onPauseOrDispose { }
    }
    LaunchedEffect(granted, refresh) {
        if (granted) videos = withContext(Dispatchers.IO) { runCatching { query(context) }.getOrDefault(emptyList()) }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ pick.launch(arrayOf("video/*")) }) { Text("Open file") }
            if (!granted || Build.VERSION.SDK_INT >= 34) OutlinedButton({ ask.launch(permissions) }) {
                Text(if (granted) "Manage access" else "Allow videos")
            }
        }
        val list = videos
        if (!granted) Column(Modifier.padding(16.dp)) {
            Text("Allow access to see the videos on your phone.")
            TextButton({ context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null))) }) { Text("Permission blocked? Open app settings") }
        }
        else if (list == null) Loading()
        else if (list.isEmpty()) Message("No videos found.")
        else LazyColumn {
            items(list, key = { it.id }) { v ->
                ListItem(
                    headlineContent = { Text(v.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(time(v.duration)) },
                    leadingContent = {
                        AsyncImage(ImageRequest.Builder(context).data(v.uri)
                            .decoderFactory(VideoFrameDecoder.Factory()).build(), null,
                            Modifier.size(112.dp, 64.dp), contentScale = ContentScale.Crop)
                    },
                    modifier = Modifier.clickable { onPlay(Source(v.uri.toString(), v.name, "local_${v.id}", emptyList())) })
            }
        }
    }
}
