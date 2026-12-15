package dev.bikram.remember.ui.home

import dev.bikram.remember.R
import dev.bikram.remember.data.GroupBy
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.RememberReservedTags
import dev.bikram.remember.data.SortDir
import dev.bikram.remember.data.SortKey
import dev.bikram.remember.data.ViewOptions
import dev.bikram.remember.data.ViewOptionsPrefs
import dev.bikram.remember.data.labelRes
import dev.bikram.remember.data.normalizeTagName
import dev.bikram.remember.data.pinned
import dev.bikram.remember.ui.components.toNoteCardUiModel
import java.time.ZoneId
import java.time.ZonedDateTime

/** Section key for the top-pinned "Pinned" group. Shared with the collapse-state plumbing. */
internal const val PINNED_SECTION_KEY = "PINNED"

internal const val OVERDUE_SECTION_KEY = "OVERDUE"

internal const val DONE_SECTION_KEY = ViewOptionsPrefs.DONE_SECTION_KEY

internal const val PINNED_SECTION_BADGE_SYMBOL = "push_pin"

/**
 * Badge glyph for each section that holds its position no matter how the user sorts or groups,
 * or null for the ordinary grouping sections (dates, tags, types) which get no badge.
 *
 * Each one names what the section *is*, rather than all three sharing a pin to mean "fixed in
 * place": a pin for Pinned, an alarm clock for Overdue (late, not broken - and distinct from the
 * plain bell on the cards inside it), and the Mark-done action's own `check_circle` for Done, so
 * the section matches the gesture that fills it.
 */
internal fun HomeListItem.Header.bookendBadgeSymbol(): String? =
    when (stableKey) {
        PINNED_SECTION_KEY -> PINNED_SECTION_BADGE_SYMBOL
        OVERDUE_SECTION_KEY -> "alarm"
        DONE_SECTION_KEY -> "check_circle"
        else -> null
    }

/**
 * Lay out the home list with the task-first section model:
 *
 *   [Pinned]             - always first when non-empty; ignores the grouping mode entirely.
 *   [Overdue]            - always pinned at top when non-empty.
 *   [middle]             - date sub-sections or the selected grouping mode.
 *   [Done] (collapsible) - always pinned at bottom when non-empty.
 *
 * Pinning rules, chosen so that grouping and sorting stay legible:
 *
 *  - **Pinned outranks every grouping mode.** A pinned note is *extracted* from the rest of
 *    the layout and appears exactly once, under Pinned - never duplicated into its date /
 *    tag / type section. (Same contract Overdue and Done already follow, and it keeps the
 *    `duplicatedRowNoteIds` row-keying in HomeScreen honest.)
 *  - **Done outranks pinned.** A pinned note that is marked done drops to the bottom Done
 *    section; the pin flag survives untouched and re-asserts when it is un-done. A
 *    struck-through card at the very top of the list is the most confusing outcome available,
 *    so we avoid it.
 *  - **Sorting still applies inside the section.** [sortNotes] has already run over the whole
 *    list, so pinned rows honour the user's sort key + direction relative to each other.
 *  - **Only search / filter can hide a pinned note.** That falls out of the pipeline for free:
 *    HomeViewModel filters before calling this function, so anything the filter rejects never
 *    reaches the Pinned bucket.
 */
