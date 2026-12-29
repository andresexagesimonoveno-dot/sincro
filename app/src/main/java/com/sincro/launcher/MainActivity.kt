package com.sincro.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.sincro.launcher.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private var homeRequests by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContent {
            SincroHome(
                prefs = prefs,
                homeRequests = homeRequests,
                openSettings = { startActivity(Intent(this, SettingsActivity::class.java)) }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (::prefs.isInitialized) prefs.reload()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homeRequests++
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SincroHome(
    prefs: Prefs,
    homeRequests: Int,
    openSettings: () -> Unit
) {
    val context = LocalContext.current

    // Package queries and icon loading happen off the main thread, important on
    // devices that have a large number of installed applications.
    val apps by produceState(initialValue = AppRepository.cached, key1 = AppRepository.version) {
        value = withContext(Dispatchers.IO) {
            runCatching { AppRepository.load(context) }.getOrDefault(value)
        }
    }

    LaunchedEffect(apps) {
        prefs.initializeLayoutIfNeeded(apps.map { it.packageName }) { name ->
            runCatching { context.packageManager.getApplicationInfo(name, 0) }.isSuccess
        }
    }

    val appByPackage = remember(apps) { apps.associateBy { it.packageName } }
    val homeApps = prefs.homePackages.mapNotNull { appByPackage[it] }
    val dockApps = prefs.dockPackages.mapNotNull { appByPackage[it] }
    val pageCapacity = prefs.grid.columns * prefs.grid.rows
    val pageCount = maxOf(1, (homeApps.size + pageCapacity - 1) / pageCapacity)
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val coroutineScope = rememberCoroutineScope()

    var drawerOpen by remember { mutableStateOf(false) }
    var focusSearch by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    var drawerSearch by remember { mutableStateOf("") }
    var selectedApp by remember { mutableStateOf<AppEntry?>(null) }
    var showAppMenu by remember { mutableStateOf(false) }
    var showDesktopMenu by remember { mutableStateOf(false) }

    LaunchedEffect(pageCount) {
        if (pagerState.currentPage >= pageCount) {
            pagerState.scrollToPage(pageCount - 1)
        }
    }

    // El botÃ³n Inicio siempre vuelve a un escritorio limpio.
    LaunchedEffect(homeRequests) {
        if (homeRequests > 0) {
            drawerOpen = false
            showAppMenu = false
            showDesktopMenu = false
            pagerState.animateScrollToPage(0)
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
    val onWallpaper = Color.White
    val pageBackground = if (dark) Color(0xFF101522) else Color(0xFFF0F3FA)
    SideEffect { configureSystemBars(context, dark || !drawerOpen) }

    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // El wallpaper del sistema se ve a travÃ©s de la ventana; solo se aÃ±ade un velo.
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = if (dark) 0.30f else 0.08f),
                            Color.Black.copy(alpha = if (dark) 0.45f else 0.22f)
                        )
                    )
                )
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = { showDesktopMenu = true })
                }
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp)
            ) {
                Spacer(Modifier.height(18.dp))

                    HomePager(
                        apps = homeApps,
                        grid = prefs.grid,
                        iconSize = prefs.iconSize.dp.dp,
                        showLabels = !prefs.hideLabels,
                        labelColor = onWallpaper,
                        pagerState = pagerState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        onTap = { launchApp(context, it) },
                        onMenu = { selectedApp = it; showAppMenu = true },
                        onEmptyLongPress = { showDesktopMenu = true },
                        onMove = { packageName, index ->
                            prefs.updateHomePackages(prefs.homePackages.moved(
                                packageName,
                                homeApps.getOrNull(index)?.let { prefs.homePackages.indexOf(it.packageName) }
                                    ?: prefs.homePackages.size
                            ))
                        }
                    )

                    // PÃ­ldora central: puntos de pÃ¡gina y acceso a la bÃºsqueda.
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 12.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.20f))
                            .clickable(onClickLabel = "Buscar aplicaciones") {
                                drawerSearch = ""
                                focusSearch = true
                                drawerOpen = true
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (pageCount == 1) {
                            Icon(Icons.Default.Search, contentDescription = null, tint = onWallpaper, modifier = Modifier.size(14.dp))
                            Text(" Buscar", color = onWallpaper, fontSize = 12.sp)
                        } else repeat(pageCount) { index ->
                            Box(
                                Modifier
                                    .padding(horizontal = 4.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(onWallpaper.copy(alpha = if (index == pagerState.currentPage) 1f else 0.40f))
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .background(Color.White.copy(alpha = if (prefs.dockBlur) 0.24f else 0.12f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(28.dp))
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
                                        .clip(SquircleShape)
                                        .background(Color.White.copy(alpha = 0.13f))
                                        .clickable(onClickLabel = "AÃ±adir aplicaciÃ³n al dock") {
                                            drawerOpen = true
                                            drawerSearch = ""
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("+", modifier = Modifier.semantics { contentDescription = "Espacio libre del dock" }, color = onWallpaper, fontSize = 26.sp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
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
                        .background(pageBackground.copy(alpha = 0.93f))
                        .pointerInput(Unit) { detectTapGestures { } }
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
                        modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                        shape = CircleShape,
                        placeholder = { Text("Buscar en todas las aplicaciones") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true
                    )
                    LaunchedEffect(focusSearch) {
                        if (focusSearch) {
                            searchFocus.requestFocus()
                            focusSearch = false
                        }
                    }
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
                ActionSheet(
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
                            }) { Text("InformaciÃ³n de la aplicaciÃ³n") }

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
                                Text(if (isOnHome) "Quitar de la pantalla de inicio" else "AÃ±adir a la pantalla de inicio")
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
                                        else -> "AÃ±adir al dock"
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
                ActionSheet(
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
                            TextButton(onClick = {
                                showDesktopMenu = false
                                context.startActivity(Intent(context, com.nexo.agent.AgentSettingsActivity::class.java))
                            }) { Text("Agente") }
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

/** Hoja inferior para los menÃºs contextuales. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionSheet(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismissRequest) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge) { title() }
            Spacer(Modifier.height(8.dp))
            text()
            confirmButton()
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
internal fun AppIconVisual(app: AppEntry, size: Dp) {
    val context = LocalContext.current.applicationContext
    // null = cargando; Pair(null) = la app no tiene icono utilizable.
    val loaded by key(app.iconKey) {
        produceState<Pair<ImageBitmap?, Boolean>?>(initialValue = IconCache.peek(app)?.let { Pair<ImageBitmap?, Boolean>(it, true) }) {
            if (value == null) {
                value = withContext(Dispatchers.IO) { Pair(IconCache.load(context, app), true) }
            }
        }
    }
    val icon = loaded?.first
    Box(
        modifier = Modifier
            .size(size)
            .shadow(7.dp, SquircleShape)
            .clip(SquircleShape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF7186B8), Color(0xFF293B63))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = app.label,
                modifier = Modifier.fillMaxSize()
            )
        } else if (loaded != null) {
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

