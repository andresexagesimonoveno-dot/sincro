package com.sincro.launcher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.sincro.launcher.data.GridSize
import kotlinx.coroutines.delay

/**
 * Páginas de Inicio. Una pulsación larga sin mover abre el menú de la app;
 * si se arrastra, reordena. Acercar el icono a un borde cambia de página.
 */
@Composable
fun HomePager(
    apps: List<AppEntry>,
    grid: GridSize,
    iconSize: Dp,
    showLabels: Boolean,
    labelColor: Color,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    onTap: (AppEntry) -> Unit,
    onMenu: (AppEntry) -> Unit,
    onEmptyLongPress: () -> Unit,
    onMove: (packageName: String, targetIndex: Int) -> Unit
) {
    val capacity = grid.columns * grid.rows
    val currentApps by rememberUpdatedState(apps)
    val move by rememberUpdatedState(onMove)
    val menu by rememberUpdatedState(onMenu)
    val emptyLongPress by rememberUpdatedState(onEmptyLongPress)
    val haptics = LocalHapticFeedback.current

    var dragged by remember { mutableStateOf<AppEntry?>(null) }
    var dragPosition by remember { mutableStateOf(Offset.Zero) }
    var edge by remember { mutableIntStateOf(0) }

    LaunchedEffect(edge) {
        while (edge != 0) {
            delay(550)
            val target = (pagerState.currentPage + edge).coerceIn(0, pagerState.pageCount - 1)
            pagerState.animateScrollToPage(target)
        }
    }

    Box(
        modifier = modifier.pointerInput(grid) {
            val edgeWidth = 36.dp.toPx()
            fun indexAt(position: Offset): Int {
                val column = (position.x / (size.width.toFloat() / grid.columns)).toInt()
                    .coerceIn(0, grid.columns - 1)
                val row = (position.y / (size.height.toFloat() / grid.rows)).toInt()
                    .coerceIn(0, grid.rows - 1)
                return pagerState.currentPage * capacity + row * grid.columns + column
            }

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                val app = currentApps.getOrNull(indexAt(press.position))
                var travelled = Offset.Zero
                var moved = false
                var released = false

                try {
                    // Se consume en la fase inicial para que ni el icono ni el pager reaccionen.
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == press.id } ?: break
                        travelled += change.positionChange()
                        val up = !change.pressed
                        change.consume()
                        if (up) {
                            released = true
                            break
                        }
                        if (app != null && travelled.getDistance() > viewConfiguration.touchSlop) {
                            moved = true
                            dragged = app
                            dragPosition = change.position
                            edge = when {
                                change.position.x < edgeWidth -> -1
                                change.position.x > size.width - edgeWidth -> 1
                                else -> 0
                            }
                        }
                    }
                    if (released) {
                        when {
                            app == null -> emptyLongPress()
                            moved -> move(app.packageName, indexAt(dragPosition))
                            else -> menu(app)
                        }
                    }
                } finally {
                    dragged = null
                    edge = 0
                }
            }
        }
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val pageApps = apps.drop(page * capacity).take(capacity)
            Column(Modifier.fillMaxSize()) {
                repeat(grid.rows) { row ->
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        repeat(grid.columns) { column ->
                            val app = pageApps.getOrNull(row * grid.columns + column)
                            BoxWithConstraints(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                if (app != null) {
                                    val labelSpace = if (showLabels) 20.dp else 4.dp
                                    val fitted = minOf(iconSize, maxWidth - 6.dp, maxHeight - labelSpace)
                                        .coerceAtLeast(32.dp)
                                    val source = remember { MutableInteractionSource() }
                                    val pressed by source.collectIsPressedAsState()
                                    val scale by animateFloatAsState(if (pressed) 0.90f else 1f, label = "pulsar")
                                    Column(
                                        modifier = Modifier
                                            .graphicsLayer { scaleX = scale; scaleY = scale }
                                            .fillMaxWidth()
                                            .alpha(if (dragged?.packageName == app.packageName) 0.25f else 1f)
                                            .clickable(interactionSource = source, indication = null) { onTap(app) }
                                            .padding(top = 3.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        AppIconVisual(app = app, size = fitted)
                                        if (showLabels) {
                                            Text(
                                                text = app.label,
                                                color = labelColor,
                                                fontSize = 11.sp,
                                                style = TextStyle(
                                                    shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1f), 4f)
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        dragged?.let { app ->
            val half = with(LocalDensity.current) { (iconSize / 2).roundToPx() }
            Box(
                Modifier.offset {
                    IntOffset(dragPosition.x.toInt() - half, dragPosition.y.toInt() - half)
                }
            ) {
                AppIconVisual(app = app, size = iconSize)
            }
        }
    }
}