internal fun arrangeItems(
    notes: List<NoteWithItems>,
    opts: ViewOptions,
): List<HomeListItem> {
    val now = System.currentTimeMillis()
    val sortedNotes = sortNotes(notes, opts)

    val doneNotes = sortedNotes.filter { it.note.completedAt != null }
    val notDoneNotes = sortedNotes.filter { it.note.completedAt == null }
    // Pinned is evaluated after Done (Done wins) and before Overdue (pin wins), so a pinned
    // overdue note shows up once, under Pinned.
    val pinnedNotes = notDoneNotes.filter { it.note.pinned }
    val activeNotes = notDoneNotes.filterNot { it.note.pinned }
    val overdueNotes =
        activeNotes.filter { noteWithItems ->
            val reminderAt = noteWithItems.note.reminderAt
            reminderAt != null && reminderAt < now
        }
    val remainingActiveNotes =
        activeNotes.filterNot { noteWithItems ->
            val reminderAt = noteWithItems.note.reminderAt
            reminderAt != null && reminderAt < now
        }

    return buildList {
        if (pinnedNotes.isNotEmpty()) {
            add(
                HomeListItem.Header(
                    label = "",
                    count = pinnedNotes.size,
                    stableKey = PINNED_SECTION_KEY,
                    labelRes = R.string.home_section_pinned,
                ),
            )
            pinnedNotes.forEach { noteWithItems ->
                add(
                    HomeListItem.NoteRow(
                        note = noteWithItems,
                        card = noteWithItems.toNoteCardUiModel(),
                        groupKey = PINNED_SECTION_KEY,
                    ),
                )
            }
        }
        if (overdueNotes.isNotEmpty()) {
            add(
                HomeListItem.Header(
                    label = "",
                    count = overdueNotes.size,
                    stableKey = OVERDUE_SECTION_KEY,
                    labelRes = R.string.home_section_overdue,
                ),
            )
            overdueNotes.forEach { noteWithItems ->
                add(
                    HomeListItem.NoteRow(
                        note = noteWithItems,
                        card = noteWithItems.toNoteCardUiModel(),
                        groupKey = OVERDUE_SECTION_KEY,
                    ),
                )
            }
        }
        addAll(arrangeMiddle(remainingActiveNotes, opts))
        if (doneNotes.isNotEmpty()) {
            add(
                HomeListItem.Header(
                    label = "",
                    count = doneNotes.size,
                    stableKey = DONE_SECTION_KEY,
                    labelRes = R.string.home_section_done,
                ),
            )
            doneNotes.forEach { noteWithItems ->
                add(
                    HomeListItem.NoteRow(
                        note = noteWithItems,
                        card = noteWithItems.toNoteCardUiModel(),
                        groupKey = DONE_SECTION_KEY,
                    ),
                )
            }
        }
    }
}

/**
 * The "middle" between Overdue and Done. With Group by Date we explode this into
 * Today / Upcoming (≤7 days) / Later / No date sections. Otherwise, we use the selected group mode.
 */
private fun arrangeMiddle(
    activeNotes: List<NoteWithItems>,
    opts: ViewOptions,
): List<HomeListItem> {
    if (opts.groupBy != GroupBy.DATE) {
        val groupedItems = arrangeByGroupBy(activeNotes, opts)
        return if (opts.groupBy == GroupBy.NONE && groupedItems.isNotEmpty()) {
            buildList {
                add(
                    HomeListItem.Header(
                        label = "",
                        count = activeNotes.size,
                        stableKey = "ACTIVE",
                        labelRes = R.string.home_section_active,
                    ),
                )
                addAll(groupedItems)
            }
        } else {
            groupedItems
        }
    }

    val zone = ZoneId.systemDefault()
    val today = ZonedDateTime.now(zone).toLocalDate()
    val tomorrowMidnightMillis =
        today
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
    val laterFromMillis =
        today
            .plusDays(8)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()

    val todayNotes = mutableListOf<NoteWithItems>()
    val upcomingNotes = mutableListOf<NoteWithItems>()
    val laterNotes = mutableListOf<NoteWithItems>()
    val noDateNotes = mutableListOf<NoteWithItems>()
    activeNotes.forEach { noteWithItems ->
        val reminderAt = noteWithItems.note.reminderAt
        when {
            reminderAt == null -> noDateNotes += noteWithItems
            reminderAt < tomorrowMidnightMillis -> todayNotes += noteWithItems
            reminderAt < laterFromMillis -> upcomingNotes += noteWithItems
            else -> laterNotes += noteWithItems
        }
    }

    data class SectionDef(
        val label: String,
        val key: String,
        val items: List<NoteWithItems>,
    )

    val ascendingSections =
        listOf(
            SectionDef("", "TODAY", todayNotes),
            SectionDef("", "UPCOMING", upcomingNotes),
            SectionDef("", "LATER", laterNotes),
            SectionDef("", "NO_DATE", noDateNotes),
        )
    val sectionLabelRes =
        mapOf(
            "TODAY" to R.string.home_section_today,
            "UPCOMING" to R.string.home_section_upcoming,
            "LATER" to R.string.home_section_later,
            "NO_DATE" to R.string.home_section_no_date,
        )
    val orderedSections =
        if (opts.sortDir == SortDir.ASC) {
            ascendingSections
        } else {
            ascendingSections.reversed()
        }

    return buildList {
        orderedSections.forEach { section ->
            if (section.items.isNotEmpty()) {
                add(
                    HomeListItem.Header(
                        label = section.label,
                        count = section.items.size,
                        stableKey = section.key,
                        labelRes = sectionLabelRes[section.key],
                    ),
                )
                section.items.forEach { noteWithItems ->
                    add(
                        HomeListItem.NoteRow(
                            note = noteWithItems,
                            card = noteWithItems.toNoteCardUiModel(),
                            groupKey = section.key,
                        ),
                    )
                }
            }
        }
    }
}

