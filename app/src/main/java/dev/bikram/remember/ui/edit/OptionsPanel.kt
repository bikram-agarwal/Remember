package dev.bikram.remember.ui.edit

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.bikram.remember.R
import dev.bikram.remember.data.ActionType
import dev.bikram.remember.data.AppMediaStorage
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.NoteAction
import dev.bikram.remember.data.NoteAttachmentEntity
import dev.bikram.remember.data.NoteReminder
import dev.bikram.remember.data.RecurrenceRule
import dev.bikram.remember.data.RecurrenceUnit
import dev.bikram.remember.data.labelRes
import dev.bikram.remember.data.recycleNoteActionIconBitmap
import dev.bikram.remember.data.toNoteActionIconDrawable
import dev.bikram.remember.domain.formatTimeOfDay
import dev.bikram.remember.ui.common.AppBottomSheet
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.ResponsiveActionLayout
import dev.bikram.remember.ui.common.rememberBottomSheetStateWithUnsavedChanges
import dev.bikram.remember.ui.common.responsiveActionLayout
import dev.bikram.remember.ui.components.RememberButton
import dev.bikram.remember.ui.components.RememberFilledTonalIconButton
import dev.bikram.remember.ui.components.RememberTextButton
import dev.bikram.remember.ui.components.RememberUnsavedChangesDialog
import dev.bikram.remember.ui.components.TagChipFilled
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.feedback.appCombinedClickable
import dev.bikram.remember.ui.help.HELP_FOCUS_IMPORTANCE
import dev.bikram.remember.ui.help.HELP_FOCUS_VISIBILITY
import dev.bikram.remember.ui.help.LocalOpenHelp
import dev.bikram.remember.ui.theme.LocalIsDark
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import java.text.DateFormat
import java.util.Date
import dev.bikram.remember.data.Visibility as NoteVisibility

private val OPTION_CELL_HEIGHT = 56.dp
private const val TAG_PILLS_MAX_LINES = 2
private const val STARRED_WATERMARK_ALPHA = 0.28f

