package dev.bikram.remember.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.feedback.SwipeThresholdHaptic
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val SwipeRailCornerOverdraw = 32.dp
private const val REVEAL_VISIBILITY_THRESHOLD_PX = 4f
private const val FALLBACK_DRAG_CLAMP_PX = 10_000f

private class MutableFloatHolder(
    var value: Float = 0f,
)

private class MutableJobHolder(
    var value: Job? = null,
)

/**
 * Horizontal swipe with an explicit commit threshold (fraction of card width).
 *
 * Uses a plain [Box] + [BoxScope.matchParentSize] instead of `BoxWithConstraints` /
 * `SubcomposeLayout` so LazyColumn prefetching and LookaheadScope passes stay fast while
 * scrolling, and mounts the background and haptic observer only while horizontally displaced.
 */
@Composable
fun DeliberateSwipeRevealCard(
    commitThresholdFraction: Float,
    cardShape: Shape,
    onSwipeStartToEnd: () -> Unit,
    onSwipeEndToStart: () -> Unit,
    backgroundContent: @Composable BoxScope.(draggingFromStart: Boolean, revealProgress: Float) -> Unit,
    modifier: Modifier = Modifier,
    allowSwipeStartToEnd: Boolean = true,
    allowSwipeEndToStart: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var offsetX by remember { mutableFloatStateOf(0f) }
    val laidOutWidthHolder = remember { MutableFloatHolder() }
    val settleJobHolder = remember { MutableJobHolder() }
    val swipeSettleSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<Float>())

    // The gesture detector below lives inside a `pointerInput` whose keys are the allow-flags and
    // threshold fraction - deliberately NOT these callbacks, since re-keying on a new lambda
    // every recomposition would cancel an in-flight drag. Reading through snapshots keeps the
    // handler installed AND current.
    val currentOnSwipeStartToEnd by rememberUpdatedState(onSwipeStartToEnd)
    val currentOnSwipeEndToStart by rememberUpdatedState(onSwipeEndToStart)
    val currentSwipeSettleSpec by rememberUpdatedState(swipeSettleSpec)

    val hasHorizontalOffset by remember { derivedStateOf { offsetX != 0f } }
    val revealDirection by remember {
        derivedStateOf {
            when {
                offsetX > REVEAL_VISIBILITY_THRESHOLD_PX -> 1
                offsetX < -REVEAL_VISIBILITY_THRESHOLD_PX -> -1
                else -> 0
            }
        }
    }

    if (hasHorizontalOffset) {
        SwipeThresholdHaptic {
            val widthPx = laidOutWidthHolder.value
            val thresholdPx = if (widthPx > 0f) widthPx * commitThresholdFraction else Float.POSITIVE_INFINITY
            thresholdPx.isFinite() &&
                thresholdPx > 0f &&
                (
                    (allowSwipeStartToEnd && offsetX >= thresholdPx) ||
                        (allowSwipeEndToStart && offsetX <= -thresholdPx)
                )
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(cardShape)
                .onSizeChanged { measuredSize ->
                    laidOutWidthHolder.value = measuredSize.width.toFloat()
                },
    ) {
        if (revealDirection != 0) {
            DeliberateSwipeBackground(
                draggingFromStart = revealDirection > 0,
                offsetXProvider = { offsetX },
                thresholdPxProvider = {
                    val widthPx = laidOutWidthHolder.value
                    if (widthPx > 0f) widthPx * commitThresholdFraction else Float.POSITIVE_INFINITY
                },
                backgroundContent = backgroundContent,
                modifier = Modifier.matchParentSize(),
            )
        }

        val dragModifier =
            if (allowSwipeStartToEnd || allowSwipeEndToStart) {
                Modifier.pointerInput(
                    commitThresholdFraction,
                    allowSwipeStartToEnd,
                    allowSwipeEndToStart,
                ) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            settleJobHolder.value?.cancel()
                            settleJobHolder.value = null
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            val widthPx =
                                size.width.toFloat().takeIf { it > 0f } ?: laidOutWidthHolder.value
                            val dragClampPx = if (widthPx > 0f) widthPx else FALLBACK_DRAG_CLAMP_PX
                            val minOffset = if (allowSwipeEndToStart) -dragClampPx else 0f
                            val maxOffset = if (allowSwipeStartToEnd) dragClampPx else 0f
                            offsetX = (offsetX + dragAmount).coerceIn(minOffset, maxOffset)
                        },
                        onDragEnd = {
                            val widthPx =
                                size.width.toFloat().takeIf { it > 0f } ?: laidOutWidthHolder.value
                            val thresholdPx =
                                if (widthPx > 0f) widthPx * commitThresholdFraction else Float.POSITIVE_INFINITY
                            settleJobHolder.value?.cancel()
                            settleJobHolder.value =
                                scope.launch {
                                    when {
                                        allowSwipeStartToEnd && offsetX >= thresholdPx -> {
                                            currentOnSwipeStartToEnd()
                                            offsetX = 0f
                                        }
                                        allowSwipeEndToStart && offsetX <= -thresholdPx -> {
                                            currentOnSwipeEndToStart()
                                            offsetX = 0f
                                        }
                                        else -> {
                                            val start = offsetX
                                            val anim = Animatable(start)
                                            anim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = currentSwipeSettleSpec,
                                            ) {
                                                offsetX = value
                                            }
                                        }
                                    }
                                }
                        },
                        onDragCancel = {
                            settleJobHolder.value?.cancel()
                            settleJobHolder.value =
                                scope.launch {
                                    val start = offsetX
                                    val anim = Animatable(start)
                                    anim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = currentSwipeSettleSpec,
                                    ) {
                                        offsetX = value
                                    }
                                }
                        },
                    )
                }
            } else {
                Modifier
            }

        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(offsetX.roundToInt(), 0) }
                    .then(dragModifier),
        ) {
            content()
        }
    }
}