/** Existing GroupBy logic, scoped to the active middle section. */
private fun arrangeByGroupBy(
    activeNotes: List<NoteWithItems>,
    opts: ViewOptions,
): List<HomeListItem> =
    when (opts.groupBy) {
        GroupBy.DATE ->
            activeNotes.map { noteWithItems ->
                HomeListItem.NoteRow(
                    note = noteWithItems,
                    card = noteWithItems.toNoteCardUiModel(),
                )
            }
        GroupBy.NONE ->
            activeNotes.map { noteWithItems ->
                HomeListItem.NoteRow(
                    note = noteWithItems,
                    card = noteWithItems.toNoteCardUiModel(),
                    groupKey = "ACTIVE",
                )
            }
        GroupBy.TYPE -> arrangeByType(activeNotes)
        GroupBy.TAG -> arrangeByTag(activeNotes, opts)
        GroupBy.IMPORTANCE -> arrangeByImportance(activeNotes, opts)
    }

private fun arrangeByType(activeNotes: List<NoteWithItems>): List<HomeListItem> {
    val notesOnly = activeNotes.filter { it.note.kind == NoteKind.NOTE }
    val listsOnly = activeNotes.filter { it.note.kind == NoteKind.LIST }
    return buildList {
        if (notesOnly.isNotEmpty()) {
            add(
                HomeListItem.Header(
                    label = "",
                    count = notesOnly.size,
                    stableKey = "TYPE_NOTE",
                    labelRes = R.string.home_section_notes,
                ),
            )
            notesOnly.forEach { noteWithItems ->
                add(
                    HomeListItem.NoteRow(
                        note = noteWithItems,
                        card = noteWithItems.toNoteCardUiModel(),
                        groupKey = "TYPE_NOTE",
                    ),
                )
            }
        }
        if (listsOnly.isNotEmpty()) {
            add(
                HomeListItem.Header(
                    label = "",
                    count = listsOnly.size,
                    stableKey = "TYPE_LIST",
                    labelRes = R.string.home_section_lists,
                ),
            )
            listsOnly.forEach { noteWithItems ->
                add(
                    HomeListItem.NoteRow(
                        note = noteWithItems,
                        card = noteWithItems.toNoteCardUiModel(),
                        groupKey = "TYPE_LIST",
                    ),
                )
            }
        }
    }
}

private fun arrangeByImportance(
    activeNotes: List<NoteWithItems>,
    opts: ViewOptions,
): List<HomeListItem> {
    val descendingLevels =
        listOf(
            Importance.CRITICAL,
            Importance.HIGH,
            Importance.DEFAULT,
            Importance.LOW,
        )
    val orderedLevels =
        if (opts.sortKey == SortKey.IMPORTANCE && opts.sortDir == SortDir.ASC) {
            descendingLevels.reversed()
        } else {
            descendingLevels
        }
    return buildList {
        orderedLevels.forEach { level ->
            val notesInLevel = activeNotes.filter { it.note.importance == level }
            if (notesInLevel.isNotEmpty()) {
                val sectionKey = "IMPORTANCE_${level.name}"
                add(
                    HomeListItem.Header(
                        label = "",
                        count = notesInLevel.size,
                        stableKey = sectionKey,
                        labelRes = level.labelRes(),
                    ),
                )
                notesInLevel.forEach { noteWithItems ->
                    add(
                        HomeListItem.NoteRow(
                            note = noteWithItems,
                            card = noteWithItems.toNoteCardUiModel(),
                            groupKey = sectionKey,
                        ),
                    )
                }
            }
        }
    }
}

