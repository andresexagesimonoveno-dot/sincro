package com.sincro.launcher

import android.app.WallpaperManager
import android.content.Context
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppEntry(
    val label: String,
    val packageName: String,
    val icon: Drawable?
)

class MainActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private var refresh by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContent {
            SincroHome(
                prefs = prefs,
                refresh = refresh,
                openSettings = { startActivity(Intent(this, SettingsActivity::class.java)) }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (::prefs.isInitialized) prefs.reload()
        refresh++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        refresh++
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SincroHome(
    prefs: Prefs,
    refresh: Int,
    openSettings: () -> Unit
) {
    val context = LocalContext.current
    val packageManager = context.packageManager

    // Package queries and icon loading happen off the main thread, important on
    // devices that have a large number of installed applications.
    val apps by produceState(initialValue = emptyList<AppEntry>(), key1 = refresh) {
        value = withContext(Dispatchers.IO) {
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            packageManager.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
                .mapNotNull { resolveInfo ->
                    val packageName = resolveInfo.activityInfo?.packageName ?: return@mapNotNull null
                    if (packageName == context.packageName) return@mapNotNull null
                    AppEntry(
                        label = runCatching { resolveInfo.loadLabel(packageManager).toString() }
                            .getOrDefault(packageName),
                        packageName = packageName,
                        icon = runCatching { resolveInfo.loadIcon(packageManager) }.getOrNull()
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        }
    }

    LaunchedEffect(apps) {
        prefs.initializeLayoutIfNeeded(apps.map { it.packageName })
    }

    val appByPackage = remember(apps) { apps.associateBy { it.packageName } }
    val homeApps = prefs.homePackages.mapNotNull { appByPackage[it] }
    val dockApps = prefs.dockPackages.mapNotNull { appByPackage[it] }
    val pageCapacity = prefs.grid.columns * prefs.grid.rows
    val pageCount = maxOf(1, (homeApps.size + pageCapacity - 1) / pageCapacity)
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val coroutineScope = rememberCoroutineScope()

    var drawerOpen by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var drawerSearch by remember { mutableStateOf("") }
    var selectedApp by remember { mutableStateOf<AppEntry?>(null) }
    var showAppMenu by remember { mutableStateOf(false) }
    var showDesktopMenu by remember { mutableStateOf(false) }

    LaunchedEffect(pageCount) {
        if (pagerState.currentPage >= pageCount) {
            pagerState.scrollToPage(pageCount - 1)
        }
    }

    // Keep the HOME activity alive on Back; close the drawer first, otherwise
    // return to the first home page.
    BackHandler(enabled = true) {
        if (drawerOpen) {
            drawerOpen = false
        } else if (pagerState.currentPage > 0) {
            coroutineScope.launch { pagerState.animateScrollToPage(0) }
        }
    }

    val dark = when (prefs.theme) {
        LauncherTheme.LIGHT -> false
        LauncherTheme.DARK -> true
        LauncherTheme.SYSTEM -> isSystemInDarkTheme()
    }
    val foreground = if (dark) Color.White else Color(0xFF192238)
    val pageBackground = if (dark) Color(0xFF101522) else Color(0xFFF0F3FA)
    val wallpaper = remember(context, refresh) {
        runCatching { WallpaperManager.getInstance(context).drawable }.getOrNull()
    }

    SideEffect { configureSystemBars(context, dark) }

    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            pageBackground,
                            if (dark) Color(0xFF202A40) else Color(0xFFDCE5F5)
                        )
                    )
                )
                .pointerInput(drawerOpen) {
                    if (!drawerOpen) {
                        var dragDistance = 0f
                        detectVerticalDragGestures(
                            onVerticalDrag = { _, amount -> dragDistance += amount },
                            onDragEnd = {
                                if (dragDistance < -55f) {
                                    drawerOpen = true
                                    drawerSearch = ""
                                }
                                dragDistance = 0f
                            }
                        )
                    }
                }
        ) {
            if (wallpaper != null) {
                AndroidView(
                    factory = { viewContext ->
                        ImageView(viewContext).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            setImageDrawable(wallpaper)
                            alpha = 0.62f
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                (if (dark) Color(0xFF09101F) else Color(0xFFCFD9EB)).copy(alpha = if (wallpaper == null) 0.98f else 0.48f),
                                (if (dark) Color(0xFF101522) else Color(0xFFE8EDF6)).copy(alpha = if (wallpaper == null) 0.97f else 0.62f)
                            )
                        )
                    )
                    .combinedClickable(
                        onClick = { },
                        onLongClick = { showDesktopMenu = true }
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = BuildConfig.APP_LABEL,
                        modifier = Modifier.combinedClickable(
                            onClick = { },
                            onLongClick = { showDesktopMenu = true }
                        ),
                        color = foreground,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = openSettings) {
                        Icon(Icons.Default.Tune, contentDescription = "Ajustes", tint = foreground)
                    }
                }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Buscar aplicaciones") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (search.isNotEmpty()) {
                            IconButton(onClick = { search = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Limpiar búsqueda")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp)
                )

                Spacer(Modifier.height(10.dp))

                if (search.isNotBlank()) {
                    AppGrid(
                        apps = apps.filter { it.label.contains(search, ignoreCase = true) },
                        prefs = prefs,
                        showLabels = true,
                        labelColor = foreground,
                        modifier = Modifier.weight(1f),
                        onTap = { launchApp(context, it) },
                        onLong = { selectedApp = it; showAppMenu = true }
                    )
                } else {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.weight(1f),
                        key = { it }
                    ) { page ->
                        val pageApps = homeApps.drop(page * pageCapacity).take(pageCapacity)
                        AppGrid(
                            apps = pageApps,
                            prefs = prefs,
                            showLabels = !prefs.hideLabels,
                            labelColor = foreground,
                            modifier = Modifier.fillMaxSize(),
                            onTap = { launchApp(context, it) },
                            onLong = { selectedApp = it; showAppMenu = true }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(pageCount) { index ->
                            Box(
                                Modifier
                                    .padding(horizontal = 4.dp)
                                    .size(if (index == pagerState.currentPage) 7.dp else 6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        foreground.copy(
                                            alpha = if (index == pagerState.currentPage) 0.95f else 0.38f
                                        )
                                    )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .background(Color.White.copy(alpha = if (prefs.dockBlur) 0.24f else 0.12f))
                            .padding(horizontal = 9.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(4) { slot ->
                            val app = dockApps.getOrNull(slot)
                            if (app != null) {
                                AppShortcut(
                                    app = app,
                                    size = prefs.iconSize.dp.dp,
                                    onTap = { launchApp(context, app) },
                                    onLong = { selectedApp = app; showAppMenu = true }
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(prefs.iconSize.dp.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(Color.White.copy(alpha = 0.13f))
                                        .clickable {
                                            drawerOpen = true
                                            drawerSearch = ""
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("+", color = foreground.copy(alpha = 0.8f), fontSize = 26.sp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }

            AnimatedVisibility(
                visible = drawerOpen,
                modifier = Modifier.fillMaxSize(),
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(pageBackground)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Biblioteca", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = foreground)
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = openSettings) {
                            Icon(Icons.Default.Tune, contentDescription = "Ajustes", tint = foreground)
                        }
                        IconButton(onClick = { drawerOpen = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = foreground)
                        }
                    }
                    OutlinedTextField(
                        value = drawerSearch,
                        onValueChange = { drawerSearch = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Buscar en todas las aplicaciones") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true
                    )
                    Spacer(Modifier.height(12.dp))
                    AppGrid(
                        apps = apps.filter { it.label.contains(drawerSearch, ignoreCase = true) },
                        prefs = prefs,
                        showLabels = true,
                        labelColor = foreground,
                        modifier = Modifier.weight(1f),
                        onTap = {
                            drawerOpen = false
                            launchApp(context, it)
                        },
                        onLong = { selectedApp = it; showAppMenu = true }
                    )
                }
            }

            if (showAppMenu && selectedApp != null) {
                val app = selectedApp!!
                val isOnHome = app.packageName in prefs.homePackages
                val isInDock = app.packageName in prefs.dockPackages
                AlertDialog(
                    onDismissRequest = { showAppMenu = false },
                    title = { Text(app.label) },
                    text = {
                        Column {
                            TextButton(onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:${app.packageName}")
                                        )
                                    )
                                }
                                showAppMenu = false
                            }) { Text("Información de la aplicación") }

                            TextButton(onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
                                    )
                                }
                                showAppMenu = false
                            }) { Text("Desinstalar") }

                            TextButton(onClick = {
                                if (isOnHome) prefs.removeHomePackage(app.packageName)
                                else prefs.addHomePackage(app.packageName)
                                showAppMenu = false
                            }) {
                                Text(if (isOnHome) "Quitar de la pantalla de inicio" else "Añadir a la pantalla de inicio")
                            }

                            TextButton(
                                enabled = isInDock || prefs.dockPackages.size < 4,
                                onClick = {
                                    if (isInDock) prefs.removeDockPackage(app.packageName)
                                    else prefs.addDockPackage(app.packageName)
                                    showAppMenu = false
                                }
                            ) {
                                Text(
                                    when {
                                        isInDock -> "Quitar del dock"
                                        prefs.dockPackages.size >= 4 -> "Dock completo (4 accesos)"
                                        else -> "Añadir al dock"
                                    }
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showAppMenu = false }) { Text("Cerrar") }
                    }
                )
            }

            if (showDesktopMenu) {
                AlertDialog(
                    onDismissRequest = { showDesktopMenu = false },
                    title = { Text("Escritorio") },
                    text = {
                        Column {
                            TextButton(onClick = {
                                showDesktopMenu = false
                                openSettings()
                            }) { Text("Personalizar") }
                            TextButton(onClick = {
                                showDesktopMenu = false
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
                                }
                            }) { Text("Cambiar fondo de pantalla") }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showDesktopMenu = false }) { Text("Cerrar") }
                    }
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AppGrid(
    apps: List<AppEntry>,
    prefs: Prefs,
    showLabels: Boolean,
    labelColor: Color,
    modifier: Modifier = Modifier,
    onTap: (AppEntry) -> Unit,
    onLong: (AppEntry) -> Unit
) {
    BoxWithConstraints(modifier = modifier) {
        val rowCount = prefs.grid.rows
        val rowGap = 11.dp
        val verticalInsets = 14.dp
        val cellHeight = (
            (maxHeight - verticalInsets - rowGap * (rowCount - 1)) / rowCount
        ).coerceAtLeast(64.dp)
        val labelSpace = if (showLabels) 18.dp else 0.dp
        val adaptiveIconSize = minOf(
            prefs.iconSize.dp.dp,
            (cellHeight - labelSpace).coerceAtLeast(36.dp)
        )
        val minimumGridHeight = 64.dp * rowCount + rowGap * (rowCount - 1) + verticalInsets
        val gridNeedsScroll = maxHeight < minimumGridHeight

        LazyVerticalGrid(
            columns = GridCells.Fixed(prefs.grid.columns),
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = gridNeedsScroll || apps.size > prefs.grid.columns * prefs.grid.rows,
            contentPadding = PaddingValues(top = 7.dp, bottom = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(rowGap)
        ) {
            items(apps, key = { it.packageName }) { app ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(cellHeight)
                        .combinedClickable(
                            onClick = { onTap(app) },
                            onLongClick = { onLong(app) }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Top
                ) {
                    AppIconVisual(app = app, size = adaptiveIconSize)
                    if (showLabels) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = app.label,
                            color = labelColor,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AppShortcut(
    app: AppEntry,
    size: Dp,
    onTap: () -> Unit,
    onLong: () -> Unit
) {
    Box(
        modifier = Modifier.combinedClickable(onClick = onTap, onLongClick = onLong),
        contentAlignment = Alignment.Center
    ) {
        AppIconVisual(app = app, size = size)
    }
}

@Composable
private fun AppIconVisual(app: AppEntry, size: Dp) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .size(size)
            .shadow(7.dp, shape)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF7186B8), Color(0xFF293B63))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (app.icon != null) {
            AndroidView(
                factory = { viewContext ->
                    ImageView(viewContext).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setImageDrawable(app.icon?.constantState?.newDrawable()?.mutate() ?: app.icon)
                    }
                },
                update = { imageView ->
                    imageView.setImageDrawable(app.icon?.constantState?.newDrawable()?.mutate() ?: app.icon)
                },
                modifier = Modifier.fillMaxSize().padding(2.dp).clip(shape)
            )
        } else {
            Text(
                text = app.label.take(1).uppercase(),
                color = Color.White,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun launchApp(context: Context, app: AppEntry) {
    runCatching {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
            ?: return
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
    }
}