@Composable
private fun DeliberateSwipeBackground(
    draggingFromStart: Boolean,
    offsetXProvider: () -> Float,
    thresholdPxProvider: () -> Float,
    backgroundContent: @Composable BoxScope.(draggingFromStart: Boolean, revealProgress: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val thresholdPx = thresholdPxProvider()
    val revealProgress =
        if (thresholdPx.isFinite() && thresholdPx > 0f) {
            (abs(offsetXProvider()) / thresholdPx).coerceIn(0f, 1f)
        } else {
            0f
        }
    Box(modifier = modifier) {
        backgroundContent(draggingFromStart, revealProgress)
    }
}

@Immutable
data class SwipeRevealTile(
    val key: String,
    @param:androidx.annotation.StringRes val labelRes: Int,
    val symbolName: String,
    val backgroundColor: Color,
    val contentColor: Color,
    val filled: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Horizontal swipe that opens a capped action rail. Releasing the card never executes an
 * action; users tap one of the revealed tiles.
 */
@Composable
fun MultiActionSwipeRevealCard(
    startActions: List<SwipeRevealTile>,
    endActions: List<SwipeRevealTile>,
    cardShape: Shape,
    modifier: Modifier = Modifier,
    maxRevealWidth: Dp = 240.dp,
    revealKey: Any? = null,
    activeRevealKey: Any? = null,
    onRevealStarted: (() -> Unit)? = null,
    onRevealClosed: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var offsetX by remember { mutableFloatStateOf(0f) }
    val laidOutWidthHolder = remember { MutableFloatHolder() }
    val settleJobHolder = remember { MutableJobHolder() }
    val swipeSettleSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<Float>())
    val currentOnRevealStarted by rememberUpdatedState(onRevealStarted)
    val currentOnRevealClosed by rememberUpdatedState(onRevealClosed)
    val currentSwipeSettleSpec by rememberUpdatedState(swipeSettleSpec)
    val maxRevealWidthPx = with(LocalDensity.current) { maxRevealWidth.toPx() }
    val hasStartActions = startActions.isNotEmpty()
    val hasEndActions = endActions.isNotEmpty()
    val openThresholdPx = (maxRevealWidthPx * 0.22f).coerceAtLeast(36f)

    val hasHorizontalOffset by remember { derivedStateOf { offsetX != 0f } }
    val revealDirection by remember {
        derivedStateOf {
            when {
                offsetX > REVEAL_VISIBILITY_THRESHOLD_PX && hasStartActions -> 1
                offsetX < -REVEAL_VISIBILITY_THRESHOLD_PX && hasEndActions -> -1
                else -> 0
            }
        }
    }

    if (hasHorizontalOffset) {
        SwipeThresholdHaptic {
            val widthPx = laidOutWidthHolder.value
            val effectiveWidthPx = if (widthPx > 0f) widthPx else maxRevealWidthPx
            val startRevealPx = if (hasStartActions) maxRevealWidthPx.coerceAtMost(effectiveWidthPx) else 0f
            val endRevealPx = if (hasEndActions) maxRevealWidthPx.coerceAtMost(effectiveWidthPx) else 0f
            (startRevealPx > 0f && offsetX >= openThresholdPx) ||
                (endRevealPx > 0f && offsetX <= -openThresholdPx)
        }

        LaunchedEffect(activeRevealKey, revealKey) {
            if (activeRevealKey != revealKey && offsetX != 0f) {
                settleJobHolder.value?.cancel()
                val anim = Animatable(offsetX)
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = currentSwipeSettleSpec,
                ) {
                    offsetX = value
                }
            }
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(cardShape)
                .onSizeChanged { measuredSize ->
                    laidOutWidthHolder.value = measuredSize.width.toFloat()
                },
    ) {
        if (revealDirection != 0) {
            MultiActionSwipeBackground(
                alignToStart = revealDirection > 0,
                actions = if (revealDirection > 0) startActions else endActions,
                maxRevealWidth = maxRevealWidth,
                maxRevealWidthPx = maxRevealWidthPx,
                offsetXProvider = { offsetX },
                onActionClick = {
                    settleJobHolder.value?.cancel()
                    settleJobHolder.value = null
                    offsetX = 0f
                    currentOnRevealClosed?.invoke()
                },
                modifier = Modifier.matchParentSize(),
            )
        }

        val dragModifier =
            if (hasStartActions || hasEndActions) {
                Modifier.pointerInput(hasStartActions, hasEndActions, maxRevealWidthPx, openThresholdPx) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            settleJobHolder.value?.cancel()
                            settleJobHolder.value = null
                            currentOnRevealStarted?.invoke()
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            val widthPx =
                                size.width.toFloat().takeIf { it > 0f } ?: laidOutWidthHolder.value
                            val effectiveWidthPx = if (widthPx > 0f) widthPx else maxRevealWidthPx
                            val startRevealPx =
                                if (hasStartActions) maxRevealWidthPx.coerceAtMost(effectiveWidthPx) else 0f
                            val endRevealPx =
                                if (hasEndActions) maxRevealWidthPx.coerceAtMost(effectiveWidthPx) else 0f
                            offsetX = (offsetX + dragAmount).coerceIn(-endRevealPx, startRevealPx)
                        },
                        onDragEnd = {
                            val widthPx =
                                size.width.toFloat().takeIf { it > 0f } ?: laidOutWidthHolder.value
                            val effectiveWidthPx = if (widthPx > 0f) widthPx else maxRevealWidthPx
                            val startRevealPx =
                                if (hasStartActions) maxRevealWidthPx.coerceAtMost(effectiveWidthPx) else 0f
                            val endRevealPx =
                                if (hasEndActions) maxRevealWidthPx.coerceAtMost(effectiveWidthPx) else 0f
                            settleJobHolder.value?.cancel()
                            settleJobHolder.value =
                                scope.launch {
                                    val target =
                                        when {
                                            offsetX >= openThresholdPx && startRevealPx > 0f -> startRevealPx
                                            offsetX <= -openThresholdPx && endRevealPx > 0f -> -endRevealPx
                                            else -> 0f
                                        }
                                    if (target == 0f) {
                                        currentOnRevealClosed?.invoke()
                                    } else {
                                        currentOnRevealStarted?.invoke()
                                    }
                                    val anim = Animatable(offsetX)
                                    anim.animateTo(
                                        targetValue = target,
                                        animationSpec = currentSwipeSettleSpec,
                                    ) {
                                        offsetX = value
                                    }
                                }
                        },
                        onDragCancel = {
                            settleJobHolder.value?.cancel()
                            settleJobHolder.value =
                                scope.launch {
                                    currentOnRevealClosed?.invoke()
                                    val anim = Animatable(offsetX)
                                    anim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = currentSwipeSettleSpec,
                                    ) {
                                        offsetX = value
                                    }
                                }
                        },
                    )
                }
            } else {
                Modifier
            }

        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(offsetX.roundToInt(), 0) }
                    .then(dragModifier),
        ) {
            content()
        }
    }
}