private fun arrangeByTag(
    activeNotes: List<NoteWithItems>,
    opts: ViewOptions,
): List<HomeListItem> {
    val taggedNotes =
        activeNotes.filter { noteWithItems ->
            RememberReservedTags.userVisibleTags(noteWithItems.note.tags).isNotEmpty()
        }
    val untaggedNotes =
        activeNotes.filter { noteWithItems ->
            RememberReservedTags.userVisibleTags(noteWithItems.note.tags).isEmpty()
        }
    val tagsByKey = LinkedHashMap<String, String>()
    taggedNotes
        .flatMap { noteWithItems -> RememberReservedTags.userVisibleTags(noteWithItems.note.tags) }
        .forEach { tagName ->
            val trimmedName = tagName.trim()
            if (trimmedName.isBlank()) return@forEach
            tagsByKey.putIfAbsent(normalizeTagName(trimmedName), trimmedName)
        }
    val ascendingTags = tagsByKey.entries.sortedBy { entry -> entry.key }.map { entry -> entry.value }
    val tags =
        if (opts.sortKey == SortKey.TAG && opts.sortDir == SortDir.DESC) {
            ascendingTags.reversed()
        } else {
            ascendingTags
        }

    return buildList {
        tags.forEach { tag ->
            val notesInTag =
                taggedNotes.filter { noteWithItems ->
                    RememberReservedTags
                        .userVisibleTags(noteWithItems.note.tags)
                        .any { tagName -> normalizeTagName(tagName) == normalizeTagName(tag) }
                }
            if (notesInTag.isNotEmpty()) {
                val sectionKey = "TAG_${normalizeTagName(tag)}"
                add(HomeListItem.Header(label = tag, count = notesInTag.size, stableKey = sectionKey))
                notesInTag.forEach { noteWithItems ->
                    add(
                        HomeListItem.NoteRow(
                            note = noteWithItems,
                            card = noteWithItems.toNoteCardUiModel(),
                            groupKey = sectionKey,
                        ),
                    )
                }
            }
        }
        if (untaggedNotes.isNotEmpty()) {
            add(
                HomeListItem.Header(
                    label = "",
                    count = untaggedNotes.size,
                    stableKey = "TAG_UNTAGGED",
                    labelRes = R.string.home_section_untagged,
                ),
            )
            untaggedNotes.forEach { noteWithItems ->
                add(
                    HomeListItem.NoteRow(
                        note = noteWithItems,
                        card = noteWithItems.toNoteCardUiModel(),
                        groupKey = "TAG_UNTAGGED",
                    ),
                )
            }
        }
    }
}

internal fun sortNotes(
    notes: List<NoteWithItems>,
    opts: ViewOptions,
): List<NoteWithItems> = notes.sortedWith(buildComparator(opts))

/**
 * Strips leading whitespace, emojis, and symbols so alphabetical sorting orders by the
 * first alphanumeric character (e.g. "📦 Amazon Prime" -> "Amazon Prime").
 * If the title consists entirely of symbols/emojis, falls back to the trimmed original string.
 */
internal fun normalizeForAlphabeticalSort(rawTitle: String): String {
    val trimmed = rawTitle.trim()
    if (trimmed.isEmpty()) return ""

    var startIndex = 0
    val length = trimmed.length
    while (startIndex < length) {
        val codePoint = trimmed.codePointAt(startIndex)
        if (Character.isLetterOrDigit(codePoint)) {
            break
        }
        startIndex += Character.charCount(codePoint)
    }

    return if (startIndex < length) {
        trimmed.substring(startIndex).trim()
    } else {
        trimmed
    }
}

private fun compareAlphabetically(
    firstNote: NoteWithItems,
    secondNote: NoteWithItems,
    sortDir: SortDir,
    tieBreaker: Comparator<NoteWithItems>,
): Int {
    val firstRawTrimmed = firstNote.note.title.trim()
    val secondRawTrimmed = secondNote.note.title.trim()
    val firstIsBlank = firstRawTrimmed.isEmpty()
    val secondIsBlank = secondRawTrimmed.isEmpty()
    if (firstIsBlank && secondIsBlank) return tieBreaker.compare(firstNote, secondNote)
    if (firstIsBlank) return 1
    if (secondIsBlank) return -1

    val firstSortKey = normalizeForAlphabeticalSort(firstRawTrimmed)
    val secondSortKey = normalizeForAlphabeticalSort(secondRawTrimmed)

    val primaryComp = firstSortKey.compareTo(secondSortKey, ignoreCase = true)
    if (primaryComp != 0) return if (sortDir == SortDir.DESC) -primaryComp else primaryComp

    val caseComp = firstSortKey.compareTo(secondSortKey)
    if (caseComp != 0) return if (sortDir == SortDir.DESC) -caseComp else caseComp

    val rawComp = firstRawTrimmed.compareTo(secondRawTrimmed, ignoreCase = true)
    if (rawComp != 0) return if (sortDir == SortDir.DESC) -rawComp else rawComp

    val rawCaseComp = firstRawTrimmed.compareTo(secondRawTrimmed)
    if (rawCaseComp != 0) return if (sortDir == SortDir.DESC) -rawCaseComp else rawCaseComp

    return tieBreaker.compare(firstNote, secondNote)
}