@Composable
fun OptionsPanel(
    reminders: List<NoteReminder>,
    importance: Importance,
    visibility: NoteVisibility,
    pictureUri: String?,
    actions: List<NoteAction>,
    tags: List<String>,
    attachments: List<NoteAttachmentEntity>,
    onOpenReminder: () -> Unit,
    onSetImportance: (Importance) -> Unit,
    onSetVisibility: (NoteVisibility) -> Unit,
    onOpenPicture: () -> Unit,
    onBrowsePictureWithApp: () -> Unit,
    onOpenActions: () -> Unit,
    onOpenTags: () -> Unit,
    onOpenAttachments: () -> Unit,
    modifier: Modifier = Modifier,
    reminderPermissionMissing: Boolean = false,
    // A set reminder has come due and the note is not done. Reads like the missing-permission
    // state on the Reminder row (error-colored icon and date), without its crossed-out alarm.
    reminderOverdue: Boolean = false,
    // When true (archived / trashed), the Behavior row's internal bottom-sheet trigger is
    // suppressed. Every OTHER row already no-ops through its caller-provided `onOpen*` lambda
    // when read-only, but Behavior owns its own sheet so the gate has to live here.
    readOnly: Boolean = false,
    // Mirrors the starred-card visual treatment from the Home/History grid: a subtle yellow
    // wash on the panel surface plus a tilted watermark star at the top-end. Keeps the
    // starred cue consistent when the user opens a starred note or list into the editor.
    starred: Boolean = false,
    createdAt: Long? = null,
    updatedAt: Long? = null,
) {
    var behaviorOpen by rememberSaveable { mutableStateOf(false) }
    // The Behavior sheet's unconfirmed choices. Held here rather than in the sheet so they
    // survive the sheet leaving the screen while Help is open; see the sheet below.
    var draftVisibility by rememberSaveable { mutableStateOf(visibility) }
    var draftImportance by rememberSaveable { mutableStateOf(importance) }
    val openHelp = LocalOpenHelp.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val context = LocalContext.current
    val storedAttachmentCount =
        attachments.count { attachment ->
            AppMediaStorage.isAppStoredMediaUri(context, attachment.uri)
        }
    val linkedAttachmentCount = attachments.size - storedAttachmentCount
    val attachmentSummary =
        if (attachments.isEmpty()) {
            attachmentsSummary(attachments.size)
        } else {
            attachmentStorageSummary(
                fileSummary = attachmentsSummary(attachments.size),
                storedCount = storedAttachmentCount,
                linkedCount = linkedAttachmentCount,
            )
        }
    val firstAction = actions.firstOrNull()
    val firstActionIcon =
        remember(firstAction?.type, firstAction?.details, firstAction?.iconData) {
            firstAction?.let { action -> actionOptionsIcon(context, action) }
        }
    DisposableEffect(firstActionIcon) {
        val iconToRecycle = firstActionIcon
        onDispose {
            iconToRecycle?.recycleNoteActionIconBitmap()
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val panelShape = MaterialTheme.shapes.largeIncreased
    val liquidGlass = LocalLiquidGlass.current
    val baseContainerColor =
        if (liquidGlass) {
            colorScheme.surfaceContainerLowest.copy(alpha = 1f)
        } else {
            colorScheme.surfaceContainerLow
        }
    val panelReflection =
        if (liquidGlass) {
            Modifier.optionsPanelGlassReflection(
                shape = panelShape,
                outlineColor = colorScheme.outlineVariant,
                isDark = LocalIsDark.current,
            )
        } else {
            Modifier
        }
    val starredCueSpec =
        reducedMotionAwareSpec(
            tween<Float>(
                durationMillis = 280,
                easing = FastOutSlowInEasing,
            ),
        )
    val starredCueProgress by animateFloatAsState(
        targetValue = if (starred) 1f else 0f,
        animationSpec = starredCueSpec,
        label = "optionsPanelStarredCue",
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = panelShape,
        color = baseContainerColor,
        tonalElevation = 1.dp,
        shadowElevation = if (liquidGlass) 3.dp else 0.dp,
    ) {
        Box(modifier = Modifier.fillMaxWidth().then(panelReflection)) {
            if (starredCueProgress > 0.001f) {
                StarredRadiantWash(
                    modifier = Modifier.matchParentSize(),
                    progress = starredCueProgress,
                )
            }
            // Watermark star for starred cards, mirrored from NoteCard. It softly fades
            // and settles into the same tilted pose when the editor star state changes.
            if (starredCueProgress > 0.001f) {
                RememberMaterialRoundedSymbol(
                    name = "star",
                    filled = true,
                    size = 96.dp,
                    tint = Color(0xFFF9A825),
                    weight = FontWeight.Bold,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .graphicsLayer {
                                val inverseProgress = 1f - starredCueProgress
                                rotationZ = -15f - (12f * inverseProgress)
                                scaleX = 0.82f + (0.18f * starredCueProgress)
                                scaleY = scaleX
                                alpha = STARRED_WATERMARK_ALPHA * starredCueProgress
                            },
                )
            }
            Column(
                modifier = Modifier.padding(vertical = 6.dp),
            ) {
                OptionRow(
                    symbolName = "label",
                    title = stringResource(R.string.options_tags),
                    summary = if (tags.isEmpty()) stringResource(R.string.common_none) else "",
                    onClick = onOpenTags,
                    summaryContent =
                        if (tags.isEmpty()) {
                            null
                        } else {
                            { TagPillsRow(tags = tags) }
                        },
                )
                Column(
                    modifier =
                        Modifier
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OptionCell(
                        symbolName = if (reminderPermissionMissing) "alarm_off" else "alarm",
                        title = stringResource(R.string.options_reminder),
                        summary = "",
                        onClick = onOpenReminder,
                        modifier = Modifier.fillMaxWidth(),
                        iconTint =
                            if (reminderPermissionMissing || reminderOverdue) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        summaryContent = {
                            ReminderOptionSummary(
                                reminders = reminders,
                                permissionMissing = reminderPermissionMissing,
                                overdue = reminderOverdue,
                            )
                        },
                        trailingContent =
                            if (reminders.any { it.originalReminderAt != null }) {
                                {
                                    RememberMaterialRoundedSymbol(
                                        name = "snooze",
                                        size = 19.dp,
                                        tint = MaterialTheme.colorScheme.primary,
                                        weight = FontWeight.Medium,
                                    )
                                }
                            } else {
                                null
                            },
                    )
                    OptionCell(
                        symbolName = firstAction?.type?.materialSymbolName() ?: "bolt",
                        icon = firstActionIcon,
                        title = stringResource(R.string.options_actions),
                        summary = actionsSummary(actions),
                        onClick = onOpenActions,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OptionCell(
                        symbolName = "visibility",
                        title = stringResource(R.string.options_behavior),
                        summary = "",
                        onClick =
                            if (readOnly) {
                                null
                            } else {
                                {
                                    draftVisibility = visibility
                                    draftImportance = importance
                                    behaviorOpen = true
                                }
                            },
                        modifier = Modifier.fillMaxWidth(),
                        summaryContent = { BehaviorOptionSummary(visibility, importance) },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        OptionCell(
                            symbolName = "add_a_photo",
                            title = stringResource(R.string.options_picture),
                            summary =
                                if (pictureUri == null) {
                                    stringResource(R.string.options_picture_none)
                                } else {
                                    stringResource(R.string.options_picture_attached)
                                },
                            onClick = onOpenPicture,
                            onLongClick = onBrowsePictureWithApp,
                            onLongClickLabel = stringResource(R.string.hero_image_picker_browse_with_app),
                            modifier = Modifier.weight(1f),
                        )
                        OptionCell(
                            symbolName = "attach_file",
                            title = stringResource(R.string.options_attachments),
                            summary = attachmentSummary,
                            onClick = onOpenAttachments,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (createdAt != null && createdAt > 0L) {
                    Spacer(Modifier.height(6.dp))
                    BoxWithConstraints(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 2.dp),
                    ) {
                        val createdFormatted =
                            remember(createdAt, context) {
                                val createdDate = Date(createdAt)
                                android.text.format.DateFormat
                                    .getMediumDateFormat(context)
                                    .format(createdDate) + " " +
                                    formatTimeOfDay(context, createdAt)
                            }
                        val createdLabel = stringResource(R.string.options_created, createdFormatted)
                        if (updatedAt != null && updatedAt > 0L) {
                            val updatedFormatted =
                                remember(updatedAt, context) {
                                    val updatedDate = Date(updatedAt)
                                    android.text.format.DateFormat
                                        .getMediumDateFormat(context)
                                        .format(updatedDate) + " " +
                                        formatTimeOfDay(context, updatedAt)
                                }
                            val updatedLabel = stringResource(R.string.options_updated, updatedFormatted)
                            val stacked =
                                responsiveActionLayout(
                                    availableWidth = maxWidth,
                                    effectiveFontScale = LocalDensity.current.fontScale,
                                    itemCount = 2,
                                ) == ResponsiveActionLayout.STACKED
                            TimestampFooter(
                                createdLabel = createdLabel,
                                updatedLabel = updatedLabel,
                                stacked = stacked,
                            )
                        } else {
                            TimestampText(
                                text = createdLabel,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }

    // The sheet draws in its own window, above any navigation, so it is only shown while this
    // screen is the resumed one. Opening Help from it takes it off screen as Help slides in;
    // coming back resumes this screen and shows it again with the drafts intact. The editor
    // itself autosaves when it stops, so nothing typed is lost either.
    if (behaviorOpen && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
        BehaviorSheet(
            visibility = visibility,
            importance = importance,
            draftVisibility = draftVisibility,
            draftImportance = draftImportance,
            onDraftVisibilityChange = { draftVisibility = it },
            onDraftImportanceChange = { draftImportance = it },
            onOpenHelp = openHelp,
            onConfirm = { nextVisibility, nextImportance ->
                if (nextVisibility != visibility) {
                    onSetVisibility(nextVisibility)
                }
                if (nextImportance != importance) {
                    onSetImportance(nextImportance)
                }
            },
            onDismiss = { behaviorOpen = false },
        )
    }
}

private fun Modifier.optionsPanelGlassReflection(
    shape: Shape,
    outlineColor: Color,
    isDark: Boolean,
): Modifier =
    drawWithCache {
        // Keep the glint near the corner as the panel grows with its options.
        val referenceSize = size.minDimension.coerceIn(1f, 144.dp.toPx())
        val center = Offset(size.width * 0.04f, -referenceSize * 0.13f)
        val reflectionRadius = referenceSize * 1.35f
        val reflection =
            Brush.radialGradient(
                0f to Color.White.copy(alpha = if (isDark) 0.16f else 0.55f),
                0.55f to Color.White.copy(alpha = if (isDark) 0.035f else 0.12f),
                1f to Color.White.copy(alpha = 0f),
                center = center,
                radius = reflectionRadius,
            )
        val rim =
            Brush.radialGradient(
                colors =
                    listOf(
                        Color.White.copy(alpha = if (isDark) 0.50f else 0.87f),
                        outlineColor.copy(alpha = 0.42f),
                    ),
                center = center,
                radius = referenceSize * 1.20f,
            )
        val outline = shape.createOutline(size, layoutDirection, this)
        // The Surface clip keeps the inner half of the stroke visible.
        val rimStroke = Stroke(width = 2.dp.toPx())
        onDrawWithContent {
            drawCircle(brush = reflection, radius = reflectionRadius, center = center)
            drawContent()
            drawOutline(outline = outline, brush = rim, style = rimStroke)
        }
    }

@Composable
private fun TimestampFooter(
    createdLabel: String,
    updatedLabel: String,
    stacked: Boolean,
) {
    if (stacked) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TimestampText(text = createdLabel, modifier = Modifier.fillMaxWidth())
            TimestampText(text = updatedLabel, modifier = Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TimestampText(
                text = createdLabel,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text = "·",
                style =
                    MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            TimestampText(
                text = updatedLabel,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

@Composable
private fun TimestampText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier,
    )
}

@Composable
private fun BoxScope.StarredRadiantWash(
    modifier: Modifier = Modifier,
    progress: Float,
) {
    val washAlpha = progress.coerceIn(0f, 1f)
    Box(
        modifier =
            modifier.drawWithCache {
                val starCenter = Offset(size.width - 54.dp.toPx(), 50.dp.toPx())
                val brush =
                    Brush.radialGradient(
                        colorStops =
                            arrayOf(
                                0.00f to Color(0xFFF9A825).copy(alpha = 0.22f * washAlpha),
                                0.20f to Color(0xFFF9A825).copy(alpha = 0.15f * washAlpha),
                                0.44f to Color(0xFFF9A825).copy(alpha = 0.08f * washAlpha),
                                0.72f to Color(0xFFF9A825).copy(alpha = 0.035f * washAlpha),
                                0.92f to Color(0xFFF9A825).copy(alpha = 0.010f * washAlpha),
                                1.00f to Color.Transparent,
                            ),
                        center = starCenter,
                        radius = maxOf(size.width, size.height) * 1.35f,
                    )
                onDrawBehind {
                    drawRect(brush)
                }
            },
    )
}

@Composable
private fun OptionRow(
    symbolName: String,
    title: String,
    summary: String,
    onClick: (() -> Unit)? = null,
    summaryContent: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .let { if (onClick != null) it.appClickable(onClick = onClick) else it }
                .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RememberMaterialRoundedSymbol(
            name = symbolName,
            size = 20.dp,
            tint = MaterialTheme.colorScheme.primary,
            weight = FontWeight.Medium,
        )
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (summaryContent != null) {
                Spacer(Modifier.size(6.dp))
                summaryContent()
            } else {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Grid cell used by the 2-column zone of the options panel. The fixed height keeps
 * paired cells symmetrical even when a value is long; overflowing metadata is
 * ellipsized because tapping the cell opens the full editor/sheet.
 *
 * Passing a null [onClick] drops the
 * clickable modifier so archived / trashed shelves can show inert cells. Surface
 * clips its content to the rounded shape, so the click ripple stays inside the card.
 */
@Composable
private fun DotSeparatedSummary(
    parts: List<String>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val bodyStyle = MaterialTheme.typography.bodySmall
    val dotFontSize = bodyStyle.fontSize * 1.45f
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        parts.forEachIndexed { index, part ->
            if (index > 0) {
                Text(
                    text = "·",
                    style =
                        bodyStyle.copy(
                            fontSize = dotFontSize,
                            fontWeight = FontWeight.Bold,
                            lineHeight = bodyStyle.lineHeight,
                        ),
                    color = color.copy(alpha = 0.9f),
                    modifier = Modifier.padding(horizontal = 4.dp),
                    maxLines = 1,
                )
            }
            Text(
                text = part,
                style = bodyStyle,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier =
                    if (index == parts.lastIndex) {
                        Modifier
                    } else {
                        Modifier.weight(1f, fill = false)
                    },
            )
        }
    }
}

@Composable
private fun ReminderOptionSummary(
    reminders: List<NoteReminder>,
    permissionMissing: Boolean,
    overdue: Boolean,
) {
    val summaryColor =
        if ((permissionMissing || overdue) && reminders.isNotEmpty()) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    if (reminders.isEmpty()) {
        Text(
            text = stringResource(R.string.common_none),
            style = MaterialTheme.typography.bodySmall,
            color = summaryColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    val soonest = reminders.minByOrNull { it.reminderAt } ?: return
    val reminderAt = soonest.originalReminderAt ?: soonest.reminderAt
    val recurrence = soonest.recurrence
    val summaryContext = LocalContext.current
    val datePart =
        remember(reminderAt, summaryContext) {
            android.text.format.DateFormat
                .getMediumDateFormat(summaryContext)
                .format(Date(reminderAt)) + " " +
                formatTimeOfDay(summaryContext, reminderAt)
        }
    val rule = recurrence?.sanitized()
    val recurrenceLabel = rule?.let { compactRecurrenceLabel(it) }.orEmpty()

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.weight(1f, fill = false)) {
            if (recurrenceLabel.isEmpty()) {
                Text(
                    text = datePart,
                    style = MaterialTheme.typography.bodySmall,
                    color = summaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                DotSeparatedSummary(listOf(datePart, recurrenceLabel), color = summaryColor)
            }
        }
        if (reminders.size > 1) {
            Spacer(Modifier.width(4.dp))
            val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            val greenBg = if (isDark) Color(0xFF1B5E20) else Color(0xFFE8F5E9)
            val greenText = if (isDark) Color(0xFFC8E6C9) else Color(0xFF2E7D32)
            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = greenBg,
                contentColor = greenText,
            ) {
                Text(
                    text = "+${reminders.size - 1} more",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun BehaviorOptionSummary(
    visibility: NoteVisibility,
    importance: Importance,
) {
    DotSeparatedSummary(
        listOf(
            stringResource(R.string.options_behavior_visibility_label, visibility.label()),
            stringResource(R.string.options_behavior_importance_label, importance.label()),
        ),
    )
}

@Composable
private fun OptionCell(
    symbolName: String,
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
    icon: Drawable? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    fixedHeight: Boolean = false,
    summaryContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val liquidGlass = LocalLiquidGlass.current
    val tileModifier =
        if (fixedHeight) {
            modifier.height(OPTION_CELL_HEIGHT)
        } else {
            modifier.heightIn(min = OPTION_CELL_HEIGHT)
        }
    Surface(
        modifier = tileModifier,
        shape = MaterialTheme.shapes.medium,
        color =
            if (liquidGlass) {
                lerp(colorScheme.surfaceContainerHighest, colorScheme.primary, 0.10f).copy(alpha = 1f)
            } else {
                colorScheme.surfaceContainerHighest
            },
        contentColor = colorScheme.onSurface,
        tonalElevation = 2.dp,
        border =
            if (liquidGlass) {
                null
            } else {
                BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f))
            },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .let { if (fixedHeight) it.fillMaxHeight() else it }
                    .let {
                        when {
                            onClick == null -> it
                            onLongClick != null ->
                                it.appCombinedClickable(
                                    onClick = onClick,
                                    onLongClick = onLongClick,
                                    onLongClickLabel = onLongClickLabel,
                                )
                            else -> it.appClickable(onClick = onClick)
                        }
                    }.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OptionCellIcon(
                symbolName = symbolName,
                icon = icon,
                iconTint = iconTint,
            )
            Spacer(Modifier.size(8.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (summaryContent != null) {
                    Spacer(Modifier.size(2.dp))
                    summaryContent()
                } else {
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                    )
                }
            }
            if (trailingContent != null) {
                Spacer(Modifier.size(8.dp))
                trailingContent()
            }
        }
    }
}

@Composable
private fun OptionCellIcon(
    symbolName: String,
    icon: Drawable?,
    iconTint: Color,
) {
    val painter =
        remember(icon) {
            icon?.let {
                runCatching {
                    BitmapPainter(it.toBitmap(96, 96).asImageBitmap())
                }.getOrNull()
            }
        }
    if (painter != null) {
        Image(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
        )
    } else {
        RememberMaterialRoundedSymbol(
            name = symbolName,
            size = 19.dp,
            tint = iconTint,
            weight = FontWeight.Medium,
        )
    }
}

@Composable
fun MediaStorageChip(
    storedInApp: Boolean,
    modifier: Modifier = Modifier,
) {
    val label =
        stringResource(
            if (storedInApp) {
                R.string.media_storage_stored_in_app
            } else {
                R.string.media_storage_linked_original
            },
        )
    val statusContentDescription = stringResource(R.string.media_storage_status_cd)
    val linkedOriginalHint = stringResource(R.string.media_storage_linked_original_hint)
    val chipContentDescription =
        if (storedInApp) {
            "$statusContentDescription: $label"
        } else {
            "$statusContentDescription: $label. $linkedOriginalHint"
        }
    Surface(
        modifier =
            modifier.semantics {
                this.contentDescription = chipContentDescription
            },
        shape = MaterialTheme.shapes.extraExtraLarge,
        color =
            if (storedInApp) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            },
        contentColor =
            if (storedInApp) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onErrorContainer
            },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun TagPillsRow(tags: List<String>) {
    val horizontalSpacing = 6.dp
    val verticalSpacing = 6.dp

    SubcomposeLayout(modifier = Modifier.fillMaxWidth()) { constraints ->
        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val horizontalSpacingPx = horizontalSpacing.roundToPx()
        val verticalSpacingPx = verticalSpacing.roundToPx()
        val tagPlaceables =
            subcompose("tags") {
                tags.forEach { tag ->
                    TagChipFilled(tag = tag, compact = true)
                }
            }.map { measurable ->
                measurable.measure(looseConstraints)
            }
        val unboundedLineWidth =
            tagPlaceables.sumOf { placeable -> placeable.width } +
                horizontalSpacingPx * (tagPlaceables.size - 1).coerceAtLeast(0)
        val maxLineWidth =
            if (constraints.hasBoundedWidth) {
                constraints.maxWidth
            } else {
                unboundedLineWidth
            }

        fun buildPlacements(placeables: List<Placeable>): List<TagChipPlacement> {
            var currentLine = 1
            var cursorLeft = 0
            var cursorTop = 0
            var currentLineHeight = 0
            val placements = mutableListOf<TagChipPlacement>()

            placeables.forEach { placeable ->
                val spacingBeforeItem = if (cursorLeft == 0) 0 else horizontalSpacingPx
                val itemRight = cursorLeft + spacingBeforeItem + placeable.width
                val shouldWrap = cursorLeft > 0 && itemRight > maxLineWidth

                if (shouldWrap) {
                    currentLine += 1
                    if (currentLine > TAG_PILLS_MAX_LINES) {
                        return placements
                    }
                    cursorLeft = 0
                    cursorTop += currentLineHeight + verticalSpacingPx
                    currentLineHeight = 0
                }

                val itemLeft = if (cursorLeft == 0) 0 else cursorLeft + horizontalSpacingPx
                placements +=
                    TagChipPlacement(
                        placeable = placeable,
                        left = itemLeft,
                        top = cursorTop,
                    )
                cursorLeft = itemLeft + placeable.width
                currentLineHeight = maxOf(currentLineHeight, placeable.height)
            }

            return placements
        }

        var selectedPlacements: List<TagChipPlacement> = emptyList()
        for (visibleTagCount in tagPlaceables.size downTo 0) {
            val hiddenCount = tags.size - visibleTagCount
            val overflowPlaceable =
                if (hiddenCount > 0) {
                    subcompose("overflow:$hiddenCount") {
                        MoreTagsChip(count = hiddenCount)
                    }.first().measure(looseConstraints)
                } else {
                    null
                }
            val candidatePlaceables =
                if (overflowPlaceable == null) {
                    tagPlaceables
                } else {
                    tagPlaceables.take(visibleTagCount) + overflowPlaceable
                }
            val candidatePlacements = buildPlacements(candidatePlaceables)

            if (candidatePlacements.size == candidatePlaceables.size) {
                selectedPlacements = candidatePlacements
                break
            }
        }

        val layoutWidth = maxLineWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
        val layoutHeight =
            (
                selectedPlacements.maxOfOrNull { placement ->
                    placement.top + placement.placeable.height
                } ?: 0
            ).coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(layoutWidth, layoutHeight) {
            selectedPlacements.forEach { placement ->
                placement.placeable.placeRelative(placement.left, placement.top)
            }
        }
    }
}

private data class TagChipPlacement(
    val placeable: Placeable,
    val left: Int,
    val top: Int,
)

@Composable
private fun MoreTagsChip(count: Int) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        border =
            BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            ),
    ) {
        Text(
            text = pluralStringResource(R.plurals.options_tags_more_count, count, count),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

private data class ChoiceOption<T>(
    val value: T,
    val label: String,
    val description: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BehaviorSheet(
    visibility: NoteVisibility,
    importance: Importance,
    draftVisibility: NoteVisibility,
    draftImportance: Importance,
    onDraftVisibilityChange: (NoteVisibility) -> Unit,
    onDraftImportanceChange: (Importance) -> Unit,
    onOpenHelp: ((focusSection: String) -> Unit)?,
    onConfirm: (NoteVisibility, Importance) -> Unit,
    onDismiss: () -> Unit,
) {
    var showUnsavedDialog by rememberSaveable { mutableStateOf(false) }

    val hasChanges = draftVisibility != visibility || draftImportance != importance
    val sheetState =
        rememberBottomSheetStateWithUnsavedChanges(
            isDirty = hasChanges,
            onShowDialog = { showUnsavedDialog = true },
        )

    AppBottomSheet(
        title = stringResource(R.string.options_behavior),
        subtitle = stringResource(R.string.options_behavior_subtitle),
        sheetState = sheetState,
        onDismiss = {
            if (hasChanges) {
                showUnsavedDialog = true
            } else {
                onDismiss()
            }
        },
        actions = {
            RememberTextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
            RememberButton(
                onClick = {
                    onConfirm(draftVisibility, draftImportance)
                    onDismiss()
                },
            ) {
                Text(stringResource(R.string.common_done))
            }
        },
    ) {
        ChoiceSectionHeader(
            title = stringResource(R.string.options_visibility),
            helpContentDescription = stringResource(R.string.options_visibility_help_cd),
            onHelp = onOpenHelp?.let { open -> { open(HELP_FOCUS_VISIBILITY) } },
        )
        NoteVisibility.entries.forEach { option ->
            ChoiceOptionRow(
                option = ChoiceOption(option, option.label(), option.description()),
                selected = draftVisibility,
                onSelect = onDraftVisibilityChange,
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 12.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )
        ChoiceSectionHeader(
            title = stringResource(R.string.options_importance),
            helpContentDescription = stringResource(R.string.options_importance_help_cd),
            onHelp = onOpenHelp?.let { open -> { open(HELP_FOCUS_IMPORTANCE) } },
        )
        Importance.entries.forEach { option ->
            ChoiceOptionRow(
                option = ChoiceOption(option, option.label(), option.description()),
                selected = draftImportance,
                onSelect = onDraftImportanceChange,
            )
        }
    }

    if (showUnsavedDialog) {
        RememberUnsavedChangesDialog(
            onConfirm = {
                showUnsavedDialog = false
                onDismiss()
            },
            onDismiss = { showUnsavedDialog = false },
        )
    }
}

@Composable
private fun ChoiceSectionHeader(
    title: String,
    helpContentDescription: String,
    onHelp: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).padding(top = 4.dp, bottom = 4.dp),
        )
        if (onHelp != null) {
            // A compact form of the "?" button in Settings' top bar.
            RememberFilledTonalIconButton(
                onClick = onHelp,
                modifier =
                    Modifier
                        .size(32.dp)
                        .semantics { contentDescription = helpContentDescription },
                tooltipLabel = helpContentDescription,
            ) {
                Text(
                    text = "?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
                )
            }
        }
    }
}

@Composable
private fun <T> ChoiceOptionRow(
    option: ChoiceOption<T>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .appClickable { onSelect(option.value) }
                .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = option.value == selected,
            onClick = { onSelect(option.value) },
        )
        Spacer(Modifier.size(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                option.label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                option.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Importance.label(): String = stringResource(labelRes())

@Composable
private fun Importance.description(): String =
    stringResource(
        when (this) {
            Importance.LOW -> R.string.importance_low_description
            Importance.DEFAULT -> R.string.importance_default_description
            Importance.HIGH -> R.string.importance_high_description
            Importance.CRITICAL -> R.string.importance_critical_description
        },
    )

@Composable
private fun NoteVisibility.label(): String = stringResource(labelRes())

@Composable
private fun NoteVisibility.description(): String =
    stringResource(
        when (this) {
            NoteVisibility.DEFAULT -> R.string.visibility_default_description
            NoteVisibility.PRIVATE -> R.string.visibility_private_description
            NoteVisibility.SECRET -> R.string.visibility_secret_description
        },
    )

/**
 * Short, human-readable recurrence label for the reminder option summary line. Mirrors
 * the long-form summary the picker emits but keeps it to one or two words ("Daily",
 * "Every 3 weeks", "Monthly") so the cell stays compact.
 */
@Composable
private fun compactRecurrenceLabel(rule: RecurrenceRule): String {
    val interval = rule.interval.coerceAtLeast(1)
    return if (interval == 1) {
        when (rule.unit) {
            RecurrenceUnit.HOUR -> stringResource(R.string.reminder_recurrence_hourly)
            RecurrenceUnit.DAY -> stringResource(R.string.reminder_recurrence_daily)
            RecurrenceUnit.WEEK -> stringResource(R.string.reminder_recurrence_weekly)
            RecurrenceUnit.MONTH -> stringResource(R.string.reminder_recurrence_monthly)
            RecurrenceUnit.YEAR -> stringResource(R.string.reminder_recurrence_yearly)
        }
    } else {
        pluralStringResource(
            when (rule.unit) {
                RecurrenceUnit.HOUR -> R.plurals.reminder_recurrence_every_hours
                RecurrenceUnit.DAY -> R.plurals.reminder_recurrence_every_days
                RecurrenceUnit.WEEK -> R.plurals.reminder_recurrence_every_weeks
                RecurrenceUnit.MONTH -> R.plurals.reminder_recurrence_every_months
                RecurrenceUnit.YEAR -> R.plurals.reminder_recurrence_every_years
            },
            interval,
            interval,
        )
    }
}

@Composable
private fun actionsSummary(actions: List<NoteAction>): String =
    when (actions.size) {
        0 -> stringResource(R.string.common_none)
        1 -> {
            val action = actions[0]
            if (action.type == ActionType.OPEN_LINK) {
                action.details.cleanLinkForOptionsSummary()
            } else {
                action.title.ifBlank {
                    pluralStringResource(R.plurals.options_actions_count, 1, 1)
                }
            }
        }
        else -> pluralStringResource(R.plurals.options_actions_count, actions.size, actions.size)
    }

private fun String.cleanLinkForOptionsSummary(): String =
    trim()
        .removePrefixIgnoreCase("https://")
        .removePrefixIgnoreCase("http://")
        .removePrefixIgnoreCase("www.")
        .trimEnd('/')

private fun String.removePrefixIgnoreCase(prefix: String): String =
    if (startsWith(prefix, ignoreCase = true)) {
        drop(prefix.length)
    } else {
        this
    }

/** The picture the phone shows for an action in its options card (the browser draws the same one). */
internal fun actionOptionsIcon(
    context: Context,
    action: NoteAction,
): Drawable? =
    when (action.type) {
        ActionType.OPEN_APP -> appIcon(context.packageManager, action.details)
        ActionType.OPEN_SHORTCUT ->
            action.iconData.toNoteActionIconDrawable(context.resources)
                ?: shortcutFallbackIcon(context.packageManager, action.details)
        ActionType.CALL_NUMBER,
        ActionType.SEND_MESSAGE,
        -> action.iconData.toNoteActionIconDrawable(context.resources)
        else -> null
    }

private fun appIcon(
    packageManager: PackageManager,
    packageName: String,
): Drawable? =
    if (packageName.isBlank()) {
        null
    } else {
        runCatching { packageManager.getApplicationIcon(packageName) }.getOrNull()
    }

private fun shortcutFallbackIcon(
    packageManager: PackageManager,
    intentUri: String,
): Drawable? {
    if (intentUri.isBlank()) return null
    val intent =
        runCatching { Intent.parseUri(intentUri, Intent.URI_INTENT_SCHEME) }
            .getOrNull() ?: return null
    val packageName =
        intent.component?.packageName
            ?: intent.`package`
            ?: intent.resolveActivity(packageManager)?.packageName
    return packageName?.let { appIcon(packageManager, it) }
}

@Composable
private fun attachmentStorageSummary(
    fileSummary: String,
    storedCount: Int,
    linkedCount: Int,
): String {
    val storedSummary =
        pluralStringResource(
            R.plurals.media_storage_stored_count,
            storedCount,
            storedCount,
        )
    val linkedSummary =
        pluralStringResource(
            R.plurals.media_storage_linked_count,
            linkedCount,
            linkedCount,
        )
    return stringResource(
        R.string.options_attachments_storage_summary,
        fileSummary,
        storedSummary,
        linkedSummary,
    )
}

@Composable
private fun attachmentsSummary(count: Int): String =
    when (count) {
        0 -> stringResource(R.string.common_none)
        else -> pluralStringResource(R.plurals.options_attachments_file_count, count, count)
    }