@Composable
private fun MultiActionSwipeBackground(
    alignToStart: Boolean,
    actions: List<SwipeRevealTile>,
    maxRevealWidth: Dp,
    maxRevealWidthPx: Float,
    offsetXProvider: () -> Float,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val revealProgress = (abs(offsetXProvider()) / maxRevealWidthPx).coerceIn(0f, 1f)
    Box(modifier = modifier) {
        SwipeActionRail(
            actions = actions,
            revealWidth = maxRevealWidth,
            revealProgress = revealProgress,
            alignToStart = alignToStart,
            onActionClick = onActionClick,
        )
    }
}

@Composable
private fun BoxScope.SwipeActionRail(
    actions: List<SwipeRevealTile>,
    revealWidth: Dp,
    revealProgress: Float,
    alignToStart: Boolean,
    onActionClick: () -> Unit,
) {
    val nearestCardColor =
        if (alignToStart) {
            actions.last().backgroundColor
        } else {
            actions.first().backgroundColor
        }
    Box(
        modifier =
            Modifier
                .fillMaxHeight()
                .width(revealWidth + SwipeRailCornerOverdraw)
                .align(if (alignToStart) Alignment.CenterStart else Alignment.CenterEnd),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .width(SwipeRailCornerOverdraw)
                    .align(if (alignToStart) Alignment.CenterEnd else Alignment.CenterStart)
                    .background(nearestCardColor),
        )
        Row(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .width(revealWidth)
                    .align(if (alignToStart) Alignment.CenterStart else Alignment.CenterEnd),
            horizontalArrangement = Arrangement.Start,
        ) {
            actions.forEach { action ->
                SwipeActionTile(
                    action = action,
                    revealProgress = revealProgress,
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    onActionClick = onActionClick,
                )
            }
        }
    }
}

@Composable
private fun SwipeActionTile(
    action: SwipeRevealTile,
    revealProgress: Float,
    modifier: Modifier,
    onActionClick: () -> Unit,
) {
    val tileScale = 0.88f + 0.12f * revealProgress
    Box(
        modifier =
            modifier
                .background(action.backgroundColor)
                .appClickable {
                    onActionClick()
                    action.onClick()
                },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier =
                Modifier.graphicsLayer {
                    alpha = revealProgress
                    scaleX = tileScale
                    scaleY = tileScale
                },
        ) {
            RememberMaterialRoundedSymbol(
                name = action.symbolName,
                filled = action.filled,
                size = 22.dp,
                tint = action.contentColor,
                weight = FontWeight.Medium,
            )
            Text(
                text = stringResource(action.labelRes),
                style = MaterialTheme.typography.labelSmall,
                color = action.contentColor,
                maxLines = 1,
            )
        }
    }
}
