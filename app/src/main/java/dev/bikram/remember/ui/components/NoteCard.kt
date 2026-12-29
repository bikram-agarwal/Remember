package dev.bikram.remember.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import dev.bikram.remember.R
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.ui.common.HeroFramedImage
import dev.bikram.remember.ui.common.HeroFraming
import dev.bikram.remember.ui.common.MarkdownText
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.rememberImageDerivedColors
import dev.bikram.remember.ui.edit.DEFAULT_LIST_HEADER_SYMBOL
import dev.bikram.remember.ui.edit.DEFAULT_NOTE_HEADER_SYMBOL
import dev.bikram.remember.ui.edit.NoteIcon
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.feedback.appCombinedClickable
import dev.bikram.remember.ui.nav.noteMorphContainer
import dev.bikram.remember.ui.theme.LocalHeroOnCards
import dev.bikram.remember.ui.theme.LocalShowNoteContentOnCards
import dev.bikram.remember.ui.theme.MorphPolygonShape
import dev.bikram.remember.ui.theme.elevatedCardColors
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Backward-compatible wrapper that accepts the raw [NoteWithItems] and converts it to
 * the immutable [NoteCardUiModel] before delegating to the model-based composable.
 * Prefer the [NoteCardUiModel] overload from new call sites so the UI tree stays
 * skippable on identical data.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NoteCard(
    note: NoteWithItems,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    activeInDetailPane: Boolean = false,
    reminderNotificationsAllowed: Boolean = true,
) {
    NoteCard(
        model = remember(note) { note.toNoteCardUiModel() },
        onClick = onClick,
        modifier = modifier,
        onLongClick = onLongClick,
        selected = selected,
        activeInDetailPane = activeInDetailPane,
        reminderNotificationsAllowed = reminderNotificationsAllowed,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NoteCard(
    model: NoteCardUiModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    activeInDetailPane: Boolean = false,
    reminderNotificationsAllowed: Boolean = true,
) {
    val cardColors = elevatedCardColors()
    val visibleTags = model.visibleTags
    val hasTagStrip = visibleTags.isNotEmpty()
    val heroEnabled = LocalHeroOnCards.current
    val showNoteContent = LocalShowNoteContentOnCards.current
    val heroPictureUri = model.pictureUri?.takeIf { heroEnabled }
    val showHero = heroPictureUri != null
    val surface = MaterialTheme.colorScheme.surface
    val heroImageColors =
        rememberImageDerivedColors(
            imageUri = heroPictureUri,
            cacheRevision = model.pictureCacheRevision,
        )
    val cardContentColor = heroImageColors?.onImageColor ?: cardColors.contentColor
    val heroScrimColor = if (showHero) heroImageColors?.imageScrimColor ?: Color.Black else surface
    val cardShape = MaterialTheme.shapes.medium
    val starredIconDescription = stringResource(R.string.notecard_starred_cd)
    val pinnedIconDescription = stringResource(R.string.notecard_pinned_cd)

    // Pre-resolve every fragment of the merged TalkBack announcement so the body of
    // [remember] below can stay context-free. The five child icon contentDescriptions
    // (starred, picture, attachment, reminder, recurring) further down the tree stay
    // in place; with [Modifier.semantics(mergeDescendants = true)] + an explicit parent
    // contentDescription the parent's string is what TalkBack reads, so the children
    // become harmless ornaments instead of getting announced one-by-one.
    val cdNotePrefix = stringResource(R.string.notecard_cd_note, model.title)
    val cdListPrefix = stringResource(R.string.notecard_cd_list, model.title)
    val cdSeparator = stringResource(R.string.notecard_cd_separator)
    val cdTagsTemplate = stringResource(R.string.notecard_cd_tags)
    val cdSelected = stringResource(R.string.notecard_cd_selected)
    val cdCompleted = stringResource(R.string.notecard_cd_completed)
    val cdReminderForAnnouncement = stringResource(R.string.notecard_reminder_cd)
    val cdRecurringForAnnouncement = stringResource(R.string.notecard_recurring_cd)
    val cdPictureForAnnouncement = stringResource(R.string.notecard_picture_cd)
    val cdAttachmentForAnnouncement = stringResource(R.string.notecard_attachment_cd)
    val noteCardAnnouncement =
        remember(
            model.kind,
            model.title,
            model.body,
            model.completed,
            model.starred,
            model.pinned,
            model.reminderAt,
            model.recurring,
            model.pictureUri,
            model.hasAttachment,
            model.visibleTags,
            selected,
            showNoteContent,
        ) {
            buildList {
                add(if (model.kind == NoteKind.LIST) cdListPrefix else cdNotePrefix)
                if (selected) add(cdSelected)
                if (model.completed) add(cdCompleted)
                // Body preview is meaningful for note cards; list cards visually show
                // checklist items, not the body, so we skip it for those. Hidden entirely
                // when the user turns off note content on cards.
                if (showNoteContent && model.kind != NoteKind.LIST && model.body.isNotBlank()) {
                    val firstLine =
                        model.body.lineSequence().firstOrNull { it.isNotBlank() }
                            ?: model.body
                    add(firstLine.trim().take(120))
                }
                if (model.visibleTags.isNotEmpty()) {
                    add(cdTagsTemplate.format(model.visibleTags.joinToString(", ")))
                }
                if (model.reminderAt != null) add(cdReminderForAnnouncement)
                if (model.recurring) add(cdRecurringForAnnouncement)
                if (model.starred) add(starredIconDescription)
                if (model.pinned) add(pinnedIconDescription)
                if (model.pictureUri != null) add(cdPictureForAnnouncement)
                if (model.hasAttachment) add(cdAttachmentForAnnouncement)
            }.joinToString(cdSeparator)
        }

    // Where the overdue watermark sits: the star's corner, or one star-width to its left when the
    // note is starred too, so the two never pile on top of each other.
    val overdueMarkInset = if (model.starred) OVERDUE_MARK_BESIDE_STAR_INSET else 0.dp

    val sharedModifier = Modifier.noteMorphContainer(model.id)

    // Selection blooms from 0 when a card mounts already-selected (e.g. if LazyColumn
    // briefly evicts a row at the visible boundary as selection chrome slides in), while
    // skipping the LaunchedEffect altogether for unselected cards during normal scrolling.
    // Completed cards mount directly at their settled visual state so scrolling through an
    // expanded Done section doesn't re-animate or allocate per-frame RenderEffects, while
    // live Mark-done / Mark-not-done toggles on a mounted card still animate smoothly.
    val animationSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<Float>())
    val selectionAnimatable = remember { Animatable(0f) }
    var animateSelection by remember { mutableStateOf(selected) }
    if (selected) {
        animateSelection = true
    }
    if (animateSelection) {
        LaunchedEffect(selected) {
            selectionAnimatable.animateTo(
                targetValue = if (selected) 1f else 0f,
                animationSpec = animationSpec,
            )
            if (!selected) {
                animateSelection = false
            }
        }
    }
    val selectionProgress = selectionAnimatable.value

    val initialCompleted = remember { model.completed }
    val completedAnimatable = remember { Animatable(if (initialCompleted) 1f else 0f) }
    var hasCompletedTransition by remember { mutableStateOf(false) }
    if (model.completed != initialCompleted) {
        hasCompletedTransition = true
    }
    if (hasCompletedTransition) {
        LaunchedEffect(model.completed) {
            completedAnimatable.animateTo(
                targetValue = if (model.completed) 1f else 0f,
                animationSpec = animationSpec,
            )
        }
    }
    val completedProgress = completedAnimatable.value
    // 1.0 when active -> 0.65 when fully completed; tweens with completedProgress.
    val completedCardAlpha = 1f - 0.35f * completedProgress

    // 1.0 when active -> 0.70 when fully completed; tweens with completedProgress.
    val completedSaturation = 1f - 0.30f * completedProgress

    /**
     * Done-badge progress factors out the selection bloom: when a completed card is
     * selected, the selection badge owns the TopEnd corner and the inline done badge
     * fades out so the two indicators don't visually overlap. Outside selection mode
     * (selectionProgress = 0), this just equals completedProgress.
     */
    val doneBadgeProgress = completedProgress * (1f - selectionProgress)

    // Done-state saturation reduction is applied as a RenderEffect on the card layer.
    // The dim alpha itself is kept inside the opaque Surface (see content below), so
    // swipe action backgrounds cannot bleed through completed cards while dragging.
    val completedRenderEffect =
        remember(completedSaturation) {
            when {
                completedSaturation >= 0.999f -> null
                completedSaturation <= 0.701f -> CompletedSteadyRenderEffect
                else -> createSaturationRenderEffect(completedSaturation)
            }
        }

    val selectionBorderColor = MaterialTheme.colorScheme.primary
    val selectionBorder =
        if (selected) {
            Modifier.border(BorderStroke(2.dp, selectionBorderColor), cardShape)
        } else {
            Modifier
        }
    val activePaneBorder =
        if (activeInDetailPane && !selected) {
            Modifier.border(BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary), cardShape)
        } else {
            Modifier
        }
    val clickableModifier =
        if (onLongClick != null) {
            Modifier.appCombinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                indication = null,
            )
        } else {
            Modifier.appClickable(onClick = onClick)
        }
    val completedContainerColor =
        cardColors.containerColor
            .copy(alpha = completedCardAlpha)
            .compositeOver(MaterialTheme.colorScheme.background)
    val completedLayerModifier =
        if (completedRenderEffect != null) {
            Modifier.graphicsLayer {
                renderEffect = completedRenderEffect
            }
        } else {
            Modifier
        }
    val completedContentAlphaModifier =
        if (completedCardAlpha < 0.999f) {
            Modifier.graphicsLayer {
                alpha = completedCardAlpha
            }
        } else {
            Modifier
        }
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .then(completedLayerModifier)
                .then(sharedModifier)
                .clip(cardShape)
                .then(activePaneBorder)
                .then(selectionBorder)
                .then(clickableModifier)
                .semantics(mergeDescendants = true) {
                    contentDescription = noteCardAnnouncement
                },
        shape = cardShape,
        color = completedContainerColor,
        contentColor = cardContentColor,
        tonalElevation = 1.dp,
        shadowElevation = 0.dp,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(completedContentAlphaModifier),
        ) {
            if (model.starred && !showHero) {
                RadiantWash(color = StarAmber, modifier = Modifier.matchParentSize())
            }
            if (model.reminderOverdue && !showHero) {
                RadiantWash(color = OverdueScarlet, endInset = overdueMarkInset, modifier = Modifier.matchParentSize())
            }
            if (showHero) {
                HeroBackground(
                    uri = heroPictureUri,
                    framing =
                        remember(model.pictureHeroFraming) {
                            HeroFraming.fromJsonString(model.pictureHeroFraming)
                        },
                    cacheRevision = model.pictureCacheRevision,
                    scrimTop = heroScrimColor.copy(alpha = 0.28f),
                    scrimBottom = heroScrimColor.copy(alpha = 0.56f),
                    shape = cardShape,
                )
            }
            // Watermark star for starred cards. Tilted ~-15deg, low alpha, parked at
            // the top-end. It deliberately sits *behind* the selection check overlay
            // and the trash "30 days left" chip (both painted later in this Box / by
            // the call site), so those affordances always win the corner. The star is
            // ornament-only -- TalkBack ignores it because the parent Surface already
            // declares mergeDescendants and contentDescription includes "Starred".
            // matchParentSize keeps the 96dp glyph out of the card's height: otherwise
            // a compact card (title and metadata only) grows to fit the watermark.
            if (model.starred) {
                RememberMaterialRoundedSymbol(
                    name = "star",
                    filled = true,
                    size = 96.dp,
                    tint = StarAmber,
                    weight = FontWeight.Bold,
                    modifier =
                        Modifier
                            .matchParentSize()
                            .wrapContentSize(align = Alignment.TopEnd, unbounded = true)
                            .graphicsLayer {
                                rotationZ = -15f
                                alpha = 0.28f
                            },
                )
            }
            // The same watermark for a reminder that has come due: the "active" bell in scarlet,
            // tilted and faint like the star, with a scarlet glow behind it (above). When the note
            // is also starred, it moves left to sit beside the star instead of on top of it.
            if (model.reminderOverdue) {
                RememberMaterialRoundedSymbol(
                    name = "notifications_active",
                    filled = true,
                    size = 96.dp,
                    tint = OverdueScarlet,
                    weight = FontWeight.Bold,
                    modifier =
                        Modifier
                            .matchParentSize()
                            .wrapContentSize(align = Alignment.TopEnd, unbounded = true)
                            .offset(x = -overdueMarkInset)
                            .graphicsLayer {
                                rotationZ = -15f
                                alpha = OVERDUE_WATERMARK_ALPHA
                            },
                )
            }
            if (hasTagStrip && !showHero) {
                // Match card height via matchParentSize() rather than Row(IntrinsicSize.Min)
                // so tagged cards don't trigger a double measure pass over MarkdownText.
                Box(modifier = Modifier.matchParentSize()) {
                    TagAccentCardStrip(
                        tags = visibleTags,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                }
            }
            Column(
                modifier =
                    Modifier.padding(
                        start = if (hasTagStrip && !showHero) 25.dp else 20.dp,
                        end = 20.dp,
                        top = 18.dp,
                        bottom = 18.dp,
                    ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (val headerIcon = model.icon) {
                        is NoteIcon.Symbol ->
                            RememberMaterialRoundedSymbol(
                                name = headerIcon.name,
                                size = 18.dp,
                                tint = cardContentColor.copy(alpha = 0.75f),
                                weight = FontWeight.Medium,
                                filled = headerIcon.filled,
                            )
                        is NoteIcon.Drawable ->
                            Icon(
                                painterResource(headerIcon.resId),
                                contentDescription = null,
                                tint = cardContentColor.copy(alpha = 0.75f),
                                modifier = Modifier.size(18.dp),
                            )
                        is NoteIcon.Emoji ->
                            Text(
                                text = headerIcon.text,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                                modifier = Modifier.alpha(0.85f),
                            )
                        NoteIcon.ListPlaceholder ->
                            RememberMaterialRoundedSymbol(
                                name = DEFAULT_LIST_HEADER_SYMBOL,
                                size = 18.dp,
                                tint = cardContentColor.copy(alpha = 0.65f),
                                weight = FontWeight.Medium,
                            )
                        NoteIcon.NotePlaceholder ->
                            RememberMaterialRoundedSymbol(
                                name = DEFAULT_NOTE_HEADER_SYMBOL,
                                size = 18.dp,
                                tint = cardContentColor.copy(alpha = 0.65f),
                                weight = FontWeight.Medium,
                            )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        Text(
                            text =
                                model.title.ifBlank {
                                    if (model.kind == NoteKind.NOTE) {
                                        stringResource(R.string.edit_note_title_new)
                                    } else {
                                        stringResource(R.string.edit_list_title_new)
                                    }
                                },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textDecoration =
                                if (model.completed) TextDecoration.LineThrough else TextDecoration.None,
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (doneBadgeProgress > 0f) {
                        Spacer(Modifier.width(6.dp))
                        // Cookie4Sided -> Sunny morph mirrors the selection badge's
                        // visual language (small polygon + check) but uses a distinct
                        // shape pair and the tertiary color so the two states read
                        // as different. Driven by [doneBadgeProgress] -- not raw
                        // [completedProgress] -- so the badge fades out when the
                        // card is selected, ceding the corner to the selection check.
                        val completedMorph =
                            remember { Morph(MaterialShapes.Cookie4Sided, MaterialShapes.Clover4Leaf) }
                        val completedBadgeShape = MorphPolygonShape(completedMorph, doneBadgeProgress)
                        Box(
                            modifier =
                                Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        val s = 0.5f + 0.5f * doneBadgeProgress
                                        scaleX = s
                                        scaleY = s
                                        alpha = doneBadgeProgress
                                    }.clip(completedBadgeShape)
                                    .background(MaterialTheme.colorScheme.tertiary),
                            contentAlignment = Alignment.Center,
                        ) {
                            RememberMaterialRoundedSymbol(
                                name = "check",
                                size = 12.dp,
                                tint = MaterialTheme.colorScheme.onTertiary,
                                weight = FontWeight.Medium,
                            )
                        }
                    }
                    // Starred was previously a small inline star at the title's
                    // trailing edge. It overlapped with the top-end selection
                    // check and trash days-left chip. The starred cue now lives
                    // as a low-alpha tilted watermark in the card's top-right
                    // corner (rendered on the outer Box below) plus a subtle
                    // yellow tint on the card surface; the announcement still
                    // includes "Starred" via the parent contentDescription.
                }
                if (showNoteContent) {
                    Spacer(Modifier.height(6.dp))
                    when (model.kind) {
                        NoteKind.NOTE -> {
                            if (model.body.isNotBlank()) {
                                MarkdownText(
                                    markdown = model.body,
                                    style = MaterialTheme.typography.bodyMedium.copy(color = cardContentColor.copy(alpha = 0.82f)),
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.common_empty_note),
                                    style =
                                        MaterialTheme.typography.bodyMedium.copy(
                                            color = cardContentColor.copy(alpha = EMPTY_CARD_TEXT_ALPHA),
                                        ),
                                )
                            }
                        }
                        NoteKind.LIST ->
                            ChecklistPreview(
                                items = model.checklistPreviewItems,
                                hiddenCount = model.checklistHiddenItemCount,
                                contentColor = cardContentColor,
                            )
                    }
                }
                MetadataRow(
                    model = model,
                    visibleTags = visibleTags,
                    reminderNotificationsAllowed = reminderNotificationsAllowed,
                    contentColor = cardContentColor,
                    showPictureIndicator = !showHero,
                    overHeroImage = showHero,
                    heroScrimColor = heroScrimColor,
                )
            }
            // Selection badge: shape morph + bloom. [selectionProgress] is hoisted to
            // the top of NoteCard (alongside [completedProgress]) so the same value
            // drives both the rendering here and the [doneBadgeProgress] computation
            // that fades the inline done badge out when this badge fades in.
            if (selectionProgress > 0f) {
                val selectionMorph =
                    remember { Morph(MaterialShapes.Cookie4Sided, MaterialShapes.Cookie7Sided) }
                val selectionBadgeShape = MorphPolygonShape(selectionMorph, selectionProgress)
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(9.dp)
                            .size(26.dp)
                            .graphicsLayer {
                                val s = 0.5f + 0.5f * selectionProgress
                                scaleX = s
                                scaleY = s
                                alpha = selectionProgress
                            }.clip(selectionBadgeShape)
                            .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    RememberMaterialRoundedSymbol(
                        name = "check",
                        size = 15.dp,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        weight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/** How faint the "Empty note" / "Empty list" text on a card is: a hint, not content. */
private const val EMPTY_CARD_TEXT_ALPHA = 0.3f

/** The star watermark's amber, shared by its glow. */
private val StarAmber = Color(0xFFF9A825)

/**
 * Scarlet for the overdue watermark and its glow. A fixed color, like the star's amber, rather than
 * the theme's error color, which is a pale pink in dark mode and would make a washed-out glow.
 */
private val OverdueScarlet = Color(0xFFFF2400)

/** Fainter than the star's 0.28: the overdue bell is a cue behind the content, not a feature of the card. */
private const val OVERDUE_WATERMARK_ALPHA = 0.12f

/** How far left of the star's corner the overdue watermark moves when the note is starred too. */
private val OVERDUE_MARK_BESIDE_STAR_INSET = 72.dp

/**
 * The soft radial wash spreading out from a corner watermark: strongest at the watermark, fading to
 * nothing across the card. [endInset] moves its center left, away from the card's right edge.
 */
@Composable
private fun BoxScope.RadiantWash(
    color: Color,
    modifier: Modifier = Modifier,
    endInset: Dp = 0.dp,
) {
    Box(
        modifier =
            modifier.drawWithCache {
                val markCenter = Offset(size.width - 54.dp.toPx() - endInset.toPx(), 50.dp.toPx())
                val brush =
                    Brush.radialGradient(
                        colorStops =
                            arrayOf(
                                0.00f to color.copy(alpha = 0.20f),
                                0.34f to color.copy(alpha = 0.10f),
                                0.72f to color.copy(alpha = 0.035f),
                                1.00f to Color.Transparent,
                            ),
                        center = markCenter,
                        radius = maxOf(size.width, size.height) * 0.95f,
                    )
                onDrawBehind {
                    drawRect(brush)
                }
            },
    )
}

@Composable
private fun BoxScope.HeroBackground(
    uri: String,
    framing: HeroFraming?,
    cacheRevision: Long,
    scrimTop: Color,
    scrimBottom: Color,
    shape: Shape,
) {
    // Cover and scrim stay inside the card's shared container, beneath its text.
    Box(
        modifier =
            Modifier
                .matchParentSize()
                .clip(shape),
    ) {
        HeroFramedImage(
            imageUri = uri,
            framing = framing,
            cacheRevision = cacheRevision,
            imageAlpha = 1f,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .background(Brush.verticalGradient(colors = listOf(scrimTop, scrimBottom))),
        )
    }
}

@Composable
private fun MetadataRow(
    model: NoteCardUiModel,
    visibleTags: List<String>,
    reminderNotificationsAllowed: Boolean,
    contentColor: Color,
    showPictureIndicator: Boolean,
    overHeroImage: Boolean = false,
    heroScrimColor: Color = Color.Black,
) {
    val tags = visibleTags.take(3)
    val extraTags = (visibleTags.size - tags.size).coerceAtLeast(0)
    val reminderAt = model.reminderAt
    val isRecurring = model.recurring
    val hasPicture = showPictureIndicator && model.pictureUri != null
    val hasAttachment = model.hasAttachment
    val anyMetadata = tags.isNotEmpty() || reminderAt != null || hasPicture || hasAttachment
    if (!anyMetadata) return

    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tags.forEach { tag ->
                TagMini(
                    label = tag,
                    overHeroImage = overHeroImage,
                    heroScrimColor = heroScrimColor,
                    heroContentColor = contentColor,
                )
            }
            if (extraTags > 0) {
                Text(
                    text = stringResource(R.string.notecard_extra_tags, extraTags),
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.7f),
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasPicture) {
                val cdPicture = stringResource(R.string.notecard_picture_cd)
                RememberMaterialRoundedSymbol(
                    name = "image",
                    size = 14.dp,
                    tint = contentColor.copy(alpha = 0.6f),
                    weight = FontWeight.Medium,
                    modifier = Modifier.semantics { contentDescription = cdPicture },
                )
            }
            if (hasAttachment) {
                val cdAttachment = stringResource(R.string.notecard_attachment_cd)
                RememberMaterialRoundedSymbol(
                    name = "attach_file",
                    size = 14.dp,
                    tint = contentColor.copy(alpha = 0.6f),
                    weight = FontWeight.Medium,
                    modifier = Modifier.semantics { contentDescription = cdAttachment },
                )
            }
            // Reminder slot - last in the row (rightmost): [repeat] [bell] date. The bell and
            // the short "MMM d" date stay together at the end so the due date reads straight off
            // the card; when the note is recurring, a tiny repeat icon leads them as a glanceable
            // indicator.
            if (reminderAt != null) {
                val cdReminder = stringResource(R.string.notecard_reminder_cd)
                if (isRecurring) {
                    val cdRecurring = stringResource(R.string.notecard_recurring_cd)
                    RememberMaterialRoundedSymbol(
                        name = "repeat",
                        size = 14.dp,
                        tint = contentColor.copy(alpha = 0.68f),
                        weight = FontWeight.Medium,
                        modifier = Modifier.semantics { contentDescription = cdRecurring },
                    )
                }
                val reminderPermissionMissing = !reminderNotificationsAllowed
                // A reminder that has come due reads in the error color, at full strength, with an
                // "active" bell. Missing notification permission is the same color but a different
                // problem, so its crossed-out bell wins when both apply.
                val reminderOverdue = model.reminderOverdue
                val reminderAlerting = reminderPermissionMissing || reminderOverdue
                // Kept as a `...SymbolName = when` assignment: font_subset/build_icon_font.py only
                // finds the glyph names in a block shaped like this.
                val reminderSymbolName =
                    when {
                        reminderPermissionMissing -> "notifications_off"
                        reminderOverdue -> "notifications_active"
                        else -> "notifications"
                    }
                RememberMaterialRoundedSymbol(
                    name = reminderSymbolName,
                    size = 14.dp,
                    tint =
                        if (reminderAlerting) {
                            MaterialTheme.colorScheme.error
                        } else {
                            contentColor.copy(alpha = 0.68f)
                        },
                    weight = FontWeight.Medium,
                    modifier = Modifier.semantics { contentDescription = cdReminder },
                )
                val reminderDateLabel = remember(reminderAt) { formatShortReminderDate(reminderAt) }
                Text(
                    text = reminderDateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color =
                        if (reminderAlerting) {
                            MaterialTheme.colorScheme.error
                        } else {
                            contentColor.copy(alpha = 0.85f)
                        },
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

private const val COMPLETED_STEADY_SATURATION = 0.70f

private val CompletedSteadyRenderEffect: androidx.compose.ui.graphics.RenderEffect by lazy {
    createSaturationRenderEffect(COMPLETED_STEADY_SATURATION)
}

private fun createSaturationRenderEffect(saturation: Float): androidx.compose.ui.graphics.RenderEffect {
    val matrix = ColorMatrix().apply { setToSaturation(saturation) }
    val androidFilter = ColorFilter.colorMatrix(matrix).asAndroidColorFilter()
    return android.graphics.RenderEffect
        .createColorFilterEffect(androidFilter)
        .asComposeRenderEffect()
}

private data class ShortReminderFormatters(
    val locale: Locale,
    val sameYear: DateTimeFormatter,
    val otherYear: DateTimeFormatter,
)

@Volatile
private var cachedShortReminderFormatters: ShortReminderFormatters? = null

private fun shortReminderFormattersFor(locale: Locale): ShortReminderFormatters {
    val existing = cachedShortReminderFormatters
    if (existing != null && existing.locale == locale) {
        return existing
    }
    val created =
        ShortReminderFormatters(
            locale = locale,
            sameYear = DateTimeFormatter.ofPattern("MMM d", locale),
            otherYear = DateTimeFormatter.ofPattern("MMM d, yyyy", locale),
        )
    cachedShortReminderFormatters = created
    return created
}

/**
 * Short, glanceable due-date label used on note cards. "MMM d" ("Apr 27") for dates in the
 * current calendar year, and "MMM d, yyyy" ("Jan 15, 2027") whenever the reminder falls in a
 * different year so future-year (or past-year) reminders are never mistaken for this year.
 */
private fun formatShortReminderDate(epochMillis: Long): String {
    val zone = ZoneId.systemDefault()
    val reminderDate = Instant.ofEpochMilli(epochMillis).atZone(zone)
    val currentYear = Instant.now().atZone(zone).year
    val formatters = shortReminderFormattersFor(Locale.getDefault())
    val formatter = if (reminderDate.year == currentYear) formatters.sameYear else formatters.otherYear
    return reminderDate.format(formatter)
}

@Composable
private fun TagMini(
    label: String,
    overHeroImage: Boolean = false,
    heroScrimColor: Color = Color.Black,
    heroContentColor: Color = Color.White,
) {
    TagChipFilled(
        tag = label,
        compact = true,
        frostedOverHero = overHeroImage,
        frostedScrimColor = heroScrimColor,
        frostedContentColor = heroContentColor,
    )
}

@Composable
private fun ChecklistPreview(
    items: List<NoteCardChecklistItemUiModel>,
    hiddenCount: Int,
    contentColor: Color,
) {
    if (items.isEmpty()) {
        Text(
            text = stringResource(R.string.common_empty_list),
            style = MaterialTheme.typography.bodyMedium.copy(color = contentColor.copy(alpha = EMPTY_CARD_TEXT_ALPHA)),
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { item ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Indent children one gutter's width to mirror the editor hierarchy.
                    if (item.depth > 0) Spacer(Modifier.width(16.dp))
                    RememberMaterialRoundedSymbol(
                        name = if (item.checked) "check_box" else "check_box_outline_blank",
                        size = 16.dp,
                        tint = contentColor.copy(alpha = if (item.checked) 0.6f else 0.85f),
                        weight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = item.text,
                        style =
                            MaterialTheme.typography.bodyMedium.copy(
                                color = contentColor.copy(alpha = if (item.checked) 0.55f else 0.92f),
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                    )
                }
                val detailPreview =
                    item.details
                        .lineSequence()
                        .firstOrNull { line -> line.isNotBlank() }
                        ?.trim()
                        .orEmpty()
                if (detailPreview.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.depth > 0) Spacer(Modifier.width(16.dp))
                        Spacer(Modifier.width(26.dp))
                        Text(
                            text = detailPreview,
                            style =
                                MaterialTheme.typography.bodySmall.copy(
                                    color = contentColor.copy(alpha = if (item.checked) 0.42f else 0.62f),
                                ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (hiddenCount > 0) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = pluralStringResource(R.plurals.notecard_extra_items, hiddenCount, hiddenCount),
                style = MaterialTheme.typography.labelMedium.copy(color = contentColor.copy(alpha = 0.6f)),
            )
        }
    }
}
