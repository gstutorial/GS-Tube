package com.utube.mobile.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun YouTubePullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorTopOffset: Dp = 10.dp,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val triggerThresholdPx = with(density) { 80.dp.toPx() }
    val maxPullPx = with(density) { 128.dp.toPx() }
    val restingPx = with(density) { 58.dp.toPx() }

    val pullOffset = remember { Animatable(0f) }
    var isDraggingDown by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            pullOffset.animateTo(restingPx, spring(stiffness = 450f))
        } else if (!isDraggingDown) {
            pullOffset.animateTo(0f, spring(stiffness = 500f))
        }
    }

    val nestedConnection = remember(isRefreshing) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag && available.y < 0f && pullOffset.value > 0f && !isRefreshing) {
                    val consumed = available.y.coerceAtLeast(-pullOffset.value)
                    scope.launch { pullOffset.snapTo((pullOffset.value + consumed).coerceAtLeast(0f)) }
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.Drag && available.y > 0f && !isRefreshing) {
                    isDraggingDown = true
                    val damped = available.y * 0.48f
                    val next = (pullOffset.value + damped).coerceIn(0f, maxPullPx)
                    scope.launch { pullOffset.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!isRefreshing && isDraggingDown) {
                    isDraggingDown = false
                    if (pullOffset.value >= triggerThresholdPx) {
                        pullOffset.animateTo(restingPx, spring(stiffness = 450f))
                        onRefresh()
                    } else {
                        pullOffset.animateTo(0f, spring(stiffness = 500f))
                    }
                } else {
                    isDraggingDown = false
                }
                return Velocity.Zero
            }
        }
    }

    val progress = (pullOffset.value / triggerThresholdPx).coerceIn(0f, 1f)

    Box(modifier = modifier.nestedScroll(nestedConnection)) {
        content()

        if (isRefreshing || pullOffset.value > 2f) {
            val scale = if (isRefreshing) 1f else (0.55f + progress * 0.45f).coerceIn(0.55f, 1f)
            val alpha = if (isRefreshing) 1f else progress.coerceIn(0f, 1f)
            Surface(
                shape = CircleShape,
                tonalElevation = 6.dp,
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = indicatorTopOffset)
                    .offset { IntOffset(0, (pullOffset.value - with(density) { 44.dp.toPx() }).roundToInt()) }
                    .size(40.dp)
                    .scale(scale)
                    .alpha(alpha)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Pull to refresh",
                            tint = if (progress >= 1f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .size(22.dp)
                                .rotate(progress * 270f)
                        )
                    }
                }
            }
        }
    }
}