private fun tagTuple(noteWithItems: NoteWithItems): List<String> =
    RememberReservedTags
        .userVisibleTags(noteWithItems.note.tags)
        .map(::normalizeTagName)
        .filter { tagName -> tagName.isNotBlank() }
        .distinct()

private fun compareByTags(
    firstNote: NoteWithItems,
    secondNote: NoteWithItems,
    sortDir: SortDir,
    tieBreaker: Comparator<NoteWithItems>,
): Int {
    val firstTags = tagTuple(firstNote)
    val secondTags = tagTuple(secondNote)
    if (firstTags.isEmpty() && secondTags.isEmpty()) {
        return compareAlphabetically(firstNote, secondNote, SortDir.ASC, tieBreaker)
    }
    if (firstTags.isEmpty()) return 1
    if (secondTags.isEmpty()) return -1

    val sharedLength = minOf(firstTags.size, secondTags.size)
    for (tagIndex in 0 until sharedLength) {
        val tagComp = firstTags[tagIndex].compareTo(secondTags[tagIndex])
        if (tagComp != 0) return if (sortDir == SortDir.DESC) -tagComp else tagComp
    }
    val sizeComp = firstTags.size.compareTo(secondTags.size)
    if (sizeComp != 0) return if (sortDir == SortDir.DESC) -sizeComp else sizeComp

    return compareAlphabetically(firstNote, secondNote, SortDir.ASC, tieBreaker)
}

private fun buildComparator(opts: ViewOptions): Comparator<NoteWithItems> {
    val ascendingBase: Comparator<NoteWithItems> =
        when (opts.sortKey) {
            SortKey.LAST_MODIFIED -> compareBy { noteWithItems -> noteWithItems.note.updatedAt }
            SortKey.CREATED -> compareBy { noteWithItems -> noteWithItems.note.createdAt }
            SortKey.REMINDER -> compareBy { noteWithItems -> noteWithItems.note.reminderAt ?: Long.MAX_VALUE }
            SortKey.ALPHABETICAL ->
                compareBy(String.CASE_INSENSITIVE_ORDER) { noteWithItems ->
                    normalizeForAlphabeticalSort(noteWithItems.note.title)
                }
            SortKey.IMPORTANCE -> compareBy { noteWithItems -> noteWithItems.note.importance.ordinal }
            SortKey.TAG -> compareBy { noteWithItems -> tagTuple(noteWithItems).firstOrNull().orEmpty() }
        }
    val createdTieBreaker: Comparator<NoteWithItems> =
        compareBy<NoteWithItems> { noteWithItems -> noteWithItems.note.createdAt }
            .thenBy { noteWithItems -> noteWithItems.note.id }
    val directedCreatedTieBreaker =
        if (opts.sortDir == SortDir.DESC) {
            createdTieBreaker.reversed()
        } else {
            createdTieBreaker
        }
    val directed =
        if (opts.sortDir == SortDir.DESC) {
            ascendingBase.reversed()
        } else {
            ascendingBase
        }
    return when (opts.sortKey) {
        SortKey.REMINDER ->
            Comparator { firstNote, secondNote ->
                val reminderComp = compareReminderNullsLast(firstNote, secondNote, opts.sortDir)
                if (reminderComp != 0) {
                    reminderComp
                } else {
                    secondNote.note.importance.ordinal
                        .compareTo(firstNote.note.importance.ordinal)
                }
            }
        SortKey.IMPORTANCE ->
            Comparator { firstNote, secondNote ->
                val importanceComp = directed.compare(firstNote, secondNote)
                if (importanceComp != 0) {
                    importanceComp
                } else {
                    compareReminderNullsLast(firstNote, secondNote, SortDir.ASC)
                }
            }
        SortKey.ALPHABETICAL ->
            Comparator { firstNote, secondNote ->
                compareAlphabetically(firstNote, secondNote, opts.sortDir, directedCreatedTieBreaker)
            }
        SortKey.TAG ->
            Comparator { firstNote, secondNote ->
                compareByTags(firstNote, secondNote, opts.sortDir, directedCreatedTieBreaker)
            }
        else -> directed
    }
}

private fun compareReminderNullsLast(
    firstNote: NoteWithItems,
    secondNote: NoteWithItems,
    sortDir: SortDir,
): Int {
    val firstReminder = firstNote.note.reminderAt
    val secondReminder = secondNote.note.reminderAt
    return when {
        firstReminder == null && secondReminder == null -> 0
        firstReminder == null -> 1
        secondReminder == null -> -1
        sortDir == SortDir.DESC -> secondReminder.compareTo(firstReminder)
        else -> firstReminder.compareTo(secondReminder)
    }
}
