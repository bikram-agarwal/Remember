package dev.bikram.remember.ui.edit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.bikram.remember.domain.checklist.EditableItem
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

/** How long the other rows take to slide out of the way while one is dragged (and when rows are added or removed). */
private const val CHECKLIST_SLIDE_MILLIS = 140

// Kept quiet on purpose: the slot only marks the landing place, it should never compete with the rows.
private const val DROP_SLOT_FILL_ALPHA = 0.04f
private const val DROP_SLOT_LINE_ALPHA = 0.35f

/**
 * The checklist's row-sliding animation: short and fixed, so rows never overshoot or lag behind the finger the way
 * the theme's slow spring did. Honours "reduce motion" like every other spec.
 */
@Composable
internal fun checklistSlideSpec(): FiniteAnimationSpec<IntOffset> = reducedMotionAwareSpec(tween(CHECKLIST_SLIDE_MILLIS, easing = FastOutSlowInEasing))

private fun LazyListState.visibleItem(key: Long): LazyListItemInfo? = layoutInfo.visibleItemsInfo.firstOrNull { info -> info.key == key }

/**
 * Which row is being dragged right now: [rowId] for any row, [parentId] only for a top-level one (its children fold away
 * while it moves). The dashed landing slot is drawn at [rowId]'s place in the list.
 */
@Stable
internal class ChecklistDragState {
    var rowId by mutableStateOf<Long?>(null)
    var parentId by mutableStateOf<Long?>(null)
}

/** Reports [item] to [state] (and to the view model, through [onStart] / [onStop]) for as long as it is being dragged. */
@Composable
internal fun TrackChecklistDrag(
    state: ChecklistDragState,
    isDragging: Boolean,
    item: EditableItem,
    onStart: (Long) -> Unit,
    onStop: (Long) -> Unit,
) {
    DisposableEffect(isDragging, item.localId) {
        if (isDragging) {
            onStart(item.localId)
            state.rowId = item.localId
            if (item.depth == 0) state.parentId = item.localId
        }
        onDispose {
            if (isDragging) {
                onStop(item.localId)
                if (state.rowId == item.localId) state.rowId = null
                if (state.parentId == item.localId) state.parentId = null
            }
        }
    }
}

/**
 * Draws a dashed outline behind the list where the row with [draggingKey] will land if dropped now, or nothing when
 * no row is being dragged. The library keeps the dragged row's layout slot at its landing place while the row
 * itself floats under the finger, so the slot is simply that row's own layout bounds; it slides along with the rows around it.
 */
@Composable
internal fun Modifier.checklistDropSlot(
    lazyListState: LazyListState,
    draggingKey: Long?,
): Modifier = if (draggingKey == null) this else dropSlotBehind(lazyListState, draggingKey)

@Composable
private fun Modifier.dropSlotBehind(
    lazyListState: LazyListState,
    draggingKey: Long,
): Modifier {
    val color = MaterialTheme.colorScheme.primary
    val landingTop by remember(lazyListState, draggingKey) {
        derivedStateOf { lazyListState.visibleItem(draggingKey)?.offset?.toFloat() }
    }
    // Starts exactly where the row is, so the slot appears in place instead of sliding in from the top.
    val top = remember(draggingKey) { Animatable(landingTop ?: 0f) }
    val slide = reducedMotionAwareSpec(tween<Float>(durationMillis = CHECKLIST_SLIDE_MILLIS, easing = FastOutSlowInEasing))
    LaunchedEffect(draggingKey) {
        snapshotFlow { landingTop }.filterNotNull().collectLatest { target -> top.animateTo(target, slide) }
    }
    return drawBehind {
        val height = lazyListState.visibleItem(draggingKey)?.size ?: return@drawBehind
        val topLeft = Offset(0f, top.value)
        val slotSize = Size(size.width, height.toFloat())
        val corners = CornerRadius(12.dp.toPx())
        drawRoundRect(color.copy(alpha = DROP_SLOT_FILL_ALPHA), topLeft, slotSize, corners)
        drawRoundRect(
            color = color.copy(alpha = DROP_SLOT_LINE_ALPHA),
            topLeft = topLeft,
            size = slotSize,
            cornerRadius = corners,
            style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))),
        )
    }
}
