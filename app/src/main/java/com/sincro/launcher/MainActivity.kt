package com.sincro.launcher

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import com.sincro.launcher.data.*

data class AppEntry(val label: String, val packageName: String, val icon: Drawable?)

class MainActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private var refresh by mutableIntStateOf(0)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContent { SincroHome(prefs, refresh) { startActivity(Intent(this, SettingsActivity::class.java)) } }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        refresh++
    }
}

@Composable
private fun SincroHome(prefs: Prefs, refresh: Int, openSettings: () -> Unit) {
    val context = LocalContext.current
    val pm = context.packageManager
    val apps = remember(refresh) {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(query, PackageManager.MATCH_ALL).mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) null else AppEntry(
                info.loadLabel(pm)?.toString() ?: pkg, pkg, runCatching { info.loadIcon(pm) }.getOrNull()
            )
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }
    var drawer by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var drawerQuery by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<AppEntry?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    val pageCapacity = prefs.grid.columns * prefs.grid.rows
    val pages = maxOf(1, (apps.size + pageCapacity - 1) / pageCapacity)
    val dark = prefs.theme != LauncherTheme.LIGHT
    val foreground = if (dark) Color.White else Color(0xFF1C2435)
    val background = if (dark) Color(0xFF10131B) else Color(0xFFF1F3F8)

    BackHandler(enabled = drawer || page != 0) {
        if (drawer) drawer = false else page = 0
    }

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(background, if (dark) Color(0xFF202A40) else Color(0xFFDDE5F5))))
            .pointerInput(drawer, page, pages) {
                var delta = 0f
                detectHorizontalDragGestures(onHorizontalDrag = { _, amount -> delta += amount },
                    onDragEnd = {
                        if (!drawer) page = (page + if (delta < -45) 1 else if (delta > 45) -1 else 0).coerceIn(0, pages - 1)
                        delta = 0f
                    })
            }
            .pointerInput(drawer) {
                var delta = 0f
                detectVerticalDragGestures(onVerticalDrag = { _, amount -> delta += amount },
                    onDragEnd = { if (delta < -55) drawer = true; if (delta > 55) drawer = false; delta = 0f })
            }
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Sincro", color = foreground, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = openSettings) { Icon(Icons.Default.Tune, null, tint = foreground) }
            }
            OutlinedTextField(
                value = search, onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                placeholder = { Text("Buscar apps") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true, shape = RoundedCornerShape(18.dp)
            )
            Spacer(Modifier.height(18.dp))
            if (search.isNotBlank()) {
                AppGrid(apps.filter { it.label.contains(search, true) }, prefs, dark,
                    onTap = { launchApp(context, it) }, onLong = { selected = it; showMenu = true })
            } else {
                val currentApps = apps.drop(page * pageCapacity).take(pageCapacity)
                AppGrid(currentApps, prefs, dark, onTap = { launchApp(context, it) },
                    onLong = { selected = it; showMenu = true })
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.Center) {
                    repeat(pages) { index ->
                        Box(Modifier.padding(4.dp).size(if (index == page) 7.dp else 6.dp)
                            .clip(CircleShape).background(foreground.copy(if (index == page) .95f else .35f)))
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                    .background(Color.White.copy(if (prefs.dockBlur) .19f else .10f)).padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    apps.take(4).forEach { app ->
                        AppIcon(app, prefs.iconSize.dp, { launchApp(context, app) },
                            { selected = app; showMenu = true })
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        if (drawer) {
            Column(Modifier.fillMaxSize().background(background).statusBarsPadding().navigationBarsPadding().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Biblioteca", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = foreground)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = openSettings) { Icon(Icons.Default.Tune, null, tint = foreground) }
                    IconButton(onClick = { drawer = false }) { Icon(Icons.Default.Close, null, tint = foreground) }
                }
                OutlinedTextField(drawerQuery, { drawerQuery = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text("Buscar en todas las apps") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true)
                Spacer(Modifier.height(12.dp))
                AppGrid(apps.filter { it.label.contains(drawerQuery, true) }, prefs, dark,
                    onTap = { launchApp(context, it) }, onLong = { selected = it; showMenu = true })
            }
        }
        if (showMenu && selected != null) {
            val app = selected!!
            AlertDialog(onDismissRequest = { showMenu = false }, title = { Text(app.label) },
                text = { Column {
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))) }
                        showMenu = false
                    }) { Text("Información de la app") }
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))) }
                        showMenu = false
                    }) { Text("Desinstalar") }
                    TextButton(onClick = { showMenu = false }) { Text("Quitar del escritorio") }
                } }, confirmButton = { TextButton(onClick = { showMenu = false }) { Text("Cerrar") } })
        }
    }
}

@Composable
private fun AppGrid(apps: List<AppEntry>, prefs: Prefs, dark: Boolean,
                    onTap: (AppEntry) -> Unit, onLong: (AppEntry) -> Unit) {
    LazyVerticalGrid(columns = GridCells.Fixed(prefs.grid.columns), modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        items(apps, key = { it.packageName }) { app ->
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.combinedClickable(onClick = { onTap(app) }, onLongClick = { onLong(app) }).padding(vertical = 2.dp)) {
                AppIcon(app, prefs.iconSize.dp, { onTap(app) }, { onLong(app) })
                if (!prefs.hideLabels) Text(app.label, color = if (dark) Color.White else Color.Black,
                    fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AppIcon(app: AppEntry, size: Dp, onTap: () -> Unit, onLong: () -> Unit) {
    val shape = RoundedCornerShape(26)
    Box(Modifier.size(size).shadow(8.dp, shape).clip(shape)
        .background(Brush.linearGradient(listOf(Color(0xFF7186B8), Color(0xFF293B63))))
        .combinedClickable(onClick = onTap, onLongClick = onLong), contentAlignment = Alignment.Center) {
        if (app.icon != null) {
            AndroidView(factory = { ImageView(it).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(app.icon)
            } }, modifier = Modifier.fillMaxSize().padding(2.dp).clip(shape))
        } else Text(app.label.take(1).uppercase(), color = Color.White,
            fontSize = (size.value * .42f).sp, fontWeight = FontWeight.Bold)
    }
}

private fun launchApp(context: android.content.Context, app: AppEntry) {
    runCatching {
        context.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(it)
        }
    }
}
