package dev.bikram.remember.webcompanion

import android.content.res.Resources
import dev.bikram.remember.R
import dev.bikram.remember.ui.edit.ICON_DRAWABLE_PREFIX
import dev.bikram.remember.ui.edit.ICON_EMOJI_PREFIX
import dev.bikram.remember.ui.edit.ICON_SYMBOL_FILLED_PREFIX
import dev.bikram.remember.ui.edit.ICON_SYMBOL_OUTLINED_PREFIX
import dev.bikram.remember.ui.edit.ICON_SYMBOL_PREFIX
import dev.bikram.remember.ui.edit.IconChoice
import dev.bikram.remember.ui.edit.humanizeIconKey
import dev.bikram.remember.ui.edit.iconCatalog
import dev.bikram.remember.ui.edit.iconChoicesRankedForSearch
import dev.bikram.remember.ui.edit.iconDrawableRes
import dev.bikram.remember.ui.edit.iconEmojiPayload
import dev.bikram.remember.ui.edit.iconSymbolName
import dev.bikram.remember.ui.edit.loadIconAliases
import dev.bikram.remember.ui.edit.loadIconKeywords
import dev.bikram.remember.ui.edit.normalizeIconKey
import kotlinx.serialization.Serializable

/**
 * One icon of the phone's picker, as the browser lists it. [key] is what the phone stores for the icon; for a symbol the
 * page adds the filled or outlined choice itself (`symbol_filled:` / `symbol_outlined:` + [symbol]), as the phone's picker does.
 */
@Serializable
data class WebIconChoiceDto(
    val key: String,
    val label: String,
    /** The Material Symbols ligature, or null for a brand image. */
    val symbol: String? = null,
    /** The brand image's name (`ic_brand_android`, served at `/brand-icons/<name>.png`), or null for a symbol. */
    val brand: String? = null,
)

@Serializable
data class WebIconCategoryDto(
    val name: String,
    val icons: List<WebIconChoiceDto>,
)

/** The phone's icon grid, in its own categories (no query), or one "Matches" category ranked as the phone ranks a search. */
@Serializable
data class WebIconListingDto(
    val categories: List<WebIconCategoryDto>,
)

internal fun IconChoice.toWebChoice(): WebIconChoiceDto =
    WebIconChoiceDto(
        key = key,
        label = humanizeIconKey(key),
        symbol = symbolName,
        brand = key.takeIf { drawableRes != null }?.removePrefix(ICON_DRAWABLE_PREFIX),
    )

/**
 * The icon grid for the browser. [categoryName] turns a category's string resource into the phone's own words; [keywords]
 * and [aliases] are the phone's search terms ([loadIconKeywords], [loadIconAliases]). A blank [rawQuery] lists everything.
 */
internal fun webIconListing(
    rawQuery: String,
    categoryName: (Int) -> String,
    keywords: Map<String, List<String>>,
    aliases: Map<String, List<String>>,
): WebIconListingDto {
    val query = rawQuery.trim().take(MAX_ICON_QUERY_CHARS)
    if (query.isEmpty()) {
        // The phone sets its brand images apart under a "Brands" divider; here each brand group says so in its own name.
        val brands = categoryName(R.string.icon_picker_brand_separator)
        return WebIconListingDto(
            iconCatalog.map { category ->
                val name = categoryName(category.nameRes)
                val isBrand = category.icons.all { choice -> choice.drawableRes != null }
                WebIconCategoryDto(if (isBrand) "$brands · $name" else name, category.icons.map { choice -> choice.toWebChoice() })
            },
        )
    }
    val matches = iconChoicesRankedForSearch(categoryName, keywords, aliases, query)
    if (matches.isEmpty()) return WebIconListingDto(emptyList())
    return WebIconListingDto(
        listOf(WebIconCategoryDto(categoryName(R.string.icon_picker_results_heading), matches.map { choice -> choice.toWebChoice() })),
    )
}

/** Loads the phone's search terms once, on the first search. */
internal class WebIconSearch(
    private val resources: Resources,
) {
    private val keywords by lazy { loadIconKeywords(resources) }
    private val aliases by lazy { loadIconAliases(resources) }

    fun listing(rawQuery: String): WebIconListingDto =
        webIconListing(
            rawQuery = rawQuery,
            categoryName = { resId -> resources.getString(resId) },
            keywords = if (rawQuery.isBlank()) emptyMap() else keywords,
            aliases = if (rawQuery.isBlank()) emptyMap() else aliases,
        )
}

/** What a save leaves a note's icon as. Wrapped because "no icon" (a null key: the default for its kind) is a real answer. */
internal data class WebIconKey(
    val key: String?,
)

/**
 * The icon a save leaves the note with, or null when the browser sent one the phone's picker could never have stored (the route
 * answers 400). `null` keeps the note's current icon, an empty string removes it (back to the default), and anything else must
 * be one emoji, a symbol the phone's catalog has (in either style) or one of its brand images.
 */
internal fun resolveWebIconKey(
    requested: String?,
    existingKey: String?,
): WebIconKey? {
    if (requested == null) return WebIconKey(existingKey)
    if (requested.isEmpty()) return WebIconKey(null)
    val key = normalizeIconKey(requested) ?: return null
    val valid =
        when {
            key.startsWith(ICON_EMOJI_PREFIX) ->
                // Exactly one emoji (which can be several code points, such as a flag or a family), nothing around it.
                key.length <= ICON_EMOJI_PREFIX.length + MAX_EMOJI_CHARS &&
                    iconEmojiPayload(key) == key.removePrefix(ICON_EMOJI_PREFIX)
            key.startsWith(ICON_SYMBOL_PREFIX) ||
                key.startsWith(ICON_SYMBOL_FILLED_PREFIX) ||
                key.startsWith(ICON_SYMBOL_OUTLINED_PREFIX) -> iconSymbolName(key) != null
            key.startsWith(ICON_DRAWABLE_PREFIX) -> iconDrawableRes(key) != null
            else -> false
        }
    return if (valid) WebIconKey(key) else null
}

private const val MAX_ICON_QUERY_CHARS = 100
private const val MAX_EMOJI_CHARS = 32
